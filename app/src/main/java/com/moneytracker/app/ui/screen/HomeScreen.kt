package com.moneytracker.app.ui.screen

import androidx.compose.material3.LocalContentColor
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.moneytracker.app.ui.spokenSummary
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.text.style.TextOverflow
import com.moneytracker.app.BuildConfig
import com.moneytracker.app.ui.greeting.TimeOfDayGreetingProvider
import com.moneytracker.app.data.model.ContextualNudge
import com.moneytracker.app.data.model.NudgeActionType
import com.moneytracker.app.data.model.NudgePriority
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.AssignmentTurnedIn
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.Bedtime
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.ChevronLeft
import androidx.compose.material.icons.outlined.ChevronRight
import androidx.compose.material.icons.outlined.CreditCard
import androidx.compose.material.icons.outlined.KeyboardArrowDown
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Receipt
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.automirrored.outlined.TrendingUp
import androidx.compose.material.icons.outlined.Speed
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.clip
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.Locale
import com.moneytracker.app.ui.components.MonthPickerDialog
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.moneytracker.app.data.db.AccountEntity
import com.moneytracker.app.data.model.CategorySlice
import com.moneytracker.app.data.model.DashboardState
import com.moneytracker.app.data.model.TransactionCategory
import com.moneytracker.app.data.db.TransactionRecord
import com.moneytracker.app.ui.asCurrency
import com.moneytracker.app.ui.asMonthYear
import com.moneytracker.app.ui.components.AccountBalanceCard
import com.moneytracker.app.ui.components.BentoMetricCard
import com.moneytracker.app.ui.components.CashflowTrendChart
import com.moneytracker.app.ui.components.CategoryLegend
import com.moneytracker.app.ui.components.ExpressiveHeroCard
import com.moneytracker.app.ui.components.PermissionBanner
import com.moneytracker.app.ui.components.PrivacyModeBadge
import com.moneytracker.app.ui.components.SectionCard
import com.moneytracker.app.ui.components.SpendingPieChart
import com.moneytracker.app.ui.components.TransactionItem
import com.moneytracker.app.ui.haptics.LocalAppHaptics
import com.moneytracker.app.ui.theme.CategoryThemeColors
import com.moneytracker.app.ui.theme.LocalExpressiveTheme

