package com.moneytracker.app.notification

/**
 * Remembers the most recent notification event keys in this process, so MessagingStyle re-posts
 * and listener catch-up do not send the same message to ingestion twice.
 */
class RecentNotificationEvents(private val capacity: Int = 256) {

    private val keys = object : LinkedHashMap<String, Unit>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Unit>?): Boolean = size > capacity
    }

    /** True the first time [key] is seen (and records it), false while it is still remembered. */
    @Synchronized
    fun markIfNew(key: String): Boolean {
        if (keys.containsKey(key)) {
            keys[key] // refresh access order
            return false
        }
        keys[key] = Unit
        return true
    }
}
