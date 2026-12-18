# PocketLedger

A standalone Android money tracker. No account, no tracking — your financial
data stays on your phone, with optional cloud AI sentence input using your
own API keys.

Built for everyday use in Egypt: EGP by default, English and Arabic (full RTL),
dark/light/system themes, and a smart categorizer that understands Egyptian
merchants and dialect and learns from your corrections.

## Features

- **Multiple accounts** — Cash, Bank, Card, Wallet, plus your own; transfers
  between accounts and per-account balances.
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
- **Adapts to you** — learns on-device from your own entries: your usuals as
  one-tap shortcuts, the input mode and account you use most, most-used
  categories first, frequent amounts, past places as you type, and a daily
  budget allowance. Nothing extra is stored or sent anywhere.
- **Widgets** — Balance, Quick Add (with your usuals), Budget.
- **Export/backup** — CSV and PDF reports, JSON backup export/import via the
  share sheet.
- **In-app updates** — optional update check against GitHub Releases
  (Settings → Check for updates), only when you ask it to.

## Privacy

All data is stored locally on the device. There is no analytics, no ads, and
no PocketLedger server. The internet permission is used only for the optional
update check/download and, if you add your own Gemini/Groq API key, for AI
sentence parsing: then only the sentence you typed (or spoke) plus your
account, category and person names are sent to that provider — never your
ledger, balances, or history. Keys are stored encrypted on the device and are
never included in backups. SMS access is requested only if you open the SMS
import screen, and messages are parsed on-device.

## Building

Requirements: JDK 17, Android SDK 34, Gradle 8.14+.

```bash
cd android
gradle :app:assembleDebug        # debug APK
gradle :app:testDebugUnitTest    # unit tests
gradle :app:assembleRelease      # release APK (R8-minified)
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
[Releases page](https://github.com/OmarAhmed03/pocketledger/releases) with a
signed APK attached. The app can check for and install updates itself
(Settings → Check for updates), or you can download the APK manually.

## Repository layout

- `android/` — the app (Kotlin + Jetpack Compose, Material 3)
- `legacy/` — the retired v1 experiment (Node hub + browser extensions),
  kept for reference; the app no longer uses it
- `.github/workflows/` — CI (build + tests) and the release pipeline
