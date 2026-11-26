package pl.btcalert

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent

/**
 * Wznawia monitoring, jeśli był włączony:
 *  - po restarcie telefonu (alarmy są wtedy kasowane przez system),
 *  - po aktualizacji aplikacji (proces i usługa są zamykane),
 *  - po nadaniu uprawnienia „Alarmy i przypomnienia” (przełączamy się na dokładne alarmy).
 */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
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
