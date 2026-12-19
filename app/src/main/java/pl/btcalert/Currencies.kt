package pl.btcalert

import android.content.Context
import java.util.Currency
import java.util.Locale

/**
 * App currency.
 * [binanceSymbol]: BTC pair on Binance with a direct price (null = always through the ECB rate).
 * [fxFallback]: whether to convert from USD at the ECB rate, or ask CoinGecko, when the Binance price is missing.
 */
data class AppCurrency(val code: String, val binanceSymbol: String?, val fxFallback: Boolean) {

    val upper: String get() = code.uppercase(Locale.ROOT)

    /** Pair for the source description, e.g. "BTC/USDT", "BTC/JPY". */
    val pair: String? get() = binanceSymbol?.let { "BTC/" + it.removePrefix("BTC") }

    /** Whether the ECB rate is needed – always (PLN, GBP…) or as a fallback (EUR, JPY…). */
    val needsFx: Boolean get() = code != "usd" && (binanceSymbol == null || fxFallback)

    /** Number of decimal places: JPY 0, others 2. */
    val fractionDigits: Int
        get() = runCatching { Currency.getInstance(upper).defaultFractionDigits }.getOrDefault(2).coerceAtLeast(0)

    /** Currency name in the app language, e.g. "złoty polski", "Japanese Yen". */
    fun displayName(locale: Locale): String =
        runCatching { Currency.getInstance(upper).getDisplayName(locale) }.getOrDefault(upper)
}

object Currencies {

    /** In display order – by worldwide importance of the currency. */
    val all: List<AppCurrency> = listOf(
        AppCurrency("usd", "BTCUSDT", fxFallback = false),
        AppCurrency("eur", "BTCEUR", fxFallback = true),
        AppCurrency("jpy", "BTCJPY", fxFallback = true),
        AppCurrency("gbp", null, fxFallback = true), // the BTC/GBP pair on Binance is suspended
        AppCurrency("chf", null, fxFallback = true),
        AppCurrency("cny", null, fxFallback = true),
        AppCurrency("cad", null, fxFallback = true),
        AppCurrency("aud", null, fxFallback = true),
        AppCurrency("mxn", "BTCMXN", fxFallback = true),
        AppCurrency("brl", "BTCBRL", fxFallback = true),
        AppCurrency("pln", null, fxFallback = true),
        AppCurrency("czk", null, fxFallback = true),
        AppCurrency("try", "BTCTRY", fxFallback = true),
        // No ECB fallback: the ECB has not published an ARS rate since 30.10.2020, and BTC/ARS reflects
        // the market peso rate, which can differ from the official one by more than 10%.
        AppCurrency("ars", "BTCARS", fxFallback = false),
    )

    fun of(code: String): AppCurrency? = all.firstOrNull { it.code == code }

    fun bySymbol(symbol: String): AppCurrency? = all.firstOrNull { it.binanceSymbol == symbol }

    fun needsFx(code: String): Boolean = of(code)?.needsFx == true

    private val euroCountries = setOf(
        "AT", "BE", "BG", "HR", "CY", "EE", "FI", "FR", "DE", "GR", "IE", "IT", "LV", "LT",
        "LU", "MT", "NL", "PT", "SK", "SI", "ES", "AD", "MC", "SM", "VA", "ME", "XK",
    )

    /** Currency of a country (ISO code, e.g. "PL"); USD if the app does not have it. */
    fun forCountry(country: String): String = when (country.uppercase(Locale.ROOT)) {
        in euroCountries -> "eur"
        "PL" -> "pln"
        "CZ" -> "czk"
        "CH", "LI" -> "chf"
        "GB" -> "gbp"
        "JP" -> "jpy"
        "CN" -> "cny"
        "CA" -> "cad"
        "AU" -> "aud"
        "MX" -> "mxn"
        "BR" -> "brl"
        "TR" -> "try"
        "AR" -> "ars"
        else -> "usd"
    }

    /** Currency of the country set on the phone (regardless of the language chosen in the app). */
    fun local(context: Context): String = forCountry(AppLanguage.systemLocale(context).country)
}
