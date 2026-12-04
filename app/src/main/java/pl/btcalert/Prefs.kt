package pl.btcalert

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Ustawienia i ostatni stan aplikacji zapisywane w SharedPreferences. */
class Prefs(context: Context) {
    private val appContext: Context = context.applicationContext
    private val sp: SharedPreferences = appContext.getSharedPreferences("btc_alert", Context.MODE_PRIVATE)

    // --- Progi alertów ---

    var minPrice: Double?
        get() = getDouble(KEY_MIN)
        set(v) = putDouble(KEY_MIN, v)

    var maxPrice: Double?
        get() = getDouble(KEY_MAX)
        set(v) = putDouble(KEY_MAX, v)

    /** Kod waluty (usd, eur, pln…). Domyślnie waluta kraju ustawionego w telefonie. */
    var currency: String
        get() = sp.getString(KEY_CURRENCY, null)?.takeIf { Currencies.of(it) != null } ?: Currencies.local(appContext)
        set(v) = sp.edit().putString(KEY_CURRENCY, v).apply()

    /** Ostatnio wybrana z listy „Więcej” waluta – dostaje własny przycisk. */
    var recentCurrency: String?
        get() = sp.getString(KEY_RECENT_CURRENCY, null)?.takeIf { Currencies.of(it) != null }
        set(v) = sp.edit().putString(KEY_RECENT_CURRENCY, v).apply()

    /**
     * Częstotliwość sprawdzania. Domyślnie (nowa instalacja) „Co 5 minut”: tryb na żywo jest
     * niezalecany (bardzo duże zużycie baterii i danych). Do 1.1.7 domyślny był tryb na żywo –
     * kto zapisał ustawienia, ma je nadal (klucz jest zapisany przy „Zapisz”).
     */
    var checkInterval: CheckInterval
        get() = CheckInterval.fromMinutes(sp.getInt(KEY_INTERVAL, CheckInterval.DEFAULT.minutes))
        set(v) = sp.edit().putInt(KEY_INTERVAL, v.minutes).apply()

    /** Czy użytkownik włączył monitoring (używane m.in. po restarcie telefonu). */
    var monitoring: Boolean
        get() = sp.getBoolean(KEY_MONITORING, false)
        set(v) = sp.edit().putBoolean(KEY_MONITORING, v).apply()

    // --- Stan alertów (patrz AlertLogic) ---

    fun threshold(side: AlertSide): Double? = if (side == AlertSide.LOW) minPrice else maxPrice

    /**
     * Stan alertu progu. Klucze low_armed i high_armed są te same co do 1.1.3 – dawniej „alert
     * uzbrojony” (cena wróciła do zakresu o 0,5%), od 1.1.5 po prostu „cena w zakresie”.
     */
    fun alertState(side: AlertSide): AlertState {
        val k = AlertKeys.of(side)
        return AlertState(
            inRange = sp.getBoolean(k.inRange, true),
            alertAt = sp.getLong(k.alertAt, 0L),
            alertPrice = getDouble(k.alertPrice),
            soundAt = sp.getLong(k.soundAt, 0L),
            removedAt = sp.getLong(k.removedAt, 0L),
            returnedAt = sp.getLong(k.returnedAt, 0L),
        )
    }

    fun setAlertState(side: AlertSide, s: AlertState) {
        val k = AlertKeys.of(side)
        // putString(klucz, null) usuwa wartość.
        sp.edit()
            .putBoolean(k.inRange, s.inRange)
            .putLong(k.alertAt, s.alertAt)
            .putString(k.alertPrice, s.alertPrice?.toString())
            .putLong(k.soundAt, s.soundAt)
            .putLong(k.removedAt, s.removedAt)
            .putLong(k.returnedAt, s.returnedAt)
            .apply()
    }

    /**
     * Kiedy ostatnio wysłano albo zmieniono powiadomienie z alertem progu (System.currentTimeMillis);
     * 0 – nie wiadomo (do 1.1.6). Do przywracania alertu po restarcie telefonu.
     */
    fun alertPostedAt(side: AlertSide): Long = sp.getLong(AlertKeys.of(side).postedAt, 0L)

