package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SseTest {
    private fun events(raw: String): List<String> {
        val parser = SseParser()
        val out = ArrayList<String>()
        raw.split("\n").forEach { line -> parser.feed(line)?.let { out += it } }
        parser.finish()?.let { out += it }
        return out
    }

    @Test
    fun readsEventsSeparatedByBlankLines() {
        val raw = "data: {\"type\":\"text\",\"text\":\"Arjuna is \"}\n\ndata: {\"type\":\"done\"}\n\n"
        assertEquals(listOf("{\"type\":\"text\",\"text\":\"Arjuna is \"}", "{\"type\":\"done\"}"), events(raw))
    }

    @Test
    fun skipsKeepAliveCommentsAndOtherFields() {
        val raw = ": ping\n\nevent: message\nid: 4\ndata:no-space\n\n: ping\n\n"
        assertEquals(listOf("no-space"), events(raw))
    }

    @Test
    fun joinsMultipleDataLines() {
        assertEquals(listOf("a\nb"), events("data: a\ndata: b\n\n"))
    }

    @Test
    fun emitsTheLastEventEvenWithoutABlankLine() {
        assertEquals(listOf("x"), events("data: x"))
    }

    @Test
    fun decodesStreamEvents() {
        assertEquals(StreamEvent.Text("hi"), decodeStreamEvent("""{"type":"text","text":"hi"}"""))
        assertEquals(StreamEvent.Done, decodeStreamEvent("""{"type":"done"}"""))
        assertEquals(
            StreamEvent.Error("no_answer", "Nothing came back"),
            decodeStreamEvent("""{"type":"error","code":"no_answer","message":"Nothing came back"}"""),
        )
        assertNull(decodeStreamEvent("""{"type":"mystery"}"""))
        assertNull(decodeStreamEvent("not json"))
    }
}
