package com.nidaa.prayer.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.mawaqiti.plus.BuildConfig
import com.mawaqiti.plus.data.SettingsRepository
import kotlinx.coroutines.flow.first

/**
 * Background update check.
 *
 * Silent by contract: a disabled toggle, an offline device, an untrusted host,
 * a malformed release or any other failure returns success without UI, sound
 * or notification. Success only posts one notification per release version.
 */
class UpdateWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        return try {
            val store = UpdatesStore(context)
            val enabled = store.enabledNow()
            val now = System.currentTimeMillis()
            if (!UpdatePolicy.shouldAutoCheck(enabled, store.lastAutoCheckMs(), now)) {
                return Result.success()
            }

            val release = UpdateClient().latestRelease()
            store.markAutoChecked(now)
            val current = SemanticVersion.parse(BuildConfig.VERSION_NAME)
            if (current != null && release.version > current) {
                store.setPending(release)
                // v2.2.2 (U1/U2): keep the ledger anchored at first detection.
                store.anchorPendingUpdate(release, now)
                val language = SettingsRepository(context).settings.first().language
                // The SAME rule the foreground dialog uses decides whether the
                // 12-hour window is open; the notification is its background
                // form, so a walk to the app never shows it twice.
                val reminderDue = UpdateReminderPolicy.shouldShowReminder(
                    pending = store.pendingUpdate(),
                    installedVersionCode = VersionCodes.of(BuildConfig.VERSION_NAME),
                    nowMs = now,
                    lastReminderAtMs = store.lastReminderAtMs(),
                    lastIgnoredVersionCode = store.lastIgnoredVersionCode()
                )
                if (reminderDue) {
                    UpdateNotifier.notifyReminder(context, release, language)
                    UpdateNotifier.cancelAvailable(context)
                    store.markReminderShown(now)
                    store.markNotified(release.tag)
                } else if (store.notifiedTag() != release.tag) {
                    UpdateNotifier.notify(context, release, language)
                    store.markNotified(release.tag)
                }
            } else {
                store.setPending(null)
                store.setPendingUpdate(null)
            }
            Result.success()
        } catch (error: Throwable) {
            // Silent by design: the owner never sees an update failure.
            Result.success()
        }
    }
}
