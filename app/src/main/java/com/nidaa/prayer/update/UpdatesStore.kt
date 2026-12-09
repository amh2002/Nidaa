package com.nidaa.prayer.update

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.updatesDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "nidaa_updates"
)

/**
 * Updater-only preferences. Kept in a separate DataStore file so the updater
 * package stays isolated from the prayer settings store.
 *
 * `updates_enabled` is the owner-visible opt-out (default ON). The other keys
 * make the 24-hour cadence and the one-notification-per-release rule survive
 * process death.
 */
class UpdatesStore(context: Context) {

    private val appContext = context.applicationContext

    private val preferences = appContext.updatesDataStore.data
        .catch { error ->
            if (error is IOException) emit(emptyPreferences()) else throw error
        }

    val enabled: Flow<Boolean> = preferences.map { it[Keys.enabled] ?: true }

    suspend fun enabledNow(): Boolean = enabled.first()

    suspend fun lastAutoCheckMs(): Long =
        preferences.first()[Keys.lastAutoCheck] ?: 0L

    suspend fun markAutoChecked(nowMs: Long) = edit { it[Keys.lastAutoCheck] = nowMs }

    suspend fun notifiedTag(): String? =
        preferences.first()[Keys.notifiedTag]?.takeIf { it.isNotBlank() }

    suspend fun markNotified(tag: String) = edit { it[Keys.notifiedTag] = tag }

    suspend fun pendingRelease(): ReleaseInfo? =
        ReleaseInfo.fromStorage(preferences.first()[Keys.pending])

    suspend fun setPending(release: ReleaseInfo?) = edit { prefs ->
        if (release == null) prefs.remove(Keys.pending)
        else prefs[Keys.pending] = release.storageJson()
    }

    suspend fun setEnabled(enabled: Boolean) = edit { it[Keys.enabled] = enabled }

    // ------------------------------------------------- pending update (U1)

    /** The release the owner has been told about, or null. */
    suspend fun pendingUpdate(): PendingUpdate? =
        PendingUpdate.fromStorage(preferences.first()[Keys.pendingUpdate])

    /**
     * Records a detected release. The anchor is kept while the SAME release
     * stays pending, so repeatedly opening the app cannot push the 12-hour
     * window forward.
     */
    suspend fun anchorPendingUpdate(release: ReleaseInfo, nowMs: Long) = edit { prefs ->
        val code = VersionCodes.of(release.version.toString())
        val existing = PendingUpdate.fromStorage(prefs[Keys.pendingUpdate])
        val anchor = if (existing != null && existing.remoteVersionCode == code) {
            existing.anchorAt
        } else {
            nowMs
        }
        prefs[Keys.pendingUpdate] = PendingUpdate(
            remoteVersionCode = code,
            remoteVersionName = release.version.toString(),
            anchorAt = anchor
        ).storageJson()
    }

    suspend fun setPendingUpdate(pending: PendingUpdate?) = edit { prefs ->
        if (pending == null) prefs.remove(Keys.pendingUpdate)
        else prefs[Keys.pendingUpdate] = pending.storageJson()
    }

    suspend fun lastReminderAtMs(): Long = preferences.first()[Keys.lastReminderAt] ?: 0L

    suspend fun markReminderShown(nowMs: Long) = edit { it[Keys.lastReminderAt] = nowMs }

    suspend fun lastIgnoredVersionCode(): Long =
        preferences.first()[Keys.lastIgnoredVersionCode] ?: 0L

    suspend fun ignoreVersion(versionCode: Long) = edit { it[Keys.lastIgnoredVersionCode] = versionCode }

    // ---------------------------------------------------------- install log

    /** Last user-initiated install attempt, or null when none was recorded. */
    val lastInstallAttempt: Flow<InstallAttempt?> = preferences.map { prefs ->
        val at = prefs[Keys.lastInstallAt] ?: return@map null
        val status = prefs[Keys.lastInstallStatus] ?: InstallStatusCode.FAILURE
        val outcome = prefs[Keys.lastInstallOutcome]
            ?.let { runCatching { InstallOutcome.valueOf(it) }.getOrNull() }
            ?: InstallOutcome.fromStatusCode(status)
        InstallAttempt(
            timestampMs = at,
            statusCode = status,
            outcome = outcome,
            message = prefs[Keys.lastInstallMessage]?.takeIf { it.isNotBlank() }
        )
    }

    suspend fun lastInstallAttemptNow(): InstallAttempt? = lastInstallAttempt.first()

    suspend fun recordInstallAttempt(attempt: InstallAttempt) = edit { prefs ->
        prefs[Keys.lastInstallAt] = attempt.timestampMs
        prefs[Keys.lastInstallStatus] = attempt.statusCode
        prefs[Keys.lastInstallOutcome] = attempt.outcome.name
        val message = attempt.message?.takeIf { it.isNotBlank() }
        if (message == null) prefs.remove(Keys.lastInstallMessage)
        else prefs[Keys.lastInstallMessage] = message
    }

    private suspend fun edit(block: (androidx.datastore.preferences.core.MutablePreferences) -> Unit) {
        appContext.updatesDataStore.edit { prefs -> block(prefs) }
    }

    private object Keys {
        val enabled = booleanPreferencesKey("updates_enabled")
        val lastAutoCheck = longPreferencesKey("last_auto_check_ms")
        val notifiedTag = stringPreferencesKey("last_notified_tag")
        val pending = stringPreferencesKey("pending_release")
        val lastInstallAt = longPreferencesKey("last_install_at_ms")
        val lastInstallStatus = intPreferencesKey("last_install_status")
        val lastInstallOutcome = stringPreferencesKey("last_install_outcome")
        val lastInstallMessage = stringPreferencesKey("last_install_message")
        // v2.2.2 (U1): the polite-reminder ledger, same store as the delivered
        // notification tag above.
        val pendingUpdate = stringPreferencesKey("pending_update")
        val lastReminderAt = longPreferencesKey("last_reminder_at_ms")
        val lastIgnoredVersionCode = longPreferencesKey("last_ignored_version_code")
    }
}
