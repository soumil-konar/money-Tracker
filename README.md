# Money Tracker

A privacy-first personal finance tracker for Android, built for India. It builds your ledger automatically from bank and UPI alerts (status-bar notifications, SMS in the sideload build, and optionally Gmail), reconciles balances against the bank's own "Avl bal" messages, and keeps everything on your phone unless you explicitly switch cloud AI on.

Highlights: real-time notification capture from known finance apps only, balance proofs, scored self-transfer pairing with notification actions, wallet top-up and untracked card spending tracking, a review inbox for uncertain captures, encrypted backups, an on-device / cloud AI assistant with consent and redaction, Safe Spend and Budget widgets, a biometric app lock, and a Material 3 Expressive design with accessible colour themes.

---

## Architecture Overview

```
 [ Incoming Banking / UPI SMS ]     [ Status-Bar Notification Alerts ]      [ Google Email Alerts (Gmail) ]
 (sideload build only)              (known finance apps + apps you add)     (Direct TLS IMAP: imap.gmail.com:993)
               │                                   │                                         │
               ▼                                   ▼                                         ▼
 [ SmsReceiver (goAsync) ]      [ TransactionNotificationListenerService ]          [ EmailSyncManager ]
               │                [ NotificationSourcePolicy: source allowlist ]       (Direct TLS Socket Fetch)
               │                        (Real-Time Android Event Stream)                     │
               └───────────────────────────────────┬─────────────────────────────────────────┘
                                                   │
                                                   ▼
                                     [ Dynamic Exclusion Engine ]
                                  (ExclusionPreferences - Zero Hardcoding)
                                  • Word-boundary checks (\bOTP\b)
                                  • Custom user keywords (Steam, Epic, Refund)
                                                   │
                                                   ▼
                                        [ Dual-Engine Parsing ]
                    ┌──────────────────────────────┴──────────────────────────────┐
                    ▼                                                             ▼
             [ SmsParser ]                                              [ OnDeviceAiEngine ]
       • Context & regex extraction                                (Gemini Nano via AICore, local heuristics)
       • Real debit/credit verification                            • Promotional offer & spam rejection
       • Credit card bill transfer logic                           • Contextual nudge synthesis
       • Authoritative balance ("Avl bal")                         • Unicode Rupee (₹/INR) regexes
                    │                                                             │
                    └──────────────────────────────┬──────────────────────────────┘
                                                   │
                                  only if: cloud mode + API key + your consent
                                                   │
                                                   ▼
                                       [ CloudPromptRedactor ]
                         removes account/card numbers, balances, phone numbers,
                         emails, phone-number UPI IDs and long reference numbers
                                                   │
                                                   ▼
                                       [ Gemini Intelligence ]
                                      (gemini-3.5-flash-lite)
                               • Strict financial classification prompt
                               • Rejection of marketing / discount offers
                               • Rich contextual note generation
                                                   │
                                                   ▼
                                         [ FinanceRepository ]
                                                   │
        ┌──────────────────────────────────────────┴──────────────────────────────────────────┐
        ▼                                                                                     ▼
 [ Room Database v14 ]                                                            [ Vector Embedding Store ]
 • Accounts (balance, proof snippets, verified status)                            • Gemini Embedding-2 (cloud mode only)
 • Transactions (availableBalance, budgetInclusion, note)                         • 256-dim Vector Store
 • FTS Virtual Table (Automated Triggers)                                         • Local Cosine Similarity
 • Budgets, Recurring Subscriptions & Transfer Pairs
        │                                                                                     │
        ├──────────────────────────────────────────┬──────────────────────────────────────────┘
        ▼                                          ▼
 [ BackupManager ]                         [ FinanceRagEngine ]
 (AES-256-GCM / PBKDF2 600k / .mtbackup)  (Tier 1: Exact SQL | Tier 2: FTS | Tier 3: Vector)
        │                                          │
        └──────────────────┬───────────────────────┘
                           ▼
             [ Interactive UI & Assistants ]
     • Home Screen Widgets (Safe Spend Glance, Budget Gauge, Quick Add)
     • "Needs a look" review inbox with swipe to keep or dismiss (with Undo)
     • Proof-first transaction detail sheet (shows the original message)
     • Tactile amount keypad for manual entry
     • Privacy badge (On-device / Cloud AI) and first-run privacy chooser
     • Live Bank Balance Carousel & Balance Proof Verification
     • Manual Balance "True-Up" / Baseline Reconciliation
     • Multi-Account Internal Transfer Pair Reconciliation
     • Dynamic Contextual Spending Nudges & Personalized Greetings
     • Custom Categories with Dynamic Theme Palette Colors
     • SpendingAssistantSheet (Auto / On-Device / Cloud)
     • Biometric App Lock & Custom Tactile Haptic Actuators
     • Categorized Settings with AI Studio Key Guide & Status Strip
```

