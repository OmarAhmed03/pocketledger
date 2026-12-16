// PocketLedger Local Hub — zero dependencies. Node 18+
// Run:  node server.js            (first run creates data.json + a pairing token)
// Env:  PORT=8787  HOST=0.0.0.0  TOKEN=your-own-token
// Your ledger never leaves your LAN. Everything is stored in ./data.json
// OPTIONAL free-cloud AI (off by default), with automatic fallbacks:
//   GEMINI_API_KEY=... GROQ_API_KEY=... node server.js
// Tries Gemini first, then Groq (then OpenRouter if OPENROUTER_API_KEY is set)
// whenever a provider is rate-limited, down, or returns unusable output.
// AI_FALLBACK_ORDER=groq,gemini changes the order. The legacy single-provider
// AI_PROVIDER/AI_API_KEY/AI_MODEL vars and ai-config.json still work.
// Only the sentence you type is sent to a provider — never your ledger —
// and the API keys stay on this hub, never in the app/extension.
const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');
const os = require('os');

const PORT = +(process.env.PORT || 8787);
const HOST = process.env.HOST || '0.0.0.0';
const DB = path.join(__dirname, 'data.json');
const PUB = path.join(__dirname, 'public');

let db = { token: process.env.TOKEN || '', transactions: [], settings: { currency: 'EGP', monthlyBudgetCents: 0 } };
if (fs.existsSync(DB)) { try { db = { ...db, ...JSON.parse(fs.readFileSync(DB, 'utf8')) }; } catch {} }
if (!db.token) db.token = crypto.randomBytes(12).toString('hex');
const save = () => fs.writeFileSync(DB, JSON.stringify(db, null, 2));
save();

const send = (res, code, body, type = 'application/json') => {
  res.writeHead(code, { 'Content-Type': type, 'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Headers': 'Content-Type, X-Token', 'Access-Control-Allow-Methods': 'GET,POST,PUT,DELETE,OPTIONS' });
  res.end(type === 'application/json' ? JSON.stringify(body) : body);
};
const body = req => new Promise(r => { let d = ''; req.on('data', c => d += c); req.on('end', () => { try { r(JSON.parse(d || '{}')); } catch { r({}); } }); });
const clean = t => ({
  id: String(t.id || crypto.randomUUID()),
  type: t.type === 'income' ? 'income' : 'expense',
  amountCents: Math.round(Math.abs(+t.amountCents || 0)),
  category: String(t.category || 'Other').slice(0, 40),
  note: String(t.note || '').slice(0, 200),
  account: String(t.account || 'Cash').slice(0, 40),
  date: String(t.date || new Date().toISOString().slice(0, 10)),
  createdAt: +t.createdAt || Date.now(),
  updatedAt: +t.updatedAt || Date.now(),
  deleted: !!t.deleted,
});
function summary() {
  const live = db.transactions.filter(t => !t.deleted);
  const now = new Date(), ym = now.toISOString().slice(0, 7), today = now.toISOString().slice(0, 10);
  const sum = (list, type) => list.filter(t => t.type === type).reduce((a, t) => a + t.amountCents, 0);
  const month = live.filter(t => t.date.startsWith(ym)), day = live.filter(t => t.date === today);
  const byCategory = {};
  month.filter(t => t.type === 'expense').forEach(t => byCategory[t.category] = (byCategory[t.category] || 0) + t.amountCents);
  return { balanceCents: sum(live, 'income') - sum(live, 'expense'),
    monthIncomeCents: sum(month, 'income'), monthExpenseCents: sum(month, 'expense'),
    todayExpenseCents: sum(day, 'expense'), byCategory, settings: db.settings, count: live.length };
}
// Last-write-wins merge, by id + updatedAt. This is what makes offline edits safe.
function merge(incoming) {
  const map = new Map(db.transactions.map(t => [t.id, t]));
  for (const raw of incoming) { const t = clean(raw); const old = map.get(t.id);
    if (!old || t.updatedAt >= old.updatedAt) map.set(t.id, t); }
  db.transactions = [...map.values()].sort((a, b) => b.date.localeCompare(a.date) || b.createdAt - a.createdAt);
  save();
}

