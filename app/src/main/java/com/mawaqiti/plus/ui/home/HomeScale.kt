package com.mawaqiti.plus.ui.home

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
}
