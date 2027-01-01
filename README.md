# My Companion

A standalone Android app for the day: prayers and worship, tasks and study
sessions, and the PocketLedger money tracker it grew from. No account, no
tracking — your data stays on your phone, with optional cloud AI sentence
input using your own API keys.

Built for everyday use in Egypt: EGP by default, English and Arabic (full RTL),
dark/light/system themes, and a smart categorizer that understands Egyptian
merchants and dialect and learns from your corrections.

## Features

- **Today** — one timeline anchored on the five prayers, with adhkar, Quran
  wird, tasks and study sessions between them.
- **Work and Study** — week load, problems log, courses, skills map, focus timer.
- **Gym** — programs, sets and records.
- **Worship** — on-device prayer times, prayer log, adhkar, tasbeeh, Quran
  khatma plan, Hijri date. Nothing about it leaves the phone.

- **Money across apps and currencies** — one-tap accounts for NBE, Telda,
  mobile wallets (Vodafone Cash…), Thndr, Kast and Bybit next to cash and your
  own; each account keeps its own currency (Kast and Bybit in USD; USDT counts
  as USD) and the total is shown in EGP using a USD rate you fetch on tap or
  type in. Transfers between currencies record what actually arrived.
  Investments (Thndr, Bybit) get **Update value**: type what the app shows and
  the difference is recorded as a gain or loss, kept out of income and
  spending. Name an account in a sentence (`moved 5000 from NBE to Telda`,
  `دفعت ٢٠٠ أوبر بتلدا`, `سحبت ١٠٠٠ من الأهلي`, `Thndr is 52000 now`) and it is
  used, or created if you have not added it yet.
- **Smart categories** — ~28 presets with icons, custom categories, and a
  categorizer (English + Egyptian Arabic) that suggests as you type and learns
  from corrections.
- **Every input method**
  - Fast manual entry
  - Natural-language text: `coffee 85 and taxi 120`, `دفعت ٣٠٠ جنيه مواصلات امبارح`
  - Optional **cloud AI understanding** with your own free Gemini/Groq keys
    (Settings → AI): expenses, income, transfers, lending/borrowing,
    repayments and installments from one sentence, always previewed before
    saving; the offline parser remains the fallback
  - Voice input (system speech recognizer → same sentence understanding)
  - Receipt photo OCR (bundled ML Kit, works offline)
  - Optional SMS import with preview and duplicate detection
- **Reports & analysis** — monthly summary and savings rate, category donut,
  income-vs-expense bars (6/12 months), cumulative spending trend,
  month-over-month comparison, top expenses/merchants, spending heatmap
  calendar, budget vs actual, month-end forecast, and insights.
- **Budgets** (overall + per-category), **recurring** transactions, and
  **savings goals**.
- **Lending & borrowing** — people with net positions, partial repayments,
  due dates and reminders; loan movements update balances without polluting
  income/expense reports.
- **Installments** — down payment + generated schedule, pay per installment,
  remaining balance, overdue tracking, and commitments in the forecast.
- **Adapts to you** — learns on-device from your own entries: your usuals and
  regular transfers ("NBE → Telda") as one-tap shortcuts, the input mode and
  account you use most, most-used categories and accounts first, frequent
  amounts, past places as you type, and a daily budget allowance. Home
  reorganizes around how you use it: accounts grouped into everyday money and
  investments, busiest first, unused empty accounts tucked away, and the
  accounts card moved up once your money lives in several places. Nothing
  extra is stored or sent anywhere.
- **Widgets** — Balance, Quick Add (with your usuals), Budget.
- **Export/backup** — CSV and PDF reports, JSON backup export/import via the
  share sheet.
- **In-app updates** — optional update check against GitHub Releases
  (Settings → Check for updates), only when you ask it to.

## Privacy

All data is stored locally on the device. There is no analytics, no ads, and
no PocketLedger server. The internet permission is used only for the optional
update check/download, the optional "Fetch today's rate" button (one request
for a public exchange-rate file from jsDelivr, falling back to
currency-api.pages.dev; nothing about you is sent), and, if you add your own Gemini/Groq API key, for AI
sentence parsing: then only the sentence you typed (or spoke) plus your
account, category and person names are sent to that provider — never your
ledger, balances, or history.

Chats with Claude, ChatGPT or Gemini work only after you add your own key for
each. What you write goes from the phone straight to that provider. In a chat
you mark as Study, and when you ask for an AI plan, your study file, courses
and the busy hours of the week go with it, without the titles of anything that
is not study. Chats stay in a file on the phone and are left out of backups.
The optional [study mailbox](mailbox/README.md) runs on your own Cloudflare
account and receives study data only.

Keys are stored encrypted on the device and are
never included in backups. SMS access is requested only if you open the SMS
import screen, and messages are parsed on-device.

## Building

Requirements: JDK 17, Android SDK 34, Gradle 8.14+.

```bash
cd android
gradle :app:assembleDebug        # debug APK
gradle :app:testDebugUnitTest    # unit tests
gradle :app:assembleRelease      # release APK (R8-minified)
gradle :app:connectedDebugAndroidTest -Pe2e  # end-to-end tests on an emulator
gradle :app:recordPaparazziDebug -Pscreenshots   # render screen PNGs
```

CI builds and tests every push to `main` and `claude/**` branches and every
pull request; on branches it also renders the main screens with Paparazzi
and attaches them to the run as a `screenshots` artifact.

Release signing reads credentials from environment variables
(`KEYSTORE_PATH`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`) or an
untracked `android/signing.properties`. Without them, the release build is
signed with the debug key for local testing. Never commit a keystore.

## Releases

Releases are published on the
[Releases page](../../releases) with a
signed APK attached. The app can check for and install updates itself
(Settings → Check for updates), or you can download the APK manually.

## Repository layout

- `android/` — the app (Kotlin + Jetpack Compose, Material 3)
- `legacy/` — the retired v1 experiment (Node hub + browser extensions),
  kept for reference; the app no longer uses it
- `.github/workflows/` — CI (build + tests) and the release pipeline
