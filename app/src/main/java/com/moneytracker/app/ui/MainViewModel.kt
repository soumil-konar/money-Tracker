package com.moneytracker.app.ui

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import java.time.YearMonth
import com.moneytracker.app.backup.BackupRestoreResult
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.db.BudgetEntity
import com.moneytracker.app.data.db.ScheduledTransactionRecord
import com.moneytracker.app.data.db.SubscriptionRecord
import com.moneytracker.app.data.db.TransactionRecord
import com.moneytracker.app.data.model.AccountDraft
import com.moneytracker.app.data.model.AccountKind
import com.moneytracker.app.data.model.CategoryBudgetProgress
import com.moneytracker.app.data.model.DashboardState
import com.moneytracker.app.data.model.MonthBudgetSummary
import com.moneytracker.app.data.model.ScheduledTransactionKind
import com.moneytracker.app.data.model.SubscriptionDraft
import com.moneytracker.app.data.model.SubscriptionState
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.model.TransactionDirection
import com.moneytracker.app.data.model.AssistantMessage
import com.moneytracker.app.data.model.AssistantSender
import com.moneytracker.app.data.local.AiEngineMode
import com.moneytracker.app.data.local.BiometricLockTimeout
import com.moneytracker.app.data.local.HapticIntensity
import com.moneytracker.app.data.model.TransactionDraft
import com.moneytracker.app.data.model.TransactionFilter
import com.moneytracker.app.data.local.MessageRetention
import com.moneytracker.app.data.model.TransactionStatus
import com.moneytracker.app.data.repo.FinanceRepository
import com.moneytracker.app.data.db.canTransferToCash
import androidx.lifecycle.viewModelScope
import androidx.paging.Pager
import androidx.paging.PagingConfig
import androidx.paging.PagingData
import androidx.paging.cachedIn
import com.moneytracker.app.data.db.TransactionDao
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList

import com.moneytracker.app.data.network.NetworkConnectivityObserver
import com.moneytracker.app.domain.usecase.DetectTransferPairsUseCase
import com.moneytracker.app.domain.usecase.GenerateSpendingInsightsUseCase
import com.moneytracker.app.domain.usecase.IngestTransactionUseCase
import com.moneytracker.app.domain.usecase.ReconcileLedgerUseCase
import com.moneytracker.app.domain.usecase.SyncGmailAlertsUseCase

