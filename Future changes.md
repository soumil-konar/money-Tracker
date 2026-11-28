# Future changes: Money Tracker audit and sprint plan

Saved from the audit run on the repo at commit `10a74cb` (main). Nothing was built or run, since the dev machine has no JDK or Android SDK. Every finding comes from reading the code. Performance findings point to likely costs, not measured ones.

## Status (updated after Sprint 4)

All four sprints are implemented. CI is green: unit tests, debug and release (R8) builds, the 16 KB
check, lint (report only), and an emulator smoke test of the shrunk release build.

### Done (commit)

| Sprint | Tickets |
|---|---|
| 1. Security, privacy, data integrity | ARCH-01 `a87850e`, SEC-01 `f1936a6`, PRIV-01 `f825049`, PRIV-02 `bfda1fc`, DATA-01 `518cbbb`, PLAT-01 `db127fc`, SEC-02 `1b0b71a`, SEC-03 `bcdcd87`, SEC-04 `a37e14d`, SEC-05 `90f057f`, SEC-06 `5df535e`, SEC-07 `7343eeb`, PRIV-03 `4e9a2b2` |
| 2. Performance, platform | PERF-01 `1d39e12` (setup), PERF-02 `0b1fe3e`, PERF-03 `753e0a7`, PERF-04 `f9ed6af`, PERF-05 `226260e`, PLAT-02 `b12269e`, PLAT-03 `3f0bb27`, PLAT-05 `05c8efb` |
| 3. UX | UX-01 `c8a1620`, UX-02 `a494e02`, UX-03 `95ad03c`, UX-04 `0da6d5e` (option A, keypad only), UX-05 `7575da1` (badge + chooser) |
| 4. Accessibility, debt | A11Y-01 `01bfc02`, A11Y-02 `34a4c32`, UX-06 `84af631`, ARCH-02 `3ca21ad`, ARCH-04 `dbe909f` (decision: keep Double, see `docs/adr/0001`), ARCH-05 `04e1cb2`, PRIV-04 `1127b1f` (opt-in, default Forever) |

### Differences from the plan

- **PERF-04** was done in the data layer (one shared transaction query, bursts debounced, filtering
  off the main thread, review list collected only when open). Moving the Settings-only flows out of
  the root screen was not done; they rarely change.
- **UX-05**: the privacy badge and first-run chooser are done. The 3-step onboarding rewrite was
  skipped, because the old setup dialog never appears on its own.
- **UX-04**: the existing editor and its open animation were kept; only the amount field became a
  keypad.
- **ARCH-05**: `navigation-compose` stays; Budget history still uses it.
- **PRIV-04**: bill-reminder (scheduled transaction) text is not cleared.

### Still open

| Item | Notes |
|---|---|
| PERF-01 baseline profile | Parked by the user. Run Actions > Baseline Profile; it commits the profile and reports cold-start times. |
| Lint enforcement | CI runs lint but never fails on it. Generate `lint-baseline.xml`, then fail on new errors. |
| PLAT-04 | Parked. Dependency upgrades and targetSdk 36 (needed for Play Store updates). |
| ARCH-03 | Parked. Split `MainViewModel` and `Dialogs.kt` gradually, when touching them. |
| U4 hard-coded colours | About 470 `Color(0x...)` literals bypass the theme. No ticket yet. |
| U5 dialogs | About 50 centred dialogs; only newer screens use bottom sheets. |
| S11 Gmail IMAP | Not labelled "Advanced"; no advice to prefer notification capture. |
| U8 tablets / foldables | Not handled. Low priority. |

### Needs the owner

- Create a release keystore and put it in `keystore.properties` or the `MT_*` CI secrets (SEC-01).
  Enrol in Play App Signing if publishing.
- Test on a device: smoothness after PERF-04, TalkBack, large font sizes, theme colours.

---

## Inferred context

- **App:** Money Tracker. A local-first personal finance tracker for India. It builds the ledger automatically from bank and UPI SMS (sideload build only), from notifications posted by payment and bank apps, and from Gmail over IMAP. On-device or cloud Gemini handles parsing and a spending assistant.
- **Stack:** Kotlin, Jetpack Compose, Material 3, one large MVVM ViewModel, Room v13 with FTS and Paging 3, Koin plus an `AppContainer` service locator, raw `HttpURLConnection` and `SSLSocket` (no Retrofit or OkHttp), AICore Gemini Nano, Glance widgets.
- **SDK:** compileSdk and targetSdk 35, minSdk 26. AGP 8.6.1, Kotlin 2.0.21, Compose BOM 2024.10.01.
- **Identity:** privacy-first and automatic ("it just knows"). Electric Violet `#635BFF` accent with ten accent themes, time-of-day greetings, Safe Spend, Fintech Wrapped, a custom haptics vocabulary, and balance proofs ("Avl bal Rs 45,200" evidence). Indian rails such as UPI, ₹ and local banks are first-class.
- **Team:** assumed solo developer. Verification has to run in CI, not locally.

---

## 1. Executive Scorecard

| Pillar | Score | Verdict |
|---|---|---|
| Security & Privacy | **5/10** | Keystore-backed secrets, backup exclusions, IMAP hostname verification and immutable PendingIntents are all in place. But release builds are debug-signed, "100% offline" mode sends data to the cloud, and notification capture has no app allowlist. |
| Performance & Platform | **6/10** | Paging 3, `ImmutableList` and a baseline-profile module exist. No profile is actually generated, every cold start runs a full-table scan, and about 50 flows are collected at the root composable. |
| UI/UX & Design | **7/10** | Strong, recognizable personality. Weak spots: zero `semantics` usages, dark-theme contrast failures, small type, about 50 dialogs, and phone-only layouts. |
| Architecture & Maintainability | **5/10** | Good parser and ledger test coverage (48 test files). God objects (`Dialogs.kt` is 3,139 lines), two DI systems, money stored as `Double`, lint disabled, no CI, and silent data deletion on startup. |

### Top 5 highest-risk issues

