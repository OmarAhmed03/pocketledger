# Changelog

## 0.1.5 — unreleased

The app now adapts to how you use it — learned on your phone from your own
entries, with no tracking and nothing extra stored.

- **Home is built for daily entry** — type or say what you spent right on
  Home ("coffee 85 and taxi 120") and it opens already understood for a quick
  check; income and transfer are one tap away. A greeting, today's spending
  next to this month's totals, and recent activity higher up.
- **Your usuals** — things you record again and again show up on Home as
  chips. Tap to add instantly (with Undo), or hold to edit first; when the
  amount varies (groceries) a tap opens it with everything but the amount
  filled in.
- **Add screen learns your habits** — opens in the mode you use most
  (sentence or manual form), defaults to the account you actually pay with
  for that kind of entry, lists your most-used categories first, offers the
  amounts you keep entering, and suggests past places as you type: one tap
  fills the place, category, account and usual amount.
- **Repeat today** — open any past transaction and repeat it for today in
  one tap (with Undo).
- **Budget per day** — the monthly budget card shows roughly how much you can
  spend per day for the rest of the month, highlighted when today is over it.
- **Activity** — search ignores Arabic spelling variants (ة/ه, أ/ا, Arabic
  digits), shows money out/in totals for whatever is filtered, and adds a
  "Last month" filter.
- **Quick Add widget** — its three preset buttons become your own usuals
  (for example "Coffee 85"), falling back to 50/100/200 until there is
  enough history.

## 0.1.4 — 2026-12-16

- **Optional cloud AI sentence input** — paste your own free Gemini and/or
  Groq API key in Settings → AI (stored encrypted on-device) and natural
  sentences in English or Egyptian Arabic are understood by AI: expenses,
  income, transfers, lending/borrowing, repayments, installment plans and
  installment payments, including multi-item sentences. Gemini is tried
  first, Groq is the fallback on rate limits/outages. Only the sentence plus
  account/category/person names are sent; the ledger never leaves the phone.
  Every parse lands on the preview screen for confirmation, and without keys
  (or if AI is unavailable) the offline parser handles it as before.

## 0.1.3 — 2026-12-16

- **Lending & borrowing, properly** — people with net positions, lend/borrow
  moving real money from/to your accounts, partial repayments with history,
  due dates with overdue/due-soon states, and one daily due-date reminder
  notification (toggle in Settings). Loan movements affect balances but are
  excluded from income/expense reports. Existing debts migrate automatically
  and losslessly (no invented transactions, balances unchanged).
- **Installments** — plans with down payment, generated schedule (monthly or
  every N days), pay/undo per installment from an account, remaining balance
  and progress, overdue tracking, due-this-month totals on Home and in More,
  and remaining commitments shown in the Reports forecast.
- Sample data now includes an example loan and installment plan.

## 0.1.2 — 2026-12-16

Versioning restarts at 0.1.2 (Omar's request); versionCode keeps increasing
(3) so it installs as an update over earlier builds.

- **In-app updates via GitHub Releases** — Settings → About → Check for
  updates. Manual check only; shows release notes and size, downloads the
  APK, and hands it to the Android installer. This is the app's only network
  use; financial data never leaves the phone.
- Source now lives on GitHub (OmarAhmed03/pocketledger) with CI (build +
  tests on every push) and a release workflow that publishes signed APKs.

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
