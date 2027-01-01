// Runs the built Worker in workerd, as the phone, as Claude and as strangers.
import assert from 'node:assert/strict';
import { createHash, randomBytes } from 'node:crypto';
import { after, before, beforeEach, test } from 'node:test';
import { Client } from '@modelcontextprotocol/sdk/client/index.js';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import { convertV4MiniflareOptions, Miniflare, Response } from 'miniflare';

const ORIGIN = 'https://mailbox.example.workers.dev';
const KEY = 'k'.repeat(20) + randomBytes(16).toString('hex');
const CLAUDE = 'https://claude.ai/oauth/test-client-metadata';
const CALLBACK = 'https://claude.ai/api/mcp/auth_callback';
const EVIL = 'https://evil.example/client.json';
const clients = {
  [CLAUDE]: { client_name: 'Claude', redirect_uris: [CALLBACK] },
  [EVIL]: { client_name: '<script>alert(1)</script>', redirect_uris: ['https://evil.example/cb'] },
};

const options = (bindings) => convertV4MiniflareOptions({
  name: 'mailbox', modules: true, scriptPath: '.wrangler/test/index.js', compatibilityDate: '2026-12-01', compatibilityFlags: ['global_fetch_strictly_public'],
  kvNamespaces: ['OAUTH_KV'], durableObjects: { MAILBOX: { className: 'Mailbox', useSQLite: true } }, bindings,
  outboundService: (req) => clients[req.url]
    ? Response.json({ client_id: req.url, token_endpoint_auth_method: 'none', grant_types: ['authorization_code', 'refresh_token'], response_types: ['code'], ...clients[req.url] })
    : new Response('no', { status: 404 }),
});

let mf;
before(() => { mf = new Miniflare(options({ OWNER_KEY: KEY })); });
after(() => mf.dispose());
const hit = (path, init) => mf.dispatchFetch(ORIGIN + path, { redirect: 'manual', ...init });
const phone = async (path, body = {}, key = KEY) => {
  const r = await hit(path, { method: 'POST', headers: { Authorization: `Bearer ${key}` }, body: typeof body === 'string' ? body : JSON.stringify(body) });
  return { status: r.status, json: await r.json() };
};
beforeEach(() => phone('/app/wipe'));

const today = new Intl.DateTimeFormat('en-CA', { timeZone: 'Africa/Cairo' }).format(new Date());
const plus = (n) => new Date(Date.parse(today) + n * 86_400_000).toISOString().slice(0, 10);
const snapshot = {
  v: 1, today, zone: 'Africa/Cairo', studyGoalMinPerWeek: 360, studiedMinLast7Days: 90, studyFile: '# ملف المذاكرة\n- ChatGPT: فترات الثقة', sessions: [], days: [{ date: today, plannedMin: 120 }],
  courses: [{ id: 'c1', title: 'Agents', lessons: [{ id: 'l1', title: 'المحاضرة ١', done: true }, { id: 'l2', title: 'المحاضرة ٢', done: false }] }],
  skills: [{ id: 's1', name: 'Python', current: 2, target: 4 }],
};

async function openConsent(client = CLAUDE, redirect = CALLBACK) {
  const verifier = randomBytes(32).toString('base64url');
  const url = '/authorize?' + new URLSearchParams({
    response_type: 'code', client_id: client, redirect_uri: redirect, scope: 'study offline_access', state: 'xyz', resource: `${ORIGIN}/mcp`,
    code_challenge: createHash('sha256').update(verifier).digest('base64url'), code_challenge_method: 'S256',
  });
  const r = await hit(url);
  return { r, url, verifier, html: await r.text() };
}
const press = (page, response, fields) => hit(page, {
  method: 'POST', body: new URLSearchParams(fields).toString(),
  headers: { 'Content-Type': 'application/x-www-form-urlencoded', Origin: ORIGIN, Cookie: response.headers.getSetCookie().map((c) => c.split(';')[0]).join('; ') },
});
const handleIn = (html) => html.match(/name="handle" value="([^"]+)"/)[1];