@Composable
fun HomeScreen(
    dashboard: DashboardState,
    userName: String = "",
    smsPermissionGranted: Boolean = false,
    onRequestPermissions: () -> Unit = {},
    onImportRecentSms: () -> Unit = {},
    onSetBudgetClick: () -> Unit,
    onAddTransactionClick: (Rect?) -> Unit = {},
    onEditTransaction: ((TransactionRecord, Rect?) -> Unit)? = null,
    onBudgetClick: () -> Unit,
    onSelectMonth: (YearMonth) -> Unit = {},
    onRefreshAiInsights: () -> Unit = {},
    onOpenAssistant: ((Rect?) -> Unit)? = null,
    onAccountsClick: () -> Unit = {},
    onAccountClick: (AccountEntity) -> Unit = {},
    onNavigateToReview: () -> Unit = {},
    listState: LazyListState = rememberLazyListState(),
    chartReloadKey: Int = 0,
    isOnline: Boolean = true,
    isCloudAiActive: Boolean = false,
    onPrivacyBadgeClick: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    val state = dashboard
    var showMonthPicker by remember { mutableStateOf(false) }
    val topGreeting = remember(userName) {
        TimeOfDayGreetingProvider.getTopGreeting(userName)
    }
    val contextualGreeting = remember(dashboard, userName) {
        TimeOfDayGreetingProvider.getContextualMessage(dashboard, userName)
    }
    val nudges = remember(dashboard.contextualNudges, contextualGreeting) {
        dashboard.contextualNudges.ifEmpty {
            listOf(
                ContextualNudge(
                    id = "fallback",
                    title = contextualGreeting.tag,
                    message = contextualGreeting.message,
                    tag = contextualGreeting.tag,
                    priority = NudgePriority.LOW,
                    iconType = "time_of_day",
                ),
            )
        }
    }
    val statusBarInset = WindowInsets.statusBars.asPaddingValues().calculateTopPadding()
    val navBarInset = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    LazyColumn(
        state = listState,
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = 20.dp,
            end = 20.dp,
            top = statusBarInset + 16.dp,
            bottom = navBarInset + 160.dp,
        ),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = topGreeting,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        fontWeight = FontWeight.Medium,
                    )
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)),
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .clickable {
                                haptics.click()
                                showMonthPicker = true
                            },
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.CalendarMonth,
                                contentDescription = "Select Month",
                                modifier = Modifier.size(15.dp),
                                tint = MaterialTheme.colorScheme.primary,
                            )
                            val monthLabel = remember(dashboard.selectedYearMonth) {
                                dashboard.selectedYearMonth.format(
                                    DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault())
                                )
                            }
                            Text(
                                text = monthLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                                fontWeight = FontWeight.SemiBold,
                            )
                            Icon(
                                imageVector = Icons.Outlined.KeyboardArrowDown,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
                Spacer(modifier = Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = "Money at a glance",
                        style = MaterialTheme.typography.headlineLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onBackground,
                        modifier = Modifier.weight(1f),
                    )
                    PrivacyModeBadge(isCloudActive = isCloudAiActive, onClick = onPrivacyBadgeClick)
                }
                Spacer(modifier = Modifier.height(10.dp))
                DynamicContextualNudgesBanner(
                    nudges = nudges,
                    onSetBudgetClick = onSetBudgetClick,
                    onNavigateToReview = onNavigateToReview,
                    onOpenAssistant = onOpenAssistant,
                )
                if (dashboard.reviewCount > 0) {
                    Spacer(modifier = Modifier.height(8.dp))
                    ReviewInboxChip(count = dashboard.reviewCount, onClick = onNavigateToReview)
                }
            }
        }

        item {
            ExpressiveHeroCard(
                monthSpent = dashboard.monthSpent,
                budget = dashboard.budgetLimit,
                safeDailySpend = dashboard.safeDailySpend,
                netSavings = dashboard.monthNetCashflow,
                onSetBudgetClick = {
                    haptics.click()
                    onSetBudgetClick()
                },
                onBudgetClick = {
                    haptics.click()
                    onBudgetClick()
                },
                reloadKey = chartReloadKey,
            )
        }

        item {
            BalanceBentoCard(
                monthIncome = state.monthIncome,
                monthNetCashflow = state.monthNetCashflow,
                cardSpendThisMonth = state.cardSpendThisMonth,
                bankSpendThisMonth = state.bankSpendThisMonth,
                reviewCount = state.reviewCount,
                activeSubscriptionsCount = state.activeSubscriptionsCount,
            )
        }

        if (dashboard.accounts.isNotEmpty()) {
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = "Accounts & Balances",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = MaterialTheme.colorScheme.onBackground,
                        )
                        Text(
                            text = "Tracked: ${dashboard.trackedBalance.asCurrency()}",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        contentPadding = PaddingValues(horizontal = 2.dp),
                    ) {
                        items(dashboard.accounts, key = { it.id }, contentType = { "account" }) { account ->
                            AccountBalanceCard(
                                account = account,
                                onClick = {
                                    haptics.click()
                                    onAccountClick(account)
                                },
                            )
                        }
                    }
                }
            }
        }

        item {
            SectionCard(
                title = "AI Financial Insights",
                subtitle = "Personalized budget pacing, drivers, and money-saving advice",
            ) {
                if (dashboard.spendingInsights.isEmpty()) {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Text(
                            text = "Get personalized observations on your budget pacing, top spend drivers, and tailored money-saving advice.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Button(
                                onClick = {
                                    haptics.click()
                                    onRefreshAiInsights()
                                },
                                enabled = isOnline && !dashboard.isAiLoading,
                            ) {
                                if (dashboard.isAiLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(18.dp),
                                        color = LocalContentColor.current,
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Analyzing finances...")
                                } else {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Analyze with AI (Cloud)")
                                }
                            }

                            if (!isOnline) {
                                OfflineIndicatorBadge()
                            }
                        }
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        dashboard.spendingInsights.forEach { tip ->
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Outlined.AutoAwesome,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier
                                        .size(18.dp)
                                        .padding(top = 2.dp),
                                )
                                FormattedInsightText(
                                    text = tip,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            OutlinedButton(
                                onClick = {
                                    haptics.click()
                                    onRefreshAiInsights()
                                },
                                enabled = isOnline && !dashboard.isAiLoading,
                                modifier = Modifier.weight(1f),
                            ) {
                                if (dashboard.isAiLoading) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                    )
                                    Spacer(modifier = Modifier.size(8.dp))
                                    Text("Refreshing...")
                                } else {
                                    Text("Refresh")
                                }
                            }
                            if (!isOnline) {
                                OfflineIndicatorBadge()
                            }

                            if (onOpenAssistant != null) {
                                var askAiButtonCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
                                Button(
                                    onClick = {
                                        haptics.click()
                                        val bounds = askAiButtonCoords?.takeIf { it.isAttached }?.boundsInRoot()
                                        onOpenAssistant.invoke(bounds)
                                    },
                                    modifier = Modifier
                                        .weight(1f)
                                        .onGloballyPositioned { coords ->
                                            askAiButtonCoords = coords
                                        },
                                ) {
                                    Icon(
                                        imageVector = Icons.Outlined.AutoAwesome,
                                        contentDescription = null,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(modifier = Modifier.size(6.dp))
                                    Text("Ask AI")
                                }
                            }
                        }
                    }
                }
            }
        }

        item {
            CategoryBreakdownCard(
                categoryBreakdown = state.categoryBreakdown,
                chartReloadKey = chartReloadKey,
                onAddTransactionClick = onAddTransactionClick,
            )
        }

        item {
            SectionCard(
                title = "Cashflow trajectory",
                subtitle = "Last 7 days income vs expense",
            ) {
                if (state.trendPoints.all { it.expense == 0.0 && it.income == 0.0 }) {
                    if (BuildConfig.SMS_INGESTION_ENABLED) {
                        EmptyContent(
                            message = "The chart will start filling once transactions arrive.",
                            onAction = {
                                if (smsPermissionGranted) onImportRecentSms() else onRequestPermissions()
                            },
                            actionLabel = if (smsPermissionGranted) "Import recent SMS" else "Enable SMS access",
                        )
                    } else {
                        EmptyContent(
                            message = "The chart will start filling once transactions arrive.",
                            onAction = onAddTransactionClick,
                            actionLabel = "Add a transaction",
                        )
                    }
                } else {
                    CashflowTrendChart(
                        points = state.trendPoints,
                        reloadKey = chartReloadKey,
                    )
                }
            }
        }

        if (state.recentTransactions.isEmpty()) {
            item {
                SectionCard(
                    title = "Recent transactions",
                    subtitle = "Latest posted and review items",
                ) {
                    EmptyContent(
                        message = "Nothing has been tracked yet.",
                        onAction = onAddTransactionClick,
                        actionLabel = "Add first transaction",
                    )
                }
            }
        } else {
            item {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                ) {
                    Text(
                        text = "Recent transactions",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = "Latest posted and review items",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(
                items = state.recentTransactions,
                key = { it.id }, contentType = { "transaction" },
            ) { transaction ->
                RecentTransactionItem(
                    transaction = transaction,
                    onEditTransaction = onEditTransaction,
                )
            }
        }
    }

    if (showMonthPicker) {
        MonthPickerDialog(
            selectedYearMonth = dashboard.selectedYearMonth,
            onDismiss = { showMonthPicker = false },
            onSelectMonth = {
                onSelectMonth(it)
            },
        )
    }
}

