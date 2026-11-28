package com.moneytracker.app.ui

import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Emits the first value immediately, then collapses quick bursts: of several values arriving
 * within [timeoutMillis] of each other, only the last is emitted.
 *
 * Room re-emits the whole result for every write to a watched table. One incoming transaction
 * triggers several writes in a row (insert, reconcile, dedupe, FTS triggers), so without this
 * the UI re-processes the full transaction list for each of them.
 */
@OptIn(FlowPreview::class)
fun <T> Flow<T>.debounceAfterFirst(timeoutMillis: Long): Flow<T> = flow {
    val isFirst = AtomicBoolean(true)
    emitAll(this@debounceAfterFirst.debounce { if (isFirst.getAndSet(false)) 0L else timeoutMillis })
}
