package pl.btcalert

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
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

    /** Ciche „Nie udało się sprawdzić ceny” – tylko bez stałego powiadomienia. */
    const val ID_CHECK_FAILED = 102

    private const val RC_OPEN = 0
    private const val RC_STOP = 1
    private const val RC_DISMISSED = 2

    /** Przyciski i usunięcie alertów: + [AlertSide.ordinal], żeby minimum i maksimum miały osobne. */
    private const val RC_ALERT_STOP = 10
    private const val RC_ALERT_REMOVED = 20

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

    private fun receiverIntent(context: Context, action: String, requestCode: Int, side: AlertSide? = null): PendingIntent =
        PendingIntent.getBroadcast(
            context, requestCode,
            Intent(context, AlarmReceiver::class.java).setAction(action).apply {
                if (side != null) putExtra(AlarmReceiver.EXTRA_SIDE, side.name)
            },
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    /**
     * Stałe, ciche powiadomienie – wspólne dla wszystkich trybów. Tytuł pokazuje stan ceny:
     * „📉 BTC poniżej minimum”, „📈 BTC powyżej maksimum”, a w zakresie „BTC Alert aktywny”.
     * Z opcją „Ukryj cenę między min a max” zwinięte powiadomienie w zakresie pokazuje tylko tryb
     * („Co 5 minut”), a cenę dopiero po rozwinięciu.
     */
    fun status(context: Context): Notification {
        val prefs = Prefs(context)
        val text = statusText(context)
        val zone = currentZone(context)
        val title = when (zone) {
            PriceZone.BELOW -> R.string.notif_title_below
            PriceZone.ABOVE -> R.string.notif_title_above
            else -> R.string.notif_ongoing_title
        }
        val collapsed = if (AlertLogic.hidesPrice(prefs.hidePriceInRange, zone)) {
            statusMode(context, prefs.checkInterval, PriceState.state.value, prefs.checkOnUnlock)
        } else {
            text.substringBefore('\n')
        }
        return NotificationCompat.Builder(context, CHANNEL_MONITOR)
            .setSmallIcon(R.drawable.ic_stat_btc)
            .setContentTitle(context.getString(title))
            .setContentText(collapsed)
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
     *  BTC: 385 412 PLN · Na żywo
     *  BTC: 385 412 PLN · Co 5 minut
     *  Sprawdzenie 14:05 · następne 14:10   (po błędzie: Sprawdzenie 14:05 · błąd 14:10 · następne 14:15)
     *  min 350 000 PLN · max 400 000 PLN
     * Kwoty bez części dziesiętnej – czytelniej (na ekranie aplikacji są z groszami).
     */
    fun statusText(context: Context): String {
        val prefs = Prefs(context)
        val s = PriceState.state.value
        val locale = context.appLocale()
        val currency = prefs.currency
        val interval = prefs.checkInterval

        val price = currentPrice(prefs, s)
        val priceText = price?.let { formatPrice(it, currency, locale, wholeUnits = true) } ?: "—"
        val mode = statusMode(context, interval, s, prefs.checkOnUnlock)
        val lines = mutableListOf(context.getString(R.string.notif_price_line, priceText, mode))

        if (!interval.isLive) {
            val last = s.updatedAt ?: prefs.lastUpdatedAt.takeIf { it > 0 }
            val next = prefs.nextCheckAt.takeIf { it > 0 }
            val failed = prefs.failures.failedAt.takeIf { it > 0 }
            val parts = listOfNotNull(
                last?.let { context.getString(R.string.notif_last_check, formatTime(it, locale, withSeconds = false)) },
                failed?.let { context.getString(R.string.notif_check_failed, formatTime(it, locale, withSeconds = false)) },
                next?.let { context.getString(R.string.notif_next_check, formatTime(it, locale, withSeconds = false)) },
            )
            lines += if (last == null && failed == null) context.getString(R.string.notif_fetching) else parts.joinToString(" · ")
        }

        val range = listOfNotNull(
            prefs.minPrice?.let { context.getString(R.string.range_min, formatPrice(it, currency, locale, wholeUnits = true)) },
            prefs.maxPrice?.let { context.getString(R.string.range_max, formatPrice(it, currency, locale, wholeUnits = true)) },
        ).joinToString(" · ")
        if (range.isNotEmpty()) lines += range
        return lines.joinToString("\n")
    }

    /**
     * Tryb w stałym powiadomieniu: interwał („Co 5 minut”), „Na żywo” albo stan połączenia.
     * Przy „Sprawdzaj też po odblokowaniu” ([unlockCheck]) z kłódką: „Co godzinę + 🔓”.
     */
    private fun statusMode(context: Context, interval: CheckInterval, s: PriceState.Snapshot, unlockCheck: Boolean): String =
        when {
            !interval.isLive -> context.getString(interval.label) + if (unlockCheck) UNLOCK_MARK else ""
            s.status.state == ConnState.LIVE -> context.getString(R.string.notif_mode_live)
            else -> s.status.label(context) // np. „Ponowne łączenie… (próba 2)”
        }

    /** „ + 🔓” (otwarta kłódka) – dopisek przy interwale, gdy cena jest sprawdzana także po odblokowaniu. */
    private const val UNLOCK_MARK = " + 🔓"

    /** Cena w zapisanej walucie: bieżąca albo z ostatniego sprawdzenia. */
    private fun currentPrice(prefs: Prefs, s: PriceState.Snapshot): Double? = when {
        s.price != null && s.currency == prefs.currency -> s.price
        prefs.lastPriceCurrency == prefs.currency -> prefs.lastPrice
        else -> null
    }

    /** Położenie ceny względem progów – tytuł stałego powiadomienia. */
    fun currentZone(context: Context): PriceZone? {
        val prefs = Prefs(context)
        return AlertLogic.zone(currentPrice(prefs, PriceState.state.value), prefs.minPrice, prefs.maxPrice)
    }

    /**
     * Użytkownik wyłączył stałe powiadomienie i przesunął powiadomienie trybu na żywo –
     * nie pokazujemy go ponownie, dopóki monitoring nie zostanie uruchomiony od nowa.
     */
    @Volatile
    var liveDismissed = false

    /**
     * Po tylu ms od odblokowania ([android.content.Intent.ACTION_USER_PRESENT]) usługi wysyłają
     * stałe powiadomienie ponownie, bez zmiany treści.
     *
     * HyperOS 3 (Xiaomi) w chwili zejścia blokady ekranu zwija do „nieistotnych” starsze
     * powiadomienia, także powiadomienia usług (test 29.11.2026: tablet nieużywany przez noc).
     * Każda aktualizacja już po zwinięciu przywraca powiadomienie na listę, a wysłana przed
     * odblokowaniem nie pomaga. Zapas 2 s, bo zwijanie i `USER_PRESENT` dzieli kilka milisekund,
     * a kolejność może zależeć od sposobu odblokowania. Tak samo robi Screen Time.
     */
    const val REPOST_AFTER_UNLOCK_MS = 2_000L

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
                nm.cancel(ID_CHECK_FAILED) // błąd widać w stałym powiadomieniu
                // Aktualna treść od razu. Działająca usługa zachowuje je jako swoje (ten sam identyfikator).
                nm.notify(ID_PERIODIC, status(context))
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

    /**
     * Alert o progu – zawsze z tym samym identyfikatorem, więc zastępuje poprzedni:
     *  📉 BTC spadł do minimum! · Cena: 349 120 PLN (próg: 350 000 PLN)
     *  📉 BTC nadal poniżej minimum · Cena: …              (po usunięciu alertu)
     *  ↩️ BTC wrócił powyżej minimum · Alert o 14:05 przy 349 120 PLN, powrót o 14:40
     *  📉 BTC znowu spadł do minimum! · Cena: … · Wcześniej: alert o 14:05, powrót o 14:40
     * Dźwięk według [AlertDecision.sound]: nowe powiadomienie zawsze, „wrócił” nigdy, „znowu…” najwyżej
     * co 30 minut. Bez dźwięku zmienia się tylko powiadomienie, które jest na liście
     * (`setOnlyAlertOnce`). Usunięcie z listy zgłasza [AlarmReceiver.ACTION_ALERT_REMOVED].
     */
    @SuppressLint("MissingPermission")
    fun priceAlert(
        context: Context,
        side: AlertSide,
        d: AlertDecision,
        old: AlertState,
        price: Double,
        threshold: Double,
        currency: String,
        restore: Boolean = false,
    ): Boolean {
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false // nic się nie pokaże – wywołujący może spróbować później
        val locale = context.appLocale()
        fun money(v: Double) = formatPrice(v, currency, locale, wholeUnits = true)
        fun time(t: Long) = formatTime(t, locale, withSeconds = false)
        val low = side == AlertSide.LOW
        val title = when (d.post) {
            AlertPost.STILL -> if (low) R.string.alert_low_still_title else R.string.alert_high_still_title
            AlertPost.RETURNED -> if (low) R.string.alert_low_returned_title else R.string.alert_high_returned_title
            AlertPost.AGAIN -> if (low) R.string.alert_low_again_title else R.string.alert_high_again_title
            else -> if (low) R.string.alert_low_title else R.string.alert_high_title
        }
        val s = d.state
        val alertPrice = s.alertPrice
        val text = if (d.post == AlertPost.RETURNED && s.alertAt > 0 && alertPrice != null) {
            context.getString(R.string.alert_returned_text, time(s.alertAt), money(alertPrice), time(s.returnedAt))
        } else {
            context.getString(R.string.alert_text, money(price), money(threshold))
        }
        // „znowu…”: także poprzedni alert i powrót – widać, że cena w międzyczasie wracała.
        val earlier = if (d.post == AlertPost.AGAIN && old.alertAt > 0 && old.returnedAt > 0) {
            context.getString(R.string.alert_earlier_text, time(old.alertAt), time(old.returnedAt))
        } else null
        val b = NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_stat_btc)
            .setContentTitle(context.getString(title))
            .setContentText(text)
            .setWhen(if (d.post == AlertPost.RETURNED) s.returnedAt else s.alertAt)
            .setShowWhen(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setOnlyAlertOnce(!d.sound)
            .setAutoCancel(true)
            .setContentIntent(openAppIntent(context))
            .setDeleteIntent(receiverIntent(context, AlarmReceiver.ACTION_ALERT_REMOVED, RC_ALERT_REMOVED + side.ordinal, side))
            .addAction(
                0, context.getString(R.string.main_stop),
                receiverIntent(context, AlarmReceiver.ACTION_ALERT_STOP, RC_ALERT_STOP + side.ordinal, side),
            )
        if (earlier != null) b.setStyle(NotificationCompat.BigTextStyle().bigText("$text\n$earlier"))
        if (restore) {
            // Przywrócenie po restarcie to nowe powiadomienie, więc setOnlyAlertOnce go nie wycisza.
            // Własna grupa bez podsumowania z GROUP_ALERT_SUMMARY – tak działa setSilent(), tylko bez
            // wspólnej grupy „silent”, w której jest już stałe powiadomienie.
            b.setGroup(GROUP_RESTORED + side.name)
            b.setGroupAlertBehavior(NotificationCompat.GROUP_ALERT_SUMMARY)
        }
        nm.notify(side.notificationId, b.build())
        return true
    }

    private const val GROUP_RESTORED = "pl.btcalert.restored_"

    /**
     * Po odblokowaniu: alerty z listy wysłane ponownie po cichu, bez zmiany treści (ten sam obiekt
     * z [Notification.FLAG_ONLY_ALERT_ONCE]). HyperOS 3 przy odblokowaniu zwija starsze
     * powiadomienia – także alerty, np. z nocy – a każda aktualizacja po zwinięciu je przywraca
     * ([REPOST_AFTER_UNLOCK_MS]).
     */
    @SuppressLint("MissingPermission")
    fun repostAlertsSilently(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val active = try {
            nm.activeNotifications
        } catch (e: Exception) {
            return
        }
        for (sbn in active) {
            if (sbn.id != ID_ALERT_LOW && sbn.id != ID_ALERT_HIGH) continue
            val n = sbn.notification
            n.flags = n.flags or Notification.FLAG_ONLY_ALERT_ONCE
            nm.notify(sbn.tag, sbn.id, n)
        }
    }

    /**
     * Seria nieudanych sprawdzeń ([FailureLogic]) bez stałego powiadomienia: ciche powiadomienie.
     * @return false, gdy powiadomienia są wyłączone.
     */
    @SuppressLint("MissingPermission")
    fun checkFailed(context: Context, s: FailureState): Boolean {
        ensureChannels(context)
        val nm = NotificationManagerCompat.from(context)
        if (!nm.areNotificationsEnabled()) return false
        val locale = context.appLocale()
        fun time(t: Long) = formatTime(t, locale, withSeconds = false)
        val text = context.getString(R.string.check_failed_text, time(s.firstAt), time(Prefs(context).nextCheckAt))
        nm.notify(
            ID_CHECK_FAILED,
            NotificationCompat.Builder(context, CHANNEL_MONITOR)
                .setSmallIcon(R.drawable.ic_stat_btc)
                .setContentTitle(context.getString(R.string.check_failed_title))
                .setContentText(text)
                .setStyle(NotificationCompat.BigTextStyle().bigText(text))
                .setSilent(true)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setContentIntent(openAppIntent(context))
                .build()
        )
        return true
    }

    fun cancelCheckFailed(context: Context) {
        NotificationManagerCompat.from(context).cancel(ID_CHECK_FAILED)
    }

    /**
     * Bez stałego powiadomienia: po cichu dopisuje do alertów z listy „Ostatnie sprawdzenie
     * nieudane…” ([failedAt]) albo usuwa dopisek po udanym sprawdzeniu (null).
     */
    @SuppressLint("MissingPermission")
    fun markAlerts(context: Context, failedAt: Long?) {
        val nm = context.getSystemService(NotificationManager::class.java)
        val active = try {
            nm.activeNotifications
        } catch (e: Exception) {
            return
        }
        for (sbn in active) {
            if (sbn.id != ID_ALERT_LOW && sbn.id != ID_ALERT_HIGH) continue
            val extras = sbn.notification.extras
            val marked = extras.getCharSequence(EXTRA_BASE_TEXT)
            if (failedAt == null && marked == null) continue
            val base = marked
                ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
                ?: continue
            val b = Notification.Builder.recoverBuilder(context, sbn.notification)
            if (failedAt == null) {
                b.extras.remove(EXTRA_BASE_TEXT)
                b.setStyle(Notification.BigTextStyle().bigText(base))
            } else {
                val time = formatTime(failedAt, context.appLocale(), withSeconds = false)
                b.extras.putCharSequence(EXTRA_BASE_TEXT, base)
                b.setStyle(Notification.BigTextStyle().bigText("$base\n" + context.getString(R.string.alert_check_failed, time)))
            }
            nm.notify(sbn.tag, sbn.id, b.setOnlyAlertOnce(true).build())
        }
    }

    /** Treść alertu bez dopisku o nieudanym sprawdzeniu. */
    private const val EXTRA_BASE_TEXT = "pl.btcalert.base_text"

    /** Czy alert tego progu jest teraz na liście powiadomień. */
    fun isAlertShown(context: Context, side: AlertSide): Boolean = try {
        context.getSystemService(NotificationManager::class.java).activeNotifications.any { it.id == side.notificationId }
    } catch (e: Exception) {
        true // nie wiadomo – bezpieczniej nie wysyłać kolejnego alertu
    }

    fun cancelAlert(context: Context, side: AlertSide) {
        NotificationManagerCompat.from(context).cancel(side.notificationId)
    }
}
