// Fallback-chain tests for the hub's optional cloud AI tier.
// Run: node --test fallback.test.js   (zero dependencies, mock providers)
const { test } = require('node:test');
const assert = require('node:assert');
const http = require('http');
const fs = require('fs');
const os = require('os');
const path = require('path');
const { spawn } = require('child_process');

const okTx = content => (req, res) => {
  res.writeHead(200, { 'Content-Type': 'application/json' });
  res.end(JSON.stringify({ choices: [{ message: { content } }] }));
};
const good = okTx('[{"type":"expense","amount":250,"category":"Food","note":"groceries","date":"2026-12-15"}]');
const status = (code, headers = {}) => (req, res) => { res.writeHead(code, headers); res.end('{}'); };

async function mockProvider(handler) {
  const state = { count: 0, auth: [], urls: [], headers: [] };
  const server = http.createServer((req, res) => {
    state.count++; state.auth.push(req.headers.authorization || '');
    state.urls.push(req.url); state.headers.push(req.headers);
    let d = ''; req.on('data', c => d += c); req.on('end', () => handler(req, res, d));
  });
  await new Promise(r => server.listen(0, '127.0.0.1', r));
  return { state, url: `http://127.0.0.1:${server.address().port}`, close: () => server.close() };
}

async function startHub(t, env, aiConfig) {
  const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'pocketledger-hub-'));
  fs.copyFileSync(path.join(__dirname, 'server.js'), path.join(dir, 'server.js'));
  if (aiConfig) fs.writeFileSync(path.join(dir, 'ai-config.json'), JSON.stringify(aiConfig));
  const clean = Object.fromEntries(Object.entries(process.env)
    .filter(([k]) => !/^(GEMINI|GROQ|OPENROUTER|AI)_/.test(k)));
  const port = 21000 + Math.floor(Math.random() * 20000);
  const child = spawn(process.execPath, ['server.js'], {
    cwd: dir, env: { ...clean, ...env, PORT: String(port), HOST: '127.0.0.1', TOKEN: 'test-token' },
    stdio: ['ignore', 'pipe', 'pipe'],
  });
  t.after(() => { child.kill(); fs.rmSync(dir, { recursive: true, force: true }); });
  const base = `http://127.0.0.1:${port}`;
  for (let i = 0; i < 50; i++) {
    try { if ((await fetch(base + '/api/health')).ok) break; } catch {}
    await new Promise(r => setTimeout(r, 100));
  }
  const call = async (method, p, body) => {
    const r = await fetch(base + p, { method,
      headers: { 'Content-Type': 'application/json', 'X-Token': 'test-token' },
      body: body ? JSON.stringify(body) : undefined });
    return { status: r.status, json: await r.json() };
  };
  return { parse: text => call('POST', '/api/parse-cloud', { text }),
           aiStatus: () => call('GET', '/api/ai-status') };
}

test('gemini rate-limited -> falls back to groq, then skips gemini while cooling down', async t => {
  const gemini = await mockProvider(status(429, { 'Retry-After': '60' }));
  const groq = await mockProvider(good);
  t.after(() => { gemini.close(); groq.close(); });
  const hub = await startHub(t, {
    GEMINI_API_KEY: 'gemini-secret', GEMINI_BASE_URL: gemini.url,
    GROQ_API_KEY: 'groq-secret', GROQ_BASE_URL: groq.url });

  const st = await hub.aiStatus();
  assert.deepEqual(st.json.fallbackOrder, ['gemini', 'groq']);
  assert.ok(!JSON.stringify(st.json).includes('secret'), 'ai-status must not leak keys');

  const r1 = await hub.parse('spent 250 on groceries yesterday');
  assert.equal(r1.status, 200);
  assert.equal(r1.json.provider, 'groq');
  assert.equal(r1.json.fallbackUsed, true);
  assert.equal(r1.json.transactions[0].amountCents, 25000);
  assert.deepEqual(r1.json.attempts.map(a => [a.provider, a.ok]), [['gemini', false], ['groq', true]]);
  assert.equal(gemini.state.auth[0], 'Bearer gemini-secret');
  assert.equal(groq.state.auth[0], 'Bearer groq-secret');

  const r2 = await hub.parse('coffee 85');
  assert.equal(r2.json.provider, 'groq');
  assert.equal(gemini.state.count, 1, 'cooling-down gemini should be skipped');
  assert.equal(groq.state.count, 2);
});

