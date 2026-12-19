# Verdant Budget — Kotlin Multiplatform

A private, offline budgeting app for Android, written in Kotlin with Compose Multiplatform. It is built for M-Pesa users: confirmation messages are recorded automatically, with the exact transaction cost Safaricom charges.

Version 4 is a full redesign: a dark, card-based interface with a single accent color, five clear tabs (Home, Activity, Budgets, Insights, More), a floating add button, and spring-based motion throughout.

## Features

### M-Pesa
- **Automatic recording from SMS (Android).** Turn on *More › Transaction fees › SMS import*. Send Money, Paybill, Buy Goods, Pochi la Biashara, agent withdrawals, cash deposits, airtime, money received, and M-Shwari transfers are added from Safaricom's confirmation messages as they arrive, including the exact transaction cost. Each M-Pesa code is recorded once; deleted records are not re-added. An inbox scan on launch catches anything missed.
- **M-Shwari** moves are recorded as transfers between an M-Shwari savings account and M-Pesa, so they never count as income or spending.
- **Editable fee rates.** *More › Transaction fees › Fee rates* lists the current Safaricom bands for each transaction type. Edit any band when tariffs change; past records keep the fee they were saved with.
- Categories are guessed from the payee (KPLC → Utilities, Naivas → Groceries, …) and learned from your corrections.
- **Categorise in one tap.** Payments the app can't place appear on Home; pick a category once and every payment to that payee follows.
- **Fee-saving tips.** Typing an amount just over a fee band (e.g. KES 1,005) suggests the cheaper amount (KES 1,000 saves KES 10).
- **Balance check.** Accounts compares your M-Pesa balance with the balance in your latest M-Pesa message and fixes any difference in one tap.
- **Recent payees** and last month's spending hints make entering transactions and budgets faster.

### Planning and insights
- **Month-end forecast** from bills due and your usual daily spending, with a warning on Home if you're heading short.
- **Monthly report** (spent vs last month, biggest changes, fees, budgets kept, a tip) — offered at the start of each month.
- **Spending calendar** heat map and **6/12-month trends** per category.
- **Bill detection** suggests payees you pay every month as scheduled bills.
- **Debts & loans**: money lent or borrowed (friends, chama, Sacco, bank) with repayments, due dates and alerts.
- **Calculators**: loan payments (reducing or flat), "Can I afford it?" against budget and forecast, and split-the-bill.

### Everyday use
- **Smart search**: "kplc over 1k last 3 months", "fees november", "groceries this week".
- **Notification quick-edit**: re-file a recorded M-Pesa payment or add a note right from the notification.
- **Home-screen widget** with balance, today's safe spend and fees this month (hidden when balances are hidden or locked).
- **Receipt photos** on transactions, stored encrypted on the phone (not included in backups).
- **Light, dark or system theme**, and **Kiswahili**.
- **Sample data mode**: More › Sample data swaps in four months of detailed sample activity; Exit restores your real ledger exactly.

### Data tools
- **M-Pesa statement import** (PDF — including password-protected — or CSV) fills in past months without duplicating SMS records.
- **PDF statements** per month and account, for loan applications or records.
- **Inbox scan report** explains what was recorded, skipped and why.
- **Diagnostics**: a private, exportable error log with no amounts, names or messages.
- Large ledgers (10,000+ records) stay fast thanks to a shared per-snapshot index.

