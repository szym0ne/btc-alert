package pl.btcalert

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat

object Notifications {
    const val CHANNEL_MONITOR = "monitor"
    const val CHANNEL_ALERT = "price_alert"

    /** Stałe powiadomienie trybu na żywo – należy do usługi pierwszoplanowej. */
    const val ID_LIVE = 1

    /**
     * Stałe powiadomienie trybów okresowych – należy do [StatusService], która tylko je trzyma.
     * Gdy Android nie pozwala uruchomić usługi, to samo powiadomienie jest zwykłym powiadomieniem.
     */
    const val ID_PERIODIC = 2

    const val ID_ALERT_LOW = 100
    const val ID_ALERT_HIGH = 101

    private const val RC_OPEN = 0
    private const val RC_STOP = 1
    private const val RC_DISMISSED = 2

    /** Tworzy kanały (albo aktualizuje ich nazwy po zmianie języka). */
    fun ensureChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_MONITOR, context.getString(R.string.channel_monitor_name), NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = context.getString(R.string.channel_monitor_desc)
                setShowBadge(false)
            }
        )
        nm.createNotificationChannel(
            NotificationChannel(
                CHANNEL_ALERT, context.getString(R.string.channel_alert_name), NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_alert_desc)
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 400, 200, 400, 200, 400)
            }
        )
    }

    private fun openAppIntent(context: Context): PendingIntent =
        PendingIntent.getActivity(
            context, RC_OPEN,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun receiverIntent(context: Context, action: String, requestCode: Int): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /** Stałe, ciche powiadomienie „BTC Alert aktywny” – wspólne dla wszystkich trybów. */
    fun status(context: Context): Notification {
        val text = statusText(context)
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_btc)
            .setContentTitle(context.getString(R.string.notif_ongoing_title))
            .setContentText(text.substringBefore('\n'))
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setOngoing(true)
            .setSilent(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openAppIntent(context))
            // Android 14+ pozwala przesunąć każde powiadomienie – wtedy pokazujemy je od razu ponownie.
            .setDeleteIntent(receiverIntent(context, AlarmReceiver.ACTION_STATUS_DISMISSED, RC_DISMISSED))
            .addAction(0, context.getString(R.string.action_stop), receiverIntent(context, AlarmReceiver.ACTION_STOP, RC_STOP))
            .build()
    }

    /**
     * Treść stałego powiadomienia, np.:
     *  BTC: 385 412 PLN · Na żywo (ok. co 1 s)
     *  BTC: 385 412 PLN · Co 5 minut
     *  Ostatnie sprawdzenie 14:05 · następne ok. 14:10
     *  min 350 000 PLN · max 400 000 PLN
     * Kwoty bez części dziesiętnej – czytelniej (na ekranie aplikacji są z groszami).
     */
    fun statusText(context: Context): String {
        val prefs = Prefs(context)
        val s = PriceState.state.value
        val locale = context.appLocale()
        val currency = prefs.currency
        val interval = prefs.checkInterval

        val price = when {
            s.price != null && s.currency == currency -> s.price
            prefs.lastPriceCurrency == currency -> prefs.lastPrice
            else -> null
        }
        val priceText = price?.let { formatPrice(it, currency, locale, wholeUnits = true) } ?: "—"
        val mode = when {
            !interval.isLive -> context.getString(interval.label)
            s.status.state == ConnState.LIVE -> context.getString(R.string.notif_mode_live)
            else -> s.status.label(context) // np. „Ponowne łączenie… (próba 2)”
        }
        val lines = mutableListOf(context.getString(R.string.notif_price_line, priceText, mode))

        if (!interval.isLive) {
            val last = s.updatedAt ?: prefs.lastUpdatedAt.takeIf { it > 0 }
            val next = prefs.nextCheckAt.takeIf { it > 0 }
            val parts = listOfNotNull(
                last?.let { context.getString(R.string.notif_last_check, formatTime(it, locale, withSeconds = false)) },
                next?.let { context.getString(R.string.notif_next_check, formatTime(it, locale, withSeconds = false)) },
            )
            lines += if (last == null) context.getString(R.string.notif_fetching) else parts.joinToString(" · ")
        }

        val range = listOfNotNull(
            prefs.minPrice?.let { context.getString(R.string.range_min, formatPrice(it, currency, locale, wholeUnits = true)) },
            prefs.maxPrice?.let { context.getString(R.string.range_max, formatPrice(it, currency, locale, wholeUnits = true)) },
        ).joinToString(" · ")
        if (range.isNotEmpty()) lines += range
        return lines.joinToString("\n")
    }

    /**
     * Użytkownik wyłączył stałe powiadomienie i przesunął powiadomienie trybu na żywo –
     * nie pokazujemy go ponownie, dopóki monitoring nie zostanie uruchomiony od nowa.
     */
    @Volatile
    var liveDismissed = false

    /**
     * Kiedy ostatnio wysłano stałe powiadomienie trybu okresowego ([SystemClock.elapsedRealtime],
     * ms). `null` – jeszcze nie w tym procesie.
     */
    @Volatile
    var periodicPostedAt: Long? = null
        private set

    fun markPeriodicPosted() {
        periodicPostedAt = SystemClock.elapsedRealtime()
    }

    /**
     * Czy wysłać stałe powiadomienie ponownie, bez zmiany treści. HyperOS 3 (Xiaomi) po odblokowaniu
     * zwija do „nieistotnych” powiadomienia niezmienione od ponad 6 godzin – także powiadomienia
     * usług. Przy rzadkich sprawdzeniach nasze bywa starsze, więc [StatusService] odświeża je przy
     * włączeniu ekranu i odblokowaniu, jeśli od ostatniego wysłania minęła co najmniej godzina.
     */
    fun statusRefreshDue(now: Long, postedAt: Long?): Boolean =
        postedAt == null || now - postedAt !in 0 until STATUS_REFRESH_AFTER_MS

    const val STATUS_REFRESH_AFTER_MS = 60 * 60_000L

    /**
     * Pokazuje / odświeża stałe powiadomienie właściwe dla bieżącego trybu (albo usuwa je,
     * gdy monitoring jest wyłączony).
     *
     * W trybach okresowych powiadomienie przejmuje [StatusService] (uruchamiana tu, jeśli nie
     * działa), więc system nie usunie go razem z zamknięciem aplikacji w tle.
     *
     * Wyłączone w ustawieniach: w trybach okresowych nie ma go wcale (ani usługi). W trybie na żywo
     * Android wymaga powiadomienia dla usługi działającej w tle – zostaje, ale po przesunięciu nie
     * wraca. Zminimalizować je może tylko użytkownik w ustawieniach kanału (system podnosi ważność
     * powiadomień usług ustawioną przez aplikację na „minimalną”).
     */
    @SuppressLint("MissingPermission")
    fun showStatus(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.monitoring) {
            cancelStatus(context)
            return
        }
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) {
            StatusService.stop(context) // powiadomień i tak nie widać
            return
        }
        ensureChannels(context)
        val enabled = prefs.statusNotificationEnabled
        if (prefs.checkInterval.isLive) {
            StatusService.stop(context) // powiadomienie trybu na żywo należy do jego usługi
            nm.cancel(ID_PERIODIC)
            if (enabled || !liveDismissed) nm.notify(ID_LIVE, status(context))
        } else {
            nm.cancel(ID_LIVE)
            if (enabled) {
                // Aktualna treść od razu. Działająca usługa zachowuje je jako swoje (ten sam identyfikator).
                nm.notify(ID_PERIODIC, status(context))
                markPeriodicPosted()
                StatusService.ensureStarted(context)
            } else {
                StatusService.stop(context)
                nm.cancel(ID_PERIODIC)
            }
        }
    }

    /** Użytkownik przesunął stałe powiadomienie. */
    fun onStatusDismissed(context: Context) {
        val prefs = Prefs(context)
        if (!prefs.monitoring) return
        if (prefs.statusNotificationEnabled) {
            showStatus(context) // włączone – pokazujemy je od razu ponownie
        } else {
            liveDismissed = true
        }
    }

    fun cancelLive(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_LIVE)
    }

    fun cancelStatus(context: Context) {
        StatusService.stop(context) // powiadomienia usługi nie da się usunąć samym cancel()
        val nm = NotificationManagerCompat.from(context)
        nm.cancel(ID_LIVE)
        nm.cancel(ID_PERIODIC)
    }

    @SuppressLint("MissingPermission")
    fun alert(context: Context, id: Int, title: String, text: String) {
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return
        val n = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_btc)
            .setContentTitle(title)
            .setContentText(text)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .build()
        nm.notify(id, n)
    }
}
