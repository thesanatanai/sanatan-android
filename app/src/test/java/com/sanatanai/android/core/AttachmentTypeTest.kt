package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AttachmentTypeTest {
    @Test
    fun sendsJsonAsText() {
        assertEquals("text/plain", attachmentType("application/json", "data.json"))
        assertEquals("text/plain", attachmentType("application/octet-stream", "DATA.JSON"))
        assertEquals("text/plain", attachmentType("", "data.json"))
    }

    @Test
    fun keepsSupportedTypesAndRefusesOthers() {
        assertEquals("image/png", attachmentType("image/PNG", "a.png"))
        assertNull(attachmentType("application/octet-stream", "a.bin"))
        assertNull(attachmentType("application/zip", "a.json"))
    }
}
