package com.moneytracker.app

import com.moneytracker.app.data.local.MessageRetention
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.TimeUnit

class MessageRetentionTest {

    private val now = 1_800_000_000_000L

    @Test
    fun `forever is the default and never clears anything`() {
        assertEquals(MessageRetention.FOREVER, MessageRetention.fromName(null))
        assertEquals(MessageRetention.FOREVER, MessageRetention.fromName("garbage"))
        assertNull(MessageRetention.FOREVER.cutoffMillis(now))
    }

    @Test
    fun `cutoff is the chosen number of days before now`() {
        assertEquals(now - TimeUnit.DAYS.toMillis(90), MessageRetention.NINETY_DAYS.cutoffMillis(now))
        assertEquals(now - TimeUnit.DAYS.toMillis(365), MessageRetention.ONE_YEAR.cutoffMillis(now))
    }

    @Test
    fun `only a shorter period needs the delete confirmation`() {
        // choosing X while currently on Y: X.isShorterThan(Y)
        assertTrue(MessageRetention.NINETY_DAYS.isShorterThan(MessageRetention.FOREVER))
        assertTrue(MessageRetention.ONE_YEAR.isShorterThan(MessageRetention.FOREVER))
        assertTrue(MessageRetention.NINETY_DAYS.isShorterThan(MessageRetention.ONE_YEAR))
        assertFalse(MessageRetention.FOREVER.isShorterThan(MessageRetention.NINETY_DAYS))
        assertFalse(MessageRetention.ONE_YEAR.isShorterThan(MessageRetention.NINETY_DAYS))
        assertFalse(MessageRetention.ONE_YEAR.isShorterThan(MessageRetention.ONE_YEAR))
    }
}