1. **Release APK signed with the debug key** (`app/build.gradle.kts` → `signingConfigs.getByName("debug")`). Anyone holding the public debug keystore can sign an "update" over the user's install.
2. **"On-Device Only (100% Offline)" sends assistant queries to Google.** `FinanceRepository.kt` (~line 776) passes the real API key into `ragEngine.retrieveContext()`, and `FinanceRagEngine.kt:62` then calls `generateEmbedding` whenever a key is set.
3. **Notification ingestion has no package allowlist.** `IngestTransactionUseCase.processIncomingNotification` accepts any app's notification that contains "₹" and a verb like "sent" or "paid", including WhatsApp and Telegram chats. In Auto or Cloud mode that text is then sent to Gemini.
4. **Silent data deletion on every cold start.** `FinanceRepository.bootstrap()` → `purgeBogusRecoveredTransactions()` deletes REVIEW transactions based on regex heuristics, without telling the user and with no undo.
5. **Weak backup KDF.** `BackupManager.kt:46` uses `PBKDF2_ITERATIONS = 10000`, while OWASP recommends 600,000 for PBKDF2-HMAC-SHA256. A leaked `.mtbackup` file is cheap to brute-force offline.

### Top 5 high-impact quick wins (each takes a few hours)

1. Pass `""` as the API key to `retrieveContext` when the mode is `ON_DEVICE_ONLY`. One-line fix for risk #2.
2. Read the release signing config from CI secrets or a gitignored `keystore.properties`.
3. Fix the SMS flavor wiring. Declare `READ_SMS` in `src/sideload/AndroidManifest.xml`, and gate the SMS UI on `BuildConfig.SMS_INGESTION_ENABLED`, which nothing reads today.
4. Turn off Recents screenshots when the app lock is on, and set redacted lock-screen versions on finance notifications.
5. Add an R8 rule that strips `Log.*`, and remove the sender, package and merchant names from the 23 log calls.

---

## 2. Detailed Audit Findings

### Pillar 1: Security & Privacy

**S1. Debug-signed release build**
- **Severity:** Critical (MASVS-CODE)
- **Location:** `app/build.gradle.kts`, `buildTypes.release`
- **Issue:** Release builds use the debug signing key. Sideloaded APKs are trusted only by their signature, so anyone with the well-known debug keystore can ship a malicious "update" that keeps the user's data.
- **Fix:** Add a `release` signing config that reads from environment variables or `keystore.properties`. Enroll in Play App Signing. Effort S, payoff very high.

**S2. Offline mode leaks to the cloud, and Auto mode is cloud-first**
- **Severity:** High (MASVS-PRIVACY)
- **Location:** `FinanceRepository.kt` ~774–782 and `FinanceRagEngine.kt:62`
- **Issue:** The UI promises "No data ever leaves your device", but in On-Device mode the query embedding is still sent to Gemini. Separately, the assistant path in `AUTO_PIXEL_FIRST` calls cloud Gemini first whenever a key exists, which is the opposite of the "on-device first" description in `AiPreferences.kt`.
- **Fix:** Gate embeddings on `engineMode` rather than on whether the key is blank. Either make Auto truly try Nano first, or reword it. Add a unit test asserting zero `GeminiApiClient` calls in On-Device mode. Effort S.

**S3. Notification listener accepts every app**
- **Severity:** High (MASVS-PRIVACY, PLATFORM)
- **Location:** `TransactionNotificationListenerService.onNotificationPosted` and `IngestTransactionUseCase.kt:82–150`
- **Issue:** Notifications from unknown packages flow into `ingestMessage`, and from there to cloud AI when a key is set. Personal chats that mention money get parsed and possibly uploaded.
- **Fix:** Reject any package not in `PAYMENT_APP_PACKAGES ∪ BANK_APP_PACKAGES ∪ Gmail` before doing any work. Offer a user-editable "Add app" list. Effort S.

**S4. Raw SMS sent to the AI Studio free tier without explicit consent**
- **Severity:** High (MASVS-PRIVACY)
- **Location:** `GeminiApiClient.executeParseRequest` (~line 419 embeds `$smsBody`)
- **Issue:** Message bodies, including masked account numbers, balances and names, go to Google. Under Google's terms for the unpaid tier, submitted content may be used to improve products and may be read by human reviewers.
- **Fix:** Before the first cloud call, show a one-time consent sheet that names exactly what is sent. Redact account digits, balances, phone numbers and UPI handles before sending; the parser already extracts those locally. Effort M.

**S5. Weak backup key derivation**
- **Severity:** High (MASVS-CRYPTO)
- **Location:** `BackupManager.kt:46`
- **Issue:** 10,000 PBKDF2 iterations is far below current guidance, and there is no minimum passphrase strength.
- **Fix:** Write format v2 with 600,000 iterations, store the iteration count in the header, and keep v1 readable. Run the KDF on `Dispatchers.Default` behind a progress indicator. Effort M.

**S6. Credentials round-trip to the UI**
- **Severity:** Medium (MASVS-STORAGE, AUTH)
- **Location:** `MainViewModel.kt:162` (`emailAppPassword`), `aiApiKey`; `MoneyTrackerRoot.kt` collects both; `Dialogs.kt:2631+` has a show-password toggle
- **Issue:** The decrypted Gmail app password, which grants full read, write and delete access to the mailbox, and the API key live in Compose state and can be revealed in plain text.
- **Fix:** Make both fields write-only: show "Saved ••••1234", with Replace and Remove actions. Expose only an `isConfigured: Boolean`. Effort S.

**S7. `SecurePreferencesHelper` fails open**
- **Severity:** Medium (MASVS-CRYPTO)
- **Location:** `SecurePreferencesHelper.kt`
- **Issue:** `encryptString` falls back to storing plaintext (`getOrDefault(plaintext)`), and a decrypt failure silently returns `""`, so credentials disappear without explanation.
- **Fix:** Fail closed. Throw or return a sealed result type, show "Re-enter your password", and keep plaintext only behind a JVM-test seam. Keystore work also currently runs in constructors on the main thread (see P3). Effort S.

