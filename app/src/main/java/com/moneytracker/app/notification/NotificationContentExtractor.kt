package com.moneytracker.app.notification

/** One message inside a MessagingStyle notification. */
data class NotificationMessage(
    val senderName: String?,
    val text: String,
    val timestampMillis: Long,
)

/** Plain-data copy of the notification fields the ingestion pipeline reads. */
data class NotificationSnapshot(
    val title: String,
    val text: String,
    val bigText: String,
    val subText: String,
    val textLines: List<String>,
    val messages: List<NotificationMessage>,
    val isGroupSummary: Boolean,
    val postTimeMillis: Long,
)

/** One candidate alert to send to ingestion. */
data class NotificationEvent(
    val title: String,
    val text: String,
    val subText: String,
    val postTimeMillis: Long,
)

/**
 * Turns a notification into ingestion events. Group summaries give nothing (their children are
 * posted separately), MessagingStyle gives one event per message, InboxStyle one per line, and any
 * other notification gives a single event from its big text or text.
 */
object NotificationContentExtractor {

    fun extractEvents(s: NotificationSnapshot): List<NotificationEvent> {
        if (s.isGroupSummary) return emptyList()

        val title = s.title.trim()
        val subText = s.subText.trim()

        val messages = s.messages.filter { it.text.isNotBlank() }
        if (messages.isNotEmpty()) {
            return messages.map { message ->
                NotificationEvent(
                    title = message.senderName?.trim()?.takeIf { it.isNotBlank() } ?: title,
                    text = message.text.trim(),
                    subText = subText,
                    postTimeMillis = if (message.timestampMillis > 0) message.timestampMillis else s.postTimeMillis,
                )
            }
        }

        val lines = s.textLines.map { it.trim() }.filter { it.isNotBlank() }
        if (lines.isNotEmpty()) {
            return lines.map { line ->
                NotificationEvent(title = title, text = line, subText = subText, postTimeMillis = s.postTimeMillis)
            }
        }

        val text = s.text.trim()
        val bigText = s.bigText.trim()
        val fullText = when {
            bigText.isNotBlank() && bigText.length > text.length -> bigText
            text.isNotBlank() -> text
            else -> bigText
        }
        if (title.isBlank() && fullText.isBlank()) return emptyList()
        return listOf(NotificationEvent(title = title, text = fullText, subText = subText, postTimeMillis = s.postTimeMillis))
    }

    fun eventKey(packageName: String, e: NotificationEvent): String =
        "$packageName|${e.title}|${e.text}|${e.postTimeMillis}"
}
