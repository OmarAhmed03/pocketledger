const api = globalThis.browser || globalThis.chrome;
const $ = id => document.getElementById(id);
let type = 'expense', state = { transactions: [], settings: { currency: 'EGP', monthlyBudgetCents: 0 } };
const CATS = { expense: ['Food','Transport','Rent','Bills','Shopping','Health','Fun','Other'],
               income: ['Salary','Freelance','Gift','Other'] };
const fmt = c => (c / 100).toLocaleString(undefined, { style: 'currency', currency: state.settings.currency || 'EGP' });
const saveLocal = () => api.storage.local.set(state);

function render() {
  const live = state.transactions.filter(t => !t.deleted);
  const ym = new Date().toISOString().slice(0, 7), today = new Date().toISOString().slice(0, 10);
  const sum = (l, t) => l.filter(x => x.type === t).reduce((a, x) => a + x.amountCents, 0);
  const month = live.filter(t => t.date.startsWith(ym));
  $('balance').textContent = fmt(sum(live, 'income') - sum(live, 'expense'));
  $('mi').textContent = fmt(sum(month, 'income')); $('me').textContent = fmt(sum(month, 'expense'));
  $('td').textContent = fmt(sum(live.filter(t => t.date === today), 'expense'));
  $('recent').innerHTML = live.slice(0, 6).map(t =>
    `<div class="tx"><span>${t.category} <span class="mut">${t.note || ''}</span></span>
     <b class="${t.type === 'income' ? 'in' : 'out'}">${t.type === 'income' ? '+' : '−'}${fmt(t.amountCents)}</b></div>`).join('');
  $('cat').innerHTML = CATS[type].map(c => `<option>${c}</option>`).join('');
}
async function sync() {
  const s = await api.storage.local.get(['hubUrl', 'token']);
  if (!s.hubUrl || !s.token) { $('status').textContent = 'offline mode'; return; }
  try {
    const r = await fetch(s.hubUrl.replace(/\/$/, '') + '/api/sync', { method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Token': s.token },
      body: JSON.stringify({ transactions: state.transactions, settings: state.settings }) });
    if (r.status === 401) { $('status').textContent = '⚠️ bad token'; return; }
    const d = await r.json(); state.transactions = d.transactions; state.settings = d.settings;
    await saveLocal(); $('status').textContent = '● synced locally'; render();
  } catch { $('status').textContent = '○ hub offline — queued'; }
}
$('bExp').onclick = () => { type = 'expense'; $('bExp').className = 'on'; $('bInc').className = ''; render(); };
$('bInc').onclick = () => { type = 'income'; $('bInc').className = 'on'; $('bExp').className = ''; render(); };
$('add').onclick = async () => {
  const a = parseFloat($('amount').value); if (!a || a <= 0) return;
  state.transactions.unshift({ id: crypto.randomUUID(), type, amountCents: Math.round(a * 100),
    category: $('cat').value, note: $('note').value, account: 'Cash',
    date: new Date().toISOString().slice(0, 10), createdAt: Date.now(), updatedAt: Date.now(), deleted: false });
  $('amount').value = ''; $('note').value = ''; await saveLocal(); render(); sync();
};
$('save').onclick = async () => {
  state.settings = { currency: ($('currency').value || 'EGP').toUpperCase(),
                     monthlyBudgetCents: Math.round((parseFloat($('budget').value) || 0) * 100) };
  await api.storage.local.set({ hubUrl: $('hubUrl').value.trim(), token: $('token').value.trim() });
  await saveLocal(); sync();
};
(async () => {
  const s = await api.storage.local.get(['hubUrl', 'token', 'transactions', 'settings']);
  if (s.transactions) state.transactions = s.transactions;
  if (s.settings) state.settings = s.settings;
  $('hubUrl').value = s.hubUrl || 'http://localhost:8787'; $('token').value = s.token || '';
  $('currency').value = state.settings.currency || 'EGP';
  $('budget').value = (state.settings.monthlyBudgetCents || 0) / 100 || '';
  render(); sync();
})();

// --- natural language (instant local parser; Android adds the on-device LLM tier) ---
let nlPreview = [];
$('nlParse').onclick = () => {
  nlPreview = PocketNL.parseNaturalLanguage($('nl').value);
  $('nlPreview').innerHTML = nlPreview.length ? nlPreview.map(t =>
    `<div class="tx"><span>${t.category} <span class="mut">${t.note} · ${t.date} · ${Math.round(t.confidence*100)}% sure</span></span>
     <b class="${t.type==='income'?'in':'out'}">${t.type==='income'?'+':'−'}${fmt(t.amountCents)}</b></div>`).join('')
    : '<div class="mut">No amount found — try “coffee 85” or “قهوة 85”.</div>';
  $('nlConfirm').style.display = nlPreview.length ? 'block' : 'none';
};
function showNlPreview() {
  $('nlPreview').innerHTML = nlPreview.length ? nlPreview.map(t =>
    `<div class="tx"><span>${t.category} <span class="mut">${t.note} · ${t.date}</span></span>
     <b class="${t.type==='income'?'in':'out'}">${t.type==='income'?'+':'−'}${fmt(t.amountCents)}</b></div>`).join('')
    : '<div class="mut">Nothing understood.</div>';
  $('nlConfirm').style.display = nlPreview.length ? 'block' : 'none';
}
$('nlCloud').onclick = async () => {
  const s = await api.storage.local.get(['hubUrl', 'token']);
  if (!s.hubUrl || !s.token) { $('nlPreview').innerHTML = '<div class="mut">Set hub URL + token below first.</div>'; return; }
  $('nlPreview').innerHTML = '<div class="mut">Asking free cloud AI via your hub…</div>';
  try {
    const r = await fetch(s.hubUrl.replace(/\/$/, '') + '/api/parse-cloud', { method: 'POST',
      headers: { 'Content-Type': 'application/json', 'X-Token': s.token },
      body: JSON.stringify({ text: $('nl').value }) });
    const d = await r.json();
    if (d.error) { $('nlPreview').innerHTML = `<div class="mut">⚠️ ${d.error}</div>`; return; }
    nlPreview = d.transactions || []; showNlPreview();
    if (d.provider) $('nlPreview').insertAdjacentHTML('beforeend',
      `<div class="mut">☁️ via ${d.provider}${d.fallbackUsed ? ' (fallback — first provider unavailable)' : ''}; only this sentence was sent.</div>`);
  } catch { $('nlPreview').innerHTML = '<div class="mut">⚠️ Hub unreachable.</div>'; }
};
$('nlConfirm').onclick = async () => {
  for (const t of nlPreview) state.transactions.unshift({ ...t, id: crypto.randomUUID(),
    createdAt: Date.now(), updatedAt: Date.now(), deleted: false });
  nlPreview = []; $('nl').value = ''; $('nlPreview').innerHTML = ''; $('nlConfirm').style.display = 'none';
  await saveLocal(); render(); sync();
};
