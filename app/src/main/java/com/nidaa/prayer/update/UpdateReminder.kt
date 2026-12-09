package com.nidaa.prayer.update

import org.json.JSONObject

/**
 * v2.2.2 (U1): the release the owner has been told about, and when.
 *
 * [anchorAt] is the moment the release was FIRST detected and never moves while
 * the same release stays pending, so the 12-hour window is measured from
 * detection and not from the last time the app happened to look. The entry is
 * persisted in the updater's own DataStore (the same store that already carries
 * the delivered-release ledger), so it survives process death.
 */
data class PendingUpdate(
    val remoteVersionCode: Long,
    val remoteVersionName: String,
    val anchorAt: Long
) {

    fun storageJson(): String = JSONObject()
        .put(KEY_CODE, remoteVersionCode)
        .put(KEY_NAME, remoteVersionName)
        .put(KEY_ANCHOR, anchorAt)
        .toString()

    companion object {
        private const val KEY_CODE = "remoteVersionCode"
        private const val KEY_NAME = "remoteVersionName"
        private const val KEY_ANCHOR = "anchorAt"

        fun fromStorage(json: String?): PendingUpdate? {
            if (json.isNullOrBlank()) return null
            val root = runCatching { JSONObject(json) }.getOrNull() ?: return null
            val code = root.optLong(KEY_CODE, 0L)
            val name = root.optString(KEY_NAME).takeIf { it.isNotBlank() } ?: return null
            val anchor = root.optLong(KEY_ANCHOR, 0L)
            if (code <= 0L || anchor <= 0L) return null
            return PendingUpdate(code, name, anchor)
        }
    }
}

/**
 * The comparison key of a version.
 *
 * GitHub releases carry a tag, not an Android `versionCode`, so the reminder
 * compares the tag-encoded code on both sides: `major * 10000 + minor * 100 +
 * patch`. `BuildConfig.VERSION_CODE` stays the Play-style counter and is never
 * mixed into this comparison.
 */
object VersionCodes {

    fun of(versionName: String?): Long {
        val version = SemanticVersion.parse(versionName) ?: return 0L
        return version.major.toLong() * 10_000L +
            version.minor.toLong() * 100L +
            version.patch.toLong()
    }
}

/**
 * v2.2.2 (U2): the pure rule behind the polite reminder.
 *
 * A reminder is shown only when ALL of these hold:
 *  - a release is pending,
 *  - it is newer than the installed version,
 *  - at least 12 hours passed since it was detected ([PendingUpdate.anchorAt]),
 *  - no reminder was shown in the last 12 hours,
 *  - the owner did not already ignore this exact release.
 *
 * Every input is a plain value, so the whole matrix is unit-tested without a
 * device clock or a DataStore.
 */
object UpdateReminderPolicy {

    /** The owner-facing quiet period, in both directions. */
    const val WINDOW_MS: Long = 12L * 60L * 60L * 1000L

    fun shouldShowReminder(
        pending: PendingUpdate?,
        installedVersionCode: Long,
        nowMs: Long,
        lastReminderAtMs: Long,
        lastIgnoredVersionCode: Long
    ): Boolean {
        if (pending == null) return false
        if (pending.remoteVersionCode <= installedVersionCode) return false
        if (nowMs < pending.anchorAt) return false
        if (nowMs - pending.anchorAt < WINDOW_MS) return false
        if (lastReminderAtMs > 0L && nowMs - lastReminderAtMs < WINDOW_MS) return false
        if (pending.remoteVersionCode == lastIgnoredVersionCode) return false
        return true
    }
}
