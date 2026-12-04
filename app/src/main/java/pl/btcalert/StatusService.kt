package pl.btcalert

import android.app.KeyguardManager
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat

/**
 * Foreground service of periodic modes: holds the ongoing notification "BTC Alert active" when it
 * is turned on. Does nothing else – no threads or connections. Alarms check the price
 * ([AlarmScheduler], [AlarmReceiver]), and [Notifications.showStatus] refreshes the notification.
 *
 * Why a service and not an ordinary notification: an ordinary one does not protect the app process.
 * Between checks it runs in the background without any service, and after a few idle hours Xiaomi
 * (HyperOS) may close the app the way "Force stop" does – Android then removes
 * its notifications and alarms. The system kills a process with a foreground service much less
 * often, and nothing but stopping the service removes its notification (like e.g. Screen Time).
 *
 * After every unlock the service posts the notification again – otherwise HyperOS 3 folds it into
 * "unimportant" ([Notifications.REPOST_AFTER_UNLOCK_MS]).
 */
class StatusService : Service() {

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(AppLanguage.wrap(base))
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private val handler = Handler(Looper.getMainLooper())
    private val repost = Runnable {
        if (active) {
            Notifications.showStatus(this)
            Notifications.repostAlertsSilently(this) // listed alerts get folded too
        }
    }

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (!isUnlock(context, intent)) return
            handler.removeCallbacks(repost)
            handler.postDelayed(repost, Notifications.REPOST_AFTER_UNLOCK_MS)
            // "Also check after unlocking" – works only here, because only this service hears unlocking.
            if (Prefs(context).checkOnUnlock) MonitorController.checkOnUnlock(context)
        }
    }

    override fun onCreate() {
        super.onCreate()
        registerUnlockReceiver(this, unlockReceiver)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        Notifications.ensureChannels(this)
        // After startForegroundService() Android requires startForeground() – even if the service closes at once.
        // stopSelf(startId), not stopSelf(): a newer start not handled yet stays valid
        // (stopping the service before its startForeground() makes Android crash the app).
        if (!enterForeground()) {
            stopSelf(startId) // the ordinary notification from Notifications.showStatus stays
            return START_NOT_STICKY
        }
        if (!shouldRun(this)) {
            // Before the service started: monitoring stopped, real time, or the notification turned off.
            active = false
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(startId)
            return START_NOT_STICKY
        }
        active = true
        return START_STICKY // if the system kills the process, it starts the service again
    }

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else 0
        ServiceCompat.startForeground(this, Notifications.ID_PERIODIC, Notifications.status(this), type)
        true
    } catch (e: Exception) {
        Log.w(TAG, "Cannot enter the foreground", e)
        false
    }

    override fun onDestroy() {
        active = false
        handler.removeCallbacks(repost)
        unregisterReceiver(unlockReceiver)
        super.onDestroy()
    }

    companion object {
        private const val TAG = "StatusService"

        /**
         * Unlock receiver ([Intent.ACTION_USER_PRESENT]) – shared by this service and
         * [PriceMonitorService]. Must be EXPORTED: on stock Android (Pixel, GrapheneOS) this
         * broadcast is sent by SystemUI, an app with its own uid, not by the system. A NOT_EXPORTED receiver
         * gets only broadcasts from the system and its own app, so Android skipped it (tested on
         * a Pixel 6a on 2026-11-30 – it worked on HyperOS). Safe: USER_PRESENT is a protected broadcast,
         * an ordinary app cannot send it.
         */
        fun registerUnlockReceiver(context: Context, receiver: BroadcastReceiver) {
            val filter = IntentFilter().apply {
                addAction(Intent.ACTION_USER_PRESENT)
                addAction(Intent.ACTION_SCREEN_ON) // only for phones without a screen lock – [isUnlock]
            }
            ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_EXPORTED)
        }

        /**
         * Whether the broadcast means unlocking: [Intent.ACTION_USER_PRESENT], or turning on the screen
         * of a phone without a screen lock ("None" setting). Android may not send USER_PRESENT there
         * on every screen-on, as there is nothing to unlock. With a screen
         * lock (even swipe only) the lock screen is visible when the screen turns on, so
         * we wait for USER_PRESENT. If both come, nothing is doubled: there is one repost
         * and a price check at most once a minute.
         */
        fun isUnlock(context: Context, intent: Intent): Boolean = when (intent.action) {
            Intent.ACTION_USER_PRESENT -> true
            Intent.ACTION_SCREEN_ON -> !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
            else -> false
        }

        /** The service is in the foreground (after startForeground) and nobody is stopping it. */
        @Volatile
        var active = false
            private set

        /** Periodic mode with the ongoing notification turned on. */
        fun shouldRun(context: Context): Boolean {
            val prefs = Prefs(context)
            return prefs.monitoring && !prefs.checkInterval.isLive && prefs.statusNotificationEnabled
        }

        /**
         * Starts the service if it is not running (e.g. its process was killed). If Android does not allow
         * starting it from the background, the ordinary notification from [Notifications.showStatus] stays.
         */
        fun ensureStarted(context: Context) {
            if (active) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, StatusService::class.java))
            } catch (e: Exception) {
                Log.w(TAG, "Cannot start the status service now, keeping a plain notification", e)
            }
        }

        /**
         * Stops the service if it is running. A service started but still before startForeground()
         * is not stopped from outside (Android would crash the app) – it checks the settings itself
         * ([shouldRun]) and closes. So the settings must be saved before [stop].
         */
        fun stop(context: Context) {
            if (!active) return
            active = false
            context.stopService(Intent(context, StatusService::class.java))
        }
    }
}