**S8. No protection against screen capture or lock-screen leaks**
- **Severity:** Medium (MASVS-PLATFORM)
- **Location:** `MainActivity.kt`, `AppNotificationManager.kt`
- **Issue:** No `FLAG_SECURE`, no `setRecentsScreenshotEnabled(false)`, and no `setVisibility` or `setPublicVersion` on notifications. The Recents thumbnail shows balances even when the app lock is on, and the daily recap shows amounts on the lock screen.
- **Fix:** When the lock is on, call `setRecentsScreenshotEnabled(false)` (API 33+), with `FLAG_SECURE` as the fallback on older versions. Use `VISIBILITY_PRIVATE` plus a redacted public version on notifications. Don't apply FLAG_SECURE everywhere, because it would block sharing Fintech Wrapped cards. Effort S.

**S9. Logs contain PII and are kept in release builds**
- **Severity:** Medium (MASVS-STORAGE)
- **Location:** 23 `Log.*` calls, for example `IngestTransactionUseCase.kt:96, 239, 337` (sender, package, merchant names); `proguard-rules.pro`
- **Fix:** Add `-assumenosideeffects class android.util.Log { *; }` for release and redact identifiers. Effort S.

**S10. CSV formula injection and a plaintext ledger share**
- **Severity:** Medium (MASVS-CODE)
- **Location:** `StatementExportManager.escapeCsvField`; `MoneyTrackerRoot.kt:1141` (`exportTransactionsToCsv`)
- **Issue:** Merchant names come from SMS text that any sender controls. A merchant starting with `=`, `+`, `-` or `@` runs as a formula when the CSV is opened in Excel or Sheets. The legacy exporter also pushes the whole ledger as `EXTRA_TEXT` to any app, and it duplicates `StatementExportManager`.
- **Fix:** Prefix risky text cells with `'`. Delete the legacy exporter and route everything through the Storage Access Framework (SAF) exporter. Effort S.

**S11. Gmail app password is a broad credential**
- **Severity:** Medium (MASVS-AUTH)
- **Location:** `EmailSyncManager`, `EmailPreferences`
- **Issue:** An app password gives full IMAP access to the mailbox.
- **Feasibility gate:** Moving to OAuth with `gmail.readonly` would mean a restricted-scope verification and a CASA security assessment, which is too much for a solo developer. Instead, label IMAP as "Advanced", recommend the notification-listener path for Gmail by default, and apply S6.

**S12. App lock uses the wall clock**
- **Severity:** Low (MASVS-AUTH)
- **Location:** `MainActivity.kt`
- **Issue:** The lock timeout uses `System.currentTimeMillis()`, which the user can change.
- **Fix:** Use `SystemClock.elapsedRealtime()`. The lock is UI-only, with no `CryptoObject`. That is acceptable for an app lock, but Settings should not describe it as data encryption.

**S13. FileProvider shares the whole cache directory**
- **Severity:** Low (MASVS-PLATFORM)
- **Location:** `res/xml/file_paths.xml`
- **Issue:** `<cache-path path="." />` exposes the entire cache directory.
- **Fix:** Keep only `images/`.

**S14. Raw message bodies kept forever**
- **Severity:** Low (MASVS-PRIVACY)
- **Location:** The `smsBody` column and the FTS index
- **Issue:** Full message text is stored with no retention limit.
- **Fix:** Add an optional "Keep raw messages for 90 days" setting that keeps the extracted proof snippet. SQLCipher is deliberately **not** recommended. It adds about 3–4 MB per ABI plus query overhead, and with sandboxing, file-based encryption and the backup exclusions already in place, the gain is too small.

**What already works:** Keystore AES-GCM for secrets, DB and prefs excluded from cloud backup and device transfer, IMAP hostname verification, the API key sent in a header rather than the URL, `FLAG_IMMUTABLE` PendingIntents, deep-link destinations checked against a whitelist (`MoneyTrackerRoot.kt:268`), `BROADCAST_SMS` protecting `SmsReceiver`, and destructive migrations limited to debug builds.

### Pillar 2: Performance, Stability & Platform

**P1. Baseline profile is never generated**
- **Severity:** High
- **Location:** `app/src/*/generated/baselineProfiles` does not exist; `automaticGenerationDuringBuild = false`
- **Issue:** Releases ship without a profile, so the baseline-profile work so far has no effect.
- **Fix:** Generate the profile in CI on a Gradle Managed Device and commit it. Add a `StartupBenchmark` measuring time to initial display (TTID). The generator must also get past `InitialSetupDialog` and the app lock, or it will profile the wrong screen. Effort M.

**P2. Heavy bootstrap on every cold start**
- **Severity:** High
- **Location:** `MoneyTrackerApp.onCreate` → `bootstrap()`
- **Issue:** Each launch loads every transaction (`getAllTransactions().filter`), runs regexes over each row, reconciles, and dedupes 14 days. This competes with the first frame for the database.
- **Fix:** Run it once per app version, or in a deferred one-time WorkManager job, and push the filters into SQL. Effort M.

**P3. Synchronous disk and Keystore work during the first frame**
- **Severity:** Medium
- **Location:** `MainActivity.setContent` → `container.repository`, which resolves 27 dependencies including 11 SharedPreferences singletons and Keystore decrypts in `AiPreferences` and `EmailPreferences` constructors
- **Fix:** Decrypt lazily on first use and enable StrictMode in debug builds. The lasting fix is to move to DataStore, but that is optional and has a migration cost. Effort M.

**P4. Root composable collects about 50 flows**
- **Severity:** Medium
- **Location:** `MoneyTrackerRoot.kt:131–170`
- **Issue:** Any emission, for example an AI status update, invalidates the root scope and every lambda it passes down. `filteredTransactions` (the full list) is collected alongside `pagedTransactions`, so the data is held in memory twice.
- **Fix:** Move collection into each screen, and drop the full list wherever paging covers the screen. Do this one screen at a time. Effort M–L.

