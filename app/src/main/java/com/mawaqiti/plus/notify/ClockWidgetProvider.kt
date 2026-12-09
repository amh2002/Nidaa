package com.mawaqiti.plus.notify

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.mawaqiti.plus.R

/**
 * The transparent clock widget ("الساعة"), drawn as a bitmap.
 *
 * beta27 used a TextClock plus a TextView, which cannot express the reference:
 * a vertical gradient on the digits, a calligraphic day name and real z-order
 * overlap. The whole composition is rendered by [ClockWidgetRenderer] into one
 * bitmap (res/layout/widget_clock.xml) and re-rendered on every update, resize
 * and time/date change.
 *
 * v2.2.2: this class is only the Android entry point. The render cycle, the
 * minute chain, the tap target and the 15-minute safety net live in
 * [ClockWidgetUpdater], so the app-entry hook
 * ([com.mawaqiti.plus.MainActivity]) and the heartbeat worker refresh exactly
 * the same way this receiver does - one code path, no drift.
 */
class ClockWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetIds: IntArray
    ) {
        appWidgetIds.forEach { id -> ClockWidgetUpdater.renderOne(context, appWidgetManager, id) }
        ClockWidgetUpdater.scheduleNext(context)
        ClockWidgetUpdater.ensureHeartbeat(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        // Resize changes the bitmap's aspect, so the composition is redrawn.
        ClockWidgetUpdater.renderOne(context, appWidgetManager, appWidgetId)
        ClockWidgetUpdater.scheduleNext(context)
        ClockWidgetUpdater.ensureHeartbeat(context)
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        super.onDeleted(context, appWidgetIds)
        // No instances left -> no per-minute wake-up.
        ClockWidgetUpdater.scheduleNext(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        ClockWidgetUpdater.cancelMinuteAlarm(context)
        ClockWidgetUpdater.cancelHeartbeat(context)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        when (intent.action) {
            // The minute chain: render, then arm the NEXT boundary.
            ClockWidgetUpdater.ACTION_TICK,
            // App entry (W3), the widget tap (W5) and the heartbeat (W4).
            ClockWidgetUpdater.ACTION_REFRESH,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_LOCALE_CHANGED,
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> ClockWidgetUpdater.refreshAll(context)
            else -> Unit
        }
    }

    companion object {
        /** Kept for callers that only need the label. */
        val widgetLabel: Int = R.string.clock_widget_label
    }
}
