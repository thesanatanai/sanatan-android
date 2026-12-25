package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ChatFileNameTest {
    @Test
    fun usesTheTitle() {
        assertEquals("About Arjuna.sanatan.json", chatFileName("About Arjuna"))
        assertEquals("गीता अध्याय 2.sanatan.json", chatFileName("गीता: अध्याय 2?"))
    }

    @Test
    fun dropsWhatFileSystemsRefuse() {
        assertEquals("etc passwd.sanatan.json", chatFileName("../../etc/passwd"))
        assertEquals("chat.sanatan.json", chatFileName("  ...  "))
    }

    @Test
    fun cutsLongTitlesBetweenCharacters() {
        assertEquals("a".repeat(59) + "🙏.sanatan.json", chatFileName("a".repeat(59) + "🙏🙏"))
    }
}