@Composable
fun BalanceBentoCard(
    monthIncome: Double,
    monthNetCashflow: Double,
    cardSpendThisMonth: Double,
    bankSpendThisMonth: Double,
    reviewCount: Int,
    activeSubscriptionsCount: Int,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier.fillMaxWidth(),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BentoMetricCard(
                title = "Monthly Inflow",
                value = monthIncome.asCurrency(),
                icon = Icons.Outlined.ArrowDownward,
                iconTint = MaterialTheme.colorScheme.tertiary,
                subtitle = "Income",
                modifier = Modifier.weight(1f),
            )
            BentoMetricCard(
                title = "Net Cashflow",
                value = (if (monthNetCashflow >= 0) "+" else "") + monthNetCashflow.asCurrency(),
                icon = Icons.Outlined.Savings,
                iconTint = if (monthNetCashflow >= 0) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary,
                subtitle = if (monthNetCashflow >= 0) "Surplus" else "Deficit",
                modifier = Modifier.weight(1f),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            BentoMetricCard(
                title = "Credit Card Spend",
                value = cardSpendThisMonth.asCurrency(),
                icon = Icons.Outlined.CreditCard,
                iconTint = MaterialTheme.colorScheme.secondary,
                subtitle = "Bank: ${bankSpendThisMonth.asCurrency()}",
                modifier = Modifier.weight(1f),
            )
            BentoMetricCard(
                title = "Pending Review",
                value = "$reviewCount items",
                icon = Icons.Outlined.AssignmentTurnedIn,
                iconTint = if (reviewCount > 0) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                subtitle = "Subs: $activeSubscriptionsCount",
                modifier = Modifier.weight(1f),
            )
        }
    }
}

