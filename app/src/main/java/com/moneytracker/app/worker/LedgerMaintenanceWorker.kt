package com.moneytracker.app.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.moneytracker.app.data.local.SetupPreferences
import com.moneytracker.app.data.repo.FinanceRepository
import java.util.concurrent.TimeUnit

/**
 * Ledger maintenance (one-time legacy cleanup, balance reconcile, recurring suggestions,
 * 14-day dedupe). It used to run inside Application.onCreate on every cold start, competing
 * with the first frame for the database. It now runs as deferred background work, at most
 * once every [MIN_INTERVAL_MILLIS]. New messages are still reconciled and deduplicated as they
 * arrive, so skipping a launch does not leave the ledger stale.
 */
class LedgerMaintenanceWorker(
    appContext: Context,
    params: WorkerParameters,
    private val repository: FinanceRepository,
    private val setupPreferences: SetupPreferences,
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        repository.bootstrap()
        repository.reconcileTransferPairs()
        // Opt-in privacy cleanup; a no-op while the setting is Forever.
        repository.applyMessageRetention()
        setupPreferences.markLedgerMaintenanceRun(System.currentTimeMillis())
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "ledger_maintenance"
        const val MIN_INTERVAL_MILLIS = 12L * 60 * 60 * 1000
        private const val START_DELAY_SECONDS = 10L

        fun isDue(lastRunMillis: Long, nowMillis: Long): Boolean =
            lastRunMillis <= 0L || nowMillis - lastRunMillis !in 0 until MIN_INTERVAL_MILLIS

        /** Enqueues maintenance if it is due. Cheap enough to call from Application.onCreate. */
        fun scheduleIfDue(context: Context, setupPreferences: SetupPreferences) {
            if (!isDue(setupPreferences.lastLedgerMaintenanceMillis(), System.currentTimeMillis())) return
            val request = OneTimeWorkRequestBuilder<LedgerMaintenanceWorker>()
                .setInitialDelay(START_DELAY_SECONDS, TimeUnit.SECONDS)
                .build()
            WorkManager.getInstance(context)
                .enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.KEEP, request)
        }
    }
}