    /** Co ostatnio pokazywało powiadomienie z alertem progu; null – nie wiadomo (do 1.1.6). */
    fun alertLastPost(side: AlertSide): AlertPost? =
        sp.getString(AlertKeys.of(side).lastPost, null)?.let { name -> AlertPost.entries.firstOrNull { it.name == name } }

    fun setAlertPosted(side: AlertSide, post: AlertPost, at: Long) {
        val k = AlertKeys.of(side)
        sp.edit().putLong(k.postedAt, at).putString(k.lastPost, post.name).apply()
    }

    /** Alert jest na liście, choć według zapisanego czasu „sprzed restartu” (np. po zmianie zegara). */
    fun setAlertPostedAt(side: AlertSide, at: Long) {
        sp.edit().putLong(AlertKeys.of(side).postedAt, at).apply()
    }

    /** Po zapisaniu progów: oba alerty od nowa, bez śladu poprzednich. */
    fun resetAlerts() {
        AlertSide.entries.forEach {
            setAlertState(it, AlertState())
            val k = AlertKeys.of(it)
            sp.edit().remove(k.postedAt).remove(k.lastPost).apply()
        }
    }

    private class AlertKeys(prefix: String) {
        val inRange = "${prefix}_armed"
        val alertAt = "${prefix}_alert_at"
        val alertPrice = "${prefix}_alert_price"
        val soundAt = "${prefix}_sound_at"
        val removedAt = "${prefix}_removed_at"
        val returnedAt = "${prefix}_returned_at"
        val postedAt = "${prefix}_posted_at"
        val lastPost = "${prefix}_last_post"

        companion object {
            private val LOW = AlertKeys("low")
            private val HIGH = AlertKeys("high")
            fun of(side: AlertSide) = if (side == AlertSide.LOW) LOW else HIGH
        }
    }

    // --- Kreator i język ---

    var onboardingDone: Boolean
        get() = sp.getBoolean(KEY_ONBOARDING, false)
        set(v) = sp.edit().putBoolean(KEY_ONBOARDING, v).apply()

    /** Czy systemowe okno zgody na powiadomienia było już pokazane. */
    var notifPermissionAsked: Boolean
        get() = sp.getBoolean(KEY_NOTIF_ASKED, false)
        set(v) = sp.edit().putBoolean(KEY_NOTIF_ASKED, v).apply()

    var autostartConfirmed: Boolean
        get() = sp.getBoolean(KEY_AUTOSTART, false)
        set(v) = sp.edit().putBoolean(KEY_AUTOSTART, v).apply()

    /** "system" albo znacznik języka z [AppLanguage.tags], np. "pl", "pt-BR". */
    var language: String
        get() = sp.getString(KEY_LANGUAGE, AppLanguage.SYSTEM) ?: AppLanguage.SYSTEM
        set(v) = sp.edit().putString(KEY_LANGUAGE, v).apply()

    // --- Nieudane sprawdzenia (patrz CheckFailures) ---

    var failures: FailureState
        get() = FailureState(
            failedAt = sp.getLong(KEY_FAIL_AT, 0L),
            firstAt = sp.getLong(KEY_FAIL_FIRST, 0L),
            count = sp.getInt(KEY_FAIL_COUNT, 0),
            notified = sp.getBoolean(KEY_FAIL_NOTIFIED, false),
        )
        set(v) = sp.edit()
            .putLong(KEY_FAIL_AT, v.failedAt)
            .putLong(KEY_FAIL_FIRST, v.firstAt)
            .putInt(KEY_FAIL_COUNT, v.count)
            .putBoolean(KEY_FAIL_NOTIFIED, v.notified)
            .apply()

    // --- Ostatnia znana cena (pokazywana po ponownym otwarciu aplikacji) ---

    /** Ostatnia cena w USD (BTC/USDT) – z niej przeliczamy PLN po kursie NBP. */
    val lastPriceUsd: Double? get() = getDouble(KEY_LAST_USD)
    val lastUpdatedAt: Long get() = sp.getLong(KEY_LAST_AT, 0L)
    val lastSource: PriceSource? get() = PriceSource.fromStored(sp.getString(KEY_LAST_SOURCE, null))

