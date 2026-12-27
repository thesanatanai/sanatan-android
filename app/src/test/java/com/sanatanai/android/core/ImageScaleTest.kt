package com.sanatanai.android.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ImageScaleTest {
    @Test
    fun theLongSideIsBroughtDownToTheLimit() {
        assertEquals(2048 to 1536, fitWithin(4000, 3000, 2048))
        assertEquals(1536 to 2048, fitWithin(3000, 4000, 2048))
    }

    @Test
    fun smallImagesKeepTheirSize() {
        assertEquals(800 to 600, fitWithin(800, 600, 2048))
    }
}
