package com.moneytracker.app

import com.moneytracker.app.ui.debounceAfterFirst
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class DebounceAfterFirstTest {

    @Test
    fun `first value is emitted without waiting and a later burst collapses to its last value`() = runTest {
        val source = flow {
            emit(1)
            delay(500)
            emit(2)
            emit(3)
            emit(4)
            delay(500)
            emit(5)
        }

        val result = source.debounceAfterFirst(timeoutMillis = 100).toList()

        // 1 comes straight away, 2 and 3 are replaced by 4 within the burst, 5 follows alone.
        assertEquals(listOf(1, 4, 5), result)
    }

    @Test
    fun `a single value is emitted`() = runTest {
        assertEquals(listOf(7), flow { emit(7) }.debounceAfterFirst(100).toList())
    }
}
