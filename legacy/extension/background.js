// Keeps the toolbar badge = today's spending, and syncs in the background.
const api = globalThis.browser || globalThis.chrome;
async function sync() {
  const s = await api.storage.local.get(['hubUrl', 'token', 'transactions', 'settings']);
  const txs = s.transactions || [];
  const today = new Date().toISOString().slice(0, 10);
  const spent = txs.filter(t => !t.deleted && t.type === 'expense' && t.date === today)
                   .reduce((a, t) => a + t.amountCents, 0);
  try { await api.action.setBadgeText({ text: spent ? String(Math.round(spent / 100)) : '' });
        await api.action.setBadgeBackgroundColor({ color: '#0f766e' }); } catch {}
  if (!s.hubUrl || !s.token) return;
  try {
    const r = await fetch(s.hubUrl.replace(/\/$/, '') + '/api/sync', {
      method: 'POST', headers: { 'Content-Type': 'application/json', 'X-Token': s.token },
      body: JSON.stringify({ transactions: txs }) });
    if (r.ok) { const d = await r.json();
      await api.storage.local.set({ transactions: d.transactions, settings: d.settings, lastSync: Date.now() }); }
  } catch { /* offline: local copy + queue are already saved; next alarm retries */ }
}
api.runtime.onInstalled.addListener(() => { api.alarms.create('sync', { periodInMinutes: 5 }); sync(); });
api.alarms.onAlarm.addListener(sync);
api.storage.onChanged.addListener(sync);
