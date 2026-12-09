package com.mawaqiti.plus.notify

/**
 * v2.2.2 (W1): the pure scheduling rule of the clock widget's minute chain.
 *
 * Kept free of every Android type so [WidgetTickPlannerTest] can pin the
 * invariants the widget depends on:
 *  1. the next tick is always the NEXT minute boundary (never the current one),
 *  2. the exact path is chosen exactly when the grant allows it,
 *  3. the fallback path always carries a 60 s window,
 *  4. the alarm is armed on the ELAPSED timeline, a fixed delay from now.
 *
 * (4) is a measured fix, not a preference. An RTC alarm armed during
 * BOOT_COMPLETED is mapped with the boot-time wall clock; on the test emulator
 * that clock was a day behind the host, so the tick for 17:33 was stored with
 * `whenElapsed = now + 23:59:41` and never fired - the widget showed its
 * boot-time render until the app was opened. A delay on the elapsed timeline
 * cannot be poisoned by a later wall-clock correction, and a real clock change
 * re-arms the chain through ACTION_TIME_CHANGED anyway.
 */
object WidgetTickPlanner {

    const val MINUTE_MS: Long = 60_000L

    /**
     * Milliseconds from [nowMs] (wall clock) to the first millisecond of the
     * next minute. A tick that lands a few milliseconds EARLY (inexact alarms
     * may) would otherwise render the same minute twice and look frozen, so the
     * result is always in `1..60_000`.
     */
    fun delayToNextMinuteBoundary(nowMs: Long): Long {
        val intoMinute = Math.floorMod(nowMs, MINUTE_MS)
        val delay = MINUTE_MS - intoMinute
        return if (delay in 1..MINUTE_MS) delay else MINUTE_MS
    }

    /** First millisecond of the next minute, in the device's wall clock. */
    fun nextMinuteBoundary(nowMs: Long): Long = nowMs + delayToNextMinuteBoundary(nowMs)

    /** One armed alarm: when it fires (elapsed timeline) and whether it is exact. */
    data class TickPlan(
        val triggerAtElapsedMs: Long,
        val delayMs: Long,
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
    fun plan(nowWallMs: Long, nowElapsedMs: Long, exactAllowed: Boolean): TickPlan {
        val delay = delayToNextMinuteBoundary(nowWallMs)
        return TickPlan(
            triggerAtElapsedMs = nowElapsedMs + delay,
            delayMs = delay,
            exact = exactAllowed,
            windowLengthMs = if (exactAllowed) 0L else MINUTE_MS
        )
    }
}