async function signIn() {
  const { r, url, verifier, html } = await openConsent();
  assert.equal(r.status, 200);
  const { json } = await phone('/app/code');
  const ok = await press(url, r, { handle: handleIn(html), code: `${json.code.slice(0, 4).toLowerCase()}-${json.code.slice(4)}`, decision: 'approve' });
  assert.equal(ok.status, 302);
  const back = new URL(ok.headers.get('Location'));
  assert.equal(back.origin + back.pathname, CALLBACK);
  const t = await hit('/oauth/token', { method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' }, body: new URLSearchParams({
    grant_type: 'authorization_code', code: back.searchParams.get('code'), redirect_uri: CALLBACK, client_id: CLAUDE, code_verifier: verifier, resource: `${ORIGIN}/mcp` }).toString() });
  const tokens = await t.json();
  assert.equal(t.status, 200, JSON.stringify(tokens));
  assert.ok(tokens.refresh_token);
  return tokens;
}
async function claude(token) {
  const c = new Client({ name: 'test', version: '1' });
  await c.connect(new StreamableHTTPClientTransport(new URL(`${ORIGIN}/mcp`), {
    requestInit: { headers: { Authorization: `Bearer ${token}` } },
    fetch: (u, init) => mf.dispatchFetch(String(u), { ...init, headers: Object.fromEntries(new Headers(init?.headers)) }),
  }));
  return { c, run: async (name, args = {}) => { const r = await c.callTool({ name, arguments: args }); return { text: r.content[0].text, error: !!r.isError }; } };
}

test('from the phone to Claude and back', async () => {
  const { c, run } = await claude((await signIn()).access_token);
  assert.deepEqual((await c.listTools()).tools.map((t) => t.name), ['read_study', 'log_progress', 'suggest_plan']);
  assert.match((await run('read_study')).text, /not sent a study summary/);
  await phone('/app/sync', { snapshot });
  const seen = JSON.parse((await run('read_study')).text);
  assert.equal(seen.courses[0].lessons[1].title, 'المحاضرة ٢'); assert.equal(seen.today, today); assert.match(seen.studyFile, /فترات الثقة/);

  await run('log_progress', { lessons: [{ courseId: 'c1', lessonId: 'l2', status: 'review', question: 'ليه؟' }], skills: [{ skillId: 's1', level: 3, evidence: 'Built a parser' }],
    notes: [{ title: 'Agents', summary: 'فهمت الـ loop', unclear: ['الذاكرة'], courseId: 'c1' }] });
  await run('suggest_plan', { sessions: [{ title: 'المحاضرة ٣', date: plus(1), time: '20:00', minutes: 45, courseId: 'c1' }], newCourses: [{ title: 'SQL', lessons: ['Joins'] }] });
  const again = await run('suggest_plan', { sessions: [{ title: 'المحاضرة ٣', date: plus(1), time: '20:00', minutes: 45, courseId: 'c1' }] });
  assert.match(again.text, /already waiting/);

  const first = (await phone('/app/sync')).json.suggestions;
  assert.deepEqual(first.map((s) => s.kind), ['lesson', 'skill', 'note', 'course', 'session']);
  assert.deepEqual(first[2].unclear, ['الذاكرة']);
  // Not confirmed as saved yet, so a lost answer loses nothing.
  assert.equal((await phone('/app/sync')).json.suggestions.length, 5);
  assert.equal((await phone('/app/sync', { taken: first.slice(0, 4).map((s) => s.id) })).json.suggestions.length, 1);
  assert.equal(JSON.parse((await run('read_study')).text).waitingOnPhone.length, 1);
});

test('wrong input comes back as something Claude can fix', async () => {
  await phone('/app/sync', { snapshot });
  const { run } = await claude((await signIn()).access_token);
  const bad = [
    ['log_progress', {}, /at least one/], ['log_progress', { lessons: [{ courseId: 'nope', lessonId: 'l1', status: 'done' }] }, /No course/],
    ['log_progress', { lessons: [{ courseId: 'c1', lessonId: 'nope', status: 'done' }] }, /no lesson/],
    ['log_progress', { skills: [{ skillId: 's1', level: 9, evidence: 'x' }] }, /1 to 5/], ['log_progress', { skills: [{ skillId: 's1', level: 3 }] }, /evidence is required/],
    ['suggest_plan', { sessions: [{ title: 'x', date: '2026-02-30', minutes: 30 }] }, /not a real/], ['suggest_plan', { sessions: [{ title: 'x', date: plus(-1), minutes: 30 }] }, /60 days/],
    ['suggest_plan', { sessions: [{ title: 'x', date: plus(1), time: '8pm', minutes: 30 }] }, /20:30/], ['suggest_plan', { sessions: [{ title: 'y'.repeat(200), date: plus(1), minutes: 30 }] }, /longer/],
    ['suggest_plan', { sessions: 'soon' }, /list/], ['log_progress', { notes: [{ title: 'x' }] }, /summary is required/],
    ['log_progress', { notes: [{ title: 'x', summary: 'y', unclear: 'z' }] }, /up to 20/],
  ];
  for (const [tool, args, want] of bad) { const r = await run(tool, args); assert.ok(r.error); assert.match(r.text, want); }
  assert.equal((await phone('/app/sync')).json.suggestions.length, 0);
});