@Composable
fun CategoryBreakdownCard(
    categoryBreakdown: ImmutableList<CategorySlice>,
    chartReloadKey: Int = 0,
    onAddTransactionClick: (Rect?) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    SectionCard(
        title = "Spend mix",
        subtitle = "Category share this month",
        modifier = modifier,
    ) {
        if (categoryBreakdown.isEmpty()) {
            EmptyContent(
                message = "No spending distribution yet. Import SMS or add transactions manually.",
                onAction = onAddTransactionClick,
                actionLabel = "Add transaction",
            )
        } else {
            val themeState = LocalExpressiveTheme.current
            val displayedSlices = remember(categoryBreakdown) {
                if (categoryBreakdown.size <= 7) {
                    categoryBreakdown
                } else {
                    val top = categoryBreakdown.take(6)
                    val remaining = categoryBreakdown.drop(6).sumOf { it.amount }
                    (top + CategorySlice(
                        category = TransactionCategory.OTHER,
                        amount = remaining,
                    )).toImmutableList()
                }
            }
            val sliceColors = remember(displayedSlices, themeState) {
                CategoryThemeColors.getColorsForSlices(
                    categories = displayedSlices.map { it.category },
                    accent = themeState.accent,
                    isDark = themeState.isDark,
                )
            }

            SpendingPieChart(
                slices = displayedSlices,
                reloadKey = chartReloadKey,
                categoryColors = sliceColors,
            )
            Spacer(modifier = Modifier.height(12.dp))
            CategoryLegend(
                slices = displayedSlices.map { slice ->
                    val color = sliceColors[slice.category]
                        ?: CategoryThemeColors.getColor(slice.category, themeState.accent, themeState.isDark)
                    color to "${slice.category.label} ${slice.amount.asCurrency()}"
                },
            )
        }
    }
}

