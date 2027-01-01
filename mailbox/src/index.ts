import { AuthorizationError, CimdFetchError, OAuthProvider, type ConsentDescription, type OAuthHelpers } from '@cloudflare/workers-oauth-provider';
import { Mailbox } from './mailbox.ts';
import { handleMcp } from './mcp.ts';
import { isSnapshot } from './model.ts';

export { Mailbox };

interface Env {
  OWNER_KEY: string;
  OAUTH_KV: KVNamespace;
  MAILBOX: DurableObjectNamespace<Mailbox>;
  OAUTH_PROVIDER: OAuthHelpers;
}
type Props = { epoch: string };

const MAX_BODY = 512_000;
const box = (env: Env) => env.MAILBOX.get(env.MAILBOX.idFromName('owner'));

// ---- The phone ----

async function sameKey(given: string, real: string): Promise<boolean> {
  const hash = async (s: string) => new Uint8Array(await crypto.subtle.digest('SHA-256', new TextEncoder().encode(s)));
  const [a, b] = await Promise.all([hash(given), hash(real)]);
  return crypto.subtle.timingSafeEqual(a, b);
}

async function phone(request: Request, env: Env, path: string): Promise<Response> {
  const key = env.OWNER_KEY?.trim();
  if (!key || key.length < 32) return Response.json({ error: 'owner_key_missing' }, { status: 503 });
  const given = request.headers.get('Authorization')?.match(/^Bearer (.+)$/)?.[1] ?? '';
  if (!(await sameKey(given, key))) return Response.json({ error: 'wrong_key' }, { status: 401 });
  if (request.method !== 'POST') return new Response(null, { status: 405, headers: { Allow: 'POST' } });
  if (path === '/app/code') return Response.json(await box(env).newCode());
  if (path === '/app/wipe') { await box(env).wipe(); return Response.json({ ok: true }); }
  if (path !== '/app/sync') return Response.json({ error: 'not_found' }, { status: 404 });
  const raw = await request.text();
  if (raw.length > MAX_BODY) return Response.json({ error: 'too_large' }, { status: 413 });
  let body: { snapshot?: unknown; taken?: unknown };
  try { body = JSON.parse(raw) ?? {}; } catch { return Response.json({ error: 'bad_json' }, { status: 400 }); }
  if (body.snapshot != null && !isSnapshot(body.snapshot)) return Response.json({ error: 'bad_snapshot' }, { status: 400 });
  const taken = Array.isArray(body.taken) ? body.taken.filter((t): t is string => typeof t === 'string').slice(0, 1000) : [];
  return Response.json({ v: 1, suggestions: await box(env).sync(isSnapshot(body.snapshot) ? body.snapshot : null, taken) });
}

// ---- Signing an assistant in, with a code from the phone ----

/** Only Claude's own addresses, and Claude Code on this computer, may receive a sign-in. */
function allowedRedirect(uri: string): boolean {
  if (uri === 'https://claude.ai/api/mcp/auth_callback' || uri === 'https://claude.com/api/mcp/auth_callback') return true;
  const u = new URL(uri);
  return u.protocol === 'http:' && (u.hostname === 'localhost' || u.hostname === '127.0.0.1');
}

