# Money Tracker

An enterprise-grade, privacy-first automated personal finance management platform engineered for Android 15. Built with a multi-channel ingestion architecture combining multi-vendor NPU silicon acceleration (Snapdragon Hexagon/QNN, Tensor TPU, Dimensity APU, Exynos NPU), real-time Android Notification Access, direct TLS Google Email sync, automated SMS bank alert ingestion, dynamic exclusion filtering, interactive contextual spending nudges, personalized time-of-day greetings, custom category creation, real-time bank balance reconciliation with balance proof verification, manual balance true-ups, automated transfer-pair detection, AES-256-GCM encrypted database backups, Safe Spend and Budget home screen widgets, 3-tier Retrieval-Augmented Generation (RAG), and a modern Expressive Material 3 fintech design system.

---

## Architecture Overview

```
 [ Incoming Banking / UPI SMS ]     [ Status-Bar Notification Alerts ]      [ Google Email Alerts (Gmail) ]
 (HDFC, SBI, ICICI, Axis, UPI)      (Gmail, GPay, PhonePe, Paytm, CRED)    (Direct TLS IMAP: imap.gmail.com:993)
               │                                   │                                         │
               ▼                                   ▼                                         ▼
 [ SmsReceiver (goAsync) ]      [ TransactionNotificationListenerService ]          [ EmailSyncManager ]
               │                        (Real-Time Android Event Stream)          (Direct TLS Socket Fetch)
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
       • Context & regex extraction                                (Multi-Vendor NPU / TPU Acceleration)
       • Real debit/credit verification                            • Promotional offer & spam rejection
       • Credit card bill transfer logic                           • Contextual nudge synthesis
       • Authoritative balance ("Avl bal")                         • Unicode Rupee (₹/INR) regexes
                    │                                                             │
                    └──────────────────────────────┬──────────────────────────────┘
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
 [ Room Database v13 ]                                                            [ Vector Embedding Store ]
 • Accounts (balance, proof snippets, verified status)                            • Gemini Embedding-2
 • Transactions (availableBalance, budgetInclusion, note)                         • 256-dim Vector Store
 • FTS4 Virtual Table (Automated Triggers)                                         • Local Cosine Similarity
 • Budgets, Recurring Subscriptions & Transfer Pairs
        │                                                                                     │
        ├──────────────────────────────────────────┬──────────────────────────────────────────┘
        ▼                                          ▼
 [ BackupManager ]                         [ FinanceRagEngine ]
 (AES-256-GCM / PBKDF2 / .mtbackup)       (Tier 1: Exact SQL | Tier 2: FTS4 | Tier 3: Vector)
        │                                          │
        └──────────────────┬───────────────────────┘
                           ▼
             [ Interactive UI & Assistants ]
     • Home Screen Widgets (Safe Spend Glance, Budget Gauge, Quick Add)
     • Live Bank Balance Carousel & Balance Proof Verification
     • Manual Balance "True-Up" / Baseline Reconciliation
     • Multi-Account Internal Transfer Pair Reconciliation
     • Dynamic Contextual Spending Nudges & Personalized Greetings
     • Custom Categories with Dynamic Theme Palette Colors
     • Dynamic Exclusion Filters & Password Visibility Controls
     • SpendingAssistantSheet (Auto Silicon-First / On-Device / Cloud)
     • Biometric App Lock & Custom Tactile Haptic Actuators
     • Categorized Settings with AI Studio Key Guide & Status Strip
```

---

## Key Features

### 1. Tri-Channel On-Device Ingestion Pipeline (Notifications + SMS + Gmail)
- **Real-Time Notification Access (`NotificationListenerService`):** Captures incoming status bar notifications from Gmail (`com.google.android.gm`), UPI apps (Google Pay, PhonePe, Paytm, CRED, BHIM, Navi, Tata Neu, Amazon Pay), and banking apps with cross-channel deduplication against incoming SMS. Operates with **zero passwords**, zero OAuth friction, and zero background polling.
- **Real-Time SMS Ingestion:** Intercepts incoming transactional SMS across Indian financial institutions (HDFC, SBI, ICICI, Axis, Kotak, PNB, Bank of Baroda, IndusInd) and payment gateways. Protected with `goAsync()` and an 8-second watchdog timer to eliminate ANRs.
- **Direct TLS Gmail IMAP:** Native socket client (`imap.gmail.com:993`) that connects directly to Google via TLS, supporting 16-letter Google App Passwords with automated Unicode whitespace and delimiter normalization.
- **Unified Pipeline:** All three channels pass through identical deduplication, exclusion matching, entity extraction, categorization, and account balance adjustment routines.

