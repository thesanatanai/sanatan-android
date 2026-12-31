package com.sanatanai.main.core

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
        val reply = "## Dharma\n\nThe **path** of [duty](https://example.com).\n\n- one\n- two"
        assertEquals(listOf("Dharma", "The path of duty.", "one", "two"), searchSegments(reply))
    }

    @Test
    fun leavesOutDiagramsAndTableRules() {
        val reply = "| a | b |\n|---|---|\n| 1 | 2 |\n\n```mermaid\nflowchart TD\n```"
        assertEquals(listOf("a, b", "1, 2"), searchSegments(reply))
    }
}
