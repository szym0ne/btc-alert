package pl.btcalert

import android.content.Context
import java.util.Currency
import java.util.Locale

/**
 * Waluta aplikacji.
 * [binanceSymbol]: para BTC na Binance z ceną bez przeliczania (null = cena zawsze przez kurs NBP).
 * [nbpFallback]: czy przeliczać z USD po kursie NBP, gdy ceny z Binance chwilowo brak.
 */
data class AppCurrency(val code: String, val binanceSymbol: String?, val nbpFallback: Boolean) {

    val upper: String get() = code.uppercase(Locale.ROOT)

    /** Para do opisu źródła, np. "BTC/USDT", "BTC/JPY". */
    val pair: String? get() = binanceSymbol?.let { "BTC/" + it.removePrefix("BTC") }

    /** Czy potrzebny jest kurs NBP – zawsze (PLN, GBP…) albo jako zapas (EUR, JPY…). */
    val needsNbp: Boolean get() = code != "usd" && (binanceSymbol == null || nbpFallback)

    /** Liczba miejsc po przecinku: JPY 0, pozostałe 2. */
    val fractionDigits: Int
        get() = runCatching { Currency.getInstance(upper).defaultFractionDigits }.getOrDefault(2).coerceAtLeast(0)

    /** Nazwa waluty w języku aplikacji, np. „złoty polski”, „Japanese Yen”. */
    fun displayName(locale: Locale): String =
        runCatching { Currency.getInstance(upper).getDisplayName(locale) }.getOrDefault(upper)
}

object Currencies {

    /** W kolejności wyświetlania – według światowej renomy waluty. */
    val all: List<AppCurrency> = listOf(
        AppCurrency("usd", "BTCUSDT", nbpFallback = false),
        AppCurrency("eur", "BTCEUR", nbpFallback = true),
        AppCurrency("jpy", "BTCJPY", nbpFallback = true),
        AppCurrency("gbp", null, nbpFallback = true), // para BTC/GBP na Binance jest wstrzymana
        AppCurrency("chf", null, nbpFallback = true),
        AppCurrency("cny", null, nbpFallback = true),
        AppCurrency("cad", null, nbpFallback = true),
        AppCurrency("aud", null, nbpFallback = true),
        AppCurrency("mxn", "BTCMXN", nbpFallback = true),
        AppCurrency("brl", "BTCBRL", nbpFallback = true),
        AppCurrency("pln", null, nbpFallback = true),
        AppCurrency("czk", null, nbpFallback = true),
        AppCurrency("try", "BTCTRY", nbpFallback = true),
        // Bez zapasu NBP: BTC/ARS odzwierciedla rynkowy kurs peso, a oficjalny kurs NBP
        // (publikowany raz w tygodniu) potrafi się od niego różnić o ponad 10%.
        AppCurrency("ars", "BTCARS", nbpFallback = false),
    )

    fun of(code: String): AppCurrency? = all.firstOrNull { it.code == code }

    fun bySymbol(symbol: String): AppCurrency? = all.firstOrNull { it.binanceSymbol == symbol }

    fun needsNbp(code: String): Boolean = of(code)?.needsNbp == true

    private val euroCountries = setOf(
        "AT", "BE", "BG", "HR", "CY", "EE", "FI", "FR", "DE", "GR", "IE", "IT", "LV", "LT",
        "LU", "MT", "NL", "PT", "SK", "SI", "ES", "AD", "MC", "SM", "VA", "ME", "XK",
    )

    /** Waluta kraju (kod ISO kraju, np. "PL"); USD, gdy waluty kraju nie ma w aplikacji. */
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

    /** Waluta kraju ustawionego w telefonie (niezależnie od języka wybranego w aplikacji). */
    fun local(context: Context): String = forCountry(AppLanguage.systemLocale(context).country)
}
