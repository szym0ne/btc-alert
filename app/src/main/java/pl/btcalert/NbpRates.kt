package pl.btcalert

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray

/**
 * Kursy średnie NBP (tabela A) do przeliczania ceny BTC z USD na PLN i EUR.
 *
 * NBP publikuje tabelę A w dni robocze (ok. 12:00). Aplikacja odświeża kurs
 * najwyżej raz na godzinę; w weekendy i święta API zwraca ostatnią opublikowaną tabelę.
 * Ostatni pobrany kurs jest zapamiętywany, więc chwilowa niedostępność NBP nie blokuje alertów.
 */
object NbpRates {

    data class Rates(
        /** Ile PLN kosztuje 1 USD. */
        val usdPln: Double,
        /** Ile PLN kosztuje 1 EUR. */
        val eurPln: Double,
        /** Data tabeli NBP (RRRR-MM-DD). */
        val date: String,
        /** Kiedy pobraliśmy kurs (System.currentTimeMillis). */
        val fetchedAt: Long,
    )

    private const val URL = "https://api.nbp.pl/api/exchangerates/tables/A/?format=json"
    private const val MAX_AGE_MS = 60 * 60 * 1000L

    @Volatile
    private var cached: Rates? = null
    private val mutex = Mutex()

    fun current(context: Context): Rates? =
        cached ?: Prefs(context).fxRates?.also { cached = it }

    /** Pobiera nowy kurs, jeśli zapamiętany jest starszy niż godzina. Przy błędzie zwraca stary kurs (lub null). */
    suspend fun refreshIfStale(context: Context): Rates? = mutex.withLock {
        val old = current(context)
        if (old != null && System.currentTimeMillis() - old.fetchedAt < MAX_AGE_MS) {
            return@withLock old
        }
        try {
            val table = JSONArray(Http.get(URL)).getJSONObject(0)
            val rates = table.getJSONArray("rates")
            var usd: Double? = null
            var eur: Double? = null
            for (i in 0 until rates.length()) {
                val rate = rates.getJSONObject(i)
                when (rate.getString("code")) {
                    "USD" -> usd = rate.getDouble("mid")
                    "EUR" -> eur = rate.getDouble("mid")
                }
            }
            val fresh = Rates(
                usdPln = usd ?: error("USD missing in NBP table"),
                eurPln = eur ?: error("EUR missing in NBP table"),
                date = table.getString("effectiveDate"),
                fetchedAt = System.currentTimeMillis(),
            )
            cached = fresh
            Prefs(context).fxRates = fresh
            fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            old
        }
    }

    /** Przelicza cenę z USD na wybraną walutę. Zwraca null, gdy brak kursu NBP. */
    fun convert(usd: Double, currency: String, rates: Rates?): Double? = when (currency) {
        "usd" -> usd
        "pln" -> rates?.let { usd * it.usdPln }
        "eur" -> rates?.let { usd * it.usdPln / it.eurPln }
        else -> null
    }
}