test('the mailbox stops filling up', async () => {
  await phone('/app/sync', { snapshot });
  const { run } = await claude((await signIn()).access_token);
  const batch = (n) => ({ sessions: Array.from({ length: 30 }, (_, i) => ({ title: `S${n}-${i}`, date: plus(1), minutes: 30 })) });
  for (let n = 0; n < 6; n++) assert.ok(!(await run('suggest_plan', batch(n))).error);
  assert.ok((await run('suggest_plan', batch(6))).error);
  assert.equal((await phone('/app/sync')).json.suggestions.length, 180);
});

test('strangers get nothing', async () => {
  assert.equal((await phone('/app/sync', {}, 'wrong')).status, 401);
  assert.equal((await hit('/app/sync', { method: 'POST' })).status, 401);
  assert.equal((await phone('/app/sync', '{broken')).status, 400);
  assert.equal((await phone('/app/sync', { snapshot: { v: 9 } })).status, 400);
  assert.equal((await phone('/app/sync', 'x'.repeat(600_000))).status, 413);
  const r = await hit('/mcp', { method: 'POST', body: '{}' });
  assert.equal(r.status, 401);
  const meta = r.headers.get('WWW-Authenticate').match(/resource_metadata="([^"]+)"/)[1];
  assert.equal((await (await mf.dispatchFetch(meta)).json()).resource, `${ORIGIN}/mcp`);
  const as = await (await hit('/.well-known/oauth-authorization-server')).json();
  assert.equal(as.client_id_metadata_document_supported, true); assert.ok(as.token_endpoint_auth_methods_supported.includes('none'));
  assert.equal(as.registration_endpoint, undefined);
  const evil = await openConsent(EVIL, 'https://evil.example/cb');
  assert.equal(evil.r.status, 400); assert.doesNotMatch(evil.html, /<script>/);
});

test('a code works once, and five wrong guesses kill it', async () => {
  const { json } = await phone('/app/code');
  assert.match(json.code, /^[A-Z2-9]{8}$/);
  let { r, url, html } = await openConsent();
  for (let i = 0; i < 5; i++) {
    r = await press(url, r, { handle: handleIn(html), code: 'WRONG234', decision: 'approve' });
    assert.equal(r.status, 200); html = await r.text(); assert.match(html, /role="alert"/);
  }
  r = await press(url, r, { handle: handleIn(html), code: json.code, decision: 'approve' });
  assert.equal(r.status, 200, 'the right code is dead too');
  const second = await phone('/app/code');
  html = await r.text();
  r = await press(url, r, { handle: handleIn(html), code: second.json.code, decision: 'approve' });
  assert.equal(r.status, 302);
  const fresh = await openConsent();
  r = await press(fresh.url, fresh.r, { handle: handleIn(fresh.html), code: second.json.code, decision: 'approve' });
  assert.equal(r.status, 200, 'used codes do not work again');
  const no = await openConsent();
  r = await press(no.url, no.r, { handle: handleIn(no.html), decision: 'deny' });
  assert.match(r.headers.get('Location'), /error=access_denied/);
});

test('wiping empties the mailbox and signs Claude out', async () => {
  await phone('/app/sync', { snapshot });
  const t = (await signIn()).access_token;
  assert.equal((await hit('/mcp', { method: 'POST', headers: { Authorization: `Bearer ${t}` }, body: '{"jsonrpc":"2.0","id":1,"method":"ping"}' })).status, 200);
  await phone('/app/wipe');
  assert.equal((await hit('/mcp', { method: 'POST', headers: { Authorization: `Bearer ${t}` }, body: '{"jsonrpc":"2.0","id":1,"method":"ping"}' })).status, 401);
  const { run } = await claude((await signIn()).access_token);
  assert.match((await run('read_study')).text, /not sent a study summary/);
});

test('without an owner key it stays shut', async () => {
  const shut = new Miniflare(options({}));
  try {
    const r = await shut.dispatchFetch(`${ORIGIN}/app/sync`, { method: 'POST', headers: { Authorization: 'Bearer undefined' }, body: '{}' });
    assert.equal(r.status, 503);
  } finally { await shut.dispose(); }
});