**P5. Missing keys in a lazy list**
- **Severity:** Low
- **Location:** `HomeScreen.kt:297` (`items(dashboard.accounts)`)
- **Fix:** Add `key = { it.id }` and `contentType`. Effort S.

**P6. Dashboard and widget work on every notification**
- **Severity:** Low–Medium
- **Location:** `processIncomingNotification` → `deduplicateTransactions()`; `ReconcileLedgerUseCase` updates three widget providers
- **Issue:** Each captured notification triggers a dedupe scan and updates three widget types. `BalanceWidgetProvider` **is not registered in the manifest**, so its work is wasted, and `balance_widget_info.xml` and `widget_balance.xml` are orphaned.
- **Fix:** Debounce widget updates, and either register the widget or delete it. Effort S.

**P7. Redundant boot receiver**
- **Severity:** Low
- **Location:** `BootReceiver`, `RECEIVE_BOOT_COMPLETED`
- **Issue:** WorkManager already reschedules its work after a reboot.
- **Fix:** Remove both. Effort S.

**P8. Startup theming**
- **Severity:** Medium
- **Location:** `themes.xml`
- **Issue:** `windowBackground` is transparent, and `windowLightStatusBar` is hard-coded to true. On Android 11 and below the launcher shows through during cold start, and the status-bar icons are wrong when the in-app theme is dark but the system theme is light.
- **Fix:** Use `core-splashscreen`, a solid brand background, and `enableEdgeToEdge(SystemBarStyle…)` driven by `themeMode`. Effort S.

**P9. Experimental AICore SDK with a minSdk override**
- **Severity:** Medium
- **Location:** `aicore:0.0.1-exp02` with `tools:overrideLibrary`; only one `SDK_INT` check (`AiCoreNanoManager.kt:107`)
- **Fix:** Check that every AICore entry point is behind the SDK guard and wrapped in `runCatching`, and test on an API 26–30 emulator in CI. Effort S.

**P10. Outdated dependencies and an upcoming target-SDK deadline**
- **Severity:** Medium
- **Location:** Gradle 8.7, AGP 8.6.1, Kotlin 2.0.21, BOM 2024.10, Room 2.6.1, `biometric:1.2.0-alpha05`; no Renovate or Dependabot
- **Issue:** Google Play will require targetSdk 36 at its next annual deadline (historically each August).
- **Fix:** Upgrade in one wave once CI exists. Effort L.

**P11. 16 KB page size**
- **Severity:** Low
- **Issue:** No NDK code was found. Room uses the framework SQLite, and AICore binds to a system service. This is probably not an issue.
- **Fix:** Add a CI step that runs `zipalign -c -P 16` on the release APK to prove it. Effort S.

**P12. Edge-to-edge and predictive back look correct**
- `enableEdgeToEdge`, `enableOnBackInvokedCallback`, `BackHandler` and `PredictiveBackHandler` are all present. No action needed.

### Pillar 3: UI/UX & Design

**U1. Dark-theme contrast failure**
- **Severity:** High (WCAG 1.4.3)
- **Location:** `Theme.kt:59–60`
- **Issue:** Dark Violet `primary #8B5CF6` on `onPrimary #1B0E38` gives **4.25:1**, below the 4.5:1 required for 14sp button labels. Light Violet passes (4.70:1). The other nine accent schemes have not been checked.
- **Fix:** Add contrast assertions to the existing `ThemeExpressiveAndAccentTest` for every role pair in all ten schemes. Effort S.

**U2. Almost no TalkBack semantics**
- **Severity:** High
- **Location:** 0 uses of `semantics`; 89 `contentDescription = null`; `TrackerBottomBar.kt:306` uses a raw `clickable` with no `Role.Tab` or selected state; `Charts.kt` canvases have no description
- **Fix:** Add `mergeDescendants` on transaction and account rows, chart summaries such as "Spent ₹12,400 of ₹20,000", and tab semantics on the bottom bar. Effort M.

