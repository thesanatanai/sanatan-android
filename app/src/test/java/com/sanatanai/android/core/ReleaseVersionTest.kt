package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseVersionTest {
    @Test
    fun readsVersionsFromNamesAndTags() {
        assertEquals(listOf(1, 0, 2), ReleaseVersion.parse("android-apk-v1.0.2"))
        assertEquals(listOf(1, 0, 57), ReleaseVersion.parse("v1.0.57"))
        assertEquals(listOf(2, 1), ReleaseVersion.parse("2.1"))
        assertEquals(listOf(1, 2, 3, 4), ReleaseVersion.parse(" 1.2.3.4 "))
        assertEquals("1.0.2", ReleaseVersion.normalize("android-apk-v1.0.2"))
    }

    @Test
    fun ignoresAnythingThatIsNotAVersion() {
        assertNull(ReleaseVersion.parse("nightly"))
        assertNull(ReleaseVersion.parse("android-apk-v1.0.2-beta"))
        assertNull(ReleaseVersion.parse("website-v3.1.0"))
        assertNull(ReleaseVersion.parse("7"))
        assertNull(ReleaseVersion.parse("1..2"))
        assertNull(ReleaseVersion.parse("99999999999.1"))
        assertNull(ReleaseVersion.parse(""))
    }

    @Test
    fun comparesNumberByNumberNotAsText() {
        assertTrue(ReleaseVersion.isNewer("1.0.10", "1.0.9"))
        assertTrue(ReleaseVersion.isNewer("android-apk-v1.1.0", "1.0.57"))
        assertTrue(ReleaseVersion.isNewer("2.0", "1.99.99"))
        assertFalse(ReleaseVersion.isNewer("1.0.9", "1.0.10"))
    }

    @Test
    fun equalVersionsAreNotNewerEvenWithDifferentLength() {
        assertFalse(ReleaseVersion.isNewer("1.0", "1.0.0"))
        assertFalse(ReleaseVersion.isNewer("1.0.2", "1.0.2"))
        assertEquals(0, ReleaseVersion.compare(listOf(1, 0), listOf(1, 0, 0)))
        assertTrue(ReleaseVersion.isNewer("1.0.0.1", "1.0"))
    }

    @Test
    fun neverOffersAnUpdateWhenEitherSideIsNotAVersion() {
        assertFalse(ReleaseVersion.isNewer("latest", "1.0.0"))
        assertFalse(ReleaseVersion.isNewer("9.9.9", "dev"))
    }
}
