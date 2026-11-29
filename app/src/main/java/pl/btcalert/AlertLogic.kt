package pl.btcalert

/** Próg minimum ([LOW]) albo maksimum ([HIGH]). Każdy ma własne powiadomienie z alertem. */
enum class AlertSide(val notificationId: Int) {
    LOW(Notifications.ID_ALERT_LOW),
    HIGH(Notifications.ID_ALERT_HIGH),
}

/** Stan alertu jednego progu (zapisywany w [Prefs]). */
data class AlertState(
    /** true – alert czeka na przekroczenie progu; false – cena jest (albo niedawno była) poza zakresem. */
    val armed: Boolean = true,
    /** Ostatni alert: pierwszy, „nadal…” albo „znowu…” (System.currentTimeMillis); 0 – brak albo nieznany. */
    val alertAt: Long = 0L,
    /** Cena przy ostatnim alercie – do „wrócił”: „Alert o 14:05 przy 349 120 PLN…”. */
    val alertPrice: Double? = null,
    /** Ostatni alert z dźwiękiem. */
    val soundAt: Long = 0L,
    /** Kiedy alert zniknął z listy powiadomień; 0 – jest na liście albo jeszcze o tym nie wiemy. */
    val removedAt: Long = 0L,
    /** Ostatni powrót ceny do zakresu; 0 – od zapisania progów jeszcze nie było. */
    val returnedAt: Long = 0L,
)

/** Co pokazać w powiadomieniu z alertem. */
enum class AlertPost {
    NONE,

    /** Przekroczenie progu: „📉 BTC spadł do minimum!”. */
    ALERT,

    /** Alert usunięty z listy, a cena nadal poza zakresem: „📉 BTC nadal poniżej minimum”. */
    STILL,

    /** Powrót do zakresu – zmiana alertu, który jest na liście: „↩️ BTC wrócił powyżej minimum”. */
    RETURNED,

    /** Ponowne przekroczenie, gdy „wrócił” jest jeszcze na liście: „📉 BTC znowu spadł do minimum!”. */
    AGAIN,
}

/** Nowy stan progu, co pokazać i czy z dźwiękiem. */
data class AlertDecision(val state: AlertState, val post: AlertPost, val sound: Boolean)

/** Położenie ceny względem progów – tytuł stałego powiadomienia. */
enum class PriceZone { BELOW, IN_RANGE, ABOVE }

/** Decyzje o alertach – bez Androida, żeby dało się je sprawdzić testami. */
object AlertLogic {

    /** 0,5% – zapobiega serii alertów, gdy cena oscyluje wokół progu. */
    const val HYSTERESIS = 0.005

    /** Kolejny alert („nadal…”) najwcześniej 30 minut po poprzednim; tak samo dźwięk przy „znowu…”. */
    const val REPEAT_MS = 30 * 60_000L

    /** Kolejny alert najwcześniej kwadrans po usunięciu poprzedniego. */
    const val AFTER_REMOVAL_MS = 15 * 60_000L

    /**
     * Zapas na czas pobierania ceny (do 25 s): przy sprawdzaniu co 5, 10 czy 30 minut sprawdzenie
     * „30 minut po alercie” bywa o kilka sekund za wcześnie – bez zapasu alert przyszedłby dopiero
     * przy następnym.
     */
    const val TOLERANCE_MS = 60_000L

    /** Cena spadła do minimum albo wzrosła do maksimum. */
    fun crossed(side: AlertSide, price: Double, threshold: Double): Boolean =
        if (side == AlertSide.LOW) price <= threshold else price >= threshold

    /** Od tej ceny alert jest znowu aktywny: 0,5% nad minimum albo 0,5% pod maksimum. */
    fun rearmLevel(side: AlertSide, threshold: Double): Double =
        if (side == AlertSide.LOW) threshold * (1 + HYSTERESIS) else threshold * (1 - HYSTERESIS)

    private fun backInRange(side: AlertSide, price: Double, threshold: Double): Boolean =
        if (side == AlertSide.LOW) price > rearmLevel(side, threshold) else price < rearmLevel(side, threshold)