test('gemini returns garbage -> falls back to groq', async t => {
  const gemini = await mockProvider(okTx('sorry, I cannot help with that'));
  const groq = await mockProvider(good);
  t.after(() => { gemini.close(); groq.close(); });
  const hub = await startHub(t, {
    GEMINI_API_KEY: 'g', GEMINI_BASE_URL: gemini.url,
    GROQ_API_KEY: 'q', GROQ_BASE_URL: groq.url });
  const r = await hub.parse('spent 250 on groceries');
  assert.equal(r.json.provider, 'groq');
  assert.equal(r.json.fallbackUsed, true);
});

test('explicit [] from gemini is accepted, no fallback burned', async t => {
  const gemini = await mockProvider(okTx('[]'));
  const groq = await mockProvider(good);
  t.after(() => { gemini.close(); groq.close(); });
  const hub = await startHub(t, {
    GEMINI_API_KEY: 'g', GEMINI_BASE_URL: gemini.url,
    GROQ_API_KEY: 'q', GROQ_BASE_URL: groq.url });
  const r = await hub.parse('hello there');
  assert.equal(r.json.provider, 'gemini');
  assert.deepEqual(r.json.transactions, []);
  assert.equal(groq.state.count, 0);
});

test('all providers fail -> combined error, no keys leaked', async t => {
  const gemini = await mockProvider(status(500));
  const groq = await mockProvider(status(429, { 'Retry-After': '30' }));
  t.after(() => { gemini.close(); groq.close(); });
  const hub = await startHub(t, {
    GEMINI_API_KEY: 'gemini-secret', GEMINI_BASE_URL: gemini.url,
    GROQ_API_KEY: 'groq-secret', GROQ_BASE_URL: groq.url });
  const r = await hub.parse('spent 250 on groceries');
  assert.equal(r.status, 502);
  assert.match(r.json.error, /gemini/); assert.match(r.json.error, /groq/);
  assert.ok(!JSON.stringify(r.json).includes('secret'));
});

test('AI_FALLBACK_ORDER=groq,gemini tries groq first', async t => {
  const gemini = await mockProvider(good);
  const groq = await mockProvider(good);
  t.after(() => { gemini.close(); groq.close(); });
  const hub = await startHub(t, {
    GEMINI_API_KEY: 'g', GEMINI_BASE_URL: gemini.url,
    GROQ_API_KEY: 'q', GROQ_BASE_URL: groq.url,
    AI_FALLBACK_ORDER: 'groq,gemini' });
  const r = await hub.parse('spent 250 on groceries');
  assert.equal(r.json.provider, 'groq');
  assert.equal(r.json.fallbackUsed, false);
  assert.equal(gemini.state.count, 0);
});

test('legacy single-provider env vars still work', async t => {
  const groq = await mockProvider(good);
  t.after(() => groq.close());
  const hub = await startHub(t, {
    AI_PROVIDER: 'groq', AI_API_KEY: 'legacy-secret', AI_BASE_URL: groq.url });
  const r = await hub.parse('spent 250 on groceries');
  assert.equal(r.json.provider, 'groq');
  assert.equal(r.json.fallbackUsed, false);
});

test('ai-config.json providers array configures the chain', async t => {
  const gemini = await mockProvider(status(503));
  const groq = await mockProvider(good);
  t.after(() => { gemini.close(); groq.close(); });
  const hub = await startHub(t, {}, { providers: [
    { provider: 'gemini', apiKey: 'g', baseUrl: gemini.url },
    { provider: 'groq', apiKey: 'q', baseUrl: groq.url },
  ] });
  const r = await hub.parse('spent 250 on groceries');
  assert.equal(r.json.provider, 'groq');
  assert.equal(r.json.fallbackUsed, true);
});

test('gemini native style uses x-goog-api-key + generateContent', async t => {
  const gemini = await mockProvider((req, res) => {
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ candidates: [{ content: { parts: [{ text:
      '[{"type":"expense","amount":85,"category":"Food","note":"coffee","date":"2026-12-16"}]' }] } }] }));
  });
  t.after(() => gemini.close());
  const hub = await startHub(t, {}, { providers: [
    { provider: 'gemini', apiKey: 'AQ.test', baseUrl: gemini.url, style: 'gemini' },
  ] });
  const r = await hub.parse('coffee 85');
  assert.equal(r.json.provider, 'gemini');
  assert.equal(r.json.transactions[0].amountCents, 8500);
  assert.match(gemini.state.urls[0], /\/models\/gemini-3.5-flash-lite:generateContent$/);
  assert.equal(gemini.state.headers[0]['x-goog-api-key'], 'AQ.test');
  assert.equal(gemini.state.auth[0], '', 'no Bearer header for native gemini');
});
