package com.mawaqiti.plus.notify

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.AlarmClock
import android.widget.Toast
import com.mawaqiti.plus.R

/**
 * The tap target of the clock widget (W5).
 *
 * v2.2.2 refreshes the widget first - a tap is a direct statement that the
 * owner wants the current time - and then keeps the beta27 behaviour: open the
 * device Clock app, or explain that this device has none. The tap arrives as a
 * PendingIntent from the launcher, so the activity start is allowed from the
 * background.
 */
class ClockWidgetLaunchReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext
        ClockWidgetUpdater.refreshAll(app)

        val alarmIntent = Intent(AlarmClock.ACTION_SHOW_ALARMS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        val hasClockApp =
            runCatching { app.packageManager.resolveActivity(alarmIntent, 0) }.getOrNull() != null
        if (hasClockApp) {
            val started = runCatching { app.startActivity(alarmIntent) }.isSuccess
            if (started) return
        }
        Toast.makeText(app, R.string.clock_widget_no_clock_app, Toast.LENGTH_SHORT).show()
    }
}
