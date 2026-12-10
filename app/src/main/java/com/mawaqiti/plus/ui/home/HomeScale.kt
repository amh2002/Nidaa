package com.mawaqiti.plus.ui.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import kotlin.math.roundToInt

/**
 * v2.2.2 (M1/M2): how much the home column must shrink to fit the window.
 *
 * The main screen scales itself instead of scrolling away content, so the same
 * composition holds on a 360 x 640 dp phone and on a 800 x 1280 dp tablet.
 * The rule is one pure function, [scaleFor], plus the fallback question
 * [needsScroll]; both are unit-tested in [HomeScaleTest] because they decide
 * the whole layout.
 *
 * Floor = 0.70. Below that the text stops being readable, so the screen
 * scrolls instead - and the scroll keeps the content order (dhikr, occasions
 * counter, moon phase), which is what makes the first two reachable first.
 */
object HomeScale {

    /** Hard floor: the home never renders smaller than this factor. */
    const val FLOOR: Float = 0.70f

    /**
     * @param naturalPx height of the content at 1.0 (0 while unmeasured)
     * @param availablePx height the window hands to the home
     * @return exactly 1.0 when the content fits, the exact ratio when it needs
     *         a mild shrink, and [FLOOR] when the ratio would go below it.
     */
    fun scaleFor(naturalPx: Int, availablePx: Int): Float {
        if (naturalPx <= 0 || availablePx <= 0) return 1f
        if (naturalPx <= availablePx) return 1f
        val ratio = availablePx.toFloat() / naturalPx.toFloat()
        return if (ratio < FLOOR) FLOOR else ratio
    }

    /**
     * True when even the floor is not enough, i.e. the screen must scroll.
     * A hair of tolerance keeps a 1 px rounding difference out of the decision.
     */
    fun needsScroll(naturalPx: Int, availablePx: Int): Boolean {
        if (naturalPx <= 0 || availablePx <= 0) return false
        return naturalPx.toFloat() * FLOOR > availablePx.toFloat() + 0.5f
    }

    /**
     * v2.2.3 (fix 1): the scale to render while a natural-height measurement is
     * in flight.
     *
     * The two-pass layout has one hole: the pass that re-measures (a content
     * slot was toggled, or the type scale changed) has no height yet, so
     * [scaleFor] answers 1.0 and the screen paints one frame at full size before
     * snapping back. On a large system font that frame is a visible jump.
     *
     * While `naturalPx` is still 0 the screen now renders at the scale it used
     * last ([rememberedScale]) instead. Only the very first measurement of a
     * fresh install has nothing to remember, and that one may pass through 1.0.
     *
     * @param naturalPx height at 1.0 for the current shape; 0 while unmeasured
     * @param availablePx height the window hands to the home
     * @param rememberedScale scale of the previous layout, 0 when unknown
     */
    fun renderScale(naturalPx: Int, availablePx: Int, rememberedScale: Float): Float {
        if (naturalPx > 0) return scaleFor(naturalPx, availablePx)
        if (rememberedScale <= 0f) return 1f
        return rememberedScale.coerceIn(FLOOR, 1f)
    }

    /**
     * v2.2.3 (fix 1): the height this content would have at 1.0, from a frame
     * that was laid out at [renderScale].
     *
     * The measuring frame no longer runs at 1.0 (that was the flash), so the
     * reported height is the scaled one. Every dp and every sp of the column
     * carries the same factor, so dividing it back out gives the natural height
     * the next pass expects. A 0.70 floor frame therefore still reports the
     * height the screen would have at full size.
     */
    fun naturalFromMeasurement(measuredPx: Int, renderScale: Float): Int {
        if (measuredPx <= 0) return 0
        if (renderScale <= 0f || renderScale == 1f) return measuredPx
        return (measuredPx / renderScale).roundToInt()
    }
}

/**
 * v2.2.3 (fix 1): the last fitted scale, held outside the composition.
 *
 * The home leaves the composition on every dock switch, so a `remember` (even a
 * `rememberSaveable`) inside the screen is gone when the user comes back - and
 * the first frame of the new visit would paint at 1.0, which is exactly the
 * jump the fix removes. This holder outlives the tab switch and an activity
 * recreation, and is what [HomeScale.renderScale] reads while the new visit is
 * still unmeasured.
 *
 * The very first home of a fresh process still has 0 here, so it may pass
 * through 1.0 once - there is nothing to remember yet.
 */
object HomeFitMemory {
    var lastScale by mutableFloatStateOf(0f)
}