    /**
     * Czy od [since] minęło co najmniej [period] (z zapasem [TOLERANCE_MS]). Brak czasu (0) albo
     * czas „w przyszłości” (zegar cofnięty przez użytkownika) niczego nie blokuje.
     */
    fun elapsed(now: Long, since: Long, period: Long): Boolean =
        since <= 0 || now - since !in 0 until period - TOLERANCE_MS

    /** Położenie ceny względem progów, wprost z ceny (bez marginesu 0,5%); null – nie znamy ceny. */
    fun zone(price: Double?, min: Double?, max: Double?): PriceZone? = when {
        price == null -> null
        min != null && price <= min -> PriceZone.BELOW
        max != null && price >= max -> PriceZone.ABOVE
        else -> PriceZone.IN_RANGE
    }

    /**
     * Jedno sprawdzenie ceny dla jednego progu.
     *
     * [reminders] – czy wolno wysłać „nadal…”: tak przy sprawdzeniach w tle (harmonogram, tryb
     * na żywo), nie przy otwarciu aplikacji, „Odśwież teraz” i wyborze waluty (cenę widać wtedy
     * na ekranie). Pierwszy alert, „wrócił” i „znowu…” przychodzą przy każdym sprawdzeniu.
     *
     * [shown] – czy alert tego progu jest teraz na liście powiadomień. Wywoływane tylko wtedy,
     * gdy od tego zależy decyzja.
     */
    fun step(
        side: AlertSide,
        price: Double,
        threshold: Double,
        state: AlertState,
        reminders: Boolean,
        now: Long,
        shown: () -> Boolean,
    ): AlertDecision {
        if (crossed(side, price, threshold)) {
            if (state.armed) {
                // Nowe przekroczenie. Gdy na liście jest jeszcze „wrócił”, zmienia się na „znowu…” –
                // z dźwiękiem, jeśli od poprzedniego minęło co najmniej 30 minut. Inaczej nowy alert.
                val again = state.returnedAt > 0 && shown()
                val sound = !again || elapsed(now, state.soundAt, REPEAT_MS)
                val next = AlertState(
                    armed = false,
                    alertAt = now,
                    alertPrice = price,
                    soundAt = if (sound) now else state.soundAt,
                    returnedAt = state.returnedAt,
                )
                return AlertDecision(next, if (again) AlertPost.AGAIN else AlertPost.ALERT, sound)
            }
            // Cena nadal poza zakresem. Kolejny alert tylko wtedy, gdy poprzedniego nie ma już na liście.
            if (!reminders || !elapsed(now, state.alertAt, REPEAT_MS)) return none(state)
            if (shown()) return none(state.copy(removedAt = 0L))
            val removedAt = if (state.removedAt > 0) state.removedAt else now
            if (now - removedAt in 0 until AFTER_REMOVAL_MS) return none(state.copy(removedAt = removedAt))
            val next = state.copy(alertAt = now, alertPrice = price, soundAt = now, removedAt = 0L)
            return AlertDecision(next, AlertPost.STILL, sound = true)
        }
        if (!state.armed && backInRange(side, price, threshold)) {
            // Powrót do zakresu: alert znowu aktywny, a ten na liście po cichu zmienia się na „wrócił”.
            val post = if (shown()) AlertPost.RETURNED else AlertPost.NONE
            return AlertDecision(state.copy(armed = true, removedAt = 0L, returnedAt = now), post, sound = false)
        }
        return none(state)
    }

    /**
     * Alert zniknął z listy: przesunięty, „Wyczyść wszystko” albo dotknięty. Liczy się tylko,
     * dopóki cena jest poza zakresem – od tej chwili biegnie kwadrans do kolejnego alertu.
     */
    fun removed(state: AlertState, now: Long): AlertState =
        if (!state.armed && state.removedAt == 0L) state.copy(removedAt = now) else state

    private fun none(state: AlertState) = AlertDecision(state, AlertPost.NONE, sound = false)
}