---

## Key Features

### 1. Tri-Channel Ingestion Pipeline (Notifications + SMS + Gmail)
- **Real-Time Notification Access (`NotificationListenerService`):** Captures status-bar notifications from Gmail (`com.google.android.gm`), UPI apps (Google Pay, PhonePe, Paytm, CRED, BHIM, Navi, Tata Neu, Amazon Pay) and banking apps, with cross-channel deduplication against SMS. Extracts `MessagingStyle` and `InboxStyle` stacked alerts as separate events, skips group summaries, catches up on active notifications on connect and requests rebind on disconnect. No passwords, no OAuth, no background polling.
- **Source allowlist:** Only those apps are read. SMS apps are read only for business senders (for example `AD-HDFCBK` or "HDFC Bank"), never personal conversations. Compact amounts such as `Rs500` and `INR500` are also detected. If any other app posts something that looks like a payment alert, Settings lists it under **Apps waiting for approval** (package name only, never the content) so you can track or ignore it.
- **Real-Time SMS Ingestion (sideload build):** Intercepts transactional SMS from Indian banks and payment gateways. Protected with `goAsync()` and a watchdog timeout to avoid ANRs. The Play Store build declares no SMS permissions.
- **Direct TLS Gmail IMAP (optional, advanced):** Native socket client (`imap.gmail.com:993`) using a 16-letter Google App Password.
- **Regex-First Live Enrichment & Unified Deduplication:** Live SMS and notifications wait up to 4 seconds for AI; if AI takes longer, the regex parse is saved first and the same AI call enriches the row in the background (disagreements move posted rows to Review without altering amount, direction or account). Cross-channel deduplication (`TransactionReferenceExtractor`, `DuplicateMatchRules`) avoids merging distinct payments and protects linked transfer legs.

### 2. Live Bank Account Reconciliation & Balance Proof Verification
- **Fintech Ledger Reconciliation:** Separates genuine financial institutions (HDFC, ICICI, SBI, Axis) from payment rails (UPI) and merchants.
- **Authoritative Balance Proofs:** Extracts verbatim proof snippets (for example *"Avl bal Rs 45,200.00"*) with timestamps for auditability.
- **Running Delta Computation:** Calculates balances across the history relative to verified anchor snapshots.
- **Money precision:** Amounts are stored as `Double`. A measured drift of about 0.000009 rupees after 100,000 transactions makes that safe; see [ADR 0001](docs/adr/0001-keep-money-as-double.md), which also lists when to revisit it.

### 3. Manual Balance "True-Up" / Baseline Reconciliation
- **User-Anchored Precedence:** Calibrate an account's baseline at any time (after ATM withdrawals, offline interest, or a passbook check).
- **Forward Running Deltas:** The true-up anchor takes precedence over older bank snapshots; later transactions are applied as deltas.
- **Audit Trails:** True-up timestamps and optional notes are kept in the account's verification metadata.

