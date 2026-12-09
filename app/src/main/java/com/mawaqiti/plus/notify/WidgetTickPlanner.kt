package com.mawaqiti.plus.notify

/**
 * v2.2.2 (W1): the pure scheduling rule of the clock widget's minute chain.
 *
 * Kept free of every Android type so [WidgetTickPlannerTest] can pin the three
 * invariants the widget depends on:
 *  1. the next tick is always the NEXT minute boundary (never the current one),
 *  2. the exact path is chosen exactly when the grant allows it,
 *  3. the fallback path always carries a 60 s window, so a deferred alarm lands
 *     inside the minute it belongs to instead of drifting a whole minute.
 */
object WidgetTickPlanner {

    const val MINUTE_MS: Long = 60_000L

    /**
     * First millisecond of the next minute, in the device's wall clock.
     *
     * A tick that lands a few milliseconds EARLY (inexact alarms may) would
     * otherwise render the same minute twice and look frozen, so the result is
     * always strictly greater than [nowMs].
     */
    fun nextMinuteBoundary(nowMs: Long): Long {
        val next = nowMs - Math.floorMod(nowMs, MINUTE_MS) + MINUTE_MS
        return if (next > nowMs) next else nowMs + MINUTE_MS
    }

    /** One armed alarm: when it fires and whether it is exact. */
    data class TickPlan(
        val triggerAtMs: Long,
        val exact: Boolean,
        val windowLengthMs: Long
    )

    /**
     * The path taken for the next render.
     *
     * Exact (API 31+ only when `canScheduleExactAlarms()` is granted) turns the
     * digits on the minute itself. Without the grant the tick is an inexact
     * idle-safe alarm inside a 60 s window, so the digits never sit more than a
     * minute behind the status bar.
     */
    fun plan(nowMs: Long, exactAllowed: Boolean): TickPlan = TickPlan(
        triggerAtMs = nextMinuteBoundary(nowMs),
        exact = exactAllowed,
        windowLengthMs = if (exactAllowed) 0L else MINUTE_MS
    )
}
