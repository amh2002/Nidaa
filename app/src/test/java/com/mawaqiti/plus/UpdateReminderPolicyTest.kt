package com.mawaqiti.plus

import com.nidaa.prayer.update.PendingUpdate
import com.nidaa.prayer.update.UpdateReminderPolicy
import com.nidaa.prayer.update.VersionCodes
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** v2.2.2 (V-U1): the 12-hour reminder window, entirely as a pure function. */
class UpdateReminderPolicyTest {

    private val hour = 60L * 60L * 1000L
    private val minute = 60L * 1000L
    private val now = 1_800_000_000_000L

    private val installed = VersionCodes.of("2.2.1") // 20201
    private val remote = VersionCodes.of("v2.2.2")  // 20202

    private fun pending(
        code: Long = remote,
        name: String = "2.2.2",
        anchorAt: Long = now - 12 * hour
    ) = PendingUpdate(code, name, anchorAt)

    private fun shouldShow(
        pending: PendingUpdate?,
        lastReminderAtMs: Long = 0L,
        lastIgnoredVersionCode: Long = 0L,
        installedVersionCode: Long = installed
    ) = UpdateReminderPolicy.shouldShowReminder(
        pending = pending,
        installedVersionCode = installedVersionCode,
        nowMs = now,
        lastReminderAtMs = lastReminderAtMs,
        lastIgnoredVersionCode = lastIgnoredVersionCode
    )

    // ------------------------------------------------------------ the window

    @Test
    fun `11h59 after detection is still quiet`() {
        assertFalse(shouldShow(pending(anchorAt = now - (12 * hour - minute))))
    }

    @Test
    fun `12h01 after detection opens the window`() {
        assertTrue(shouldShow(pending(anchorAt = now - (12 * hour + minute))))
    }

    @Test
    fun `exactly 12h opens the window`() {
        assertTrue(shouldShow(pending(anchorAt = now - 12 * hour)))
    }

    @Test
    fun `a reminder 5h ago keeps the dialog closed`() {
        assertFalse(
            shouldShow(pending(anchorAt = now - 30 * hour), lastReminderAtMs = now - 5 * hour)
        )
    }

    @Test
    fun `a reminder 13h ago lets the dialog return`() {
        assertTrue(
            shouldShow(pending(anchorAt = now - 30 * hour), lastReminderAtMs = now - 13 * hour)
        )
    }

    // ------------------------------------------------------------- the ignore

    @Test
    fun `an ignored release never returns`() {
        assertFalse(
            shouldShow(pending(anchorAt = now - 100 * hour), lastIgnoredVersionCode = remote)
        )
        // …not even much later: the ignore is about THIS release, not a timer.
        assertFalse(
            shouldShow(pending(anchorAt = now - 400 * hour), lastIgnoredVersionCode = remote)
        )
    }

    @Test
    fun `a release newer than the ignored one still asks`() {
        val newer = VersionCodes.of("2.2.3")
        assertTrue(
            shouldShow(
                pending(code = newer, name = "2.2.3", anchorAt = now - 13 * hour),
                lastIgnoredVersionCode = remote
            )
        )
    }

    // ------------------------------------------------------------ other gates

    @Test
    fun `no pending release means no reminder`() {
        assertFalse(shouldShow(null))
    }

    @Test
    fun `a release that is not newer than the installed one is ignored`() {
        assertFalse(shouldShow(pending(code = installed, anchorAt = now - 100 * hour)))
        assertFalse(shouldShow(pending(code = installed - 1, anchorAt = now - 100 * hour)))
    }

    @Test
    fun `a clock moved before the anchor never reminds`() {
        assertFalse(shouldShow(pending(anchorAt = now + hour)))
    }

    @Test
    fun `the version code is the tag encoded major minor patch`() {
        assertEquals(20202L, VersionCodes.of("2.2.2"))
        assertEquals(20202L, VersionCodes.of("v2.2.2"))
        assertEquals(20201L, VersionCodes.of("2.2.1"))
        assertEquals(20000L, VersionCodes.of("2.0.0"))
        assertEquals(0L, VersionCodes.of("not-a-version"))
    }
}
