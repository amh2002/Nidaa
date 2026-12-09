package com.mawaqiti.plus.notify

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters

/**
 * v2.2.2 (W4): the clock widget's safety net.
 *
 * A 15-minute periodic job that re-renders every placed instance and re-arms
 * the minute chain. It exists for the case the alarm chain cannot cover: some
 * ROMs cancel an app's alarms when the process is force-stopped, and WorkManager
 * jobs are restored by the system. In deep Doze the job is deferred with the
 * rest of the background work, so this is a repair path, not a tick source.
 */
class WidgetRefreshWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        runCatching { ClockWidgetUpdater.refreshAll(applicationContext) }
        return Result.success()
    }
}