### 4. Multi-Account Self-Transfer Pairing, Wallet Top-Ups & Card Bills
- **Scored Self-Transfer Pairing:** Evaluates opposite-direction transactions across your accounts using shared UPI/RRN/UTR references (up to 7 days), named counterparty last-4 digits, self-transfer keywords, channel timing (2 hours for fast rails, 3 days for NEFT/RTGS/cheque), and safeguards that exclude refunds, reversals and commercial merchants.
- **Actionable Transfer Notifications:** High-confidence pairs auto-link as `TRANSFER` (`countsTowardBudget = false`) with an **Undo** notification. Suspected pairs ask *"Transfer between your accounts?"* with **Yes** and **No** buttons handled in the background via `TransferActionReceiver`. Unknown bank or card accounts named on your own side prompt to **Add** (`••XXXX`) and re-run pairing.
- **Wallet Top-Ups & Peer Payments:** Bank-to-wallet top-ups link or create the matching wallet credit (`WALLET_TOPUP`) without double-counting, while outgoing UPI/IMPS/NEFT/RTGS debits to people are categorized as **Payments to people** so they count toward spending.
- **Untracked Card Spending:** Card bill payments remain `CARD_BILL` transfers; when a bill exceeds tracked card spending since the previous bill, the difference is recorded as **Untracked card spending**.

### 5. Dynamic Contextual Nudges & Personalized Experience
- **On-Device Nudges:** Spend anomalies, spend velocity and budget pacing, shown as swipeable banners.
- **Time-of-Day Greetings & Onboarding:** Greetings adapt across morning, afternoon, evening and late night, with a name prompt on first launch.
- **Accurate Transaction Time:** Exact hours and minutes are kept, with time pickers in manual entry and editing.

### 6. Custom Categories & Adaptive Tonal Palette
- **User-Defined Categories:** Create and assign custom categories from a bottom sheet with a live preview.
- **Dynamic Spend Mix:** Charts assign tonal colours per custom category, respecting the active theme.

### 7. Encrypted Database Backup & Restore (`.mtbackup`)
- **Encryption:** **AES-256-GCM** with **PBKDF2WithHmacSHA256** key derivation. Format v2 uses 600,000 iterations (recorded in the file header and authenticated with the ciphertext); older 10,000-iteration backups still restore. 16-byte salt, 12-byte IV, 128-bit tag.
- **Passphrase rules:** At least 10 characters, with a strength hint. Key derivation runs off the main thread.
- **Storage Access Framework:** Export to and import from Drive, SD cards or Downloads without storage permissions.
- **Relational Integrity:** Restores accounts, transactions, budgets and subscriptions, remapping account IDs.
- **CSV export:** Writes to a file you choose (never shared as text to other apps). Cells that start with `=`, `+`, `-` or `@` are neutralized so spreadsheets don't run them as formulas.

### 8. Home Screen Widgets
- **Safe Spend Glance (Jetpack Glance):** What you can still spend today to stay on budget, with a one-tap Quick Add.
- **Budget Gauge:** Monthly budget progress, a refresh button and Quick Add.
- **Auto-Sync:** Both update when transactions are ingested or balances change. Bursts of updates are coalesced into one refresh.

### 9. Categorized Settings Screen
- **Category tabs:** **All**, **Appearance**, **Data & Sync**, **AI Engine** and **Security & System**.
- **Live Service Status Strip:** Notification listener state, SMS readiness (sideload) and last email sync.
- **Write-only credentials:** The API key and Gmail App Password are never shown after saving; the field shows a masked hint, "Replace" and "Remove saved key". If a saved secret can no longer be decrypted, the field says so and asks you to enter it again.
- **Monitored apps:** Approve or remove apps beyond the built-in finance list.
- **Original messages** (Security & System): Choose how long to keep each transaction's source text: Forever (default), 1 year or 90 days (see feature 15).
- **Dynamic Exclusion Engine:** Custom keywords (for example `Steam`, `Epic Games`, `OTP`, `Refund`) suppress unwanted transactions.
- **Google AI Studio Key Guide:** In-app steps for creating an API key.

### 10. On-Device AI & Optional Cloud Augmentation
- **Silicon detection:** Detects Qualcomm Hexagon/QNN, Google Tensor, MediaTek APU and Samsung Exynos NPU hardware, and uses Gemini Nano through AICore where available, with local heuristics as fallback.
- **Three AI modes:**
  1. **Auto:** Bank messages are read on-device first. With your own API key and your consent, the assistant and insights use cloud Gemini, falling back to on-device.
  2. **On-Device Only:** No Gemini calls of any kind. Parsing, insights and assistant answers run on the phone. (Gmail sync still talks to Google if you turn it on.)
  3. **Cloud Only:** Parsing, queries and synthesis go through Google AI Studio's `gemini-3.5-flash-lite`.