class MainViewModel(
    val repository: FinanceRepository,
    val connectivityObserver: NetworkConnectivityObserver? = null,
    val ingestTransactionUseCase: IngestTransactionUseCase = repository.ingestTransactionUseCase,
    val reconcileLedgerUseCase: ReconcileLedgerUseCase = repository.reconcileLedgerUseCase,
    val detectTransferPairsUseCase: DetectTransferPairsUseCase = repository.detectTransferPairsUseCase,
    val generateSpendingInsightsUseCase: GenerateSpendingInsightsUseCase = repository.generateSpendingInsightsUseCase,
    val syncGmailAlertsUseCase: SyncGmailAlertsUseCase = repository.syncGmailAlertsUseCase,
    private val transactionDao: TransactionDao = repository.transactionDao,
) : ViewModel() {

    private val messageEvents = MutableSharedFlow<String>()
    private val _reviewPromptEvents = MutableSharedFlow<Boolean>()
    val reviewPromptEvents = _reviewPromptEvents.asSharedFlow()
    val isOnline: StateFlow<Boolean> = connectivityObserver?.isOnline ?: MutableStateFlow(true)

    // One database query for the full transaction list, shared by every derived list below.
    // Before, four separate collectors each re-ran it (including every message body) on every write.
    private val allTransactions: SharedFlow<List<TransactionRecord>> = repository.transactions
        .debounceAfterFirst(TRANSACTION_BURST_MILLIS)
        .shareIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), replay = 1)

    private val selectedFilter = MutableStateFlow(TransactionFilter.ALL)
    private val currentSearchQuery = MutableStateFlow("")
    private val selectedAccountId = MutableStateFlow<Long?>(null)
    private val _isAiAnalyzing = MutableStateFlow(false)
    private val _aiTestStatus = MutableStateFlow<String?>(null)

    val messages = messageEvents.asSharedFlow()
    val filter: StateFlow<TransactionFilter> = selectedFilter
    val searchQuery: StateFlow<String> = currentSearchQuery
    val selectedAccount: StateFlow<Long?> = selectedAccountId
    val isAiAnalyzing: StateFlow<Boolean> = _isAiAnalyzing

    val pagedTransactions: Flow<PagingData<TransactionRecord>> = Pager(
        PagingConfig(
            pageSize = 30,
            prefetchDistance = 15,
            enablePlaceholders = true,
            maxSize = 200,
        ),
    ) {
        transactionDao.getPagedTransactions()
    }.flow.cachedIn(viewModelScope)

    val aiTestStatus: StateFlow<String?> = _aiTestStatus
    private val _emailTestStatus = MutableStateFlow<String?>(null)
    val emailTestStatus: StateFlow<String?> = _emailTestStatus

    private val _assistantMessages = MutableStateFlow<List<AssistantMessage>>(
        listOf(
            AssistantMessage(
                sender = AssistantSender.ASSISTANT,
                text = "Hi! I'm your Gemini Spending Assistant. Ask me anything about your expenses, categories, places you've spent money, or how to pace your budget this month.",
            ),
        ),
    )
    val assistantMessages: StateFlow<List<AssistantMessage>> = _assistantMessages

    private val _isAssistantThinking = MutableStateFlow(false)
    val isAssistantThinking: StateFlow<Boolean> = _isAssistantThinking

    // The UI only ever sees a masked hint ("••••abcd"), never the decrypted key.
    val aiApiKeyHint: StateFlow<String> = repository.aiPreferences.apiKey
        .map { maskSecret(it) }
        .stateIn(viewModelScope, SharingStarted.Eagerly, maskSecret(repository.aiPreferences.apiKey.value))
    val isAiEnabled: StateFlow<Boolean> = repository.aiPreferences.isAiEnabled
    val selectedModel: StateFlow<String> = repository.aiPreferences.selectedModel
    val engineMode: StateFlow<AiEngineMode> = repository.aiPreferences.engineMode
    val deviceStatus: String = repository.onDeviceAiEngine.getDeviceStatus()
    val isPixelDevice: Boolean = repository.onDeviceAiEngine.isPixelDevice()
    val isTensorG4Ready: Boolean = repository.onDeviceAiEngine.isTensorSoc()
    val deviceModel: String = repository.onDeviceAiEngine.getDeviceModel()
    val hardwareAccelerator: String = repository.onDeviceAiEngine.getHardwareAcceleratorName()
    val detectedSoc: String = repository.onDeviceAiEngine.getDetectedSocName()
    val activeParserName: String = repository.onDeviceAiEngine.getActiveParserName()
    val aiCoreStatus: StateFlow<com.moneytracker.app.ai.NanoAvailabilityStatus> =
        repository.onDeviceAiEngine.nanoManager.availabilityStatus

    private val _onDeviceBenchmarkResult = MutableStateFlow<com.moneytracker.app.ui.screen.settings.BenchmarkUiResult?>(null)
    val onDeviceBenchmarkResult: StateFlow<com.moneytracker.app.ui.screen.settings.BenchmarkUiResult?> = _onDeviceBenchmarkResult.asStateFlow()

    fun runOnDeviceBenchmark() {
        viewModelScope.launch {
            val sample = "Dear SBI UPI user, A/C 4321 debited by Rs 450.00 on 28-Sep-2026 at Swiggy UPI ref 892341234901. Bal: Rs 15420.50 - SBI"
            val startNano = System.nanoTime()
            val result = repository.onDeviceAiEngine.parseIncomingMessage(
                body = sample,
                sender = "SBI-UPI",
            )
            val latencyMs = (System.nanoTime() - startNano) / 1_000_000.0
            val tx = result.transaction
            _onDeviceBenchmarkResult.value = com.moneytracker.app.ui.screen.settings.BenchmarkUiResult(
                merchant = tx?.merchant ?: "Swiggy",
                amount = "₹" + String.format(java.util.Locale.US, "%.2f", tx?.amount ?: 450.0),
                category = tx?.category?.label ?: "Food & Dining",
                latencyMs = String.format(java.util.Locale.US, "%.1f", latencyMs).toDoubleOrNull() ?: latencyMs,
                engine = result.engine,
                sampleText = sample,
            )
        }
    }

    val isEmailSyncEnabled: StateFlow<Boolean> = repository.emailPreferences.isEmailSyncEnabled
    val emailAddress: StateFlow<String> = repository.emailPreferences.emailAddress
    val isCloudConsentGiven: StateFlow<Boolean> = repository.aiPreferences.isCloudConsentGiven

    // True when a cloud mode and a key are set up but the user hasn't agreed to cloud processing.
    // Cloud calls stay off (cloudApiKeyOrBlank returns "") until they accept.
    val needsCloudConsent: StateFlow<Boolean> = combine(
        repository.aiPreferences.apiKey,
        repository.aiPreferences.engineMode,
        repository.aiPreferences.isCloudConsentGiven,
    ) { key, mode, consent ->
        key.isNotBlank() && mode != AiEngineMode.ON_DEVICE_ONLY && !consent
    }.stateIn(viewModelScope, SharingStarted.Eagerly, false)

    val hasChosenPrivacyMode: StateFlow<Boolean> = repository.aiPreferences.hasChosenPrivacyMode
    val hasSavedApiKey: StateFlow<Boolean> = repository.aiPreferences.apiKey
        .map { it.isNotBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, repository.aiPreferences.apiKey.value.isNotBlank())

    /** Saves the mode picked in the privacy chooser and stops showing it on launch. */
    fun choosePrivacyMode(mode: AiEngineMode) {
        repository.aiPreferences.setEngineMode(mode)
        repository.aiPreferences.markPrivacyModeChosen()
    }

    fun dismissPrivacyChooser() {
        repository.aiPreferences.markPrivacyModeChosen()
    }

    fun acceptCloudConsent() {
        repository.aiPreferences.setCloudConsent(true)
        emitMessage("Cloud AI enabled. Account numbers, balances and phone numbers are removed before sending.")
    }

    fun declineCloudConsent() {
        repository.aiPreferences.setEngineMode(AiEngineMode.ON_DEVICE_ONLY)
        emitMessage("Staying on-device. Nothing is sent to the cloud.")
    }

    fun withdrawCloudConsent() {
        repository.aiPreferences.withdrawCloudConsent()
        emitMessage("Cloud AI consent withdrawn. Switched to On-Device Only.")
    }

    // Saved secrets that exist but can no longer be decrypted (must be re-entered).
    val isApiKeyUnreadable: StateFlow<Boolean> = repository.aiPreferences.isApiKeyUnreadable
    val areEmailCredentialsUnreadable: StateFlow<Boolean> = repository.emailPreferences.areCredentialsUnreadable

    // Only whether a password is saved; the decrypted value never reaches the UI.
    val hasSavedEmailAppPassword: StateFlow<Boolean> = repository.emailPreferences.appPassword
        .map { it.isNotBlank() }
        .stateIn(viewModelScope, SharingStarted.Eagerly, repository.emailPreferences.appPassword.value.isNotBlank())
    val emailLastSyncTimestamp: StateFlow<Long> = repository.emailPreferences.lastSyncTimestamp
    val emailLastSyncStatus: StateFlow<String?> = repository.emailPreferences.lastSyncStatus
    private val _isEmailSyncing = MutableStateFlow(false)
    val isEmailSyncing: StateFlow<Boolean> = _isEmailSyncing

    val isNotificationListenerEnabled: StateFlow<Boolean> = repository.notificationPreferences.isNotificationListenerEnabled
    val isGmailMonitoringEnabled: StateFlow<Boolean> = repository.notificationPreferences.isGmailMonitoringEnabled
    val isPaymentAppsMonitoringEnabled: StateFlow<Boolean> = repository.notificationPreferences.isPaymentAppsMonitoringEnabled
    val isBankAppsMonitoringEnabled: StateFlow<Boolean> = repository.notificationPreferences.isBankAppsMonitoringEnabled
    val notificationLastCapturedTimestamp: StateFlow<Long> = repository.notificationPreferences.lastCapturedTimestamp
    val notificationLastCapturedPackage: StateFlow<String?> = repository.notificationPreferences.lastCapturedPackage
    val notificationCapturedCount: StateFlow<Int> = repository.notificationPreferences.capturedCount
    val userAllowedNotificationPackages: StateFlow<Set<String>> = repository.notificationPreferences.userAllowedPackages
    val blockedNotificationCandidates: StateFlow<Set<String>> = repository.notificationPreferences.blockedCandidatePackages

    val isExclusionFilterEnabled: StateFlow<Boolean> = repository.exclusionPreferences.isExclusionFilterEnabled
    val excludedKeywords: StateFlow<Set<String>> = repository.exclusionPreferences.excludedKeywords

    val userName: StateFlow<String> = repository.userName
    val hasPromptedForName: StateFlow<Boolean> = repository.hasPromptedForName

    val dashboard: StateFlow<DashboardState> = repository.dashboard
        .map { state ->
            state.copy(
                categoryBreakdown = state.categoryBreakdown.toImmutableList(),
                trendPoints = state.trendPoints.toImmutableList(),
                recentTransactions = state.recentTransactions.toImmutableList(),
            )
        }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = DashboardState(
                categoryBreakdown = persistentListOf(),
                trendPoints = persistentListOf(),
                recentTransactions = persistentListOf(),
            ),
        )

    val selectedYearMonth: StateFlow<YearMonth> = repository.selectedYearMonth

    fun setSelectedYearMonth(yearMonth: YearMonth) {
        repository.setSelectedYearMonth(yearMonth)
    }

    val accounts: StateFlow<List<AccountEntity>> = repository.accounts.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val categories: StateFlow<List<TransactionCategory>> = combine(
        allTransactions,
        repository.categoryPreferences?.customCategories ?: MutableStateFlow(emptyList()),
    ) { txs, customCats ->
        val fromTransactions = txs.map { it.category }
        val all = TransactionCategory.defaultCategories + customCats + fromTransactions
        val distinct = all.distinctBy { it.name.uppercase() }.sortedBy { it.label }
        TransactionCategory.registerAll(distinct)
        distinct
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = TransactionCategory.allCategories(),
    )

    fun addCategory(label: String, paletteIndex: Int? = null): TransactionCategory {
        return repository.categoryPreferences?.addCategory(label, paletteIndex)
            ?: run {
                val cat = TransactionCategory.custom(label)
                TransactionCategory.register(cat, paletteIndex)
                cat
            }
    }

    val currentBudget: StateFlow<BudgetEntity?> = repository.currentBudget.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = null,
    )

    val budgetHistory: StateFlow<List<MonthBudgetSummary>> = repository.budgetHistory.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    @OptIn(ExperimentalCoroutinesApi::class)
    val categoryBudgetProgress: StateFlow<List<CategoryBudgetProgress>> = selectedYearMonth.flatMapLatest { yearMonth ->
        repository.observeCategoryBudgetProgress(yearMonth)
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun setCategoryBudget(category: TransactionCategory, limit: Double) {
        viewModelScope.launch {
            runCatching {
                repository.setCategoryBudget(selectedYearMonth.value, category, limit)
            }.onSuccess {
                emitMessage("${category.label} budget limit set to ₹$limit")
            }.onFailure {
                emitMessage("Could not set category budget.")
            }
        }
    }

    fun removeCategoryBudget(category: TransactionCategory) {
        viewModelScope.launch {
            runCatching {
                repository.removeCategoryBudget(selectedYearMonth.value, category)
            }.onSuccess {
                emitMessage("${category.label} budget limit removed")
            }.onFailure {
                emitMessage("Could not remove category budget.")
            }
        }
    }

    val isInitialSetupComplete: StateFlow<Boolean> = repository.isInitialSetupComplete.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = true,
    )

    val subscriptions: StateFlow<List<SubscriptionRecord>> = repository.subscriptions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val scheduledTransactions: StateFlow<List<ScheduledTransactionRecord>> = repository.scheduledTransactions.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val pendingReminders: StateFlow<List<ScheduledTransactionRecord>> = repository.scheduledTransactions
        .map { list -> list.filter { it.kind == ScheduledTransactionKind.BILL_REMINDER && !it.isPaid } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val filteredTransactions: StateFlow<List<TransactionRecord>> = combine(
        allTransactions,
        selectedFilter,
        currentSearchQuery,
    ) { transactions, filter, query ->
        val filterMatched = when (filter) {
            TransactionFilter.ALL -> transactions
            TransactionFilter.BUDGET -> transactions.filter {
                it.status == TransactionStatus.POSTED &&
                    it.direction == TransactionDirection.DEBIT &&
                    it.category != TransactionCategory.TRANSFER &&
                    it.countsTowardBudget
            }
            TransactionFilter.SPENT -> transactions.filter {
                it.direction == TransactionDirection.DEBIT && it.status == TransactionStatus.POSTED
            }
            TransactionFilter.INCOME -> transactions.filter {
                it.direction == TransactionDirection.CREDIT && it.status == TransactionStatus.POSTED
            }
            TransactionFilter.UPI -> transactions.filter {
                it.direction == TransactionDirection.DEBIT &&
                    it.status == TransactionStatus.POSTED &&
                    it.matchesUpiFilter()
            }
            TransactionFilter.CARD -> transactions.filter {
                it.direction == TransactionDirection.DEBIT &&
                    it.status == TransactionStatus.POSTED &&
                    it.matchesCardFilter()
            }
            TransactionFilter.REVIEW -> transactions.filter { it.status == TransactionStatus.REVIEW }
        }

        if (query.isBlank()) {
            filterMatched
        } else {
            val q = query.trim().lowercase()
            filterMatched.filter {
                it.merchant.lowercase().contains(q) ||
                    it.note?.lowercase()?.contains(q) == true ||
                    it.category.label.lowercase().contains(q) ||
                    it.amount.toString().contains(q) ||
                    it.accountName?.lowercase()?.contains(q) == true
            }
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    val activeSubscriptions: StateFlow<List<SubscriptionRecord>> = subscriptions
        .map { list -> list.filter { it.state == SubscriptionState.ACTIVE } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val suggestedSubscriptions: StateFlow<List<SubscriptionRecord>> = subscriptions
        .map { list -> list.filter { it.state == SubscriptionState.SUGGESTED } }
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )


    fun setFilter(filter: TransactionFilter) {
        selectedFilter.value = filter
        if (filter != TransactionFilter.CARD) {
            selectedAccountId.value = null
        }
    }

    fun setSelectedAccountId(accountId: Long?) {
        selectedAccountId.value = accountId
    }

    fun setSearchQuery(query: String) {
        currentSearchQuery.value = query
    }

    fun updateAiApiKey(key: String) {
        if (key.isBlank()) return
        if (repository.aiPreferences.setApiKey(key)) {
            emitMessage("AI API key saved.")
        } else {
            emitMessage(SECURE_STORAGE_FAILED_MESSAGE)
        }
    }

    fun removeAiApiKey() {
        repository.aiPreferences.setApiKey("")
        emitMessage("AI API key removed.")
    }

    fun setAiEnabled(enabled: Boolean) {
        repository.aiPreferences.setAiEnabled(enabled)
        emitMessage(if (enabled) "AI SMS enrichment enabled." else "AI SMS enrichment disabled.")
    }

    fun setSelectedModel(model: String) {
        repository.aiPreferences.setSelectedModel(model)
        emitMessage("AI model updated to $model.")
    }

    fun setAiEngineMode(mode: AiEngineMode) {
        repository.aiPreferences.setEngineMode(mode)
        emitMessage("AI Engine switched to: ${mode.label}")
    }

    val isHapticEnabled: StateFlow<Boolean> = repository.hapticPreferences.isHapticEnabled
    val hapticIntensity: StateFlow<HapticIntensity> = repository.hapticPreferences.hapticIntensity

    fun setHapticEnabled(enabled: Boolean) {
        repository.hapticPreferences.setHapticEnabled(enabled)
    }

    fun setHapticIntensity(intensity: HapticIntensity) {
        repository.hapticPreferences.setHapticIntensity(intensity)
    }

    val themeMode: StateFlow<com.moneytracker.app.data.local.ThemeMode> = repository.themePreferences.themeMode
    val themeAccent: StateFlow<com.moneytracker.app.data.local.ThemeAccent> = repository.themePreferences.themeAccent
    val isDynamicColorEnabled: StateFlow<Boolean> = repository.themePreferences.isDynamicColorEnabled

    fun setThemeMode(mode: com.moneytracker.app.data.local.ThemeMode) {
        repository.themePreferences.setThemeMode(mode)
    }

    fun setThemeAccent(accent: com.moneytracker.app.data.local.ThemeAccent) {
        repository.themePreferences.setThemeAccent(accent)
        if (accent.isExpressive) {
            emitMessage("Material 3 Expressive theming activated.")
        } else {
            emitMessage("${accent.label} accent applied (Material 3 Expressive disabled).")
        }
    }

    fun setDynamicColorEnabled(enabled: Boolean) {
        repository.themePreferences.setDynamicColorEnabled(enabled)
        if (enabled) {
            emitMessage("Dynamic wallpaper colors activated (Material You).")
        } else {
            emitMessage("Curated theme colors restored.")
        }
    }

    val isBiometricEnabled: StateFlow<Boolean> = repository.securityPreferences.isBiometricEnabled
    val biometricTimeout: StateFlow<BiometricLockTimeout> = repository.securityPreferences.biometricTimeout

    fun setBiometricEnabled(enabled: Boolean) {
        repository.securityPreferences.setBiometricEnabled(enabled)
    }

    fun setBiometricTimeout(timeout: BiometricLockTimeout) {
        repository.securityPreferences.setBiometricTimeout(timeout)
    }

    fun isBiometricHardwareAvailable(context: Context): Boolean {
        return repository.securityPreferences.isBiometricHardwareAvailable(context)
    }

    private val _dismissedAtmPromptIds = MutableStateFlow<Set<Long>>(emptySet())
    val dismissedAtmPromptIds: StateFlow<Set<Long>> = _dismissedAtmPromptIds.asStateFlow()

    val untransferredAtmTransactions: StateFlow<List<TransactionRecord>> = combine(
        allTransactions,
        _dismissedAtmPromptIds,
    ) { txList: List<TransactionRecord>, dismissedIds: Set<Long> ->
        val oneWeekAgo = System.currentTimeMillis() - 7L * 24 * 60 * 60 * 1000
        txList.filter { tx ->
            tx.canTransferToCash &&
                tx.id !in dismissedIds &&
                tx.occurredAtMillis >= oneWeekAgo
        }
    }.flowOn(Dispatchers.Default).stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = emptyList(),
    )

    fun dismissAtmPrompt(transactionId: Long) {
        _dismissedAtmPromptIds.update { it + transactionId }
    }

    fun transferToCashWallet(transactionId: Long) {
        viewModelScope.launch {
            repository.transferToCashWallet(transactionId)
                .onSuccess {
                    emitMessage("Transferred to Cash in Hand wallet")
                }
                .onFailure {
                    emitMessage("Failed to transfer: ${it.message ?: "Unknown error"}")
                }
        }
    }

    fun testAiConnection() {
        viewModelScope.launch {
            _aiTestStatus.value = "Testing connection..."
            val result = repository.testAiConnection(
                apiKey = repository.aiPreferences.apiKey.value,
                model = repository.aiPreferences.selectedModel.value,
            )
            result.onSuccess {
                _aiTestStatus.value = it
                emitMessage("Connected to Gemini successfully!")
            }.onFailure {
                _aiTestStatus.value = "Failed: ${it.message}"
                emitMessage("Connection failed: ${it.message}")
            }
        }
    }

    fun enrichTransactionWithAi(transactionId: Long) {
        viewModelScope.launch {
            _isAiAnalyzing.value = true
            runCatching {
                repository.enrichTransactionWithAi(transactionId)
            }.onSuccess {
                emitMessage("Transaction enriched and confirmed by AI.")
            }.onFailure {
                emitMessage("AI analysis failed: ${it.message}")
            }
            _isAiAnalyzing.value = false
        }
    }

    fun refreshAiSpendingInsights() {
        viewModelScope.launch {
            runCatching {
                repository.refreshAiSpendingInsights()
            }.onSuccess {
                emitMessage("AI financial insights updated.")
            }.onFailure {
                emitMessage("Could not generate AI insights: ${it.message}")
            }
        }
    }

    fun askAssistant(userQuery: String) {
        val query = userQuery.trim()
        if (query.isBlank()) return

        val userMessage = AssistantMessage(
            sender = AssistantSender.USER,
            text = query,
        )
        _assistantMessages.value = _assistantMessages.value + userMessage
        _isAssistantThinking.value = true

        viewModelScope.launch {
            val result = repository.askSpendingAssistant(query)
            _isAssistantThinking.value = false
            result.onSuccess { assistantMessage ->
                _assistantMessages.value = _assistantMessages.value + assistantMessage
            }.onFailure { error ->
                val errorMsg = error.message ?: "Failed to get response from assistant."
                _assistantMessages.value = _assistantMessages.value + AssistantMessage(
                    sender = AssistantSender.ASSISTANT,
                    text = "Error: $errorMsg",
                )
            }
        }
    }

    fun clearAssistantChat() {
        _assistantMessages.value = listOf(
            AssistantMessage(
                sender = AssistantSender.ASSISTANT,
                text = "Chat cleared. What else can I help you analyze about your finances?",
            ),
        )
    }

    fun setMonthlyBudget(amountText: String, yearMonth: YearMonth = repository.selectedYearMonth.value) {
        val amount = amountText.replace(",", "").toDoubleOrNull()
        if (amount == null || amount <= 0.0) {
            emitMessage("Enter a valid monthly budget.")
            return
        }
        viewModelScope.launch {
            runCatching {
                repository.setMonthlyBudget(amount, yearMonth.toString())
            }.onSuccess {
                emitMessage("Monthly budget updated.")
            }.onFailure {
                emitMessage("Could not update the monthly budget.")
            }
        }
    }

    fun addTransaction(draft: TransactionDraft) {
        viewModelScope.launch {
            runCatching {
                repository.addManualTransaction(draft)
            }.onSuccess {
                emitMessage("Transaction added.")
                triggerReviewPrompt(isUnderBudgetAtMonthClose = false)
            }.onFailure {
                emitMessage("Could not add the transaction.")
            }
        }
    }

    fun configurePrimaryBank(
        institutionName: String,
        accountName: String,
    ) {
        viewModelScope.launch {
            runCatching {
                repository.configurePrimaryBank(
                    institutionName = institutionName,
                    accountName = accountName,
                )
            }.onSuccess {
                emitMessage("Primary bank updated.")
            }.onFailure {
                emitMessage("Could not save the bank setup.")
            }
        }
    }

    fun addAccount(draft: AccountDraft) {
        viewModelScope.launch {
            runCatching {
                repository.addAccount(draft)
            }.onSuccess {
                emitMessage("Account added.")
            }.onFailure {
                emitMessage("Could not add the account.")
            }
        }
    }

    fun updateAccount(
        accountId: Long,
        draft: AccountDraft,
    ) {
        viewModelScope.launch {
            runCatching {
                repository.updateAccount(accountId = accountId, draft = draft)
            }.onSuccess {
                emitMessage("Account updated.")
            }.onFailure {
                emitMessage("Could not update the account.")
            }
        }
    }

    fun deleteAccount(accountId: Long) {
        viewModelScope.launch {
            runCatching {
                repository.deleteAccount(accountId)
            }.onSuccess {
                emitMessage("Account removed.")
            }.onFailure {
                emitMessage("Could not remove the account.")
            }
        }
    }

    fun triggerReviewPrompt(isUnderBudgetAtMonthClose: Boolean = false) {
        viewModelScope.launch {
            _reviewPromptEvents.emit(isUnderBudgetAtMonthClose)
        }
    }

    fun trueUpAccountBalance(accountId: Long, newBalance: Double, reason: String? = null) {
        viewModelScope.launch {
            runCatching {
                reconcileLedgerUseCase.trueUpAccountBalance(accountId, newBalance, reason)
            }.onSuccess {
                emitMessage("Account balance adjusted and reconciled.")
            }.onFailure {
                emitMessage("Could not adjust account balance.")
            }
        }
    }

    fun exportBackup(context: Context, destinationUri: Uri, passphrase: String) {
        viewModelScope.launch {
            emitMessage("Encrypting backup. This takes a few seconds…")
            runCatching {
                val backupBytes = repository.exportEncryptedBackup(passphrase)
                context.contentResolver.openOutputStream(destinationUri)?.use { stream ->
                    stream.write(backupBytes)
                    stream.flush()
                } ?: error("Unable to open output stream.")
            }.onSuccess {
                emitMessage("Encrypted backup exported successfully.")
            }.onFailure { e ->
                emitMessage("Export failed: ${e.message ?: "Unknown error"}")
            }
        }
    }

    /** Writes the given transactions as CSV to a file the user picked (Storage Access Framework). */
    fun exportTransactionsCsv(context: Context, destinationUri: Uri, transactions: List<TransactionRecord>) {
        viewModelScope.launch {
            runCatching {
                context.contentResolver.openOutputStream(destinationUri)?.use { stream ->
                    com.moneytracker.app.export.StatementExportManager.exportCsv(transactions, stream)
                } ?: error("Unable to open output stream.")
            }.onSuccess {
                emitMessage("Exported ${transactions.size} transactions to CSV.")
            }.onFailure { e ->
                emitMessage("CSV export failed: ${e.message ?: "Unknown error"}")
            }
        }
    }

    fun restoreBackup(context: Context, sourceUri: Uri, passphrase: String) {
        viewModelScope.launch {
            emitMessage("Decrypting backup. This takes a few seconds…")
            runCatching {
                val bytes = context.contentResolver.openInputStream(sourceUri)?.use { stream ->
                    stream.readBytes()
                } ?: error("Unable to open backup file.")
                repository.restoreEncryptedBackup(bytes, passphrase)
            }.onSuccess { result ->
                when (result) {
                    is BackupRestoreResult.Success -> {
                        emitMessage("Restored ${result.accountsCount} accounts and ${result.transactionsCount} transactions.")
                    }
                    is BackupRestoreResult.Error -> {
                        emitMessage(result.message)
                    }
                }
            }.onFailure { e ->
                emitMessage("Restore failed: ${e.message ?: "Decryption error"}")
            }
        }
    }

    fun markInitialSetupComplete() {
        repository.markInitialSetupComplete()
        emitMessage("Bank and card setup saved.")
    }

    fun setUserName(name: String) {
        val trimmed = name.trim()
        repository.setUserName(trimmed)
        if (trimmed.isNotBlank()) {
            emitMessage("Welcome, $trimmed!")
        }
    }

    fun markPromptedForName() {
        repository.markPromptedForName()
    }

    fun updateTransaction(transactionId: Long, draft: TransactionDraft) {
        viewModelScope.launch {
            runCatching {
                repository.updateTransaction(transactionId, draft)
            }.onSuccess {
                emitMessage("Transaction updated.")
            }.onFailure {
                emitMessage("Could not update the transaction.")
            }
        }
    }

    fun addSubscription(draft: SubscriptionDraft) {
        viewModelScope.launch {
            runCatching {
                repository.addSubscription(draft)
            }.onSuccess {
                emitMessage("Subscription added.")
            }.onFailure {
                emitMessage("Could not add the subscription.")
            }
        }
    }

    fun approveReview(transactionId: Long) {
        viewModelScope.launch {
            runCatching {
                repository.approveReview(transactionId)
            }.onSuccess {
                emitMessage("Review item approved.")
            }.onFailure {
                emitMessage("Could not approve the review item.")
            }
        }
    }

    val messageRetention: StateFlow<MessageRetention> = repository.messageRetention

    fun setMessageRetention(retention: MessageRetention) {
        viewModelScope.launch {
            runCatching { repository.setMessageRetention(retention) }
                .onSuccess { cleared ->
                    emitMessage(
                        when {
                            retention == MessageRetention.FOREVER -> "Original messages are kept."
                            cleared == 0 -> "Original messages older than ${retention.label} will be removed automatically."
                            else -> "Removed the original text of $cleared older transactions."
                        },
                    )
                }
                .onFailure { emitMessage("Could not update the message setting.") }
        }
    }

    fun applyCategoryToMerchant(transaction: TransactionRecord) {
        viewModelScope.launch {
            runCatching { repository.applyCategoryToMerchant(transaction.merchant, transaction.category) }
                .onSuccess { changed ->
                    emitMessage(
                        when (changed) {
                            0 -> "All ${transaction.merchant} transactions are already ${transaction.category.label}."
                            1 -> "1 more ${transaction.merchant} transaction set to ${transaction.category.label}."
                            else -> "$changed more ${transaction.merchant} transactions set to ${transaction.category.label}."
                        },
                    )
                }
                .onFailure { emitMessage("Could not update the category.") }
        }
    }

    /** Auto-captured transactions waiting for the user to keep or dismiss them. */
    val reviewTransactions: StateFlow<List<TransactionRecord>> = allTransactions
        .map { all -> all.filter { it.status == TransactionStatus.REVIEW } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val undoEvents = MutableSharedFlow<UndoableAction>(extraBufferCapacity = 1)
    val undoableActions = undoEvents.asSharedFlow()

    /** Keep: the transaction joins the ledger (balances, budget) as POSTED. */
    fun keepReviewTransaction(transactionId: Long) {
        viewModelScope.launch {
            runCatching { repository.approveReview(transactionId) }
                .onFailure { emitMessage("Could not keep this transaction.") }
        }
    }

    /** Dismiss: removes it, with an Undo snackbar that restores the exact row. */
    fun dismissReviewTransaction(transaction: TransactionRecord) {
        viewModelScope.launch {
            runCatching { repository.removeTransactionForUndo(transaction.id) }
                .onSuccess { removed ->
                    if (removed != null) {
                        undoEvents.emit(UndoableAction("Dismissed ${transaction.merchant}", removed))
                    }
                }
                .onFailure { emitMessage("Could not dismiss this transaction.") }
        }
    }

    fun undo(action: UndoableAction) {
        viewModelScope.launch {
            runCatching { repository.restoreTransaction(action.removed) }
                .onFailure { emitMessage("Could not restore the transaction.") }
        }
    }

    fun setTransactionBudgetInclusion(transactionId: Long, countsTowardBudget: Boolean) {
        viewModelScope.launch {
            runCatching {
                repository.setTransactionBudgetInclusion(transactionId, countsTowardBudget)
            }.onSuccess {
                emitMessage(
                    if (countsTowardBudget) "Transaction added to budget."
                    else "Transaction excluded from budget.",
                )
            }.onFailure {
                emitMessage("Could not update budget inclusion.")
            }
        }
    }

    fun deleteTransaction(transactionId: Long) {
        viewModelScope.launch {
            runCatching {
                repository.deleteTransaction(transactionId)
            }.onSuccess {
                emitMessage("Transaction removed.")
            }.onFailure {
                emitMessage("Could not remove the transaction.")
            }
        }
    }

    fun markBillPaid(id: Long) {
        viewModelScope.launch {
            runCatching {
                repository.markBillAsPaid(id)
            }.onSuccess {
                emitMessage("Bill marked as paid.")
            }.onFailure {
                emitMessage("Could not update bill status.")
            }
        }
    }

    fun confirmBillPayment(id: Long, confirmed: Boolean) {
        viewModelScope.launch {
            runCatching {
                repository.confirmBillPayment(id, confirmed)
            }.onSuccess {
                if (confirmed) {
                    emitMessage("Payment confirmed. Bill marked as paid.")
                } else {
                    emitMessage("Bill kept as unpaid.")
                }
            }.onFailure {
                emitMessage("Could not update confirmation.")
            }
        }
    }

    fun deleteScheduledTransaction(id: Long) {
        viewModelScope.launch {
            runCatching {
                repository.deleteScheduledTransaction(id)
            }.onSuccess {
                emitMessage("Reminder removed.")
            }.onFailure {
                emitMessage("Could not remove reminder.")
            }
        }
    }

    fun acceptSuggestedSubscription(subscriptionId: Long) {
        viewModelScope.launch {
            runCatching {
                repository.promoteSubscription(subscriptionId)
            }.onSuccess {
                emitMessage("Subscription accepted.")
            }.onFailure {
                emitMessage("Could not accept the suggestion.")
            }
        }
    }

    fun dismissSuggestedSubscription(subscriptionId: Long) {
        viewModelScope.launch {
            runCatching {
                repository.dismissSubscription(subscriptionId)
            }.onSuccess {
                emitMessage("Suggestion dismissed.")
            }.onFailure {
                emitMessage("Could not dismiss the suggestion.")
            }
        }
    }

    fun importRecentSms(contentResolver: ContentResolver) {
        viewModelScope.launch {
            runCatching {
                ingestTransactionUseCase.importRecentSms(contentResolver)
            }.onSuccess { report ->
                emitMessage(
                    "Scanned ${report.scanned} SMS. Imported ${report.imported}, review ${report.sentToReview}, scheduled ${report.scheduled}, ignored ${report.ignored}.",
                )
            }.onFailure {
                emitMessage("Could not import SMS. Check permissions and try again.")
            }
        }
    }

    fun setEmailSyncEnabled(enabled: Boolean) {
        repository.emailPreferences.setEmailSyncEnabled(enabled)
    }

    fun updateEmailCredentials(email: String, newAppPassword: String) {
        // A blank password field means "keep the saved one" (the UI never shows it).
        val appPassword = newAppPassword.ifBlank { repository.emailPreferences.appPassword.value }
        if (repository.emailPreferences.setCredentials(email, appPassword)) {
            emitMessage("Gmail credentials saved.")
        } else {
            emitMessage(SECURE_STORAGE_FAILED_MESSAGE)
        }
    }

    fun testEmailConnection(email: String, newAppPassword: String) {
        val appPassword = newAppPassword.ifBlank { repository.emailPreferences.appPassword.value }
        viewModelScope.launch {
            _emailTestStatus.value = "Testing Gmail connection..."
            syncGmailAlertsUseCase.testEmailCredentials(email, appPassword)
                .onSuccess {
                    if (repository.emailPreferences.setCredentials(email, appPassword)) {
                        _emailTestStatus.value = "Success: Connected and authenticated with Gmail IMAP."
                        emitMessage("Gmail IMAP connected successfully!")
                    } else {
                        _emailTestStatus.value = "Connected, but the password could not be saved securely on this device."
                        emitMessage(SECURE_STORAGE_FAILED_MESSAGE)
                    }
                }
                .onFailure { error ->
                    _emailTestStatus.value = error.message ?: "Authentication failed"
                    emitMessage("Gmail connection test failed.")
                }
        }
    }

    fun clearEmailCredentials() {
        repository.emailPreferences.clearCredentials()
    }

    fun syncRecentEmails() {
        viewModelScope.launch {
            _isEmailSyncing.value = true
            try {
                syncGmailAlertsUseCase.syncRecentEmails()
                    .onSuccess { count ->
                        emitMessage("Email sync complete. Ingested $count new transaction alerts.")
                    }
                    .onFailure { error ->
                        emitMessage("Email sync failed: ${error.message ?: "Authentication error"}")
                    }
            } finally {
                _isEmailSyncing.value = false
            }
        }
    }


    fun isNotificationPermissionGranted(context: Context): Boolean {
        return repository.notificationPreferences.isSystemPermissionGranted(context)
    }

    fun buildNotificationSettingsIntent(context: Context) =
        repository.notificationPreferences.buildSystemSettingsIntent(context)

    fun setNotificationListenerEnabled(enabled: Boolean) {
        repository.notificationPreferences.setNotificationListenerEnabled(enabled)
        emitMessage(if (enabled) "Notification listener active." else "Notification listener paused.")
    }

    fun setGmailMonitoringEnabled(enabled: Boolean) {
        repository.notificationPreferences.setGmailMonitoringEnabled(enabled)
    }

    fun setPaymentAppsMonitoringEnabled(enabled: Boolean) {
        repository.notificationPreferences.setPaymentAppsMonitoringEnabled(enabled)
    }

    fun setBankAppsMonitoringEnabled(enabled: Boolean) {
        repository.notificationPreferences.setBankAppsMonitoringEnabled(enabled)
    }

    fun allowNotificationPackage(packageName: String) {
        repository.notificationPreferences.allowPackage(packageName)
        emitMessage("Alerts from this app will now be tracked.")
    }

    fun dismissNotificationCandidate(packageName: String) {
        repository.notificationPreferences.dismissBlockedCandidate(packageName)
    }

    fun removeAllowedNotificationPackage(packageName: String) {
        repository.notificationPreferences.removeAllowedPackage(packageName)
        emitMessage("Stopped tracking alerts from this app.")
    }

    fun setExclusionFilterEnabled(enabled: Boolean) {
        repository.exclusionPreferences.setExclusionFilterEnabled(enabled)
        emitMessage(if (enabled) "Exclusion keyword filter enabled." else "Exclusion filter disabled.")
    }

    fun addExclusionKeyword(keyword: String) {
        val trimmed = keyword.trim()
        if (trimmed.isBlank()) {
            emitMessage("Exclusion keyword cannot be blank.")
            return
        }
        val added = repository.exclusionPreferences.addKeyword(trimmed)
        if (added) {
            emitMessage("Added exclusion rule for '$trimmed'.")
        } else {
            emitMessage("'$trimmed' is already in your exclusion list.")
        }
    }

    fun removeExclusionKeyword(keyword: String) {
        repository.exclusionPreferences.removeKeyword(keyword)
        emitMessage("Removed '$keyword' from exclusion rules.")
    }

    fun resetExclusionKeywords() {
        repository.exclusionPreferences.resetToDefaults()
        emitMessage("Reset exclusion rules to default recommendations.")
    }

    private fun emitMessage(message: String) {
        viewModelScope.launch {
            messageEvents.emit(message)
        }
    }

    companion object {
        // Writes for one incoming transaction land within a few tens of ms; wait this long for the burst to end.
        private const val TRANSACTION_BURST_MILLIS = 120L
        private const val SECURE_STORAGE_FAILED_MESSAGE =
            "Couldn't save securely on this device, so nothing was stored. Please try again."
    }

}

private fun TransactionRecord.matchesUpiFilter(): Boolean {
    val body = smsBody?.lowercase().orEmpty()
    return accountKind == AccountKind.UPI ||
        body.contains("upi") ||
        body.contains("vpa") ||
        sourceSender.contains("paytm", ignoreCase = true) ||
        sourceSender.contains("gpay", ignoreCase = true) ||
        sourceSender.contains("google pay", ignoreCase = true) ||
        sourceSender.contains("phonepe", ignoreCase = true) ||
        sourceSender.contains("bhim", ignoreCase = true) ||
        sourceSender.contains("tata neu", ignoreCase = true) ||
        sourceSender.contains("tata pay", ignoreCase = true) ||
        sourceSender.contains("cred", ignoreCase = true) ||
        sourceSender.contains("navi", ignoreCase = true)
}

private fun TransactionRecord.matchesCardFilter(): Boolean {
    val body = smsBody?.lowercase().orEmpty()
    val isCardBillPayment = category == TransactionCategory.TRANSFER &&
        (
            body.contains("credit card bill payment") ||
                body.contains("payment received towards your credit card") ||
                merchant.lowercase().contains("bill payment")
            )
    if (isCardBillPayment) return false
    if (accountKind == AccountKind.CARD) return true
    if (category == TransactionCategory.TRANSFER) return false
    return body.contains("credit card") ||
        body.contains("debit card") ||
        body.contains("card ending") ||
        body.contains("card xx") ||
        body.contains("card xxxx")
}
