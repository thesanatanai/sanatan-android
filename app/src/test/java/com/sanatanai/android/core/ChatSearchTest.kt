package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatSearchTest {
    @Test
    fun findsEveryMatchIgnoringCase() {
        assertEquals(listOf(0, 6), matchStarts("Karma karma", "KARMA"))
        assertEquals(listOf(0, 2), matchStarts("aaaa", "aa"))
        assertEquals(emptyList<Int>(), matchStarts("Karma", "  "))
    }

    @Test
    fun searchesTheTextAReaderSees() {
        val blocks = Markdown.parse("## Dharma\n\nThe **path** of [duty](https://example.com).\n\n- one\n- two", false)
        assertEquals(listOf("Dharma", "The path of duty.", "one", "two"), searchSegments(blocks))
    }
}
