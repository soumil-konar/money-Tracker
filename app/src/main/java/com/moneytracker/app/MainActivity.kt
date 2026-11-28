package com.moneytracker.app

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.compose.setContent
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.moneytracker.app.data.local.ThemeMode
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import org.koin.android.ext.android.inject
import org.koin.androidx.compose.koinViewModel
import com.moneytracker.app.data.local.SecurityPreferences
import com.moneytracker.app.data.local.ThemePreferences
import com.moneytracker.app.ui.haptics.HapticFeedbackManager
import com.moneytracker.app.ui.review.ReviewPromptManager
import com.moneytracker.app.ui.MainViewModel
import com.moneytracker.app.ui.haptics.LocalAppHaptics
import com.moneytracker.app.ui.navigation.MoneyTrackerRoot
import com.moneytracker.app.ui.security.AppLockScreen
import com.moneytracker.app.ui.security.BiometricAuthHelper
import com.moneytracker.app.data.local.BiometricLockTimeout
import com.moneytracker.app.ui.theme.MoneyTrackerTheme
import com.moneytracker.app.widget.WidgetIntents

import com.moneytracker.app.notification.AppNotificationManager

class MainActivity : FragmentActivity() {

    private val securityPreferences: SecurityPreferences by inject()
    private val themePreferences: ThemePreferences by inject()
    private val hapticManager: HapticFeedbackManager by inject()
    private val reviewPromptManager: ReviewPromptManager by inject()

    private var openAddTransactionOnLaunch by mutableStateOf(false)
    private var deepLinkDestination by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        // Must run before super.onCreate; switches from the splash theme to the app theme.
        installSplashScreen()
        super.onCreate(savedInstanceState)
        openAddTransactionOnLaunch = intent?.getBooleanExtra(
            WidgetIntents.EXTRA_OPEN_ADD_TRANSACTION,
            false,
        ) ?: false
        deepLinkDestination = intent?.getStringExtra(AppNotificationManager.EXTRA_DESTINATION)
        // Apply before the first frame so the Recents snapshot never shows balances.
        applyRecentsProtection(securityPreferences.isBiometricEnabled.value)
        enableEdgeToEdge()

        setContent {
            val mainViewModel: MainViewModel = koinViewModel()
            val isBiometricEnabled by securityPreferences.isBiometricEnabled.collectAsStateWithLifecycle()
            val biometricTimeout by securityPreferences.biometricTimeout.collectAsStateWithLifecycle()
            var isAppLocked by rememberSaveable { mutableStateOf(securityPreferences.isBiometricEnabled.value) }
            var lastStopTimestamp by rememberSaveable { mutableStateOf(0L) }

            LaunchedEffect(Unit) {
                mainViewModel.reviewPromptEvents.collect { isUnderBudget ->
                    reviewPromptManager.launchReviewIfEligible(
                        activity = this@MainActivity,
                        isUnderBudgetAtMonthClose = isUnderBudget,
                    )
                }
            }

            fun triggerUnlock() {
                BiometricAuthHelper.authenticate(
                    activity = this@MainActivity,
                    onSuccess = {
                        hapticManager.success()
                        isAppLocked = false
                        lastStopTimestamp = 0L
                    },
                    onFailed = {
                        hapticManager.warning()
                    },
                    onError = { _, _ ->
                        hapticManager.warning()
                    },
                )
            }

            // With the app lock on, keep balances out of the Recents thumbnail. API 33+ can hide
            // just the thumbnail; older versions need FLAG_SECURE (which also blocks screenshots).
            LaunchedEffect(isBiometricEnabled) {
                applyRecentsProtection(isBiometricEnabled)
            }

            DisposableEffect(isBiometricEnabled, biometricTimeout) {
                if (!isBiometricEnabled) {
                    isAppLocked = false
                    return@DisposableEffect onDispose {}
                }

                val observer = LifecycleEventObserver { _, event ->
                    when (event) {
                        Lifecycle.Event.ON_RESUME -> {
                            if (isBiometricEnabled) {
                                if (isAppLocked) {
                                    triggerUnlock()
                                } else if (lastStopTimestamp > 0L) {
                                    // Monotonic clock: changing the device time can't skip the lock.
                                    val elapsed = SystemClock.elapsedRealtime() - lastStopTimestamp
                                    val timeoutMillis = biometricTimeout.seconds * 1000L
                                    if (elapsed < 0L || elapsed >= timeoutMillis) {
                                        isAppLocked = true
                                        triggerUnlock()
                                    }
                                }
                            }
                        }
                        Lifecycle.Event.ON_STOP -> {
                            if (isBiometricEnabled) {
                                lastStopTimestamp = SystemClock.elapsedRealtime()
                                if (biometricTimeout == BiometricLockTimeout.IMMEDIATELY) {
                                    isAppLocked = true
                                }
                            }
                        }
                        else -> {}
                    }
                }

                val lifecycle = this@MainActivity.lifecycle
                lifecycle.addObserver(observer)
                onDispose {
                    lifecycle.removeObserver(observer)
                }
            }

            val themeMode by themePreferences.themeMode.collectAsStateWithLifecycle()
            val themeAccent by themePreferences.themeAccent.collectAsStateWithLifecycle()
            val isDynamicColorEnabled by themePreferences.isDynamicColorEnabled.collectAsStateWithLifecycle()

            // System bar icons follow the in-app theme, not just the system setting, so a dark
            // in-app theme on a light system still gets light status-bar icons.
            val isSystemDark = isSystemInDarkTheme()
            val isDarkTheme = when (themeMode) {
                ThemeMode.SYSTEM -> isSystemDark
                ThemeMode.DARK -> true
                ThemeMode.LIGHT -> false
            }
            DisposableEffect(isDarkTheme) {
                enableEdgeToEdge(
                    statusBarStyle = SystemBarStyle.auto(
                        android.graphics.Color.TRANSPARENT,
                        android.graphics.Color.TRANSPARENT,
                    ) { isDarkTheme },
                    navigationBarStyle = SystemBarStyle.auto(LIGHT_NAV_SCRIM, DARK_NAV_SCRIM) { isDarkTheme },
                )
                onDispose {}
            }

            MoneyTrackerTheme(
                themeMode = themeMode,
                themeAccent = themeAccent,
                isDynamicColorEnabled = isDynamicColorEnabled,
            ) {
                CompositionLocalProvider(LocalAppHaptics provides hapticManager) {
                    if (isAppLocked) {
                        AppLockScreen(onUnlockClick = { triggerUnlock() })
                    } else {
                        MoneyTrackerRoot(
                            viewModel = mainViewModel,
                            initialOpenAddTransaction = openAddTransactionOnLaunch,
                            onConsumeOpenAddTransaction = { openAddTransactionOnLaunch = false },
                            initialDestination = deepLinkDestination,
                            onConsumeDestination = { deepLinkDestination = null },
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (intent.getBooleanExtra(WidgetIntents.EXTRA_OPEN_ADD_TRANSACTION, false)) {
            openAddTransactionOnLaunch = true
        }
        intent.getStringExtra(AppNotificationManager.EXTRA_DESTINATION)?.let {
            deepLinkDestination = it
        }
    }

    private companion object {
        // Same scrims androidx.activity uses by default for 3-button navigation.
        val LIGHT_NAV_SCRIM = android.graphics.Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        val DARK_NAV_SCRIM = android.graphics.Color.argb(0x80, 0x1B, 0x1B, 0x1B)
    }

    private fun applyRecentsProtection(isLockEnabled: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!isLockEnabled)
        } else if (isLockEnabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