- **Consent and redaction:** Cloud AI stays paused until you accept a one-time dialog explaining what is sent. Withdrawing consent switches back to On-Device Only. Before anything is sent, account and card numbers, balances, phone numbers, email addresses, phone-number UPI IDs and long reference numbers are removed; amounts, merchants and dates are kept. Account digits and balances are still read locally from the original message.
- **Privacy badge:** Home shows whether data is processed on-device or in the cloud; tap it to change the mode. A first-run chooser asks once, before anything could be sent.

### 11. Biometric App Lock & Device Security
- **BiometricPrompt Integration:** Fingerprint, face unlock or device PIN (`BIOMETRIC_STRONG` with `DEVICE_CREDENTIAL` fallback).
- **Lifecycle Auto-Lock:** Locks when the app goes to the background, with a configurable timeout measured on the monotonic clock, so changing the device time can't skip it.
- **Hidden in Recents:** With the lock on, the app's Recents thumbnail is blank (`setRecentsScreenshotEnabled` on Android 13+, `FLAG_SECURE` below).
- **Private notifications:** Daily recap, budget and bill alerts hide amounts and merchants on a secure lock screen.
- **Expressive AppLockScreen:** Full-screen Material 3 lock overlay.

### 12. Material 3 Expressive Theming & Accessible Accent System
- **Full Material 3 Expressive implementation:** Dynamic tonal scales, springy shapes and vibrant containers in **Light** and **Dark**.
- **Theme Mode Selector:** `System Default`, `Dark Mode` or `Light Mode`. System bar icons follow the in-app choice.
- **Dynamic Wallpaper Color (Material You):** Android 12+ colour extraction toggle.
- **Accent palettes:** The default Electric Violet "Expressive" theme plus five handcrafted accents: **Black & White**, **Crimson**, **Ocean**, **Sage** and **Amber**.
- **WCAG AA contrast:** A unit test checks 13 text/container colour pairs in all six accents, light and dark, for at least 4.5:1. A theme-aware success green (`ColorScheme.success`) replaces a fixed green that was hard to read on light surfaces.
- **Splash screen:** Branded splash on every Android version via `core-splashscreen`.
- **Adaptive Launcher Icon:** Rupee symbol with growth arc across all densities, circular masks and an Android 13+ themed icon.

### 13. Review Inbox & Proof-First Transaction Details
- **"Needs a look" inbox:** Captures the parser wasn't sure about appear behind a Home chip ("3 transactions need a look"). Each card shows the original message. Swipe right or tap **Keep** to add it to the ledger; swipe left or tap **Dismiss** to remove it, with an **Undo** snackbar that restores the exact row. TalkBack gets Keep, Dismiss and Edit actions.
- **Transaction detail sheet:** Tapping a transaction opens a sheet with the brand avatar, amount, date, category, account and status, plus a **Source** block showing the channel (bank SMS, email, app notification or manual) and the verbatim message. Actions: **Edit**, **Keep in ledger** and "Use *category* for all *merchant*", which re-categorises every transaction from that merchant.

### 14. Fast Entry & Bottom Sheets
- **Tactile amount keypad:** The add/edit editor opens with a large amount display (Indian digit grouping) and an on-screen keypad. Each key gives a light haptic tick and a small spring bump; long-press backspace clears. One decimal point, two decimals, up to nine integer digits.
- **Bottom sheets:** Monthly budget (keyboard opens focused, numeric input), new category, delete transaction and delete account use a shared sheet scaffold. Must-answer prompts (cloud consent, message-retention confirmation) stay as centred alert dialogs.

