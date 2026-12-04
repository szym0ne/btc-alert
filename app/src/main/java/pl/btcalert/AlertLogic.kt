package pl.btcalert

/** Próg minimum ([LOW]) albo maksimum ([HIGH]). Każdy ma własne powiadomienie z alertem. */
enum class AlertSide(val notificationId: Int) {
    LOW(Notifications.ID_ALERT_LOW),
    HIGH(Notifications.ID_ALERT_HIGH),
}

/** Stan alertu jednego progu (zapisywany w [Prefs]). */
data class AlertState(
    /**
     * true – przy ostatnim sprawdzeniu cena była w zakresie (albo jeszcze jej nie sprawdzaliśmy);
     * false – była na progu albo za nim. Przejście przez próg to zmiana tej wartości.
     */
    val inRange: Boolean = true,
    /** Ostatni alert: „spadł…”, „nadal…” albo „znowu…” (System.currentTimeMillis); 0 – brak albo nieznany. */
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

    /** Przejście przez próg: „📉 BTC spadł do minimum!”. */
    ALERT,

    /** Alert usunięty z listy, a cena nadal poza zakresem: „📉 BTC nadal poniżej minimum”. */
    STILL,

    /** Powrót do zakresu – zmiana alertu, który jest na liście: „↩️ BTC wrócił powyżej minimum”. */
    RETURNED,

    /** Ponowne przejście przez próg, gdy „wrócił” jest jeszcze na liście: „📉 BTC znowu spadł do minimum!”. */
    AGAIN,
}

/** Nowy stan progu, co pokazać i czy z dźwiękiem. */
data class AlertDecision(val state: AlertState, val post: AlertPost, val sound: Boolean)

/** Położenie ceny względem progów – tytuł stałego powiadomienia. */
enum class PriceZone { BELOW, IN_RANGE, ABOVE }

/**
 * Decyzje o alertach – bez Androida, żeby dało się je sprawdzić testami.
 *
 * Od 1.1.5 bez marginesu: zdarzeniem jest każde przejście ceny przez próg, zauważone przy
 * sprawdzeniu ceny. Serii dźwięków zapobiegają tylko limity czasu: dźwięk najwyżej co 30 minut,
 * a nowe powiadomienie po usunięciu poprzedniego najwcześniej po kwadransie.
 */
object AlertLogic {

    /** Nowe powiadomienie najwcześniej 30 minut po poprzednim alercie; tak samo dźwięk przy „znowu…”. */
    const val REPEAT_MS = 30 * 60_000L

    /** Nowe powiadomienie najwcześniej kwadrans po usunięciu poprzedniego. */
    const val AFTER_REMOVAL_MS = 15 * 60_000L

    /**
     * Zapas na czas pobierania ceny (do 25 s): przy sprawdzaniu co 5, 10 czy 30 minut sprawdzenie
     * „30 minut po alercie” bywa o kilka sekund za wcześnie – bez zapasu alert przyszedłby dopiero
     * przy następnym.
     */
    const val TOLERANCE_MS = 60_000L

    /** Cena spadła do minimum albo wzrosła do maksimum (jest na progu albo za nim). */
    fun crossed(side: AlertSide, price: Double, threshold: Double): Boolean =
        if (side == AlertSide.LOW) price <= threshold else price >= threshold

    /**
     * Czy od [since] minęło co najmniej [period] (z zapasem [TOLERANCE_MS]). Brak czasu (0) albo
     * czas „w przyszłości” (zegar cofnięty przez użytkownika) niczego nie blokuje.
     */
    fun elapsed(now: Long, since: Long, period: Long): Boolean =
        since <= 0 || now - since !in 0 until period - TOLERANCE_MS

    /**
     * „Ukryj cenę między min a max”: czy zwinięte stałe powiadomienie ma pokazać tylko tryb, bez
     * ceny. Tylko w zakresie – poniżej min, powyżej max i przy nieznanej cenie cena jest widoczna.
     */
    fun hidesPrice(setting: Boolean, zone: PriceZone?): Boolean = setting && zone == PriceZone.IN_RANGE

    /** Położenie ceny względem progów, wprost z ceny – tak samo jak alerty; null – nie znamy ceny. */
    fun zone(price: Double?, min: Double?, max: Double?): PriceZone? = when {
        price == null -> null
        min != null && price <= min -> PriceZone.BELOW
        max != null && price >= max -> PriceZone.ABOVE
        else -> PriceZone.IN_RANGE
    }

