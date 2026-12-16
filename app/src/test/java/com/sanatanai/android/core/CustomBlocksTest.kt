package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CustomBlocksTest {
    @Test
    fun readsAShloka() {
        val g = parseGita("[Geeta chapter 1, verse 1][धर्मक्षेत्रे\\nकुरुक्षेत्रे][meaning here]")!!
        assertEquals("Geeta chapter 1, verse 1", g.heading)
        assertEquals("धर्मक्षेत्रे\nकुरुक्षेत्रे", g.shloka)
        assertEquals("meaning here", g.meaning)
    }

    @Test
    fun acceptsADoubleEscapedNewlineAndAnEmptyMeaning() {
        val g = parseGita("[h][a\\\\nb][]")!!
        assertEquals("a\nb", g.shloka)
        assertEquals("", g.meaning)
    }

    @Test
    fun showsWhatHasArrivedWhileStreaming() {
        val g = parseGita("[Gita 2.47][कर्मण्येवाधिकारस्ते")!!
        assertEquals("Gita 2.47", g.heading)
        assertEquals("कर्मण्येवाधिकारस्ते", g.shloka)
        assertNull(parseGita("no brackets"))
        assertNull(parseGita(""))
    }

    @Test
    fun sortsTimelineBlocksByIndexAndKeepsUnindexedLast() {
        val items = parseTimeline(
            """[{"heading":"late","index":2},{"heading":"typing"},{"time":"6:00 am","heading":"first","index":1}]""",
        )!!
        assertEquals(listOf("first", "late", "typing"), items.map { it.heading })
        assertEquals("6:00 am", items[0].time)
    }

    @Test
    fun readsAPartialTimeline() {
        val items = parseTimeline("""[{"time":"6","heading":"Wake","text":"Do some exer""")!!
        assertEquals(1, items.size)
        assertEquals("Do some exer", items[0].text)
        assertNull(parseTimeline("not an array"))
    }

    @Test
    fun metersFollowTheHtmlRules() {
        val attrs = parseAttributes("""min="0" max='100' low=30 high="70" optimum="90" value="50" """)
        val meter = meterFrom(attrs)
        assertEquals(0.5f, meter.fraction(), 0.0001f)
        assertEquals(MeterLevel.Warning, meter.level()) // middle zone, optimum is in the high zone
        assertEquals(MeterLevel.Good, meter.copy(value = 95.0).level())
        assertEquals(MeterLevel.Bad, meter.copy(value = 10.0).level())
        assertEquals(1f, meter.copy(value = 500.0).fraction(), 0.0f)
        assertEquals(MeterSpec(0.0, 0.0, 1.0), meterFrom(emptyMap()))
    }
}
