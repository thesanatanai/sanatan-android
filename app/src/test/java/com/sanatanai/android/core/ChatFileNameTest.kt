package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatFileNameTest {
    @Test
    fun usesTheTitle() {
        assertEquals("About Arjuna.sanatan", chatFileName("About Arjuna"))
        assertEquals("गीता अध्याय 2.sanatan", chatFileName("गीता: अध्याय 2?"))
    }

    @Test
    fun dropsWhatFileSystemsRefuse() {
        assertEquals("etc passwd.sanatan", chatFileName("../../etc/passwd"))
        assertEquals("chat.sanatan", chatFileName("  ...  "))
    }

    @Test
    fun cutsLongTitlesBetweenCharacters() {
        assertEquals("a".repeat(59) + "🙏.sanatan", chatFileName("a".repeat(59) + "🙏🙏"))
    }
}