const esc = (v: string) => v.replace(/[&<>"']/g, (c) => `&#${c.charCodeAt(0)};`);

const shell = (title: string, body: string) => `<!doctype html><html lang="ar" dir="rtl"><meta charset="utf-8"><meta name="viewport" content="width=device-width"><title>${title}</title>
<style>body{font:17px/1.6 system-ui,sans-serif;max-width:26rem;margin:3rem auto;padding:0 1rem;color:#1c2733;background:#f6f8fa}h1{font-size:1.4rem}
input{font:600 1.5rem ui-monospace,monospace;letter-spacing:.2em;text-align:center;width:100%;box-sizing:border-box;padding:.7rem;border:1px solid #8796a5;border-radius:12px;text-transform:uppercase}
button{font:inherit;padding:.7rem 1.4rem;border-radius:12px;border:1px solid #235a94;background:#235a94;color:#fff;margin:1rem 0 0 .5rem}button.no{background:none;color:#235a94}.en{color:#55636f;font-size:.9rem}.bad{color:#a3261b}</style>${body}</html>`;

function consentPage(d: ConsentDescription, handle: string, wrong: boolean): string {
  return shell('My Companion', `<h1>تسمح لـ ${esc(d.clientName)} يشوف مذاكرتك؟</h1>
<p>هيقرا كورساتك وخطتك ويبعت اقتراحات. مفيش حاجة بتتغير غير لما توافق من الموبايل.</p>
<p class="en" dir="ltr">Allow ${esc(d.clientName)}${d.clientDomain ? ` (${esc(d.clientDomain)})` : ''} to read your study progress and send suggestions? Access goes to <b>${esc(d.redirectHost)}</b>.</p>
${d.redirectIsLoopback ? '<p class="bad">ده بيدي الصلاحية لبرنامج على الكمبيوتر ده. كمّل بس لو انت اللي لسه بادئ الربط.</p>' : ''}
<form method="post"><input type="hidden" name="handle" value="${esc(handle)}">
<label for="code">الكود من التطبيق: الدراسة، الربط مع Claude</label>
<input id="code" name="code" dir="ltr" maxlength="12" autocomplete="off" autofocus>
${wrong ? '<p class="bad" role="alert">الكود غلط أو انتهى. هات كود جديد من التطبيق.</p>' : ''}
<button name="decision" value="approve">اسمح</button><button class="no" name="decision" value="deny" formnovalidate>لأ</button></form>`);
}

const problem = (text: string, status = 400) => new Response(shell('My Companion', `<h1>الربط ما كملش</h1><p class="en" dir="ltr">${esc(text)}</p><p>ابدأ الربط تاني من Claude.</p>`),
  { status, headers: { 'Content-Type': 'text/html; charset=utf-8', 'Content-Security-Policy': "default-src 'none'; style-src 'unsafe-inline'; frame-ancestors 'none'" } });

async function authorize(request: Request, env: Env): Promise<Response> {
  const oauth = env.OAUTH_PROVIDER;
  const show = async (wrong: boolean) => {
    const ask = await oauth.parseAuthRequest(new Request(request.url));
    if (!allowedRedirect(ask.redirectUri)) return problem('This mailbox only links with Claude.');
    const details = await oauth.describeConsent(ask);
    const consent = await oauth.beginConsent(ask);
    consent.headers.set('Content-Type', 'text/html; charset=utf-8');
    return new Response(consentPage(details, consent.handle, wrong), { headers: consent.headers });
  };
  try {
    if (request.method === 'GET') return await show(false);
    if (request.method !== 'POST') return new Response(null, { status: 405, headers: { Allow: 'GET, POST' } });
    const form = await request.formData();
    const handle = String(form.get('handle'));
    if (form.get('decision') !== 'approve') {
      const denied = await oauth.denyConsent(request, handle);
      return new Response(null, { status: 302, headers: denied.headers });
    }
    if (!(await box(env).useCode(String(form.get('code') ?? '')))) return await show(true);
    const approved = await oauth.approveConsent(request, handle);
    if (!allowedRedirect(approved.request.redirectUri)) return problem('This mailbox only links with Claude.');
    const { redirectTo } = await oauth.completeAuthorization({
      request: approved.request, userId: 'owner', metadata: {}, scope: approved.request.scope,
      props: { epoch: await box(env).epoch() } satisfies Props,
    });
    approved.headers.set('Location', redirectTo);
    return new Response(null, { status: 302, headers: approved.headers });
  } catch (e) {
    if (e instanceof AuthorizationError) return problem(e.description);
    if (e instanceof CimdFetchError) return problem('This app could not be verified.');
    throw e;
  }
}

const pages = {
  async fetch(request: Request, env: Env): Promise<Response> {
    const path = new URL(request.url).pathname;
    if (path.startsWith('/app/')) return phone(request, env, path);
    if (path === '/authorize') return authorize(request, env);
    if (path === '/') return new Response('My Companion mailbox is running. Add this address with /mcp at the end to Claude.\n');
    return new Response('Not found\n', { status: 404 });
  },
};

const mcp = {
  async fetch(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> {
    const { epoch } = (ctx as unknown as { props: Props }).props;
    if (epoch !== (await box(env).epoch())) {
      const meta = `${new URL(request.url).origin}/.well-known/oauth-protected-resource/mcp`;
      return new Response(null, { status: 401, headers: { 'WWW-Authenticate': `Bearer error="invalid_token", resource_metadata="${meta}"` } });
    }
    return handleMcp(request, box(env));
  },
};

// The address is only known once it is deployed, so the sign-in server is set up on the first request.
const providers = new Map<string, OAuthProvider<Env>>();
function provider(origin: string): OAuthProvider<Env> {
  let p = providers.get(origin);
  if (!p) {
    p = new OAuthProvider<Env>({
      apiRoute: '/mcp', apiHandler: mcp as never, defaultHandler: pages as never,
      authorizeEndpoint: '/authorize', tokenEndpoint: '/oauth/token',
      resourceMetadata: { resource: `${origin}/mcp`, authorization_servers: [origin] },
      scopesSupported: ['study', 'offline_access'], requiredScopes: ['study'],
      clientIdMetadataDocumentEnabled: true, refreshTokenIdleTTL: 90 * 86_400,
    });
    if (providers.size > 4) providers.clear();
    providers.set(origin, p);
  }
  return p;
}

export default {
  fetch: (request: Request, env: Env, ctx: ExecutionContext) => provider(new URL(request.url).origin).fetch(request, env, ctx),
};
