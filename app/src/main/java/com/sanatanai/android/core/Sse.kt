package com.sanatanai.android.core

/** What the Sanatan AI API sends while a reply is being written. */
sealed interface StreamEvent {
    data class Text(val text: String) : StreamEvent
    data object Done : StreamEvent
    data class Error(val code: String, val message: String) : StreamEvent
}

/**
 * Minimal Server-Sent Events reader. Feed it one line at a time (without the line break); it
 * returns the event's data when a blank line completes an event. Comment lines (": ping")
 * and fields other than `data` are ignored.
 */
class SseParser {
    private val data = StringBuilder()
    private var hasData = false

    fun feed(line: String): String? {
        if (line.isEmpty()) return flush()
        if (line.startsWith(":")) return null
        val colon = line.indexOf(':')
        val field = if (colon < 0) line else line.substring(0, colon)
        var value = if (colon < 0) "" else line.substring(colon + 1)
        if (value.startsWith(" ")) value = value.substring(1)
        if (field == "data") {
            if (hasData) data.append('\n')
            data.append(value)
            hasData = true
        }
        return null
    }

    /** Call when the stream ends, in case the last event was not followed by a blank line. */
    fun finish(): String? = flush()

    private fun flush(): String? {
        if (!hasData) return null
        val out = data.toString()
        data.setLength(0)
        hasData = false
        return out
    }
}

/** Turns one event's JSON into a [StreamEvent]; unknown or unreadable events give null. */
fun decodeStreamEvent(data: String): StreamEvent? {
    val obj = parsePartialJson(data) as? Json.Obj ?: return null
    return when (obj.string("type")) {
        "text" -> StreamEvent.Text(obj.string("text").orEmpty())
        "done" -> StreamEvent.Done
        "error" -> StreamEvent.Error(
            code = obj.string("code") ?: "generation_failed",
            message = obj.string("message").orEmpty(),
        )
        else -> null
    }
}
