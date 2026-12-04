package pl.btcalert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Resumes monitoring if it was on:
 *  - after a reboot (the system clears alarms then),
 *  - after an app update (the process and service are killed),
 *  - after the "Alarms & reminders" permission is granted (switches to exact alarms).
 *
 * After a reboot, alerts that were on the list come back quietly first – Android removes
 * all notifications then ([AlertChecker.restoreAfterRestart]).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED -> {
                // Alert texts in the language chosen in the app (as in AlarmReceiver).
                AlertChecker.restoreAfterRestart(AppLanguage.wrap(context.applicationContext))
                MonitorController.restoreIfEnabled(context)
            }
            Intent.ACTION_MY_PACKAGE_REPLACED,
            ACTION_EXACT_ALARM_PERMISSION_CHANGED -> MonitorController.restoreIfEnabled(context)
        }
    }

    companion object {
        /** AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED (Android 12+). */
        private const val ACTION_EXACT_ALARM_PERMISSION_CHANGED =
            "android.app.action.SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED"
    }
}