@Composable
fun RecentTransactionItem(
    transaction: TransactionRecord,
    onEditTransaction: ((TransactionRecord, Rect?) -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val haptics = LocalAppHaptics.current
    var itemCoords by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Card(
        modifier = modifier
            .fillMaxWidth()
            .onGloballyPositioned { itemCoords = it }
            .semantics { contentDescription = transaction.spokenSummary() }
            .then(
                if (onEditTransaction != null) {
                    Modifier.clickable(onClickLabel = "Open details") {
                        haptics.click()
                        val bounds = itemCoords?.takeIf { it.isAttached }?.boundsInRoot()
                        onEditTransaction(transaction, bounds)
                    }
                } else Modifier
            ),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.35f)),
    ) {
        Box(modifier = Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            TransactionItem(
                transaction = transaction,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun EmptyContent(
    message: String,
    onAction: (Rect?) -> Unit,
    actionLabel: String,
) {
    var buttonCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            modifier = Modifier.onGloballyPositioned { coords ->
                buttonCoordinates = coords
            },
            onClick = {
                val bounds = buttonCoordinates?.takeIf { it.isAttached }?.boundsInRoot()
                onAction(bounds)
            },
        ) {
            Text(actionLabel)
        }
    }
}


@Composable
private fun FormattedInsightText(
    text: String,
    modifier: Modifier = Modifier,
) {
    val annotated = remember(text) {
        buildAnnotatedString {
            val tokenRegex = Regex("""(\*\*[^*]+\*\*|\*[^*]+\*|₹[0-9,]+)""")
            var currentIndex = 0
            tokenRegex.findAll(text).forEach { match ->
                if (match.range.first > currentIndex) {
                    append(text.substring(currentIndex, match.range.first))
                }
                val token = match.value
                when {
                    token.startsWith("**") && token.endsWith("**") -> {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(token.removeSurrounding("**"))
                        pop()
                    }
                    token.startsWith("*") && token.endsWith("*") -> {
                        pushStyle(SpanStyle(fontStyle = FontStyle.Italic))
                        append(token.removeSurrounding("*"))
                        pop()
                    }
                    token.startsWith("₹") -> {
                        pushStyle(SpanStyle(fontWeight = FontWeight.Bold))
                        append(token)
                        pop()
                    }
                    else -> append(token)
                }
                currentIndex = match.range.last + 1
            }
            if (currentIndex < text.length) {
                append(text.substring(currentIndex))
            }
        }
    }
    Text(
        text = annotated,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = modifier,
    )
}

@Composable
private fun DynamicContextualNudgesBanner(
    nudges: List<ContextualNudge>,
    onSetBudgetClick: () -> Unit,
    onNavigateToReview: () -> Unit,
    onOpenAssistant: ((Rect?) -> Unit)?,
    modifier: Modifier = Modifier,
) {
    if (nudges.isEmpty()) return
    val haptics = LocalAppHaptics.current
    var currentIndex by remember(nudges) { mutableIntStateOf(0) }
    val safeIndex = currentIndex.coerceIn(0, nudges.size - 1)
    val activeNudge = nudges[safeIndex]

    val iconVector = when (activeNudge.iconType) {
        "speed" -> Icons.Outlined.Speed
        "trending_up" -> Icons.AutoMirrored.Outlined.TrendingUp
        "receipt" -> Icons.Outlined.Receipt
        "credit_card" -> Icons.Outlined.CreditCard
        "review" -> Icons.Outlined.AssignmentTurnedIn
        "time_of_day" -> when {
            activeNudge.tag.contains("night", ignoreCase = true) -> Icons.Outlined.Bedtime
            activeNudge.tag.contains("morning", ignoreCase = true) -> Icons.Outlined.WbSunny
            activeNudge.tag.contains("midday", ignoreCase = true) || activeNudge.tag.contains("pace", ignoreCase = true) -> Icons.Outlined.LightMode
            else -> Icons.Outlined.NightsStay
        }
        else -> Icons.Outlined.AutoAwesome
    }

    val isAlert = activeNudge.priority == NudgePriority.HIGH ||
        activeNudge.tag.contains("burn", ignoreCase = true) ||
        activeNudge.tag.contains("anomaly", ignoreCase = true)
    val accentColor = if (isAlert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary

    var totalDragAmount by remember { mutableFloatStateOf(0f) }

    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier
            .fillMaxWidth()
            .pointerInput(nudges, safeIndex) {
                detectHorizontalDragGestures(
                    onDragStart = {
                        totalDragAmount = 0f
                    },
                    onDragEnd = {
                        if (nudges.size > 1) {
                            if (totalDragAmount < -40f) {
                                haptics.click()
                                currentIndex = if (safeIndex < nudges.size - 1) safeIndex + 1 else 0
                            } else if (totalDragAmount > 40f) {
                                haptics.click()
                                currentIndex = if (safeIndex > 0) safeIndex - 1 else nudges.size - 1
                            }
                        }
                        totalDragAmount = 0f
                    },
                    onDragCancel = {
                        totalDragAmount = 0f
                    },
                    onHorizontalDrag = { change, dragAmount ->
                        change.consume()
                        totalDragAmount += dragAmount
                    },
                )
            },
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f, fill = false),
                ) {
                    Surface(
                        shape = CircleShape,
                        color = accentColor.copy(alpha = 0.15f),
                        modifier = Modifier.size(28.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = iconVector,
                                contentDescription = activeNudge.tag,
                                modifier = Modifier.size(16.dp),
                                tint = accentColor,
                            )
                        }
                    }
                    Text(
                        text = activeNudge.tag.uppercase(Locale.getDefault()),
                        style = MaterialTheme.typography.labelSmall,
                        color = accentColor,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!activeNudge.acceleratorBadge.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(6.dp),
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                        ) {
                            Text(
                                text = "✨ ${activeNudge.acceleratorBadge}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                if (nudges.size > 1) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    haptics.click()
                                    currentIndex = if (safeIndex > 0) safeIndex - 1 else nudges.size - 1
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronLeft,
                                contentDescription = "Previous Nudge",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            text = "${safeIndex + 1}/${nudges.size}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 4.dp),
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.surface.copy(alpha = 0.6f),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    haptics.click()
                                    currentIndex = if (safeIndex < nudges.size - 1) safeIndex + 1 else 0
                                }
                                .padding(horizontal = 6.dp, vertical = 2.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.ChevronRight,
                                contentDescription = "Next Nudge",
                                modifier = Modifier.size(16.dp),
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            AnimatedContent(
                targetState = activeNudge,
                transitionSpec = { fadeIn() togetherWith fadeOut() },
                label = "nudgeContent",
            ) { nudge ->
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    if (nudge.title.isNotBlank() && !nudge.title.equals(nudge.tag, ignoreCase = true)) {
                        Text(
                            text = nudge.title,
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface,
                            fontWeight = FontWeight.SemiBold,
                        )
                    }
                    Text(
                        text = nudge.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (!nudge.actionLabel.isNullOrBlank()) {
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = accentColor.copy(alpha = 0.12f),
                            border = BorderStroke(1.dp, accentColor.copy(alpha = 0.3f)),
                            modifier = Modifier
                                .clip(RoundedCornerShape(8.dp))
                                .clickable {
                                    haptics.click()
                                    when (nudge.actionType) {
                                        NudgeActionType.OPEN_BUDGET -> onSetBudgetClick()
                                        NudgeActionType.NAVIGATE_REVIEW -> onNavigateToReview()
                                        NudgeActionType.OPEN_ASSISTANT -> onOpenAssistant?.invoke(null)
                                        else -> Unit
                                    }
                                },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp),
                            ) {
                                val actionLbl = nudge.actionLabel
                                if (!actionLbl.isNullOrBlank()) {
                                    Text(
                                        text = actionLbl,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = accentColor,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                Text(
                                    text = "→",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = accentColor,
                                    fontWeight = FontWeight.Bold,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineIndicatorBadge(modifier: Modifier = Modifier) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f)),
        modifier = modifier,
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.error.copy(alpha = 0.8f)),
            )
            Text(
                text = "Offline - Local heuristics active",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

