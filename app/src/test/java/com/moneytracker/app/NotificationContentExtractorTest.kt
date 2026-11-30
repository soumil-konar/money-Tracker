package com.moneytracker.app

import com.moneytracker.app.notification.NotificationContentExtractor
import com.moneytracker.app.notification.NotificationEvent
import com.moneytracker.app.notification.NotificationMessage
import com.moneytracker.app.notification.NotificationSnapshot
import com.moneytracker.app.notification.RecentNotificationEvents
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationContentExtractorTest {

    private fun snapshot(
        title: String = "AD-HDFCBK",
        text: String = "",
        bigText: String = "",
        subText: String = "",
        textLines: List<String> = emptyList(),
        messages: List<NotificationMessage> = emptyList(),
        isGroupSummary: Boolean = false,
        postTimeMillis: Long = 5_000L,
    ) = NotificationSnapshot(title, text, bigText, subText, textLines, messages, isGroupSummary, postTimeMillis)

    @Test
    fun `plain notification gives one event`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(text = "Rs 500 debited from A/c XX1234", subText = "SMS"),
        )
        assertEquals(
            listOf(NotificationEvent("AD-HDFCBK", "Rs 500 debited from A/c XX1234", "SMS", 5_000L)),
            events,
        )
    }

    @Test
    fun `longer big text wins over text`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(text = "Rs 500 debited", bigText = "Rs 500 debited from A/c XX1234 to VPA swiggy@icici"),
        )
        assertEquals(1, events.size)
        assertEquals("Rs 500 debited from A/c XX1234 to VPA swiggy@icici", events[0].text)
    }

    @Test
    fun `group summary gives no events`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(text = "2 new messages", textLines = listOf("Rs 500 debited"), isGroupSummary = true),
        )
        assertTrue(events.isEmpty())
    }

    @Test
    fun `messaging style gives one event per message in order`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(
                title = "Messages",
                messages = listOf(
                    NotificationMessage("AD-HDFCBK", "Rs 500 debited from A/c XX1234", 1_000L),
                    NotificationMessage("AD-HDFCBK", "Rs 200 credited to A/c XX1234", 2_000L),
                ),
            ),
        )
        assertEquals(2, events.size)
        assertEquals("Rs 500 debited from A/c XX1234", events[0].text)
        assertEquals(1_000L, events[0].postTimeMillis)
        assertEquals("AD-HDFCBK", events[0].title)
        assertEquals("Rs 200 credited to A/c XX1234", events[1].text)
        assertEquals(2_000L, events[1].postTimeMillis)
        assertEquals("AD-HDFCBK", events[1].title)
    }

    @Test
    fun `message without a sender uses the notification title`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(
                title = "VM-SBIUPI",
                messages = listOf(
                    NotificationMessage(null, "Rs 100 debited", 1_000L),
                    NotificationMessage("  ", "Rs 200 debited", 2_000L),
                ),
            ),
        )
        assertEquals(listOf("VM-SBIUPI", "VM-SBIUPI"), events.map { it.title })
    }

    @Test
    fun `message without a timestamp uses the post time`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(messages = listOf(NotificationMessage("AD-HDFCBK", "Rs 100 debited", 0L))),
        )
        assertEquals(5_000L, events.single().postTimeMillis)
    }

    @Test
    fun `blank message is skipped`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(
                messages = listOf(
                    NotificationMessage("AD-HDFCBK", "   ", 1_000L),
                    NotificationMessage("AD-HDFCBK", "Rs 100 debited", 2_000L),
                ),
            ),
        )
        assertEquals(listOf("Rs 100 debited"), events.map { it.text })
    }

    @Test
    fun `messages take priority over inbox lines`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(
                textLines = listOf("Inbox line"),
                messages = listOf(NotificationMessage("AD-HDFCBK", "Rs 100 debited", 1_000L)),
            ),
        )
        assertEquals(listOf("Rs 100 debited"), events.map { it.text })
    }

    @Test
    fun `inbox style gives one event per line with the notification title`() {
        val events = NotificationContentExtractor.extractEvents(
            snapshot(
                title = "HDFC Bank",
                text = "2 new alerts",
                textLines = listOf("Rs 500 debited from A/c XX1234", "", "Rs 200 credited to A/c XX1234"),
            ),
        )
        assertEquals(2, events.size)
        assertEquals(listOf("HDFC Bank", "HDFC Bank"), events.map { it.title })
        assertEquals(listOf("Rs 500 debited from A/c XX1234", "Rs 200 credited to A/c XX1234"), events.map { it.text })
        assertEquals(listOf(5_000L, 5_000L), events.map { it.postTimeMillis })
    }

    @Test
    fun `all blank fields give no events`() {
        assertTrue(NotificationContentExtractor.extractEvents(snapshot(title = " ")).isEmpty())
    }

    @Test
    fun `event key includes the event time`() {
        val first = NotificationEvent("AD-HDFCBK", "Rs 100 debited", "", 1_000L)
        val second = first.copy(postTimeMillis = 2_000L)
        assertNotEquals(
            NotificationContentExtractor.eventKey("com.google.android.apps.messaging", first),
            NotificationContentExtractor.eventKey("com.google.android.apps.messaging", second),
        )
    }

    @Test
    fun `recent events remember keys and evict the oldest`() {
        val recent = RecentNotificationEvents(capacity = 2)
        assertTrue(recent.markIfNew("a"))
        assertFalse(recent.markIfNew("a"))
        assertTrue(recent.markIfNew("b"))
        assertTrue(recent.markIfNew("c"))
        assertTrue(recent.markIfNew("a"))
    }
}