### 2. Live Bank Account Reconciliation & Balance Proof Verification
- **Fintech Ledger Reconciliation:** Automatically separates genuine financial institutions (HDFC, ICICI, SBI, Axis) from payment rails (UPI) and merchants.
- **Authoritative Balance Proofs:** Extracts verbatim SMS proof snippets (e.g., *"Avl bal Rs 45,200.00"*) and timestamped evidence for full auditability.
- **Running Delta Computation:** Calculates accurate balances across transaction histories relative to verified anchor snapshots.

### 3. Manual Balance "True-Up" / Baseline Reconciliation Action
- **User-Anchored Precedence:** Allows users to manually calibrate/true-up an account's baseline balance at any time (e.g. after ATM cash withdrawals, offline interest credits, or physical passbook checks).
- **Forward Running Deltas:** The true-up anchor takes precedence over older bank SMS snapshots, maintaining mathematical accuracy by automatically computing forward deltas for all subsequent transactions.
- **Audit Trails:** Logs true-up timestamps and optional user verification notes directly into the account verification metadata.

### 4. Multi-Account Internal Transfer Pair Detection
- **Self-Transfer Recognition:** Automatically identifies and links matching debit and credit transaction pairs when transferring funds between personal accounts (e.g., HDFC Savings → SBI Account).
- **Temporal & Reference Matching:** Correlates simultaneous transactions occurring within a 5-minute temporal window sharing UPI, RRN, or UTR reference numbers.
- **Zero Budget Skew:** Categorizes detected transfer pairs as `TRANSFER` and marks `countsTowardBudget = false`, preventing internal transfers from artificially inflating monthly expense figures.

### 5. Dynamic Contextual Nudges & Personalized User Experience
- **Interactive On-Device Nudges:** Detects spending anomalies, high-volume spend velocity, and recurring budget pacing via `OnDeviceAiEngine` with swipeable gesture banners.
- **Time-of-Day Greetings & Onboarding:** Personalized user greeting system adapting dynamically across morning, afternoon, evening, and late night with initial name onboarding dialogs.
- **Accurate Transaction Time:** Preserves exact transaction hours and minutes with interactive time pickers in manual entry and transaction editing dialogs.

### 6. Custom Categories & Adaptive Tonal Palette
- **User-Defined Categories:** Create, edit, and assign custom transaction categories with custom icon selection.
- **Dynamic Spend Mix:** Spend breakdown charts dynamically assign curated tonal colors per custom category respecting the active theme mode.

### 7. Encrypted Database Backup & Restore (`.mtbackup`)
- **Military-Grade Encryption:** Utilizes **AES-256-GCM** authenticated encryption paired with **PBKDF2WithHmacSHA256** key derivation (600,000 iterations in format v2, recorded in the file header, so older 10,000-iteration backups still restore; 16-byte cryptographic salt, 12-byte initialization vector, and 128-bit authentication tag).
- **Storage Access Framework (SAF):** Exports and imports backups to Google Drive, SD cards, or local Downloads without requiring legacy storage permissions.
- **Relational Integrity:** Restores Accounts, Transactions, Budgets, and Subscriptions while automatically remapping foreign key account IDs (`oldAccountId -> newAccountId`).

### 8. Home Screen Widgets
- **Safe Spend Glance (Jetpack Glance):** shows what you can still spend today to stay on budget, with a one-tap Quick Add.
- **Budget Gauge:** monthly budget progress, a refresh button and Quick Add.
- **Auto-Sync:** both update (at most once every couple of seconds) when transactions are ingested or balances are reconciled.
### 9. Decluttered & Categorized Settings Screen
- **Clean Category Tabs:** Organizes settings into 4 intuitive categories: **Ingestion**, **Intelligence**, **Personalization**, and **Security & System**.
- **Live Service Status Strip:** Glanceable header showing real-time operational status (Notification Listener Active/Inactive, SMS Ingestion Ready, Last Email Sync Timestamp).
- **Google AI Studio Key Guide:** In-app visual step-by-step guide for generating and configuring API keys with auto-hiding capability.
- **Dynamic Exclusion Engine:** Configure custom keywords (e.g., `Steam`, `Epic Games`, `OTP`, `Refund`) to automatically suppress unwanted transactions.
- **Password Visibility Toggles:** Eye icon toggle for seamless input verification when configuring Gmail App Passwords.