### 15. Privacy & Security Controls
- **Keystore-backed secrets, fail closed:** The API key and Gmail App Password are encrypted with an AES-256-GCM Android Keystore key. If encryption fails, nothing is written, and the app says so. Legacy plaintext values are migrated.
- **Opt-in message retention:** Settings > Security & System > **Original messages**: Forever (default), 1 year or 90 days. A shorter period asks for confirmation, then permanently deletes the stored SMS/email/notification text of posted transactions older than that, immediately and every 12 hours. Amounts, merchants, categories and dates stay; items in review keep their text. Older transactions then show no Source proof and can't be found by message wording. Existing backups aren't changed.
- **Logs:** Release builds strip all logs except errors, and no log message contains senders, merchants or notification text.
- **Cloud backup excluded:** Preferences and the database are excluded from Android cloud backup and device transfer.
- **Signing:** Release builds are never signed with the public debug key (see Getting Started).

### 16. Accessibility & Performance
- **TalkBack:** Bottom-bar items are tabs with a selected state; transaction rows read one sentence ("Swiggy, spent ₹349.00, Food, 12 Oct, 8:10 PM, HDFC Bank"); the budget gauge, category pie and cashflow chart describe themselves aloud.
- **Type and motion:** Material 3 type scale (body text 14 sp) with no hard-coded font sizes; the staggered entry animation plays once per screen per session and is skipped when "Remove animations" is on.
- **Startup:** Heavy singletons are built off the main thread; reconcile, dedupe and recurring detection run as a deferred WorkManager job (at most every 12 hours) instead of in `Application.onCreate`. A Baseline Profile and startup benchmark are set up (see Continuous Integration).
- **List performance:** One shared transaction query feeds every derived list, write bursts are collapsed (first value immediate, then 120 ms), filtering runs on a background dispatcher, and lazy lists use stable keys.

---

## Technology Stack

| Layer | Technology | Version |
|---|---|---|
| **Language** | Kotlin | 2.0.21 |
| **UI Framework** | Jetpack Compose (Material 3 Expressive) | BOM 2024.10.01 |
| **Local Database** | Room with SQLite FTS & Triggers, Paging 3 | 2.6.1 (Schema v14), Paging 3.3.2 |
| **Security & Auth** | AndroidX Biometric, Android Keystore AES-256-GCM, PBKDF2 | Biometric 1.2.0-alpha05 |
| **Home Screen Widgets** | Jetpack Glance + AppWidgetProvider | Glance 1.1.0 |
| **Concurrency** | Kotlin Coroutines & StateFlow | 1.8.1 |
| **Background Processing**| WorkManager | 2.9.1 |
| **Dependency Injection** | Koin | 3.5.6 |
| **Splash Screen** | AndroidX core-splashscreen | 1.0.1 |
| **System Services** | `NotificationListenerService` | Android 8.0 - 15 |
| **TLS & Protocols** | Native Java/Kotlin SSLSocket (IMAP TLS) | TLSv1.2 / TLSv1.3 |
| **On-device AI** | Google AI Edge AICore (Gemini Nano) | 0.0.1-exp02 |
| **Build** | Android Gradle Plugin, Gradle | 8.6.1, 8.7 |
| **Performance tooling** | Baseline Profile, Macrobenchmark | 1.3.3 |
| **CI** | GitHub Actions | see below |
| **Target SDK** | Android 15 (API 35) | Min SDK 26 (Android 8.0) |

---

## Project Structure

The project is split into Gradle modules:

| Module | Contents |
|---|---|
| `:app` | UI, navigation, DI wiring, use cases, repository, workers, widgets, backup and export |
| `:core:model` | Domain models and records shared by every module (`FinanceModels.kt`, `DomainRecords.kt`) |
| `:core:parser` | SMS/notification parsing: `SmsParser`, `BankDetector`, `BalanceProofVerifier`, `PromotionalDetector`, `TransactionReferenceExtractor`, `TransferSignals` |
| `:core:database` | Room database, entities, DAOs and exported schemas (`core/database/schemas`) |
| `:core:ai` | `GeminiApiClient`, `OnDeviceAiEngine`, `AiCoreNanoManager`, `FinanceRagEngine`, `CloudPromptRedactor`, `MerchantSanitizer`, `SpendingAssistantGuardrail` |
| `:baselineprofile` | Baseline Profile generator and startup benchmark |

