package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpokenTextTest {
    @Test
    fun markdownIsNotReadOut() {
        val chunks = spokenChunks("## Peace\n\nBe **calm** and see [the Gita](https://example.com).\n\n```\ncode\n```")
        assertEquals(listOf("Peace", "Be calm and see the Gita."), chunks.map { it.text })
        assertTrue(chunks.none { it.hindi })
    }

    @Test
    fun devanagariGetsTheHindiVoice() {
        val chunks = spokenChunks("Krishna says:\n\n<gita>[Gita 2.47][कर्मण्येवाधिकारस्ते\\nमा फलेषु कदाचन][Act without attachment]</gita>")
        assertEquals(listOf(false, false, true, true, false), chunks.map { it.hindi })
    }

    @Test
    fun followUpButtonsAreLeftOut() {
        assertEquals(listOf("Done."), spokenChunks("Done.\n\n<chat-btn>Tell me more</chat-btn>").map { it.text })
    }

    @Test
    fun longLinesAreSplitBetweenWords() {
        assertEquals(listOf("one two", "three"), spokenChunks("one two three", maxLength = 8).map { it.text })
    }
}
