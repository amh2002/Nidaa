package com.mawaqiti.plus.notify

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.mawaqiti.plus.R
import java.util.concurrent.TimeUnit
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * v2.2.2 (W1-W5): the ONE owner of the clock widget's render and refresh cycle.
 *
 * The provider, the boot/time receivers, the app-resume hook, the tap receiver
 * and the 15-minute safety net all end in [refreshAll] - or in [scheduleNext]
 * when they only need to re-align the chain. Every render therefore schedules
 * the NEXT minute boundary (the reschedule-on-render invariant), which is what
 * repairs a chain that an OEM killed while the app was force-stopped.
 *
 * The rendering itself stays in [ClockWidgetRenderer]; this object only decides
 * WHEN it runs and against which cell size.
 */
object ClockWidgetUpdater {

    /** Minute chain action, delivered to the provider. */
    const val ACTION_TICK = "com.mawaqiti.plus.action.CLOCK_WIDGET_TICK"

    /** App-entry / tap / heartbeat refresh request. */
    const val ACTION_REFRESH = "com.mawaqiti.plus.action.CLOCK_WIDGET_REFRESH"

    const val HEARTBEAT_WORK_NAME = "nidaa_clock_widget_heartbeat"

    private const val TICK_REQUEST = 27
    private const val TAP_REQUEST = 28
    private const val DEFAULT_WIDTH_DP = 250
    private const val DEFAULT_HEIGHT_DP = 110
    private const val MIN_WIDTH_DP = 140
    private const val MIN_HEIGHT_DP = 70
    private const val MAX_BITMAP_PIXELS = 2_000_000L

    /** Ids of every placed instance of the clock widget (empty when none). */
    fun instanceIds(context: Context): IntArray {
        val manager = AppWidgetManager.getInstance(context) ?: return IntArray(0)
        return runCatching {
            manager.getAppWidgetIds(ComponentName(context, ClockWidgetProvider::class.java))
        }.getOrNull() ?: IntArray(0)
    }

