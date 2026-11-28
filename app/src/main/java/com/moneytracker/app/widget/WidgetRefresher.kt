package com.moneytracker.app.widget

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Coalesces home-screen widget refreshes. Ledger reconciles can fire several times in a row
 * (an SMS and a notification for the same payment, an SMS import, a backup restore); each one
 * used to redraw every widget. Requests within [DEBOUNCE_MILLIS] now produce one refresh.
 */
object WidgetRefresher {
    const val DEBOUNCE_MILLIS = 2_000L

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private var pending: Job? = null

    @Synchronized
    fun requestRefresh(context: Context) {
        val appContext = context.applicationContext
        pending?.cancel()
        pending = scope.launch {
            delay(DEBOUNCE_MILLIS)
            SafeSpendGlanceWidget.updateAllWidgets(appContext)
            BudgetWidgetProvider.updateAllWidgets(appContext)
        }
    }
}
