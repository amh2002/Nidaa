package com.mawaqiti.plus

import com.mawaqiti.plus.ui.home.HomeScale
import kotlin.math.roundToInt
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

    // ---- v2.2.3 (fix 1): no 1.0 flash while a re-measure is in flight ----

    @Test
    fun `a re-measure paints at the last known scale, not at 1_0`() {
        // Nothing measured yet, 0.80 remembered -> keep 0.80.
        assertEquals(0.80f, HomeScale.renderScale(0, 1200, 0.80f), epsilon)
        // Nothing measured, nothing remembered (the first pass ever) -> 1.0.
        assertEquals(1f, HomeScale.renderScale(0, 1200, 0f), epsilon)
        // A measured shape keeps the exact rule, whatever was remembered.
        assertEquals(0.80f, HomeScale.renderScale(1500, 1200, 0.95f), epsilon)
        assertEquals(1f, HomeScale.renderScale(900, 1200, 0.70f), epsilon)
    }

    @Test
    fun `a remembered scale stays between the floor and 1_0`() {
        assertEquals(HomeScale.FLOOR, HomeScale.renderScale(0, 1200, 0.2f), epsilon)
        assertEquals(1f, HomeScale.renderScale(0, 1200, 1.4f), epsilon)
    }

    @Test
    fun `a frame laid out below 1_0 reports its natural height`() {
        assertEquals(1400, HomeScale.naturalFromMeasurement(980, 0.70f))
        assertEquals(1500, HomeScale.naturalFromMeasurement(1200, 0.80f))
        // A 1.0 frame is reported unchanged, and an empty one stays empty.
        assertEquals(1234, HomeScale.naturalFromMeasurement(1234, 1f))
        assertEquals(1234, HomeScale.naturalFromMeasurement(1234, 0f))
        assertEquals(0, HomeScale.naturalFromMeasurement(0, 0.80f))
    }

    @Test
    fun `measure at the last scale then re-fit is stable`() {
        // The re-measuring frame paints at 0.75 and reports 1200 px; that is
        // 1600 px at 1.0, so the next pass asks for 0.75 again - no jump, and
        // no second correction.
        val available = 1200
        val lastScale = 0.75f
        val measured = (1600 * lastScale).roundToInt()
        val natural = HomeScale.naturalFromMeasurement(measured, lastScale)
        assertEquals(1600, natural)
        assertEquals(lastScale, HomeScale.scaleFor(natural, available), epsilon)
        assertEquals(lastScale, HomeScale.renderScale(0, available, lastScale), epsilon)
    }
}
