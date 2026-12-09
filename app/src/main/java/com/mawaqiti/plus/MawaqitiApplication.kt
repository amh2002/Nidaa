package com.mawaqiti.plus

import android.app.Application
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import androidx.core.content.ContextCompat
import com.mawaqiti.plus.data.SettingsRepository
import com.mawaqiti.plus.notify.ClockWidgetUpdater
import com.mawaqiti.plus.notify.NotificationChannels
import com.mawaqiti.plus.notify.NotificationScheduler
import com.mawaqiti.plus.notify.WidgetUpdater
import com.nidaa.prayer.update.UpdateNotifier
import com.nidaa.prayer.update.UpdateScheduler
import com.nidaa.prayer.update.UpdatesStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Process-wide startup work:
 *  - release the SAF grant and delete the persisted adhan URI left by betas
 *    1-5 (beta6 has one bundled adhan file and no picker),
 *  - create/refresh the three notification channels,
 *  - rebuild the rolling 48-hour alarm window (also covers a process that was
 *    killed before rescheduling),
 *  - refresh the home-screen widget.
 */
class MawaqitiApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        NotificationChannels.ensure(this)
        UpdateNotifier.ensureChannel(this)
        purgeLegacyAdhanUri()
        NotificationScheduler.scheduleAllAsync(this)
        WidgetUpdater.updateAsync(this)
        syncUpdateSchedule()
        // v2.2.2 (W2/W4): the clock widget's DATE_CHANGED receiver and its
        // 15-minute safety net. Both are process-lifetime or persisted, so a
        // killed process is repaired the next time Android starts us.
        registerDateChangedReceiver()
        ClockWidgetUpdater.ensureHeartbeat(this)
    }

    /**
     * v2.2.2 (W2): `ACTION_DATE_CHANGED` is NOT on the implicit-broadcast
     * exemption list, so a manifest receiver never sees it on targetSdk 24+.
     * It is registered here instead, for as long as this process lives, and it
     * runs the same refresh the manifest receivers run.
     */
    private val dateChangedReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            ClockWidgetUpdater.refreshAll(context.applicationContext)
        }
    }

    private fun registerDateChangedReceiver() {
        runCatching {
            ContextCompat.registerReceiver(
                this,
                dateChangedReceiver,
                IntentFilter(Intent.ACTION_DATE_CHANGED),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        }
    }

    /**
     * beta 7.95: the 24-hour updater is ON by default; turning it off cancels
     * the unique WorkManager request (and with it every automatic request).
     */
    private fun syncUpdateSchedule() {
        val app = this
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val enabled = runCatching { UpdatesStore(app).enabledNow() }.getOrDefault(true)
            UpdateScheduler.sync(app, enabled)
        }
    }

    /**
     * One-time cleanup of the removed "choose an adhan file" feature. The old
     * key is deleted from DataStore and, if the user had granted the app a
     * persisted read permission on that document, the grant is released.
     */
    private fun purgeLegacyAdhanUri() {
        val app = this
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val legacy = runCatching {
                SettingsRepository(app).purgeLegacyAdhanUri()
            }.getOrNull()
            if (!legacy.isNullOrBlank()) {
                runCatching {
                    app.contentResolver.releasePersistableUriPermission(
                        Uri.parse(legacy),
                        Intent.FLAG_GRANT_READ_URI_PERMISSION
                    )
                }
            }
        }
    }
}