    /** Ostatnie ceny z par giełdowych (BTC/EUR, BTC/JPY…). */
    val lastDirect: Map<String, DirectPrice>
        get() {
            sp.getString(KEY_LAST_DIRECT, null)?.let { json ->
                return runCatching {
                    val all = JSONObject(json)
                    buildMap {
                        all.keys().forEach { code ->
                            val item = all.getJSONObject(code)
                            val source = PriceSource.fromStored(item.optString("source")) ?: return@forEach
                            put(code, DirectPrice(item.getDouble("value"), item.getLong("at"), source))
                        }
                    }
                }.getOrDefault(emptyMap())
            }
            // Zapis z wersji 1.0 – była tylko para BTC/EUR.
            val eur = getDouble(KEY_LAST_EUR) ?: return emptyMap()
            val source = PriceSource.fromStored(sp.getString(KEY_LAST_EUR_SOURCE, null)) ?: return emptyMap()
            return mapOf("eur" to DirectPrice(eur, sp.getLong(KEY_LAST_EUR_AT, 0L), source))
        }

    /** Ostatnia cena w zapisanej walucie. */
    val lastPrice: Double? get() = getDouble(KEY_LAST_PRICE)
    val lastPriceCurrency: String? get() = sp.getString(KEY_LAST_CURRENCY, null)

    fun saveLastState(s: PriceState.Snapshot) {
        val direct = JSONObject()
        s.direct.forEach { (code, d) ->
            direct.put(code, JSONObject().put("value", d.value).put("at", d.at).put("source", d.source.name))
        }
        // putString(klucz, null) usuwa wartość.
        sp.edit()
            .putString(KEY_LAST_USD, s.priceUsd?.toString())
            .putLong(KEY_LAST_AT, s.updatedAt ?: 0L)
            .putString(KEY_LAST_SOURCE, s.source?.name)
            .putString(KEY_LAST_DIRECT, direct.toString())
            .remove(KEY_LAST_EUR)
            .remove(KEY_LAST_EUR_AT)
            .remove(KEY_LAST_EUR_SOURCE)
            .putString(KEY_LAST_PRICE, s.price?.toString())
            .putString(KEY_LAST_CURRENCY, s.currency)
            .apply()
    }

    // --- Wygląd i stałe powiadomienie ---

    /** "system", "light" albo "dark". */
    var themeMode: String
        get() = sp.getString(KEY_THEME, AppTheme.SYSTEM) ?: AppTheme.SYSTEM
        set(v) = sp.edit().putString(KEY_THEME, v).apply()

    /** Czy pokazywać stałe ciche powiadomienie „BTC Alert aktywny”. */
    var statusNotificationEnabled: Boolean
        get() = sp.getBoolean(KEY_STATUS_NOTIFICATION, true)
        set(v) = sp.edit().putBoolean(KEY_STATUS_NOTIFICATION, v).apply()

    /**
     * „Ukryj cenę między min a max”: gdy cena jest w zakresie, zwinięte stałe powiadomienie
     * pokazuje tylko tryb (np. „Co 5 minut”), a cenę dopiero po rozwinięciu.
     */
    var hidePriceInRange: Boolean
        get() = sp.getBoolean(KEY_HIDE_PRICE_IN_RANGE, false)
        set(v) = sp.edit().putBoolean(KEY_HIDE_PRICE_IN_RANGE, v).apply()

    /**
     * „Sprawdzaj też po odblokowaniu” (tryby okresowe). Działa tylko przy włączonym stałym
     * powiadomieniu – o odblokowaniu dowiaduje się jego usługa ([StatusService]).
     */
    var checkOnUnlock: Boolean
        get() = sp.getBoolean(KEY_CHECK_ON_UNLOCK, false)
        set(v) = sp.edit().putBoolean(KEY_CHECK_ON_UNLOCK, v).apply()

