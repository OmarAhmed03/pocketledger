# Changelog

## 0.3.0 — unreleased

PocketLedger grows into **My Companion**. Everything the money tracker did is
now the Money section; the app opens on your day. Same app id, same data file:
it installs over earlier versions and keeps the ledger.

- **Today** — the day as one line anchored on the five prayers, with adhkar,
  the Quran wird, tasks and study sessions between them, plus what you spent.
- **Worship** — prayer times computed on the phone (Egyptian Survey Authority
  angles, 12 cities, per-prayer adjustment), logging as in group / on time /
  late / made up, the last 7 days, adhkar, tasbeeh, Hijri date and reminders
  on screen of recommended fasting days.
- **Quran wird** — pages read today, khatma by juz, pages-a-day plan with the
  finish date, and the pace needed to finish before Ramadan.
- **Tasks and study sessions** — with a day, a time, a length and an optional
  repeat (every day, workdays, every week); undone ones carry over.
- **Work** — today's load, a Sunday-to-Thursday week that suggests what to move
  off a full day, steps, notes, ticket and "waiting on", and a searchable
  problems log with what was tried and what fixed it.
- **Study** — courses with lectures, steps, open questions and "needs review",
  a weekly study goal, and a skills map where a higher level needs evidence.
- **Focus timer** — for a task or course; keeps time with the app closed.
- **Gym** — programs, sets that start from last time's weight, records.
- **One sentence for several things** — "paid 85 for coffee, remind me to call
  Ali tomorrow at 10, studied 45 minutes" (English or Egyptian Arabic, on the
  phone). Every part is shown first; money still goes through its own preview.
- **Alerts** — at prayer times (log it from the notification) and 10 minutes
  before anything with a time. Off until switched on.
- **Today widget** — next prayer with a live countdown, and the next task.
- **Your week** — seven days on one screen.
- **Safer, faster storage** — a damaged data file is set aside and the last
  good copy restored, instead of starting empty. Saving no longer blocks taps.
- **New look** — every section outside Money has its own colour and lettering.
  Today and Worship open on a sky that follows the day's prayer times. Logging
  a prayer lights its lamp, tasbeeh turns a string of beads, and a page read
  turns in the mushaf. Turning off animations on the phone stops all of it.
- **Chat** — talk to Claude, ChatGPT or Gemini with your own API key, on a
  light or a strong model. Replies keep coming while you look elsewhere.
- **Study file and AI plan** — chats marked Study are summarised into one file,
  next to summaries shared from ChatGPT or any app. An assistant reads it and
  proposes sessions, each with its reason; they join the plan only when accepted.
- **Study mailbox** — an optional service on your own Cloudflare account that
  lets the Claude app read the study file and leave suggestions.
- **Navigation** — Today, Money, Worship, Sections. In Money, + is still a
  one-tap expense; elsewhere it offers everything you can add.
- The JSON backup includes the new data; older backups still import.
- Test builds install next to the released app as "Companion Test". They leave
  out SMS import, because Play Protect blocks downloaded apps that can read SMS.

## 0.2.0 — unreleased

Track money across the apps and banks you actually use, in their own
currencies, and the app now adapts to how you use it — learned on your phone
from your own entries, with no tracking and nothing extra stored.

### Money across apps and currencies

- **Your accounts in one tap** — NBE, Telda, mobile wallet, Thndr, Kast,
  Bybit and cash as ready-made accounts (Home, More → Accounts, or "Start
  from" when adding an account). Your existing Cash and Wallet accounts are
  recognized as such.
- **Per-account currency** — an account can hold EGP, USD, EUR, GBP, SAR or
  AED; Kast and Bybit start in USD (USDT counts as USD). Balances show in the
  account's own currency with the EGP value beside them, and the total
  balance, reports and budgets count everything in EGP. Each entry keeps the
  rate of the day it was recorded, so old months do not change when the rate
  does.
- **USD rate, fetched on tap** — "Fetch today's rate" sends one request for a
  public exchange-rate file (nothing about you); you can always type the rate
  instead. The rate and how old it is show under the total balance.
- **Transfers between currencies** — moving 5,000 EGP from NBE to Kast asks
  what arrived in USD, pre-filled from the rate so you can correct it for fees.
- **Investments: Update value** — for Thndr, Bybit and any investment or
  crypto account, type the value the app shows; the difference is recorded as
  a gain or loss (with your total return), never as income or spending.
- **Accounts in sentences** — "moved 5000 from NBE to Telda", "حولت ٢٠٠٠ من
  الأهلي لتلدا", "paid 200 uber with telda", "سحبت ١٠٠٠ من الأهلي" (to cash),
  "Thndr is 52000 now", "netflix 15$" (goes to your USD account). An app you
  have not added yet is created when you save; the preview marks it as new.
  Cloud AI gets the same account names, currencies and value updates.
- **Home reorganizes itself** — "Your money" groups everyday money and
  investments, busiest first; empty accounts you never use are tucked away;
  regular transfers ("NBE → Telda · 5,000") join your usuals; and once your
  money lives in several places the accounts card moves up under the
  shortcuts. Account pickers list the accounts you use most first.
- **CSV export** adds each entry's currency and an `amount_main` column.

### Adapts to how you use it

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