### 10. Multi-Vendor On-Device NPU Acceleration & Cloud Augmentation
- **Multi-Vendor Silicon Detection:** Automatically detects hardware accelerators across Qualcomm Snapdragon (Hexagon/QNN), Google Tensor (TPU), MediaTek Dimensity (APU), and Samsung Exynos (NPU) for sub-millisecond local processing.
- **Three Configurable AI Modes:**
  1. **Auto (Silicon-First) [Recommended]:** Runs transactional parsing locally on-device and leverages Gemini Flash Lite only for deep semantic conversational synthesis when an API key is configured.
  2. **On-Device Only:** No Gemini calls of any kind. Parsing, insights and assistant answers all run on the phone. (Gmail sync still talks to Google if you turn it on.)
  3. **Cloud Only:** Routes parsing, queries and synthesis via Google AI Studio's `gemini-3.5-flash-lite`.
- **Consent and redaction:** Cloud AI stays paused until you accept a one-time consent dialog (Settings > AI shows how to withdraw it). Before anything is sent, account and card numbers, balances, phone numbers, email addresses, phone-number UPI IDs and long reference numbers are removed; amounts, merchants and dates are kept.
- **Privacy badge:** Home shows whether data is processed on-device or in the cloud; tap it to change the mode.

### 11. Biometric App Lock & Device Security
- **BiometricPrompt Integration:** Protects sensitive financial ledgers using fingerprint, face unlock, or device PIN/password (`BIOMETRIC_STRONG` with `DEVICE_CREDENTIAL` fallback).
- **Lifecycle Auto-Lock:** Automatically locks the application when placed in the background (`ON_STOP`) and prompts for authentication upon returning (`ON_RESUME`).
- **Expressive AppLockScreen:** Full-screen Material 3 lock screen overlay with an explicit unlock trigger.

### 12. Material 3 Expressive Theming & Curated Accent System
- **Full Material 3 Expressive Implementation:** Native dynamic theming with high-chroma tonal scales, springy shape curvature, vibrant container surfaces, and tailored tokens in both **Light** and **Dark** modes.
- **Theme Mode Selector:** Seamless runtime toggle between `System Default`, `Dark Mode`, and `Light Mode`.
- **Dynamic Wallpaper Color (Material You):** Android 12+ (API 31+) system wallpaper color extraction toggle for system-wide personalization.
- **Prebuilt Accent Section:** Instant selection between 5 handcrafted bespoke accent palettes:
  - **Black & White (Monochrome):** Minimalist grayscale, deep onyx, and stark zinc white styling.
  - **Crimson:** Bold ruby crimson and rosewood tones.
  - **Ocean:** Deep sapphire azure and marine cyan accents.
  - **Sage:** Calming organic eucalyptus and botanical moss.
  - **Amber:** Warm honey gold and radiant sunset topaz.
- **Adaptive Launcher Icon:** 3D metallic Rupee symbol (**₹**) with financial growth arc and ambient glow across all mipmap densities, with circular launcher masks and Android 13+ Material You themed monochrome icon support.

---

## Technology Stack

| Layer | Technology | Version |
|---|---|---|
| **Language** | Kotlin | 2.0.21 |
| **UI Framework** | Jetpack Compose (Material 3 Expressive) | BOM 2024.10.01 |
| **Local Database** | Room with SQLite FTS4 & Triggers | 2.6.1 (Schema v13) |
| **Security & Auth** | AndroidX Biometric & AES-256-GCM / PBKDF2 | 1.2.0-alpha05 |
| **Home Screen Widgets** | Jetpack Glance + AppWidgetProvider | Glance 1.1.0 |
| **Concurrency** | Kotlin Coroutines & StateFlow | 1.8.1 |
| **Background Processing**| WorkManager | 2.9.1 |
| **Dependency Injection** | Koin | 3.5.6 |
| **System Services** | `NotificationListenerService` | Android 8.0 - 15 |
| **TLS & Protocols** | Native Java/Kotlin SSLSocket (IMAP TLS) | TLSv1.2 / TLSv1.3 |
| **Target SDK** | Android 15 (API 35) | Min SDK 26 (Android 8.0) |
| **Hardware Target** | Multi-Vendor NPU (Snapdragon, Tensor, Exynos, Dimensity) + Heuristics | |

---

## Project Structure

