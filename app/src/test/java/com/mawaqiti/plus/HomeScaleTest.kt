package com.mawaqiti.plus

import com.mawaqiti.plus.ui.home.HomeScale
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.2.2 (V-M1): the pure scale rule of the adaptive main screen. */
class HomeScaleTest {

    private val epsilon = 0.0001f

    @Test
    fun `content that fits is scaled exactly once`() {
        assertEquals(1f, HomeScale.scaleFor(naturalPx = 800, availablePx = 1200), epsilon)
        assertFalse(HomeScale.needsScroll(naturalPx = 800, availablePx = 1200))
    }

    @Test
    fun `content that exactly fills the window keeps scale 1`() {
        assertEquals(1f, HomeScale.scaleFor(naturalPx = 1200, availablePx = 1200), epsilon)
        assertFalse(HomeScale.needsScroll(naturalPx = 1200, availablePx = 1200))
    }

    @Test
    fun `a mild overflow scales by the exact ratio`() {
        assertEquals(0.8f, HomeScale.scaleFor(naturalPx = 1500, availablePx = 1200), epsilon)
        assertEquals(0.9f, HomeScale.scaleFor(naturalPx = 1000, availablePx = 900), epsilon)
        assertFalse(HomeScale.needsScroll(naturalPx = 1500, availablePx = 1200))
    }

    @Test
    fun `ratios at the floor land on 0_70`() {
        // 0.70 exactly: 1400 * 0.70 == 980.
        assertEquals(0.70f, HomeScale.scaleFor(naturalPx = 1400, availablePx = 980), epsilon)
        assertFalse(HomeScale.needsScroll(naturalPx = 1400, availablePx = 980))
        // A ratio just under 0.70 still clamps to the floor and now scrolls.
        assertEquals(0.70f, HomeScale.scaleFor(naturalPx = 1450, availablePx = 1000), epsilon)
        assertTrue(HomeScale.needsScroll(naturalPx = 1450, availablePx = 1000))
    }

    @Test
    fun `below the floor the scale never drops and the fallback is scroll`() {
        assertEquals(0.70f, HomeScale.scaleFor(naturalPx = 2000, availablePx = 1000), epsilon)
        assertEquals(0.70f, HomeScale.scaleFor(naturalPx = 9000, availablePx = 640), epsilon)
        assertTrue(HomeScale.needsScroll(naturalPx = 2000, availablePx = 1000))
        assertTrue(HomeScale.needsScroll(naturalPx = 9000, availablePx = 640))
    }

    @Test
    fun `an unmeasured pass is neutral`() {
        assertEquals(1f, HomeScale.scaleFor(naturalPx = 0, availablePx = 1000), epsilon)
        assertFalse(HomeScale.needsScroll(naturalPx = 0, availablePx = 1000))
        assertEquals(1f, HomeScale.scaleFor(naturalPx = 1000, availablePx = 0), epsilon)
        assertFalse(HomeScale.needsScroll(naturalPx = 1000, availablePx = 0))
    }
}