// ---- Optional free-cloud AI tier ----
// Researched Dec 2026 (limits change; check your provider console):
//  gemini     Gemma 4 26B/31B free ~30 RPM / 14,400 RPD; Flash-Lite ~15/500.
//             Free-tier prompts may be used to improve Google products.
//             Uses Google's NATIVE API with the x-goog-api-key header: new
//             AI Studio "auth" keys (AQ....) are rejected as Bearer tokens
//             on the OpenAI-compatible endpoint ("Invalid Auth key").
//  groq       gpt-oss-20b / qwen3.8-27b free 10 RPM / 100 RPD / 200K tok/day
//             (cut from 30/1000 on 14 Dec 2026). Very fast. OpenAI-compatible.
//  openrouter :free models 20 RPM / 50 RPD (1,000 after buying $10 credits).
const AI_PRESETS = {
  gemini:     { baseUrl: 'https://generativelanguage.googleapis.com/v1beta', model: 'gemini-3.5-flash-lite', style: 'gemini' },
  groq:       { baseUrl: 'https://api.groq.com/openai/v1', model: 'qwen/qwen3.8-27b', style: 'openai' },
  openrouter: { baseUrl: 'https://openrouter.ai/api/v1', model: 'google/gemma-4-31b-it:free', style: 'openai' },
};
// All configured providers, in fallback order. Sources, highest priority first:
// env vars (GEMINI_API_KEY / GROQ_API_KEY / OPENROUTER_API_KEY, plus optional
// <NAME>_MODEL / <NAME>_BASE_URL), legacy AI_PROVIDER+AI_API_KEY, then
// ai-config.json — either { "providers": [ {provider, apiKey, model}, ... ] },
// { "providers": { "gemini": {apiKey, model}, ... } }, or the old single
// { provider, apiKey, model } shape.
function aiProviders() {
  let cfg = {};
  const f = path.join(__dirname, 'ai-config.json');
  if (fs.existsSync(f)) { try { cfg = JSON.parse(fs.readFileSync(f, 'utf8')); } catch {} }
  const byName = new Map();
  const add = (name, entry) => {
    name = String(name || '').toLowerCase();
    if (!AI_PRESETS[name] || !entry || !entry.apiKey) return;
    const prev = byName.get(name) || {};
    const baseUrl = String(entry.baseUrl || prev.baseUrl || AI_PRESETS[name].baseUrl).replace(/\/$/, '');
    byName.set(name, {
      provider: name,
      apiKey: entry.apiKey,
      model: entry.model || prev.model || AI_PRESETS[name].model,
      baseUrl,
      // A custom baseUrl (proxy/mock) speaks OpenAI-style unless told otherwise.
      style: entry.style || prev.style ||
        (baseUrl !== AI_PRESETS[name].baseUrl ? 'openai' : AI_PRESETS[name].style),
    });
  };
  // ai-config.json first, so env vars below override it.
  if (Array.isArray(cfg.providers)) cfg.providers.forEach(p => add(p && p.provider, p));
  else if (cfg.providers && typeof cfg.providers === 'object')
    Object.entries(cfg.providers).forEach(([name, p]) => add(name, p));
  if (cfg.apiKey) add(cfg.provider || 'gemini', cfg);
  // Legacy single-provider env vars.
  if (process.env.AI_API_KEY) add(process.env.AI_PROVIDER || cfg.provider || 'gemini', {
    apiKey: process.env.AI_API_KEY, model: process.env.AI_MODEL, baseUrl: process.env.AI_BASE_URL,
    style: process.env.AI_API_STYLE });
  // Per-provider env vars (the recommended way to configure fallbacks).
  for (const name of Object.keys(AI_PRESETS)) {
    const env = name.toUpperCase();
    if (process.env[env + '_API_KEY']) add(name, {
      apiKey: process.env[env + '_API_KEY'],
      model: process.env[env + '_MODEL'], baseUrl: process.env[env + '_BASE_URL'],
      style: process.env[env + '_API_STYLE'] });
  }
  // Order: AI_FALLBACK_ORDER / cfg.fallbackOrder, else legacy AI_PROVIDER first,
  // else Gemini (best free limit) -> Groq (fast) -> OpenRouter.
  let order = String(process.env.AI_FALLBACK_ORDER || (Array.isArray(cfg.fallbackOrder) ? cfg.fallbackOrder.join(',') : ''))
    .split(',').map(s => s.trim().toLowerCase()).filter(s => AI_PRESETS[s]);
  if (!order.length) {
    order = ['gemini', 'groq', 'openrouter'];
    const first = String(process.env.AI_PROVIDER || '').toLowerCase();
    if (AI_PRESETS[first]) order = [first, ...order.filter(n => n !== first)];
  }
  const seen = new Set();
  return order.filter(n => byName.has(n) && !seen.has(n) && seen.add(n)).map(n => byName.get(n));
}
// Back-compat: the first configured provider (or an empty shell).
function aiConfig() {
  return aiProviders()[0] || { provider: 'gemini', model: AI_PRESETS.gemini.model, baseUrl: AI_PRESETS.gemini.baseUrl, apiKey: '' };
}
// In-memory cooldowns: a rate-limited/down provider is skipped until this time
// so every request doesn't burn seconds re-trying a provider that's out.
const aiCooldownUntil = new Map();
const aiCooling = name => (aiCooldownUntil.get(name) || 0) > Date.now();
const AI_CATS = ['Food','Transport','Rent','Bills','Shopping','Health','Fun','Salary','Freelance','Gift','Other'];
function validateAi(raw) {
  const text = String(raw || '').replace(/<think>[\s\S]*?<\/think>/g, '');
  const a = text.indexOf('['), b = text.lastIndexOf(']');
  if (a < 0 || b <= a) return [];
  try {
    return JSON.parse(text.slice(a, b + 1)).map(o => {
      const amount = +o.amount;
      if (!amount || amount <= 0 || amount > 10000000) return null;
      const date = /^\d{4}-\d{2}-\d{2}$/.test(o.date || '') ? o.date : new Date().toISOString().slice(0, 10);
      return { type: o.type === 'income' ? 'income' : 'expense', amountCents: Math.round(amount * 100),
        category: AI_CATS.includes(o.category) ? o.category : 'Other',
        note: String(o.note || 'Other').slice(0, 80), account: 'Cash', date, confidence: 0.85, source: 'cloud-ai' };
    }).filter(Boolean);
  } catch { return []; }
}
async function cloudParseAttempt(cfg, system, text) {
  const timeoutMs = Math.max(3000, +(process.env.AI_TIMEOUT_MS || 12000));
  try {
    // Gemini native: x-goog-api-key header (auth keys reject Bearer), prompt
    // folded into one user turn (Gemma models have no system role).
    const req = cfg.style === 'gemini' ? {
      url: `${cfg.baseUrl}/models/${encodeURIComponent(cfg.model)}:generateContent`,
      headers: { 'Content-Type': 'application/json', 'x-goog-api-key': cfg.apiKey },
      body: { contents: [{ role: 'user', parts: [{ text: system + '\nText: ' + text }] }],
        generationConfig: { temperature: 0, maxOutputTokens: 300 } },
    } : {
      url: cfg.baseUrl + '/chat/completions',
      headers: { 'Content-Type': 'application/json', Authorization: 'Bearer ' + cfg.apiKey },
      body: { model: cfg.model, temperature: 0, max_tokens: 300,
        messages: [{ role: 'system', content: system }, { role: 'user', content: text }] },
    };
    const r = await fetch(req.url, {
      method: 'POST', headers: req.headers, body: JSON.stringify(req.body),
      signal: AbortSignal.timeout(timeoutMs),
    });
    if (r.status === 429) {
      const retryAfter = Math.min(900, Math.max(15, +(r.headers.get('retry-after') || 60) || 60));
      aiCooldownUntil.set(cfg.provider, Date.now() + retryAfter * 1000);
      return { ok: false, status: 429, retryAfter, error: `rate limit (HTTP 429)` };
    }
    if (!r.ok) {
      if (r.status >= 500) aiCooldownUntil.set(cfg.provider, Date.now() + 30000);
      let detail = '';
      try { const e = await r.json(); detail = (Array.isArray(e) ? e[0] : e)?.error?.message || ''; } catch {}
      return { ok: false, status: r.status,
        error: `provider error (HTTP ${r.status})${detail ? ': ' + String(detail).slice(0, 160) : ''}` };
    }
    const data = await r.json();
    const content = cfg.style === 'gemini'
      ? (data.candidates?.[0]?.content?.parts || []).map(p => p.text || '').join('')
      : data.choices?.[0]?.message?.content || '';
    const transactions = validateAi(content);
    // An explicit [] means "no transaction in this sentence" — accept it.
    // Anything else unusable (empty/garbled) is worth a fallback attempt.
    if (!transactions.length && !/\[\s*\]/.test(content))
      return { ok: false, status: 502, error: 'unusable response' };
    aiCooldownUntil.delete(cfg.provider);
    return { ok: true, transactions };
  } catch (e) {
    aiCooldownUntil.set(cfg.provider, Date.now() + 30000);
    return { ok: false, status: 502, error: 'unreachable: ' + e.message };
  }
}
async function cloudParse(text) {
  const providers = aiProviders();
  if (!providers.length) return { error: 'Cloud AI is off. Set GEMINI_API_KEY and/or GROQ_API_KEY on the hub (see README) — or use the instant parser / on-device AI.', status: 501 };
  if (!text || text.length > 280) return { error: 'Text empty or too long (max 280 chars).', status: 400 };
  const today = new Date().toISOString().slice(0, 10);
  const yesterday = new Date(Date.now() - 864e5).toISOString().slice(0, 10);
  const system = `You extract money transactions from English or Arabic text. Reply with ONLY a JSON array, no other text. ` +
    `Each item: {"type":"expense"|"income","amount":number,"category":string,"note":string,"date":"YYYY-MM-DD"}. ` +
    `Categories: ${AI_CATS.join(', ')}. Today is ${today}. Currency is ${db.settings.currency || 'EGP'}. Amount in major units. ` +
    `Examples: "spent 250 on groceries yesterday" -> [{"type":"expense","amount":250,"category":"Food","note":"groceries","date":"${yesterday}"}]; ` +
    `"قبضت المرتب 15000" -> [{"type":"income","amount":15000,"category":"Salary","note":"المرتب","date":"${today}"}]. No transaction -> [].`;
  // Skip providers in cooldown while at least one is available.
  let queue = providers.filter(p => !aiCooling(p.provider));
  const skipped = providers.filter(p => aiCooling(p.provider)).map(p => p.provider);
  if (!queue.length) {
    const retryAfter = Math.ceil((Math.min(...providers.map(p => aiCooldownUntil.get(p.provider) || 0)) - Date.now()) / 1000);
    return { error: `All cloud AI providers (${providers.map(p => p.provider).join(', ')}) are rate-limited/down right now. Retry in ~${Math.max(1, retryAfter)}s, or use the instant parser / on-device AI.`,
      status: 429, attempts: providers.map(p => ({ provider: p.provider, model: p.model, ok: false, error: 'cooling down' })) };
  }
  const attempts = skipped.map(name => ({ provider: name, ok: false, error: 'cooling down, skipped' }));
  for (const cfg of queue) {
    const out = await cloudParseAttempt(cfg, system, text);
    attempts.push({ provider: cfg.provider, model: cfg.model, ok: out.ok, ...(out.ok ? {} : { error: out.error }) });
    if (out.ok) return { transactions: out.transactions, provider: cfg.provider, model: cfg.model,
      fallbackUsed: attempts.length > 1, attempts };
  }
  const allRateLimited = attempts.every(a => /rate limit|cooling/.test(a.error || ''));
  return { error: `Cloud AI failed on all configured providers (${attempts.map(a => `${a.provider}: ${a.error}`).join('; ')}). ` +
      'Use the instant parser / on-device AI, or check the keys/limits on the hub.',
    status: allRateLimited ? 429 : 502, attempts };
}