- Income, expenses, split categories, notes, cleared status, duplicate entries, templates, calculator, date shortcuts, and resumable drafts.
- Cash, M-Pesa, bank, and savings accounts with opening balances, transfers, archive, and reconciliation.
- M-Pesa fee estimates and actual overrides, with confirmed versus estimated costs by transaction type and amount band. Fees count once in spending; withdrawal principal remains a transfer. See [fee reference and limitations](docs/mpesa-fees.md).
- Custom category names/icons/order, archive, and history-safe renaming.
- Monthly, weekly, and payday budgets, optional rollover, threshold alerts, and prior-month copy.
- Recurring expenses/income, due agenda, expected fees, mark paid/received, and optional Android reminders.
- Savings goals, deadlines, and contributions; goal tracking does not invent expenses or account movements.
- Search and date/amount/type/category/account/cleared filters, sorting, bulk recategorize/delete, undo, and recently deleted recovery (up to 200 records for 30 days).
- Monthly spending charts, category drilldown, period comparisons, net cash flow, next scheduled commitments, and a real alerts inbox.
- Full CSV export/import with mapping, preview, row errors, duplicate detection, and spreadsheet formula protection.
- Validated JSON and password-protected portable backups with restore preview and backup reminders. Schema 1 backups migrate to schema 2.
- Android Keystore encryption, optional biometric/device credential lock with background relock, hidden balances, and a private quick-entry widget.
- App-wide accent presets/custom RGB/hex colors, fixed red expense/green income indicators, reduced motion, optional haptics, and preserved page/scroll state.
- USD, KES, EUR, GBP, and INR display currencies. Changing currency does not convert existing amounts.
- Optional sample data and compatibility with prior Verdant Rust/Tauri JSON backups.

Page transitions, selection colors, button presses, chart reveals, progress bars, and toast messages use restrained animations. Rendered device tests cover the OPPO A9 (1080 × 2340 px, 360 × 780 dp) with and without system bars and at 1.3× text. Scroll tests cover all pages at 360 × 760 with normal and 1.4× text, a 1,000-entry history, end-of-page reachability above navigation, and native keyboard/profile flows.

See [custom interface](docs/design-system.md) and [liquid background](docs/liquid-background.md) implementation notes.

## Project structure

| Module | Responsibility |
| --- | --- |
| `shared` | Kotlin Multiplatform Android library + desktop JVM target; shared Compose UI, model, calculations, serialization, repository, common tests, and rendered UI tests |
| `androidApp` | Android launcher, lifecycle, atomic private storage, native document pickers, and instrumented UI tests |

Android is the only shipped target. The shared module's JVM target is used only to run model tests and render UI screenshots headlessly in CI.

## Build and run

Use JDK 17 and Android SDK 36. Open the root folder in Android Studio or IntelliJ IDEA with Kotlin Multiplatform support. Set the Android SDK path in `local.properties` when building locally.

```sh
./gradlew :shared:desktopTest
./gradlew :androidApp:assembleRelease
./gradlew :androidApp:lintRelease
./gradlew :androidApp:connectedDebugAndroidTest
```

On Windows, use `gradlew.bat`. The Gradle wrapper includes a distribution checksum. Versions are pinned: Kotlin 2.3.10, Compose Multiplatform 1.10.3, Android Gradle Plugin 8.13.2, and Gradle 8.13. The shared module uses the Android-KMP library plugin and the Android launcher is a separate module, following the [KMP module structure](https://kotlinlang.org/docs/multiplatform/multiplatform-project-agp-9-migration.html).

## APK and validation

GitHub Actions → **Kotlin Multiplatform Release** builds and verifies a release-signed APK and Android App Bundle. Download **Verdant-Kotlin-Release**, extract `Verdant-Budget-Kotlin.apk`, and allow Android to install it when prompted. The artifact also includes a SHA256 checksum.

The workflow runs shared model/repository tests, rendered Compose UI tests at 360/393/430 widths, desktop compilation, Android lint, APK signature verification, and Android API 26, 35, and 36 emulator tests. In-process debug instrumentation covers storage, native backups, and activity recreation. A separate `releaseDriver` uses UI Automator to control the exact signed, optimized release APK across onboarding, transactions, budgets, analytics, and process restart, without linking its test harness into the app. Screenshots, logcat, and test reports are saved for review.

Release builds use a stable private signing key stored in GitHub Actions encrypted secrets. A previously installed development build may have a different certificate; export a backup before uninstalling it. The Kotlin app uses its own storage file; restore a previous Verdant JSON backup through Settings if migrating from Tauri. Uninstalling removes private device data. Android requires API 26 or newer.

The app requests no internet permission, and all fonts and artwork are bundled. SMS permission is requested only when you turn on M-Pesa SMS import; messages are parsed on the device and never leave it. See [artwork and font credits](docs/artwork.md).

See [release and signing instructions](docs/releasing.md) and [privacy and local data](docs/privacy.md). APK/AAB creation does not automatically publish the app to Google Play.
