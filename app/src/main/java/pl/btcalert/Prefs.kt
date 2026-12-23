package pl.btcalert

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONObject

/** Settings and the last app state stored in SharedPreferences. */
class Prefs(context: Context) {
    private val appContext: Context = context.applicationContext
    private val sp: SharedPreferences = appContext.getSharedPreferences("btc_alert", Context.MODE_PRIVATE)

    // --- Alert thresholds ---

    var minPrice: Double?
        get() = getDouble(KEY_MIN)
        set(v) = putDouble(KEY_MIN, v)

    var maxPrice: Double?
        get() = getDouble(KEY_MAX)
        set(v) = putDouble(KEY_MAX, v)

    /** Currency code (usd, eur, pln…). By default the currency of the country set on the phone. */
    var currency: String
        get() = sp.getString(KEY_CURRENCY, null)?.takeIf { Currencies.of(it) != null } ?: Currencies.local(appContext)
        set(v) = sp.edit().putString(KEY_CURRENCY, v).apply()

    /** Last currency picked from the "More" list – gets its own button. */
    var recentCurrency: String?
        get() = sp.getString(KEY_RECENT_CURRENCY, null)?.takeIf { Currencies.of(it) != null }
        set(v) = sp.edit().putString(KEY_RECENT_CURRENCY, v).apply()

    /**
     * Check frequency. By default (new installation) "Every 5 minutes": real time is not
     * recommended (very high battery and data use). Real time was the default until 1.1.7 –
     * whoever saved their settings still has it (the key is written on "Save").
     */
    var checkInterval: CheckInterval
        get() = CheckInterval.fromMinutes(sp.getInt(KEY_INTERVAL, CheckInterval.DEFAULT.minutes))
        set(v) = sp.edit().putInt(KEY_INTERVAL, v.minutes).apply()

    /** Whether the user turned monitoring on (used e.g. after a reboot). */
    var monitoring: Boolean
        get() = sp.getBoolean(KEY_MONITORING, false)
        set(v) = sp.edit().putBoolean(KEY_MONITORING, v).apply()

    // --- Alert state (see AlertLogic) ---

    fun threshold(side: AlertSide): Double? = if (side == AlertSide.LOW) minPrice else maxPrice

    /**
     * Threshold alert state. Keys low_armed and high_armed are the same as until 1.1.3 – formerly "alert
     * armed" (price back in range by 0.5%), since 1.1.5 simply "price in range".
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
        // putString(key, null) removes the value.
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
     * When the threshold's alert notification was last posted or changed (System.currentTimeMillis);
     * 0 – unknown (until 1.1.6). Used to restore the alert after a reboot.
     */
    fun alertPostedAt(side: AlertSide): Long = sp.getLong(AlertKeys.of(side).postedAt, 0L)

    /** What the threshold's alert notification last showed; null – unknown (until 1.1.6). */
    fun alertLastPost(side: AlertSide): AlertPost? =
        sp.getString(AlertKeys.of(side).lastPost, null)?.let { name -> AlertPost.entries.firstOrNull { it.name == name } }

    fun setAlertPosted(side: AlertSide, post: AlertPost, at: Long) {
        val k = AlertKeys.of(side)
        sp.edit().putLong(k.postedAt, at).putString(k.lastPost, post.name).apply()
    }

    /** The alert is on the list although its stored time is "before the reboot" (e.g. after a clock change). */
    fun setAlertPostedAt(side: AlertSide, at: Long) {
        sp.edit().putLong(AlertKeys.of(side).postedAt, at).apply()
    }

    /** After saving the thresholds: both alerts start anew, without a trace of previous ones. */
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

    // --- Wizard and language ---

    var onboardingDone: Boolean
        get() = sp.getBoolean(KEY_ONBOARDING, false)
        set(v) = sp.edit().putBoolean(KEY_ONBOARDING, v).apply()

    /** Whether the system notification permission dialog has already been shown. */
    var notifPermissionAsked: Boolean
        get() = sp.getBoolean(KEY_NOTIF_ASKED, false)
        set(v) = sp.edit().putBoolean(KEY_NOTIF_ASKED, v).apply()

    var autostartConfirmed: Boolean
        get() = sp.getBoolean(KEY_AUTOSTART, false)
        set(v) = sp.edit().putBoolean(KEY_AUTOSTART, v).apply()