const server = http.createServer(async (req, res) => {
  const url = new URL(req.url, 'http://x');
  if (req.method === 'OPTIONS') return send(res, 204, '');
  if (url.pathname === '/' || url.pathname === '/index.html') {
    const f = path.join(PUB, 'index.html');
    return fs.existsSync(f) ? send(res, 200, fs.readFileSync(f, 'utf8'), 'text/html; charset=utf-8') : send(res, 200, 'PocketLedger Hub running');
  }
  if (url.pathname === '/nl-parser.js') {
    const f = path.join(PUB, 'nl-parser.js');
    return fs.existsSync(f) ? send(res, 200, fs.readFileSync(f, 'utf8'), 'text/javascript; charset=utf-8') : send(res, 404, 'not found');
  }
  if (url.pathname === '/api/health') return send(res, 200, { ok: true, app: 'pocketledger', version: 1 });
  if (!url.pathname.startsWith('/api/')) return send(res, 404, { error: 'not found' });
  if (req.headers['x-token'] !== db.token) return send(res, 401, { error: 'bad or missing X-Token' });

  if (req.method === 'GET' && url.pathname === '/api/ai-status') {
    const list = aiProviders();
    return send(res, 200, { cloudAi: list.length > 0,
      provider: list[0]?.provider || null, model: list[0]?.model || null,
      fallbackOrder: list.map(p => p.provider),
      providers: list.map(p => ({ provider: p.provider, model: p.model, coolingDown: aiCooling(p.provider) })) });
  }
  if (req.method === 'POST' && url.pathname === '/api/parse-cloud') {
    const b = await body(req); const out = await cloudParse(String(b.text || ''));
    return send(res, out.status || 200, out.error ? { error: out.error } : out);
  }
  if (req.method === 'GET' && url.pathname === '/api/transactions') return send(res, 200, { transactions: db.transactions, settings: db.settings });
  if (req.method === 'GET' && url.pathname === '/api/summary') return send(res, 200, summary());
  if (req.method === 'POST' && url.pathname === '/api/sync') {           // push + pull in one call
    const b = await body(req); if (Array.isArray(b.transactions)) merge(b.transactions);
    if (b.settings) { db.settings = { ...db.settings, ...b.settings }; save(); }
    return send(res, 200, { transactions: db.transactions, settings: db.settings, summary: summary() });
  }
  if (req.method === 'POST' && url.pathname === '/api/transactions') {
    const t = clean(await body(req)); merge([t]); return send(res, 201, t);
  }
  if (req.method === 'DELETE' && url.pathname.startsWith('/api/transactions/')) {
    const id = decodeURIComponent(url.pathname.split('/').pop());
    const t = db.transactions.find(x => x.id === id);
    if (t) { t.deleted = true; t.updatedAt = Date.now(); save(); }
    return send(res, 200, { ok: true });
  }
  return send(res, 404, { error: 'not found' });
});

server.listen(PORT, HOST, () => {
  const ips = Object.values(os.networkInterfaces()).flat().filter(i => i && i.family === 'IPv4' && !i.internal).map(i => i.address);
  console.log('\n💰 PocketLedger Local Hub');
  console.log(`   On this computer : http://localhost:${PORT}`);
  ips.forEach(ip => console.log(`   On your phone    : http://${ip}:${PORT}   <-- use this in the Android app / extension`));
  console.log(`   Pairing token    : ${db.token}`);
  const ai = aiProviders();
  console.log('   Cloud AI         : ' + (ai.length
    ? ai.map(p => `${p.provider}/${p.model}`).join(' -> ') + ' (fallback chain; only typed sentences are sent)'
    : 'off (set GEMINI_API_KEY and/or GROQ_API_KEY to enable)'));
  console.log('   Data file        : ' + DB + '\n   Keep this running on a computer on the same Wi-Fi. Ctrl+C to stop.\n');
});
