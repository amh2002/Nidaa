package com.mawaqiti.plus

import com.mawaqiti.plus.notify.WidgetTickPlanner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * v2.2.2 (V-W1): the pure scheduling rules of the clock widget's minute chain.
 */
class WidgetTickPlannerTest {

    private val minute = 60_000L

    /** Any whole minute, so the cases read as wall-clock minutes. */
    private val base = 1_700_000_040_000L - (1_700_000_040_000L % minute)

    /** An arbitrary elapsed-realtime origin (device uptime). */
    private val uptime = 12_345_678L

    @Test
    fun `a tick on the boundary targets the following minute`() {
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base))
        assertEquals(minute, WidgetTickPlanner.delayToNextMinuteBoundary(base))
    }

    @Test
    fun `a tick anywhere inside the minute targets its next boundary`() {
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base + 1))
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base + 30_000))
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base + minute - 1))
        assertEquals(1L, WidgetTickPlanner.delayToNextMinuteBoundary(base + minute - 1))
    }

    @Test
    fun `the next boundary is always strictly in the future`() {
        for (offset in listOf(0L, 1L, 999L, 60_000L, 60_001L)) {
            assertTrue(WidgetTickPlanner.nextMinuteBoundary(base + offset) > base + offset)
        }
        for (offset in listOf(0L, 1L, 999L, 59_999L)) {
            val delay = WidgetTickPlanner.delayToNextMinuteBoundary(base + offset)
            assertTrue("delay $delay", delay in 1..minute)
        }
    }

    @Test
    fun `the exact path is chosen when the grant allows it`() {
        val plan = WidgetTickPlanner.plan(base + 12_000, uptime, exactAllowed = true)
        assertTrue(plan.exact)
        assertEquals(48_000L, plan.delayMs)
        assertEquals(uptime + 48_000L, plan.triggerAtElapsedMs)
        assertEquals(0L, plan.windowLengthMs)
    }

    @Test
    fun `without the grant the fallback keeps a 60 second window`() {
        val plan = WidgetTickPlanner.plan(base + 12_000, uptime, exactAllowed = false)
        assertFalse(plan.exact)
        assertEquals(uptime + 48_000L, plan.triggerAtElapsedMs)
        assertEquals(minute, plan.windowLengthMs)
    }

    /**
     * The alarm rides the elapsed timeline, so a wall-clock correction between
     * arming and firing cannot move it: the delay is fixed at arm time.
     */
    @Test
    fun `the armed trigger does not depend on the wall clock afterwards`() {
        val plan = WidgetTickPlanner.plan(base + 12_000, uptime, exactAllowed = true)
        assertEquals(uptime + 48_000L, plan.triggerAtElapsedMs)
        // The same plan is 48 s away in wall-clock terms at arm time…
        assertEquals(48_000L, plan.delayMs)
        // …and nothing in it is stored as a wall-clock instant that a clock
        // jump could reinterpret.
        assertTrue(plan.triggerAtElapsedMs > uptime)
    }

    /**
     * The invariant the widget lives on: the render that happens at a tick arms
     * the FOLLOWING boundary, never the same one twice.
     */
    @Test
    fun `rescheduling on a render always advances one minute`() {
        var wall = base
        var elapsed = uptime
        val seen = mutableListOf<Long>()
        repeat(4) {
            val plan = WidgetTickPlanner.plan(wall, elapsed, exactAllowed = true)
            seen += plan.triggerAtElapsedMs
            // The tick fires exactly at its elapsed instant; the wall clock has
            // advanced by the same amount because the clocks ran together.
            wall += plan.delayMs
            elapsed = plan.triggerAtElapsedMs
        }
        assertEquals(
            listOf(
                uptime + minute,
                uptime + 2 * minute,
                uptime + 3 * minute,
                uptime + 4 * minute
            ),
            seen
        )
    }
}
