package com.moneytracker.app

import com.moneytracker.app.worker.LedgerMaintenanceWorker
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LedgerMaintenanceScheduleTest {

    private val hour = 60L * 60 * 1000
    private val now = 1_800_000_000_000L

    @Test
    fun `first run is always due`() {
        assertTrue(LedgerMaintenanceWorker.isDue(lastRunMillis = 0L, nowMillis = now))
    }

    @Test
    fun `not due again within twelve hours`() {
        assertFalse(LedgerMaintenanceWorker.isDue(lastRunMillis = now - 2 * hour, nowMillis = now))
        assertFalse(LedgerMaintenanceWorker.isDue(lastRunMillis = now - 11 * hour, nowMillis = now))
    }

    @Test
    fun `due after twelve hours`() {
        assertTrue(LedgerMaintenanceWorker.isDue(lastRunMillis = now - 12 * hour, nowMillis = now))
    }

    @Test
    fun `clock moved backwards makes it due`() {
        assertTrue(LedgerMaintenanceWorker.isDue(lastRunMillis = now + hour, nowMillis = now))
    }
}
