package com.moneytracker.app

import android.app.Application
import android.os.StrictMode
import android.util.Log
import com.moneytracker.app.data.local.AiPreferences
import com.moneytracker.app.data.local.EmailPreferences
import com.moneytracker.app.data.repo.FinanceRepository
import com.moneytracker.app.di.appModules
import com.moneytracker.app.notification.AppNotificationManager
import com.moneytracker.app.worker.InsightsScheduler
import com.moneytracker.app.worker.LedgerMaintenanceWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import org.koin.android.ext.android.get
import org.koin.android.ext.koin.androidContext
import org.koin.androidx.workmanager.koin.workManagerFactory
import org.koin.core.context.startKoin

class MoneyTrackerApp : Application() {

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val container: AppContainer by lazy {
        AppContainer(this)
    }

    override fun onCreate() {
        super.onCreate()
        startKoin {
            androidContext(this@MoneyTrackerApp)
            workManagerFactory()
            modules(appModules)
        }

        if (BuildConfig.DEBUG) enableStrictMode()

        // Build the heavy singletons (Room, encrypted preferences with Keystore decrypts, the
        // repository graph) on a background thread while the activity inflates. If the UI gets
        // there first it simply waits on Koin's lock, which is no slower than before.
        appScope.launch(Dispatchers.IO) {
            try {
                get<AiPreferences>()
                get<EmailPreferences>()
                get<FinanceRepository>()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to pre-warm dependencies", e)
            }
        }

        appScope.launch(Dispatchers.IO) {
            try {
                val appNotificationManager: AppNotificationManager = get()
                appNotificationManager.createNotificationChannels()
            } catch (e: Exception) {
                Log.e(TAG, "Failed to initialize notification channels", e)
            }

            try {
                InsightsScheduler.schedule(this@MoneyTrackerApp)
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule background insights", e)
            }

            try {
                // Deferred and throttled; no database scan during cold start.
                LedgerMaintenanceWorker.scheduleIfDue(this@MoneyTrackerApp, get())
            } catch (e: Exception) {
                Log.e(TAG, "Failed to schedule ledger maintenance", e)
            }
        }
    }

    /** Debug builds only: log (never crash on) main-thread disk/network access and leaks. */
    private fun enableStrictMode() {
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }

    companion object {
        private const val TAG = "MoneyTrackerApp"
    }
}