```
app/src/main/java/com/moneytracker/app/
├── MoneyTrackerApp.kt           # Application class: starts Koin, pre-warms singletons, schedules background work
├── MainActivity.kt              # FragmentActivity hosting Compose, BiometricPrompt and Recents protection
├── backup/
│   └── BackupManager.kt         # AES-256-GCM backup format v2 (and v1 read support)
├── data/
│   ├── local/                   # Preferences: AI, Email, Notification (allowlist), Security, Setup (retention),
│   │                            #   Theme, Haptics, Categories, Exclusions, SecurePreferencesHelper (Keystore)
│   ├── network/                 # NetworkConnectivityObserver
│   └── repo/
│       └── FinanceRepository.kt # Central repository unifying ingestion, DB, backup & AI
├── di/
│   └── AppModule.kt             # Koin modules (database, preferences, use cases, workers, view model)
├── domain/usecase/              # IngestTransaction, ReconcileLedger, DetectTransferPairs,
│                                #   GenerateSpendingInsights, SyncGmailAlerts, AiEnrichment,
│                                #   CardBillMath, DuplicateMatchRules, TransferPairing,
│                                #   TransferPrompter, TransferPromptText, UnknownAccountRules,
│                                #   WalletTopUpRules
├── email/
│   └── EmailSyncManager.kt      # Direct TLS socket IMAP client with spam pre-filtering
├── export/
│   └── StatementExportManager.kt # Formula-safe CSV, PDF statement and ledger integrity hash
├── growth/                      # "Fintech Wrapped" story card generator
├── notification/
│   ├── AppNotificationManager.kt           # Channels and private (lock-screen-safe) notifications
│   ├── NotificationContentExtractor.kt     # MessagingStyle, InboxStyle & group-summary handling
│   ├── NotificationSourcePolicy.kt         # Which apps may enter the ingestion pipeline
│   ├── RecentNotificationEvents.kt         # In-process LRU deduplication for repeated posts
│   ├── TransactionNotificationListenerService.kt # Real-time status bar alert listener
│   └── TransferActionReceiver.kt           # Background Yes/No/Undo/Add actions for notifications
├── sms/                         # SmsReceiver (goAsync) and SmsImportManager (sideload build)
├── ui/
│   ├── components/              # Cards, charts, dialogs, AmountKeypad, TransactionDetailSheet,
│   │                            #   PrivacyMode (badge + chooser), CloudAiConsentDialog
│   ├── greeting/                # Time-of-day greetings & contextual nudges
│   ├── haptics/                 # HapticFeedbackManager & Compose CompositionLocal
│   ├── navigation/              # Pager host, bottom bar & route destinations
│   ├── screen/                  # Home, Transactions, BudgetHistory, More, Settings, Assistant,
│   │   └── settings/            #   ReviewInboxSheet; per-section settings (incl. MessageRetentionSection)
│   ├── security/                # BiometricAuthHelper & AppLockScreen
│   ├── theme/                   # Colour schemes, shapes, typography, SemanticColors (success), category palettes
│   ├── AccessibilityLabels.kt   # Spoken summaries for rows and charts
│   ├── FlowExtensions.kt        # debounceAfterFirst
│   ├── SecretMask.kt            # Masked hints for saved secrets
│   └── MainViewModel.kt         # Primary ViewModel coordinating UI state
├── widget/
│   ├── SafeSpendGlanceWidget.kt # Jetpack Glance "safe to spend today" widget
│   ├── BudgetWidgetProvider.kt  # Budget gauge widget
│   ├── WidgetRefresher.kt       # Coalesces refresh requests
│   └── WidgetIntents.kt         # Shared quick-add intent constants
└── worker/
    ├── DailyInsightsWorker.kt   # Periodic recap and bill reminders
    ├── EmailSyncWorker.kt       # Periodic Gmail alert sync
    └── LedgerMaintenanceWorker.kt # Deferred reconcile / dedupe / opt-in message retention
```

---

## Database Schema & Migrations