    /**
     * W1 + W5: renders every instance from the current wall clock and arms the
     * next minute boundary. Called by onUpdate, resize, boot, time/date change,
     * the tap receiver, the app's foreground hook and the heartbeat worker.
     *
     * @return true when at least one instance was rendered.
     */
    fun refreshAll(context: Context): Boolean {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app) ?: return false
        val ids = instanceIds(app)
        if (ids.isEmpty()) {
            cancelMinuteAlarm(app)
            return false
        }
        ids.forEach { id -> renderOne(app, manager, id) }
        scheduleNext(app)
        ensureHeartbeat(app)
        return true
    }

    /**
     * W3: an explicit, package-scoped broadcast, so opening the app always
     * revives a widget that an OEM froze - without paying a full render on the
     * caller's thread.
     */
    fun requestRefresh(context: Context) {
        val app = context.applicationContext
        runCatching {
            app.sendBroadcast(
                Intent(app, ClockWidgetProvider::class.java).setAction(ACTION_REFRESH)
            )
        }
    }

    /** W1: arms the next minute boundary, or cancels the chain when unused. */
    fun scheduleNext(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        if (instanceIds(app).isEmpty()) {
            cancelMinuteAlarm(app)
            return
        }
        // Deep Doze throttles even idle-safe alarms to about one per 9 minutes;
        // the heartbeat worker below is the second line of defence.
        //
        // ELAPSED_REALTIME_WAKEUP, not RTC_WAKEUP: the delay is measured once and
        // then holds even if the wall clock is corrected afterwards (see
        // WidgetTickPlanner for the measured boot-time case that froze 2.2.1).
        val plan = WidgetTickPlanner.plan(
            nowWallMs = System.currentTimeMillis(),
            nowElapsedMs = SystemClock.elapsedRealtime(),
            exactAllowed = NotificationScheduler.canScheduleExact(app)
        )
        runCatching {
            val pending = tickPendingIntent(app)
            if (plan.exact) {
                manager.setExactAndAllowWhileIdle(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    plan.triggerAtElapsedMs,
                    pending
                )
            } else {
                manager.setWindow(
                    AlarmManager.ELAPSED_REALTIME_WAKEUP,
                    plan.triggerAtElapsedMs,
                    plan.windowLengthMs,
                    pending
                )
            }
        }
    }

    fun cancelMinuteAlarm(context: Context) {
        val alarmManager =
            context.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        runCatching { alarmManager.cancel(tickPendingIntent(context)) }
    }

    /**
     * W4: a 15-minute periodic refresh, so a chain that some ROM cancelled while
     * the process was force-stopped heals itself once Android runs the job
     * again. WorkManager persists the request across reboots.
     */
    fun ensureHeartbeat(context: Context) {
        val manager = runCatching { WorkManager.getInstance(context) }.getOrNull() ?: return
        val request = PeriodicWorkRequestBuilder<WidgetRefreshWorker>(15, TimeUnit.MINUTES)
            .build()
        runCatching {
            manager.enqueueUniquePeriodicWork(
                HEARTBEAT_WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }

    fun cancelHeartbeat(context: Context) {
        runCatching {
            WorkManager.getInstance(context).cancelUniqueWork(HEARTBEAT_WORK_NAME)
        }
    }

    /** Renders one instance; never throws into a receiver. */
    fun renderOne(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
        val size = widgetSizePx(context, manager, appWidgetId)
        val density = context.resources.displayMetrics.density
        val views = RemoteViews(context.packageName, R.layout.widget_clock)
        val bitmap = runCatching {
            ClockWidgetRenderer.render(context, size.first, size.second)
        }.getOrNull() ?: return
        views.setImageViewBitmap(R.id.clock_widget_image, bitmap)
        views.setOnClickPendingIntent(R.id.clock_widget_root, tapPendingIntent(context))
        runCatching { manager.updateAppWidget(appWidgetId, views) }
        println("NidaaClock bitmap=${size.first}x${size.second} density=$density")
    }

    /**
     * The bitmap size for this instance, in pixels.
     *
     * The launcher reports the current cell footprint in dp (MIN_WIDTH/MIN_HEIGHT
     * for portrait); that is what the bitmap is drawn at, so the composition is
     * drawn at native resolution and the ImageView shows it 1:1.
     */
    fun widgetSizePx(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int
    ): Pair<Int, Int> {
        val options: Bundle? = runCatching { manager.getAppWidgetOptions(appWidgetId) }.getOrNull()
        val metrics = context.resources.displayMetrics
        val widths = listOf(
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0) ?: 0,
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0) ?: 0
        ).filter { it >= MIN_WIDTH_DP }
        val heights = listOf(
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0) ?: 0,
            options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0) ?: 0
        ).filter { it >= MIN_HEIGHT_DP }
        var widthDp = widths.minOrNull() ?: DEFAULT_WIDTH_DP
        var heightDp = heights.maxOrNull() ?: DEFAULT_HEIGHT_DP
        var widthPx = (widthDp * metrics.density).roundToInt()
        var heightPx = (heightDp * metrics.density).roundToInt()
        val pixels = widthPx.toLong() * heightPx.toLong()
        if (pixels > MAX_BITMAP_PIXELS) {
            val scale = sqrt(MAX_BITMAP_PIXELS.toDouble() / pixels.toDouble())
            widthPx = (widthPx * scale).roundToInt()
            heightPx = (heightPx * scale).roundToInt()
        }
        return max(1, widthPx) to max(1, heightPx)
    }

    /**
     * W5: the tap refreshes the widget FIRST and then keeps the existing
     * behaviour (open the device Clock app, or explain that there is none).
     * Routing the tap through [ClockWidgetLaunchReceiver] is what puts the
     * refresh on the click path.
     */
    fun tapPendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        TAP_REQUEST,
        Intent(context, ClockWidgetLaunchReceiver::class.java).setAction(ACTION_REFRESH),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun tickPendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        TICK_REQUEST,
        Intent(context, ClockWidgetProvider::class.java).setAction(ACTION_TICK),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )
}