    /** Planowany czas następnego sprawdzenia w trybie okresowym (System.currentTimeMillis), 0 = brak. */
    var nextCheckAt: Long
        get() = sp.getLong(KEY_NEXT_CHECK, 0L)
        set(v) = sp.edit().putLong(KEY_NEXT_CHECK, v).apply()

    // --- Kurs NBP ---

    var fxRates: NbpRates.Rates?
        get() {
            sp.getString(KEY_FX_JSON, null)?.let { json ->
                return runCatching {
                    val all = JSONObject(json)
                    val mids = all.getJSONObject("mids")
                    NbpRates.Rates(
                        mids = buildMap { mids.keys().forEach { code -> put(code, mids.getDouble(code)) } },
                        date = all.getString("date"),
                        fetchedAt = all.getLong("fetchedAt"),
                    )
                }.getOrNull()
            }
            // Zapis z wersji 1.0 – tylko USD i EUR. fetchedAt = 0, więc przy okazji pobierze się pełna tabela.
            val usd = getDouble(KEY_FX_USD) ?: return null
            val eur = getDouble(KEY_FX_EUR) ?: return null
            val date = sp.getString(KEY_FX_DATE, null) ?: return null
            return NbpRates.Rates(mapOf("USD" to usd, "EUR" to eur), date, 0L)
        }
        set(v) {
            val e = sp.edit().remove(KEY_FX_USD).remove(KEY_FX_EUR).remove(KEY_FX_DATE).remove(KEY_FX_AT)
            if (v == null) {
                e.remove(KEY_FX_JSON)
            } else {
                val mids = JSONObject()
                v.mids.forEach { (code, mid) -> mids.put(code, mid) }
                e.putString(
                    KEY_FX_JSON,
                    JSONObject().put("mids", mids).put("date", v.date).put("fetchedAt", v.fetchedAt).toString(),
                )
            }
            e.apply()
        }

    private fun getDouble(key: String): Double? = sp.getString(key, null)?.toDoubleOrNull()

    private fun putDouble(key: String, v: Double?) {
        sp.edit().apply { if (v == null) remove(key) else putString(key, v.toString()) }.apply()
    }

    companion object {
        private const val KEY_MIN = "min"
        private const val KEY_MAX = "max"
        private const val KEY_CURRENCY = "currency"
        private const val KEY_INTERVAL = "check_interval_min"
        private const val KEY_MONITORING = "monitoring"
        private const val KEY_ONBOARDING = "onboarding_done"
        private const val KEY_NOTIF_ASKED = "notif_asked"
        private const val KEY_AUTOSTART = "autostart_confirmed"
        private const val KEY_LANGUAGE = "language"
        private const val KEY_RECENT_CURRENCY = "recent_currency"
        private const val KEY_LAST_DIRECT = "last_direct_prices"
        private const val KEY_FX_JSON = "fx_rates_json"
        private const val KEY_THEME = "theme_mode"
        private const val KEY_STATUS_NOTIFICATION = "status_notification"
        private const val KEY_CHECK_ON_UNLOCK = "check_on_unlock"
        private const val KEY_HIDE_PRICE_IN_RANGE = "hide_price_in_range"
        private const val KEY_LAST_EUR = "last_price_eur"
        private const val KEY_LAST_EUR_AT = "last_eur_at"
        private const val KEY_LAST_EUR_SOURCE = "last_eur_source"
        private const val KEY_LAST_USD = "last_price_usd"
        private const val KEY_LAST_PRICE = "last_price"
        private const val KEY_LAST_CURRENCY = "last_currency"
        private const val KEY_LAST_SOURCE = "last_source"
        private const val KEY_LAST_AT = "last_at"
        private const val KEY_NEXT_CHECK = "next_check_at"
        private const val KEY_FAIL_AT = "fail_at"
        private const val KEY_FAIL_FIRST = "fail_first_at"
        private const val KEY_FAIL_COUNT = "fail_count"
        private const val KEY_FAIL_NOTIFIED = "fail_notified"
        private const val KEY_FX_USD = "fx_usd_pln"
        private const val KEY_FX_EUR = "fx_eur_pln"
        private const val KEY_FX_DATE = "fx_date"
        private const val KEY_FX_AT = "fx_fetched_at"
    }
}