The database is powered by Room with automated schema versioning (current version 14). Every version's schema is exported to `core/database/schemas`, and migrations live in `core/database/.../FinanceDatabase.kt`. Destructive fallback is enabled in debug builds only.
- **Migration 5 to 6:**
  - Adds the SQLite FTS virtual table `transactions_fts` with automated triggers (`transactions_ai`, `transactions_ad`, `transactions_au`). The trigger on update means clearing a message's text also removes it from the search index.
  - Adds `transaction_embeddings` for 256-dimensional semantic vectors.
- **Migration 6 to 7:**
  - `accounts`: adds `currentBalance REAL NOT NULL DEFAULT 0.0` and `balanceUpdatedAtMillis INTEGER`.
  - `transactions`: adds `availableBalance REAL`.
- **Migration 7 to 8:**
  - `accounts`: adds `balanceProofSnippet TEXT`, `balanceProofSource TEXT` and `isBalanceVerified INTEGER NOT NULL DEFAULT 0` for balance auditability.
- **Migration 8 to 9:**
  - Adds composite indices (`accountId` + `occurredAtMillis`, and `direction` + `countsTowardBudget`) for fast queries at scale.
- **Migration 9 to 10:**
  - `scheduled_transactions`: adds `isPaid`, `paidAtMillis`, `matchedTransactionId` and `requiresConfirmation` for bill tracking and settlement reconciliation.
- **Migrations 10 to 13:** see `FinanceDatabase.kt` and the exported schema JSON files.
- **Migration 13 to 14:** `transactions`: adds `transferGroupId`, `transferState`, `transferKind` and `counterpartyAccountId` for self-transfer pairing and card/wallet reconciliation, and marks pre-v14 rows as `LEGACY`.

---

## Getting Started

### Prerequisites
1. **Java Development Kit (JDK):** JDK 17 (JDK 21 also works).
2. **Android SDK:** Android 15 SDK (API Level 35) with Build-Tools `35.0.0`.
3. **Android Studio:** Ladybug (2024.2.1) or newer.

### Build & Run
1. **Clone the repository:**
   ```bash
   git clone https://github.com/soumil-konar/money-Tracker.git
   cd money-Tracker
   ```
2. **Pick a flavor.** `playStore` has no SMS permissions (notification and Gmail capture only). `sideload` adds SMS receiving and import. Debug installs: `./gradlew installPlayStoreDebug` or `installSideloadDebug`.
3. **Build and run unit tests:**
   ```bash
   ./gradlew testPlayStoreDebugUnitTest testSideloadDebugUnitTest
   ./gradlew :core:model:testDebugUnitTest :core:parser:testDebugUnitTest :core:database:testDebugUnitTest :core:ai:testDebugUnitTest
   ```
4. **Lint:**
   ```bash
   ./gradlew :app:lintPlayStoreDebug
   ```
   Known issues are recorded in `app/lint-baseline.xml`; lint fails the build only on new errors.
5. **Assemble a Release APK:**
   ```bash
   ./gradlew assembleSideloadRelease   # or assemblePlayStoreRelease
   ```
   Release builds run R8 shrinking and obfuscation. They are signed only if you provide a keystore: copy `keystore.properties.example` to `keystore.properties` (git-ignored) and fill it in, or set `MT_KEYSTORE_PATH`, `MT_KEYSTORE_PASSWORD`, `MT_KEY_ALIAS` and `MT_KEY_PASSWORD` in CI. Without them the APK is left unsigned instead of being signed with the public debug key. The output is `app/build/outputs/apk/<flavor>/release/`.
   For emulator testing only, `-Pmt.debugSignRelease=true` signs a release build with the debug key. Never distribute an APK built that way.
6. **Direct Install via ADB (signed build):**
   ```bash
   adb install -r app/build/outputs/apk/sideload/release/app-sideload-release.apk
   ```

---

## Ingestion Channel Setup

### Option 1: Android Notification Access (Recommended, no passwords)
1. Open **Money Tracker** on your device and navigate to **Settings**.
2. Under the **Data & Sync** tab, tap **Grant System Notification Access**.
3. Toggle on **Money Tracker** in the system Device & App Notifications menu.
4. Return to the app and ensure monitoring is active for **Gmail**, **UPI Apps (GPay, PhonePe, Paytm, CRED)** and **Bank Mobile Apps**. Only these apps are read. If another app posts something that looks like a payment alert, it appears under **Apps waiting for approval** so you can track or ignore it.
5. Any transaction alert posted to your status bar is parsed and recorded in real time. Uncertain ones go to the **Needs a look** inbox on Home.

