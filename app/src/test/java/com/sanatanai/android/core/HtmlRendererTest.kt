package com.sanatanai.android.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HtmlRendererTest {
    private val renderer = HtmlRenderer(HtmlLabels("Copy", "Canvas", "Diagram", "Expand"))
    private fun html(text: String) = renderer.render(Markdown.parse(text)).joinToString("")

    @Test
    fun chatButtonsBecomeButtonsThatFlowTogether() {
        val out = html("<chat-btn>Tell me more</chat-btn>\n<chat-btn>What is \"dharma\"?</chat-btn>")
        assertTrue(out.contains("data-send=\"Tell me more\""))
        assertTrue(out.contains("data-send=\"What is &quot;dharma&quot;?\""))
        assertTrue(out.startsWith("<p class=\"flow\">"))
    }

    @Test
    fun modelTextCannotAddMarkup() {
        val out = html("<img src=x onerror=alert(1)> <chat-btn><b>hi</b></chat-btn>")
        assertFalse(out.contains("<img"))
        assertFalse(out.contains("<b>"))
    }
}