    /**
     * Jedno sprawdzenie ceny dla jednego progu.
     *
     * [reminders] – czy wolno wysłać powiadomienie odłożone przez limity („nadal…”): tak przy
     * sprawdzeniach w tle (harmonogram, tryb na żywo) i przy otwarciu aplikacji, nie po „Odśwież
     * teraz” i wyborze waluty (cenę widać wtedy na ekranie). Pierwszy alert, „wrócił” i „znowu…” przychodzą
     * przy każdym sprawdzeniu.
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
        if (!crossed(side, price, threshold)) {
            if (state.inRange) return none(state)
            // Powrót do zakresu: alert z listy po cichu zmienia się na „wrócił”.
            if (shown()) {
                return AlertDecision(state.copy(inRange = true, returnedAt = now), AlertPost.RETURNED, sound = false)
            }
            // Alertu nie ma na liście – od teraz wiemy, że został usunięty (jeśli nie wiedzieliśmy wcześniej).
            return none(state.copy(inRange = true, returnedAt = now, removedAt = noticedRemoval(state, now)))
        }
        if (state.inRange) {
            // Cena przeszła przez próg od poprzedniego sprawdzenia.
            if (state.alertAt == 0L) return alert(state, price, now, AlertPost.ALERT) // pierwszy albo po „Zapisz”
            if (shown()) {
                // „wrócił” jest jeszcze na liście – zmienia się na „znowu…”, z dźwiękiem najwyżej co 30 minut.
                val sound = elapsed(now, state.soundAt, REPEAT_MS)
                val next = state.copy(
                    inRange = false,
                    alertAt = now,
                    alertPrice = price,
                    soundAt = if (sound) now else state.soundAt,
                )
                return AlertDecision(next, AlertPost.AGAIN, sound)
            }
            // Poprzedni alert usunięty: nowy od razu, jeśli pozwalają limity. Inaczej poczeka (niżej) –
            // bez tego cena krążąca wokół progu dawałaby nowy alert z dźwiękiem zaraz po usunięciu.
            val beyond = state.copy(inRange = false)
            if (mayPostNew(beyond, now)) return alert(beyond, price, now, AlertPost.ALERT)
            return none(beyond.copy(removedAt = if (state.removedAt > 0) state.removedAt else now))
        }
        // Cena nadal poza zakresem. Kolejne powiadomienie tylko wtedy, gdy poprzedniego nie ma już na liście.
        if (!reminders || !elapsed(now, state.alertAt, REPEAT_MS)) return none(state)
        if (shown()) return none(state.copy(removedAt = 0L))
        val noticed = state.copy(removedAt = noticedRemoval(state, now))
        if (!mayPostNew(noticed, now)) return none(noticed)
        // Gdy cena po poprzednim alercie wracała do zakresu, to nowy spadek, a nie „nadal…”.
        val post = if (state.returnedAt > state.alertAt) AlertPost.ALERT else AlertPost.STILL
        return alert(noticed, price, now, post)
    }

    /**
     * Czy alert zniknął przez restart telefonu, a nie przez użytkownika: Android po restarcie usuwa
     * wszystkie powiadomienia. Tak jest, gdy alert ostatnio wysłano ([postedAt]; 0 – nie wiadomo,
     * wtedy czas alertu albo powrotu) przed uruchomieniem systemu ([bootAt]), a jego usunięcia nikt
     * nie zgłosił. Taki alert wraca po cichu z tą samą treścią ([restoredPost]).
     */
    fun clearedByRestart(state: AlertState, postedAt: Long, bootAt: Long): Boolean {
        if (state.alertAt <= 0 || state.removedAt != 0L) return false
        val posted = if (postedAt > 0) postedAt else maxOf(state.alertAt, state.returnedAt)
        return posted < bootAt
    }

    /** Co pokazać w przywróconym alercie: „wrócił”, gdy cena wróciła po ostatnim alercie, inaczej to samo co przed restartem. */
    fun restoredPost(state: AlertState, lastPost: AlertPost?): AlertPost = when {
        state.inRange && state.returnedAt > state.alertAt -> AlertPost.RETURNED
        lastPost == AlertPost.STILL || lastPost == AlertPost.AGAIN -> lastPost
        else -> AlertPost.ALERT
    }

    /**
     * Alert zniknął z listy: przesunięty, „Wyczyść wszystko” albo dotknięty. Od tej chwili biegnie
     * kwadrans do kolejnego powiadomienia tego progu. Liczy się pierwszy zauważony czas.
     */
    fun removed(state: AlertState, now: Long): AlertState =
        if (state.alertAt > 0 && state.removedAt == 0L) state.copy(removedAt = now) else state

    /** Od poprzedniego alertu minęło 30 minut, a od usunięcia (jeśli je znamy) kwadrans. */
    private fun mayPostNew(state: AlertState, now: Long): Boolean =
        elapsed(now, state.alertAt, REPEAT_MS) &&
            (state.removedAt <= 0 || now - state.removedAt !in 0 until AFTER_REMOVAL_MS)

    /** Czas usunięcia: znany albo – gdy alert był, a nikt nie dał znać – ta chwila. */
    private fun noticedRemoval(state: AlertState, now: Long): Long =
        if (state.removedAt > 0 || state.alertAt == 0L) state.removedAt else now

    /** Nowe powiadomienie – zawsze z dźwiękiem (limity sprawdza wywołujący). */
    private fun alert(state: AlertState, price: Double, now: Long, post: AlertPost) = AlertDecision(
        state.copy(inRange = false, alertAt = now, alertPrice = price, soundAt = now, removedAt = 0L),
        post,
        sound = true,
    )

    private fun none(state: AlertState) = AlertDecision(state, AlertPost.NONE, sound = false)
}