**U3. Type is too small**
- **Severity:** Medium
- **Location:** `Typography.kt` (bodyMedium 13sp vs M3's 14sp, labelSmall 11sp); 18 hard-coded `fontSize` values, including 10sp at `HomeScreen.kt:865` and 11sp in the bottom bar
- **Fix:** Raise bodyMedium to 14sp, drop the hard-coded sizes, and test at 200% font scale. Effort S.

**U4. Hard-coded colors**
- **Severity:** Medium
- **Location:** 469 `Color(0x…)` literals
- **Issue:** Brand avatars and category palettes are fine as literals. The rest bypass the color scheme, so dark-theme and dynamic-color parity is fragile.
- **Fix:** Move non-brand literals to scheme roles or `CategoryThemeColors`, one screen at a time. Effort M.

**U5. Too many dialogs**
- **Severity:** Medium
- **Location:** About 50 `Dialog`/`AlertDialog` calls and no `ModalBottomSheet`
- **Issue:** Add Transaction, initial setup and the assistant all sit in centered dialogs, away from the thumb, and only the assistant supports predictive back.
- **Fix:** Move Add/Edit Transaction and Setup into bottom sheets. Effort M–L.

**U6. Silent purge erodes trust**
- **Severity:** Medium
- **Issue:** Auto-captured items that fail the heuristics either vanish (see A2) or sit in REVIEW status with no dedicated place to resolve them.
- **Fix:** See the Review inbox in Section 3. Effort M.

**U7. Motion ignores user settings and replays**
- **Severity:** Low
- **Location:** `MotionReveal`
- **Issue:** The staggered reveal (up to about 0.86s on Settings) replays every time a pager page is recomposed and ignores the system's "Remove animations" setting.
- **Fix:** Play it once per session and respect `ANIMATOR_DURATION_SCALE`. Effort S.

**U8. Phone-only layout**
- **Severity:** Low
- **Issue:** There is no window-size-class handling, so tablets and foldables get a stretched phone UI.
- **Fix:** Defer this. When you do it, add a two-pane layout for Transactions only. Effort L, low reach for this audience.

### Pillar 4: Architecture & Maintainability

**A1. No CI and lint disabled**
- **Severity:** High
- **Location:** No `.github/`; `lint { abortOnError = false; checkReleaseBuilds = false }`
- **Issue:** The dev machine can't build, so right now nothing verifies any change.
- **Fix:** A GitHub Actions workflow that runs unit tests, lint with a baseline, `assembleSideloadRelease`, and later the managed-device jobs. This blocks everything else. Effort M.

**A2. Silent startup deletion**
- **Severity:** High (data integrity)
- **Location:** `purgeBogusRecoveredTransactions`
- **Issue:** User data is deleted with no log, no undo and no consent.
- **Fix:** Switch to a soft-delete or IGNORED status, and run it once per migration rather than on every launch. Effort S–M.

**A3. SMS flavor wiring is broken**
- **Severity:** High
- **Location:** `MoneyTrackerRoot.kt:1124–1139`; `src/sideload/AndroidManifest.xml`
- **Issue:** The app requests `READ_SMS` at runtime but never declares it, so inbox import can never work in the sideload build. `SMS_INGESTION_ENABLED` is never read, so the Play build also shows the SMS permission flow, which can only fail.
- **Fix:** Declare `READ_SMS` in the sideload manifest and gate the SMS UI on the flag. Effort S.

**A4. Two DI systems**
- **Severity:** Medium
- **Location:** `MainActivity` builds `MainViewModel` through `provideFactory(repository, connectivityObserver)` from `AppContainer`, while Koin's `viewModelModule` (7 arguments) goes unused; workers fall back through three DI paths
- **Fix:** Use `koinViewModel()` and delete the `AppContainer` facade one caller at a time. Effort M.

**A5. God objects**
- **Severity:** Medium
- **Location:** `Dialogs.kt` (3,139 lines), `MainViewModel` (1,045 lines, about 50 StateFlows), `FinanceRepository` (27 constructor dependencies), `IngestTransactionUseCase` (1,065 lines)
- **Fix:** Split by feature only when you touch that area: Settings VM, Assistant VM, Transactions VM. No big-bang refactor. Effort L, spread over time.

**A6. Money stored as `Double`**
- **Severity:** Medium
- **Location:** `FinanceEntities.kt:40, 53, 141, 159, 186`
- **Issue:** Summed balances drift by paise. A ledger that offers "balance proofs" should match the bank exactly.
- **Fix:** Moving to `Long` paise is a migration of about L effort. For now, do a spike: measure the drift with a property test over real data, then decide. Don't migrate blindly.

**A7. Dead code and stale files**
- **Severity:** Low
- **Location:** One-line "relocated" stubs in `app/` (parser, bank, model and their tests), the stale `app/schemas` (v1–12), the unused `navigation-compose` back stack except for BudgetHistory, the orphan balance widget, and the empty `if (isOngoing && isForegroundService) {}` block
- **Fix:** Delete them. Effort S.

**A8. Test gaps**
- **Severity:** Medium
- Unit coverage of the parser, ledger, dedupe and AI routing is good. Missing: tests for AI mode privacy (S2), the notification allowlist (S3), backup v1 to v2 compatibility, and any Compose UI or screenshot tests. Add targeted tests with each ticket rather than as a separate coverage push.

---

## 3. Identity & Design Direction Check

### Core identity to protect

- **The automatic ledger.** Money gets logged without the user doing anything. Every change should keep zero-tap capture; consent and allowlists should be one-time setup, not ongoing friction.
- **Balance proofs.** Showing the exact bank snippet as evidence is unusual among trackers and builds trust. Feature it more.
- **Electric Violet plus the ten accent themes**, the spring-based Expressive shape set, and the custom haptic vocabulary (`sweetImpact`, `success`, `warning`).
- **Warm voice:** time-of-day greetings, Safe Spend, Fintech Wrapped.
- **Indian rails as first-class:** UPI app names, ₹ formatting, local bank detection.

### Brand protection filter

- Skip the Material 3 Expressive alpha APIs (`MaterialExpressiveTheme`, `MotionScheme`). Your `Motion.kt` springs and `AppExpressiveShapes` already deliver the look without alpha-library churn.
- Skip glassmorphism and blur. It costs frame time on the mid-range devices most of your Indian users have, and it would dull the clean violet.
- Don't make FLAG_SECURE global, because it breaks Wrapped sharing, which is a growth loop.

### Selective inspiration to adapt

1. **Review inbox (adapted from Copilot Money's "To review" queue).** Replace the silent purge with a "Needs a look" chip on Home and a stack of swipeable cards with Keep and Dismiss. Each card shows the balance-proof snippet, and swiping triggers your `sweetImpact` haptic. This is the trust-building counterpart to fully automatic capture.
2. **Proof-first transaction detail (adapted from Monzo and Revolut merchant pages).** Open a bottom sheet showing the brand avatar, amount, category chip, and a "Source" block with the verbatim snippet, channel icon (SMS, notification or Gmail) and timestamp. One tap re-categorizes and offers "Apply to all from this merchant."
3. **Tactile Add Transaction (adapted from CRED's keypad).** A bottom-sheet keypad with a large amount display, a spring scale on each digit and a light `tick()` per press, with the category row above the keyboard. It replaces the centered dialog and keeps the violet accent on the confirm button only.
4. **Privacy mode switch in the header (adapted from Google Wallet's clarity).** A small shield badge next to the greeting shows On-device, Auto or Cloud. Tapping it opens a plain-language sheet listing what leaves the phone. Users see the privacy promise instead of having to find it in Settings.
5. **Glanceable Safe Spend (adapted from Linear's speed).** Make Safe Spend the first visible number on Home and in the widget, with a pull-down quick-add. Drop the staggered cascade on repeat visits so the app feels instant.

---

## 4. Prioritized Sprint Execution Plan

### Sprint 1: Critical Security, Privacy & Data Integrity

**ARCH-01: GitHub Actions CI pipeline**
- **Pillar & Priority:** Architecture | P0
- **Effort:** M
- **Dependencies:** None
- **Scope:**
  - Workflow on push and PR: JDK 17, Android SDK 35, Gradle cache.
  - Run `testPlayStoreDebugUnitTest testSideloadDebugUnitTest`, all `:core:*:test` tasks, and `lintPlayStoreDebug` with a `lint-baseline.xml`.
  - Run `assembleSideloadRelease` and upload the artifact.
- **Acceptance:**
  - CI is green on `main`.
  - A failing unit test turns the PR red.
  - New lint errors fail the build; existing issues are covered by the baseline.

**SEC-01: Real release signing**
- **Pillar & Priority:** Security | P0
- **Effort:** S
- **Dependencies:** ARCH-01
- **Scope:**
  - Add `signingConfigs.release` that reads env vars or `keystore.properties`, and gitignore the file.
  - Store the keystore as a base64 CI secret.
  - Document Play App Signing enrollment.
- **Acceptance:**
  - `apksigner verify --print-certs` on the release APK shows a non-debug certificate.
  - No keystore material is in git.

**PRIV-01: Honor On-Device Only end to end**
- **Pillar & Priority:** Privacy | P0
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - In `FinanceRepository` (~line 776), pass `""` for the key when the mode is `ON_DEVICE_ONLY`.
  - Make Auto mode on the assistant try Nano first, or reword its description.
  - Add a test that fails if `GeminiApiClient` is called in On-Device mode, for both ingestion and the assistant.
- **Acceptance:** The new test passes. Under On-Device mode, network logs show zero requests to `generativelanguage.googleapis.com`.

**PRIV-02: Notification package allowlist**
- **Pillar & Priority:** Privacy | P0
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Drop any package not in the payment, bank or Gmail sets inside `onNotificationPosted`, before launching a coroutine.
  - Add a "Monitored apps" list in Settings with user additions.
  - Remove the empty ongoing/foreground-service block.
- **Acceptance:**
  - A unit test shows a WhatsApp package containing "sent ₹500" returns false without calling `ingestMessage`.
  - Captures from allowlisted apps still work (existing tests pass).

**DATA-01: Stop the silent startup purge**
- **Pillar & Priority:** Architecture | P0
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Replace `deleteById` with a status change to IGNORED, or a soft-delete flag (needs a migration).
  - Gate the purge to run once per app version.
  - Log a count only, with no content.
- **Acceptance:** After a cold start, no rows are deleted. A test confirms that a REVIEW row is still recoverable after bootstrap.

**PLAT-01: Fix SMS flavor wiring**
- **Pillar & Priority:** Platform | P0
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Add `READ_SMS` to `src/sideload/AndroidManifest.xml`.
  - Hide SMS onboarding and the permission request when `!BuildConfig.SMS_INGESTION_ENABLED`.
  - Remove the SMS permissions from the Play-flavor request array.
- **Acceptance:**
  - On the sideload build, inbox import returns messages after the permission is granted.
  - The Play build never shows an SMS permission dialog.
  - The merged Play manifest contains no SMS permissions.

**SEC-02: Backup format v2 with a strong KDF**
- **Pillar & Priority:** Security | P1
- **Effort:** M
- **Dependencies:** ARCH-01
- **Scope:**
  - Format version 2 with the iteration count in the header, set to 600,000.
  - Keep v1 decryption.
  - Require a passphrase of at least 10 characters with a strength hint.
  - Run the KDF off the main thread with progress UI.
- **Acceptance:**
  - `BackupEncryptionTest` covers the v1 to v2 round-trip.
  - An existing v1 file still restores.
  - The UI stays responsive during derivation.

**SEC-03: Write-only credential fields**
- **Pillar & Priority:** Security | P1
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Replace the `emailAppPassword` and `aiApiKey` StateFlows with `isConfigured` flags and a masked suffix.
  - Remove the reveal toggle for saved values.
  - Keep the toggle only while typing a new value.
- **Acceptance:** No decrypted secret is reachable from any `MainViewModel` public property (verified by grep and test).

**SEC-04: Fail-closed secure prefs**
- **Pillar & Priority:** Security | P1
- **Effort:** S
- **Dependencies:** SEC-03
- **Scope:**
  - Return a sealed result type from encrypt and decrypt.
  - Never persist plaintext in production paths.
  - Show a "Credentials need re-entry" banner when decryption fails.
- **Acceptance:** A unit test with a forced cipher failure shows nothing persisted in plaintext and a user-visible error state.

**SEC-05: Screen-capture and lock-screen protection**
- **Pillar & Priority:** Security | P1
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - When the lock is enabled, call `setRecentsScreenshotEnabled(false)` on API 33+, with a `FLAG_SECURE` fallback below 33.
  - Set `setVisibility(VISIBILITY_PRIVATE)` and a redacted `setPublicVersion` on all three notification builders.
  - Switch the lock timer to `elapsedRealtime`.
- **Acceptance:**
  - With the lock on, the Recents thumbnail is blank.
  - On a secure lock screen, notifications show "Money Tracker · Daily recap ready" with no amounts.

**SEC-06: Log hygiene**
- **Pillar & Priority:** Security | P1
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Add the `-assumenosideeffects` rule for `Log` to `proguard-rules.pro`.
  - Remove sender, package and merchant names from log calls.
  - Narrow the broad keep rules: `ai.**`, `androidx.biometric.**`.
- **Acceptance:** `strings` on the release `classes.dex` shows no "IngestTxUseCase" log templates, and the app still runs (smoke test on CI emulator).

**SEC-07: Safe CSV export**
- **Pillar & Priority:** Security | P1
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Neutralize `= + - @ \t \r` at the start of text cells in `escapeCsvField`.
  - Delete `exportTransactionsToCsv` from `MoneyTrackerRoot` and route Export to the SAF exporter.
  - Narrow `file_paths.xml` to `images/`.
- **Acceptance:**
  - A test shows a merchant `=HYPERLINK(...)` exported as `'=HYPERLINK(...)`.
  - No `ACTION_SEND` with ledger text remains.

**PRIV-03: Cloud AI consent and redaction**
- **Pillar & Priority:** Privacy | P1
- **Effort:** M
- **Dependencies:** PRIV-01
- **Scope:**
  - Show a one-time consent sheet before the first cloud call that lists the data sent and the free-tier terms.
  - Write a redactor that masks digit runs of 4 or more, balances, phone numbers and UPI handles before `executeParseRequest` and the assistant prompts.
  - Store the consent flag, and revoking consent switches the mode to On-Device.
- **Acceptance:**
  - Without consent, no cloud request is made.
  - Redactor unit tests pass on 10 real SMS fixtures from `SmsParserTest`.

### Sprint 2: Performance & Platform Compliance

**PERF-01: Generate and ship the baseline profile, plus a startup benchmark**
- **Pillar & Priority:** Performance | P1
- **Effort:** M
- **Dependencies:** ARCH-01, DATA-01
- **Scope:**
  - Gradle Managed Device (API 34 ATD) in CI.
  - Teach the generator to dismiss `InitialSetupDialog` and to skip the lock.
  - Commit `baseline-prof.txt` and add `StartupBenchmark` (cold, `CompilationMode.Partial`).
- **Acceptance:**
  - The profile file exists in `src/main/generated`.
  - The benchmark reports TTID with the profile vs. without, and the CI artifact shows the comparison.

**PERF-02: Move bootstrap off the cold path**
- **Pillar & Priority:** Performance | P1
- **Effort:** M
- **Dependencies:** DATA-01
- **Scope:**
  - Run reconcile and dedupe in a `OneTimeWorkRequest` after first frame, or once per version or day.
  - Replace `getAllTransactions().filter` with a SQL `WHERE` clause.
- **Acceptance:**
  - `Application.onCreate` launches no database scan.
  - Startup trace shows no `getAllTransactions` during the first 2 seconds.

**PERF-03: Main-thread init cleanup**
- **Pillar & Priority:** Performance | P2
- **Effort:** M
- **Dependencies:** PERF-01
- **Scope:**
  - Make Keystore decrypts in `AiPreferences` and `EmailPreferences` lazy.
  - Enable StrictMode (disk and network) in debug.
  - Resolve the repository off the main thread.
- **Acceptance:**
  - No StrictMode disk violations on cold start in debug.
  - TTID improves or holds in the benchmark.

**PERF-04: Hoist state out of the root**
- **Pillar & Priority:** Performance | P2
- **Effort:** L
- **Dependencies:** ARCH-02
- **Scope:**
  - Move `collectAsStateWithLifecycle` calls into each screen, starting with Settings and AI state.
  - Remove the full `filteredTransactions` collection wherever paging covers the screen.
- **Acceptance:**
  - Fewer than 10 flows collected in `MoneyTrackerRoot`.
  - Layout Inspector shows the root not recomposing on AI status changes.

**PERF-05: Lazy list keys and notification work**
- **Pillar & Priority:** Performance | P2
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Add `key` and `contentType` at `HomeScreen.kt:297` and any other unkeyed `items()` calls.
  - Debounce widget updates to 2 seconds.
  - Remove the per-notification `deduplicateTransactions()` call in favor of the batched one.
- **Acceptance:** Every `items()` call has a key, and widget updates are coalesced (unit test on the debouncer).

**PLAT-02: Splash, window theme and system bars**
- **Pillar & Priority:** Platform | P1
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Add `core-splashscreen` with a violet icon on a solid background.
  - Remove the transparent `windowBackground` and the hard-coded light status bar.
  - Call `enableEdgeToEdge(SystemBarStyle.auto(...))` keyed to `themeMode`.
- **Acceptance:**
  - Cold start on API 26 and API 34 shows a branded splash.
  - Dark in-app theme gets light status-bar icons.

**PLAT-03: Remove dead platform code**
- **Pillar & Priority:** Platform | P2
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Decide whether to register or delete `BalanceWidgetProvider` and its XML. Move `EXTRA_OPEN_ADD_TRANSACTION` to a shared constants file.
  - Delete `BootReceiver` and the `RECEIVE_BOOT_COMPLETED` permission.
- **Acceptance:**
  - The merged manifest has no unused receivers.
  - Widgets and daily insights still work after a reboot (manual check on an emulator).

**PLAT-04: Dependency upgrade wave and targetSdk 36 readiness**
- **Pillar & Priority:** Platform | P1
- **Effort:** L
- **Dependencies:** ARCH-01
- **Scope:**
  - Update Gradle, AGP, Kotlin, KSP, Compose BOM, Room, biometric (stable), lifecycle and WorkManager.
  - Add a Renovate config.
  - Build a targetSdk 36 branch and fix the behavior changes it surfaces.
- **Acceptance:**
  - CI is green on the latest stable versions.
  - Renovate opens grouped PRs.
  - The targetSdk 36 build passes the smoke test.

**PLAT-05: AICore safety and 16 KB check**
- **Pillar & Priority:** Platform | P2
- **Effort:** S
- **Dependencies:** ARCH-01
- **Scope:**
  - Audit every AICore call site for the SDK guard and `runCatching`.
  - CI step: `zipalign -c -P 16 -v 4` on the release APK, and list any `.so` files.
- **Acceptance:**
  - An API 28 emulator smoke test survives AI settings and ingestion.
  - The 16 KB check passes or reports no native libraries.

### Sprint 3: High-Impact UX & Expressive Modernization

**UX-01: Contrast guardrail for all accents**
- **Pillar & Priority:** UX | P1
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Add a WCAG contrast helper.
  - Assert at least 4.5:1 for every `primary/onPrimary`, `surface/onSurface` and container pair across all ten schemes.
  - Fix the failures, starting with dark Violet `onPrimary` (for example, a deeper ink or white).
- **Acceptance:** The test passes for all schemes, and the visual identity is unchanged at a glance.

**UX-02: "Needs a look" review inbox**
- **Pillar & Priority:** UX | P1
- **Effort:** M
- **Dependencies:** DATA-01
- **Scope:**
  - Home chip with a count, and a swipe-card stack (Keep / Dismiss / Edit) showing the proof snippet.
  - Haptics on swipe.
  - Dismissed items become IGNORED, never deleted.
- **Acceptance:**
  - REVIEW items are reachable within 1 tap from Home.
  - Dismiss is undoable through a snackbar.
  - TalkBack offers custom actions for Keep and Dismiss.

**UX-03: Proof-first transaction detail sheet**
- **Pillar & Priority:** UX | P2
- **Effort:** M
- **Dependencies:** None
- **Scope:**
  - A `ModalBottomSheet` with the brand avatar, amount, category and a Source block (channel, snippet, time).
  - "Apply category to all from merchant."
- **Acceptance:**
  - The sheet opens from Transactions and Home rows.
  - Predictive back animates it closed.
  - The bulk re-categorize is covered by a unit test.

**UX-04: Bottom-sheet keypad for Add Transaction**
- **Pillar & Priority:** UX | P2
- **Effort:** L
- **Dependencies:** UX-03
- **Scope:**
  - Replace the Add/Edit dialog with a sheet: large amount display, spring digit animation, `tick()` haptics, category row and account picker.
  - Keep the existing `isAddTransactionOpen` back handling.
- **Acceptance:**
  - Logging a manual expense takes 3 taps or fewer after the amount.
  - Works at 200% font scale.
  - No dropped frames in the CI macrobenchmark scroll and open test.

**UX-05: Privacy mode badge and onboarding**
- **Pillar & Priority:** UX | P2
- **Effort:** M
- **Dependencies:** PRIV-01, PRIV-03
- **Scope:**
  - Shield badge by the greeting.
  - Convert `InitialSetupDialog` into a 3-step flow: channels → privacy mode → primary bank.
- **Acceptance:**
  - A new user picks a privacy mode before the first capture.
  - The badge reflects the current mode and opens the explainer sheet.

### Sprint 4: Micro-Interactions, Accessibility & Tech Debt

**A11Y-01: TalkBack semantics pass**
- **Pillar & Priority:** Accessibility | P1
- **Effort:** M
- **Dependencies:** None
- **Scope:**
  - Bottom bar: `Role.Tab`, `selected` state, 48dp targets.
  - `mergeDescendants` on transaction and account cards with a spoken summary such as "Swiggy, debit ₹349, Food, today 8:10 PM".
  - Chart `contentDescription` summaries.
  - Review the 89 null descriptions.
- **Acceptance:** Accessibility Scanner shows zero touch-target or label issues on Home, Transactions and Settings, and a TalkBack walkthrough reads every amount once.

**A11Y-02: Type scale and font scaling**
- **Pillar & Priority:** Accessibility | P2
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Set bodyMedium to 14sp and labelSmall to at least 11sp.
  - Remove the 18 hard-coded `fontSize` values.
  - Make fixed-height containers grow with text.
- **Acceptance:** No clipped text at 200% scale on Home, the bottom bar or cards (screenshot review).

**UX-06: Motion respect and no replay**
- **Pillar & Priority:** UX | P3
- **Effort:** S
- **Dependencies:** None
- **Scope:**
  - Make `MotionReveal` play once per session per screen.
  - Skip it when `ANIMATOR_DURATION_SCALE == 0`.
- **Acceptance:**
  - Switching tabs back to Settings shows content instantly.
  - With "Remove animations" on, there is no stagger.

**ARCH-02: Single DI path**
- **Pillar & Priority:** Architecture | P2
- **Effort:** M
- **Dependencies:** ARCH-01
- **Scope:**
  - Use `koinViewModel()` in `MainActivity`.
  - Migrate `AppContainer` callers (SmsReceiver, listener, workers) to Koin `get()`, then delete `AppContainer` and the triple fallback in the workers.
- **Acceptance:** `AppContainer.kt` is deleted, and all tests plus the CI emulator smoke test pass.

**ARCH-03: Incremental feature split**
- **Pillar & Priority:** Architecture | P3
- **Effort:** L (spread out)
- **Dependencies:** ARCH-02
- **Scope:**
  - Extract `SettingsViewModel` and `AssistantViewModel`.
  - Split `Dialogs.kt` into per-feature files as each is touched.
- **Acceptance:** `MainViewModel` is under 500 lines and `Dialogs.kt` under 1,000, with no behavior change (tests green).

**ARCH-04: Money precision spike**
- **Pillar & Priority:** Architecture | P2
- **Effort:** M
- **Dependencies:** ARCH-01
- **Scope:**
  - A property test that sums 10,000 random paise amounts as `Double` vs `Long` and measures drift in `ReconcileLedgerUseCase`.
  - Write up the decision: either migrate to `amountPaise: Long` (Room migration 13→14) or round at write and aggregation boundaries.
- **Acceptance:** A written decision with measured drift. If migrating, a migration test in `MigrationTest.kt`.

**ARCH-05: Dead code sweep**
- **Pillar & Priority:** Architecture | P3
- **Effort:** S
- **Dependencies:** PLAT-03
- **Scope:**
  - Delete the one-line "relocated" stubs and their tests in `app/`.
  - Delete the stale `app/schemas`.
  - Remove `navigation-compose` if BudgetHistory moves into the pager, or keep it intentionally.
- **Acceptance:** The build is green and `app/src` has no "// Relocated to" files.

**PRIV-04: Raw message retention**
- **Pillar & Priority:** Privacy | P3
- **Effort:** M
- **Dependencies:** UX-03
- **Scope:**
  - A setting "Keep original messages": Forever / 90 days / Proof only.
  - A worker that nulls `smsBody` but keeps the proof snippet, and rebuilds FTS.
- **Acceptance:**
  - After the retention window, `smsBody` is null and the proof snippet is kept.
  - Search still finds transactions by merchant.

---

## Suggested starting point

Start with **ARCH-01 (CI)**, since the dev machine can't build and every other ticket needs CI for verification. **PRIV-01** and **PLAT-01** are small enough to do alongside it.