```
app/src/main/java/com/moneytracker/app/
├── MoneyTrackerApp.kt           # Application class: starts Koin, schedules background work
├── MainActivity.kt              # FragmentActivity hosting Jetpack Compose & BiometricPrompt
├── ai/
│   ├── FinanceRagEngine.kt      # 3-tier hybrid RAG retrieval pipeline
│   ├── GeminiApiClient.kt       # Google AI Studio Gemini API client with strict financial prompts
│   └── OnDeviceAiEngine.kt      # Multi-vendor NPU detector, spam filter & offline heuristics
├── backup/
│   └── BackupManager.kt         # AES-256-GCM authenticated encryption & database restore
├── data/
│   ├── db/
│   │   ├── FinanceDao.kt        # Room DAOs (AccountDao, TransactionDao, BudgetDao, FTS4)
│   │   ├── FinanceDatabase.kt   # Room database & schema migrations (v1 through v13)
│   │   └── FinanceEntities.kt   # Entity definitions, FTS virtual tables & indices
│   ├── local/
│   │   ├── AiPreferences.kt     # Encrypted preferences for AI engine and API key
│   │   ├── CategoryPreferences.kt # Custom categories persistence & icon mapping
│   │   ├── EmailPreferences.kt  # On-device storage for Gmail credentials and sync state
│   │   ├── ExclusionPreferences.kt # Persistent dynamic keyword exclusion engine
│   │   ├── HapticPreferences.kt # Tactile vibration toggle and intensity settings
│   │   ├── NotificationPreferences.kt # Managed packages & notification listener state
│   │   ├── SecurityPreferences.kt # Biometric app lock toggle
│   │   ├── SetupPreferences.kt  # Onboarding & initial setup tracking
│   │   ├── ThemePreferences.kt  # Material 3 Expressive mode, dynamic colors & accents
│   │   └── UserPreferences.kt   # User profile name and onboarding preferences
│   ├── model/
│   │   └── FinanceModels.kt     # Domain models, parsed transactions, and UI states
│   └── repo/
│       └── FinanceRepository.kt # Central repository unifying Ingestion, DB, Backup & AI
├── email/
│   └── EmailSyncManager.kt      # Direct TLS socket IMAP client with spam pre-filtering
├── notification/
│   └── TransactionNotificationListenerService.kt # Real-time Android status bar alert listener
├── parser/
│   └── SmsParser.kt             # Regex rules, available balance & transfer classification
├── sms/
│   ├── SmsReceiver.kt           # Broadcast receiver with goAsync ANR protection
│   └── SmsImportManager.kt      # Historical SMS batch import scanner
├── ui/
│   ├── components/              # Expressive UI cards, charts, and dialogs
│   ├── greeting/                # Dynamic time-of-day greetings & contextual nudges
│   ├── haptics/                 # HapticFeedbackManager & Compose CompositionLocal
│   ├── navigation/              # Navigation host, bottom bar & route destinations
│   ├── screen/                  # Home, Transactions, BudgetHistory, More, Settings, Assistant
│   ├── security/                # BiometricAuthHelper & AppLockScreen
│   ├── theme/                   # Fintech color palette, tokens, dynamic accents & CategoryThemeColors
│   └── MainViewModel.kt         # Primary ViewModel coordinating UI states and flows
├── widget/
│   ├── SafeSpendGlanceWidget.kt # Jetpack Glance "safe to spend today" widget
│   └── BudgetWidgetProvider.kt  # Budget gauge widget with refresh & quick add
└── worker/
    ├── DailyInsightsWorker.kt   # WorkManager periodic recurring transaction detector
    ├── EmailSyncWorker.kt       # Periodic Gmail alert sync
    └── LedgerMaintenanceWorker.kt # Deferred reconcile / dedupe / opt-in message retention
```

---

## Database Schema & Migrations

The database is powered by Room with automated schema versioning:
- **Migration 5 to 6:**
  - Adds SQLite FTS4 virtual table `transactions_fts` with automated database triggers (`transactions_ai`, `transactions_ad`, `transactions_au`).
  - Adds `transaction_embeddings` table for 256-dimensional semantic vector persistence.
- **Migration 6 to 7:**
  - Updates `accounts` table: adds `currentBalance REAL NOT NULL DEFAULT 0.0` and `balanceUpdatedAtMillis INTEGER`.
  - Updates `transactions` table: adds `availableBalance REAL`.
- **Migration 7 to 8:**
  - Updates `accounts` table: adds `balanceProofSnippet TEXT`, `balanceProofSource TEXT`, and `isBalanceVerified INTEGER NOT NULL DEFAULT 0` for forensic balance auditability.
- **Migration 8 to 9:**
  - Adds composite Room indices (`accountId` + `occurredAtMillis` and `direction` + `countsTowardBudget`) to maintain sub-4ms query latencies at scale.
- **Migrations 10 to 13:** see `FinanceDatabase.kt`; every version's schema is exported to `core/database/schemas`.
  - Updates `scheduled_transactions` table: adds `isPaid`, `paidAtMillis`, `matchedTransactionId`, and `requiresConfirmation` columns for automated bill tracking and settlement reconciliation.

---

## Getting Started

