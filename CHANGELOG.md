# Changelog

## 2.0 — 2026-12-16

Ground-up rebuild as a standalone, fully on-device app.

- No hub, no Tailscale, no account, no cloud — everything on the phone.
- Multiple accounts with transfers; ~28 categories with a learning
  smart categorizer (English + Egyptian Arabic).
- Manual, natural-language, voice, receipt-OCR, and SMS-import input.
- Full reporting: summary, donut, bars, trend, comparison, top expenses,
  heatmap, budget vs actual, forecast, insights; CSV/PDF export, JSON backup.
- Budgets, recurring transactions, goals, debts, widgets.
- Dark/light/system themes; English/Arabic with RTL.
- Production release build (R8), 14.4 MB.

## 1.0 — 2026-12-16

Initial local-first prototype: Android app + browser extensions + Node hub
synced over LAN/Tailscale, with natural-language input and optional cloud AI
fallback. Retired the same day in favor of the standalone v2; code kept under
`legacy/`.
