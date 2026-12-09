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

    @Test
    fun `a tick on the boundary targets the following minute`() {
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base))
    }

    @Test
    fun `a tick anywhere inside the minute targets its next boundary`() {
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base + 1))
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base + 30_000))
        assertEquals(base + minute, WidgetTickPlanner.nextMinuteBoundary(base + minute - 1))
    }

    @Test
    fun `the next boundary is always strictly in the future`() {
        for (offset in listOf(0L, 1L, 999L, 60_000L, 60_001L)) {
            assertTrue(WidgetTickPlanner.nextMinuteBoundary(base + offset) > base + offset)
        }
    }

    @Test
    fun `the exact path is chosen when the grant allows it`() {
        val plan = WidgetTickPlanner.plan(base + 12_000, exactAllowed = true)
        assertTrue(plan.exact)
        assertEquals(base + minute, plan.triggerAtMs)
        assertEquals(0L, plan.windowLengthMs)
    }

    @Test
    fun `without the grant the fallback keeps a 60 second window`() {
        val plan = WidgetTickPlanner.plan(base + 12_000, exactAllowed = false)
        assertFalse(plan.exact)
        assertEquals(base + minute, plan.triggerAtMs)
        assertEquals(minute, plan.windowLengthMs)
    }

    /**
     * The invariant the widget lives on: the render that happens at a tick arms
     * the FOLLOWING boundary, never the same one twice.
     */
    @Test
    fun `rescheduling on a render always advances one minute`() {
        var plan = WidgetTickPlanner.plan(base, exactAllowed = true)
        val seen = mutableListOf(plan.triggerAtMs)
        repeat(3) {
            plan = WidgetTickPlanner.plan(plan.triggerAtMs, exactAllowed = true)
            seen += plan.triggerAtMs
        }
        assertEquals(
            listOf(base + minute, base + 2 * minute, base + 3 * minute, base + 4 * minute),
            seen
        )
    }
}