### Prerequisites
1. **Java Development Kit (JDK):** JDK 17 or JDK 21.
2. **Android SDK:** Android 15 SDK (API Level 35) with Build-Tools `35.0.0`.
3. **Android Studio:** Android Studio Ladybug (2024.2.1) or newer.

### Build & Run
1. **Clone the repository:**
   ```bash
   git clone https://github.com/soumil-konar/money-Tracker.git
   cd money-Tracker
   ```
2. **Build and run unit tests:**
   ```bash
   ./gradlew testPlayStoreDebugUnitTest testSideloadDebugUnitTest
   ```
   Two flavors exist: `playStore` (no SMS permissions, notification and Gmail capture only) and `sideload` (adds SMS receiving and import).
3. **Assemble a Release APK:**
   ```bash
   ./gradlew assembleSideloadRelease   # or assemblePlayStoreRelease
   ```
   Release builds are signed only if you provide a keystore: copy `keystore.properties.example` to `keystore.properties` (git-ignored) and fill it in, or set `MT_KEYSTORE_PATH`, `MT_KEYSTORE_PASSWORD`, `MT_KEY_ALIAS` and `MT_KEY_PASSWORD` in CI. Without them the APK is left unsigned instead of being signed with the public debug key. The output is `app/build/outputs/apk/<flavor>/release/`.
4. **Direct Install via ADB (signed build):**
   ```bash
   adb install -r app/build/outputs/apk/sideload/release/app-sideload-release.apk
   ```

---

## Ingestion Channel Setup

### Option 1: Android Notification Access (Recommended — Zero Passwords)
1. Open **Money Tracker** on your device and navigate to **Settings**.
2. Under the **Ingestion** tab, tap **Grant Permission in Android Settings**.
3. Toggle on **Money Tracker** in the system Device & App Notifications menu.
4. Return to the app and ensure monitoring is active for **Gmail**, **UPI Apps (GPay, PhonePe, Paytm, CRED)**, and **Bank Mobile Apps**. Only these apps are read. If another app posts something that looks like a payment alert, it appears under **Apps waiting for approval** so you can track or ignore it.
5. Any transaction alert posted to your status bar will be parsed, enriched with AI notes, and recorded in real time.

### Option 2: On-Device Google Email (Gmail) Sync
1. Enable 2-Step Verification on your Google Account.
2. Generate an **App Password** for Money Tracker at [myaccount.google.com/apppasswords](https://myaccount.google.com/apppasswords) (16 letters, e.g. `abcd efgh ijkl mnop`).
3. In Money Tracker, navigate to **Settings > Ingestion > Google Email Alerts**.
4. Toggle **Enable Email Sync**, enter your Gmail address and the 16-letter App Password (use the visibility eye icon to verify input), and tap **Save Credentials**.
5. Tap **Sync Recent Bank Emails**. The app connects directly to `imap.gmail.com:993` via encrypted TLS, filters out marketing blasts, extracts bank transaction emails, and updates your ledger.

---

## Permissions & Privacy Policy

Money Tracker keeps your financial data on your phone by default. Data leaves the device only through two channels you switch on yourself: Gmail sync (direct to Google's IMAP server) and optional cloud AI (message text sent to Google's Gemini API with your own key, after a one-time consent and with account numbers, balances and phone numbers removed). The original SMS/email text of each transaction can optionally be deleted after 1 year or 90 days (Settings > Security).

Permissions:
- `android.permission.BIND_NOTIFICATION_LISTENER_SERVICE`: Captures transaction notifications from banking and UPI apps in real time.
- `android.permission.RECEIVE_SMS` (sideload build only): Intercepts transaction alerts from your financial institutions in real time.
- `android.permission.READ_SMS` (sideload build only): Performs historical sync of transactions upon explicit user request.
- `android.permission.INTERNET`: Used strictly for direct TLS email sync with `imap.gmail.com` and optional Gemini API queries when configured.
- `android.permission.USE_BIOMETRIC`: Authenticates the user via device biometrics before granting access to financial ledgers.
- `android.permission.VIBRATE`: Provides tactile haptic feedback on linear resonant actuators.

---

## Continuous Integration
GitHub Actions (`.github/workflows`) runs on every push: unit tests for all modules and both flavors, debug and release (R8) builds, a 16 KB page-size check, lint, and a smoke test that installs the shrunk release build on an emulator, delivers a bank SMS and sends random input. A manually started workflow generates the Baseline Profile. The audit and roadmap are in `Future changes.md`; design decisions are in `docs/adr`.
---
## License

This project is licensed under the Apache License, Version 2.0. See the LICENSE file for details.