### Option 2: Google Email (Gmail) Sync (Advanced)
An App Password gives access to your whole mailbox, not just bank emails. If you only need Gmail alerts, the Gmail option in Option 1 works without any password.
1. Enable 2-Step Verification on your Google Account.
2. Generate an **App Password** for Money Tracker at [myaccount.google.com/apppasswords](https://myaccount.google.com/apppasswords) (16 letters, e.g. `abcd efgh ijkl mnop`). You can revoke it there at any time.
3. In Money Tracker, navigate to **Settings > Data & Sync > Google Email Alerts**.
4. Toggle **Enable Email Sync**, enter your Gmail address and the App Password, and tap **Save Credentials**. Once saved, the password is stored encrypted and never shown again; to change it, type a new one, or leave the field blank to keep the saved one.
5. Tap **Sync Recent Bank Emails**. The app connects directly to `imap.gmail.com:993` over TLS, filters out marketing, extracts bank transaction emails and updates your ledger.

---

## Permissions & Privacy Policy

Money Tracker keeps your financial data on your phone by default. Data leaves the device only through two channels you switch on yourself: Gmail sync (direct to Google's IMAP server) and optional cloud AI (message text sent to Google's Gemini API with your own key, after a one-time consent and with account numbers, balances and phone numbers removed). The original SMS/email text of each transaction can optionally be deleted after 1 year or 90 days (Settings > Security & System > Original messages).

Permissions:
- `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE`: Captures transaction notifications from banking and UPI apps in real time.
- `android.permission.RECEIVE_SMS` (sideload build only): Intercepts transaction alerts from your financial institutions in real time.
- `android.permission.READ_SMS` (sideload build only): Performs historical sync of transactions upon explicit user request.
- `android.permission.POST_NOTIFICATIONS`: Daily recap, budget and bill alerts (redacted on a secure lock screen).
- `android.permission.INTERNET`: Used for direct TLS email sync with `imap.gmail.com` and for Gemini API calls when you enable cloud AI.
- `android.permission.USE_BIOMETRIC`: Authenticates the user via device biometrics before granting access to financial ledgers.
- `android.permission.VIBRATE`: Tactile haptic feedback.

---

## Continuous Integration

GitHub Actions (`.github/workflows`):

| Workflow | When | What it does |
|---|---|---|
| **Android CI** | Every push and pull request | Unit tests for all modules and both flavors; debug builds; release builds with R8; a 16 KB page-size check; lint (fails on new errors once the baseline exists). A second job installs the shrunk release build on an API 34 emulator, delivers a bank SMS to the receiver, sends 300 random UI events, runs Room v13 → v14 migration tests, and fails on a crash, ANR or R8-style linkage error. |
| **Release** | Tag push (`v*`) or manual dispatch | Checks tag matches `versionName` and `docs/releases/<tag>.md` exists; when `MT_KEYSTORE_*` secrets are set, builds, signs and verifies the sideload release APK and attaches it with a SHA-256 checksum to the GitHub Release. |
| **Baseline Profile** | Started manually | Generates the Baseline Profile on a managed emulator, reports cold-start times with and without it, and commits the profile to `main`. |
| **Lint Baseline** | Started manually | Re-records the known lint issues in `app/lint-baseline.xml`. Run it again after fixing a batch of old issues, to shrink the file. |

When a Gradle step fails, the key error lines are also shown as annotations on the run page (`.github/scripts/annotate-gradle-errors.sh`). Release signing is never done in CI unless the `MT_*` secrets are set.

---

## Documentation

- [`Future changes.md`](Future%20changes.md): the full security, performance, UX and architecture audit, the sprint plan, what is done (with commits) and what is still open.
- [`docs/adr`](docs/adr): design decisions, for example why money stays a `Double`.

---

## License

This project is licensed under the Apache License, Version 2.0. See the LICENSE file for details.