    /** "system" or a language tag from [AppLanguage.tags], e.g. "pl", "pt-BR". */
    var language: String
        get() = sp.getString(KEY_LANGUAGE, AppLanguage.SYSTEM) ?: AppLanguage.SYSTEM
        set(v) = sp.edit().putString(KEY_LANGUAGE, v).apply()

    // --- Failed checks (see CheckFailures) ---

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

    // --- Last known price (shown when the app is opened again) ---

    /** Last price in USD (BTC/USDT) – PLN is converted from it at the ECB rate. */
    val lastPriceUsd: Double? get() = getDouble(KEY_LAST_USD)
    val lastUpdatedAt: Long get() = sp.getLong(KEY_LAST_AT, 0L)
    val lastSource: PriceSource? get() = PriceSource.fromStored(sp.getString(KEY_LAST_SOURCE, null))

    /** Last prices from exchange pairs (BTC/EUR, BTC/JPY…). */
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
            // Saved by version 1.0 – there was only the BTC/EUR pair.
            val eur = getDouble(KEY_LAST_EUR) ?: return emptyMap()
            val source = PriceSource.fromStored(sp.getString(KEY_LAST_EUR_SOURCE, null)) ?: return emptyMap()
            return mapOf("eur" to DirectPrice(eur, sp.getLong(KEY_LAST_EUR_AT, 0L), source))
        }

    /** Last price in the saved currency. */
    val lastPrice: Double? get() = getDouble(KEY_LAST_PRICE)
    val lastPriceCurrency: String? get() = sp.getString(KEY_LAST_CURRENCY, null)

    fun saveLastState(s: PriceState.Snapshot) {
        val direct = JSONObject()
        s.direct.forEach { (code, d) ->
            direct.put(code, JSONObject().put("value", d.value).put("at", d.at).put("source", d.source.name))
        }
        // putString(key, null) removes the value.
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

    // --- Appearance and the ongoing notification ---

    /** "system", "light" or "dark". */
    var themeMode: String
        get() = sp.getString(KEY_THEME, AppTheme.SYSTEM) ?: AppTheme.SYSTEM
        set(v) = sp.edit().putString(KEY_THEME, v).apply()

    /** Whether to show the silent ongoing notification "BTC Alert active". */
    var statusNotificationEnabled: Boolean
        get() = sp.getBoolean(KEY_STATUS_NOTIFICATION, true)
        set(v) = sp.edit().putBoolean(KEY_STATUS_NOTIFICATION, v).apply()

    /**
     * "Hide the price between min and max": when the price is in range, the collapsed ongoing notification
     * shows only the mode (e.g. "Every 5 minutes"), and the price only when expanded.
     */
    var hidePriceInRange: Boolean
        get() = sp.getBoolean(KEY_HIDE_PRICE_IN_RANGE, false)
        set(v) = sp.edit().putBoolean(KEY_HIDE_PRICE_IN_RANGE, v).apply()

    /**
     * "Also check after unlocking" (periodic modes). Works only with the ongoing notification
     * on – its service hears about unlocking ([StatusService]).
     */
    var checkOnUnlock: Boolean
        get() = sp.getBoolean(KEY_CHECK_ON_UNLOCK, false)
        set(v) = sp.edit().putBoolean(KEY_CHECK_ON_UNLOCK, v).apply()

    /** The period button last used on the chart. */
    var chartPeriod: ChartPeriod
        get() = sp.getString(KEY_CHART_PERIOD, null)?.let { name -> ChartPeriod.entries.firstOrNull { it.name == name } } ?: ChartPeriod.WEEK
        set(v) = sp.edit().putString(KEY_CHART_PERIOD, v.name).apply()

    /** The days last picked in the calendar of the chart, if any; [PickedDays.keptAt] – for how long. */
    var chartDays: PickedDays?
        get() = (sp.getString(KEY_CHART_DAYS, null)?.let(ChartRange::decode) as? ChartRange.Days)
            ?.let { PickedDays(it, sp.getBoolean(KEY_CHART_DAYS_SHOWN, false), sp.getLong(KEY_CHART_LEFT_AT, 0L)) }
        set(v) = sp.edit()
            .putString(KEY_CHART_DAYS, v?.days?.encode())
            .putBoolean(KEY_CHART_DAYS_SHOWN, v?.shown ?: false)
            .putLong(KEY_CHART_LEFT_AT, v?.leftAt ?: 0L)
            .apply()

    /** Planned time of the next check in periodic mode (System.currentTimeMillis), 0 = none. */
    var nextCheckAt: Long
        get() = sp.getLong(KEY_NEXT_CHECK, 0L)
        set(v) = sp.edit().putLong(KEY_NEXT_CHECK, v).apply()

    // --- Exchange rates ---

    /**
     * ECB rates (since version 1.2), under their own key. Until the first ECB rates are saved – the NBP rates
     * of version 1.1.14 or older, moved to the ECB form ([FxRates.fromNbp]). The old NBP record is only
     * read, never written: an older version installed over this one goes on reading its own NBP rates.
     */
    var fxRates: FxRates.Rates?
        get() = sp.getString(KEY_FX_ECB_JSON, null)?.let { ecbRates(it) } ?: nbpRatesOfOlderVersion()
        set(v) {
            sp.edit().apply {
                if (v == null) {
                    remove(KEY_FX_ECB_JSON)
                } else {
                    val rates = JSONObject()
                    v.perEur.forEach { (code, rate) -> rates.put(code, rate) }
                    val older = JSONObject()
                    v.older.forEach { (code, date) -> older.put(code, date) }
                    putString(
                        KEY_FX_ECB_JSON,
                        JSONObject().put("base", "EUR").put("date", v.date).put("fetchedAt", v.fetchedAt)
                            .put("rates", rates).put("older", older).toString(),
                    )
                }
            }.apply()
        }

    private fun ecbRates(json: String): FxRates.Rates? = runCatching {
        val all = JSONObject(json)
        if (all.getString("base") != "EUR") return@runCatching null
        val rates = all.getJSONObject("rates")
        val perEur = buildMap {
            rates.keys().forEach { code -> rates.getDouble(code).takeIf { it.isFinite() && it > 0 }?.let { put(code, it) } }
        }
        val older = buildMap {
            all.optJSONObject("older")?.let { dates -> dates.keys().forEach { put(it, dates.getString(it)) } } // since 1.2.1
        }
        FxRates.Rates(perEur, all.getString("date"), all.getLong("fetchedAt"), older = older).takeIf { "USD" in perEur }
    }.getOrNull()

    /** NBP rates saved by version 1.1.14 or older, in the ECB form – read only, see [fxRates]. */
    private fun nbpRatesOfOlderVersion(): FxRates.Rates? {
        sp.getString(KEY_NBP_JSON, null)?.let { json ->
            return runCatching {
                val all = JSONObject(json)
                val mids = all.getJSONObject("mids")
                FxRates.fromNbp(buildMap { mids.keys().forEach { code -> put(code, mids.getDouble(code)) } }, all.getString("date"))
            }.getOrNull()
        }
        // Saved by version 1.0 – only USD and EUR.
        val usd = getDouble(KEY_NBP_USD) ?: return null
        val eur = getDouble(KEY_NBP_EUR) ?: return null
        val date = sp.getString(KEY_NBP_DATE, null) ?: return null
        return FxRates.fromNbp(mapOf("USD" to usd, "EUR" to eur), date)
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
        private const val KEY_FX_ECB_JSON = "fx_rates_ecb_json"
        private const val KEY_NBP_JSON = "fx_rates_json" // up to version 1.1.14, read only
        private const val KEY_THEME = "theme_mode"
        private const val KEY_STATUS_NOTIFICATION = "status_notification"
        private const val KEY_CHECK_ON_UNLOCK = "check_on_unlock"
        private const val KEY_HIDE_PRICE_IN_RANGE = "hide_price_in_range"
        private const val KEY_CHART_PERIOD = "chart_period"
        private const val KEY_CHART_DAYS = "chart_days"
        private const val KEY_CHART_DAYS_SHOWN = "chart_days_shown"
        private const val KEY_CHART_LEFT_AT = "chart_left_at"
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
        private const val KEY_NBP_USD = "fx_usd_pln" // version 1.0, read only
        private const val KEY_NBP_EUR = "fx_eur_pln"
        private const val KEY_NBP_DATE = "fx_date"
    }
}
