package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class SiteLinkTest {
    private val id = "3f2b8c1e-9a4d-4e6b-b1f0-7c2d5a8e9f10"

    @Test
    fun readsTheChatFromASiteLink() {
        assertEquals(id, chatIdFromLink("https://sanatan.shivam.click/app/$id"))
        assertEquals(id, chatIdFromLink("https://sanatan.shivam.click/app/$id/"))
        assertEquals(id, chatIdFromLink("HTTPS://Sanatan.Shivam.Click/app/$id?utm=1#top"))
    }

    @Test
    fun namesNoChatForOtherAddresses() {
        listOf(
            null,
            "",
            "not a link",
            "https://sanatan.shivam.click/app",
            "https://sanatan.shivam.click/app/",
            "https://sanatan.shivam.click/terms",
            "https://sanatan.shivam.click/app/$id/more",
            "http://sanatan.shivam.click/app/$id",
            "https://example.com/app/$id",
            "https://sanatan.shivam.click.example.com/app/$id",
            "https://sanatan.shivam.click/app/..",
            "https://sanatan.shivam.click/app/a%2Fb",
        ).forEach { assertNull(it, chatIdFromLink(it)) }
    }
}
