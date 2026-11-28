package pl.btcalert

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.util.Locale

/**
 * Kursy średnie NBP (tabela A) do przeliczania ceny BTC z USD na PLN i inne waluty.
 *
 * NBP publikuje tabelę A w dni robocze (ok. 12:00). Aplikacja odświeża kurs
 * najwyżej raz na godzinę; w weekendy i święta API zwraca ostatnią opublikowaną tabelę.
 * Ostatni pobrany kurs jest zapamiętywany, więc chwilowa niedostępność NBP nie blokuje alertów.
 */
object NbpRates {

    data class Rates(
        /** Ile PLN kosztuje 1 jednostka waluty, np. "USD" → 4,0835, "JPY" → 0,0256. */
        val mids: Map<String, Double>,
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
            val mids = buildMap {
                for (i in 0 until rates.length()) {
                    val rate = rates.getJSONObject(i)
                    put(rate.getString("code"), rate.getDouble("mid"))
                }
            }
            if ("USD" !in mids) error("USD missing in NBP table")
            val fresh = Rates(mids, table.getString("effectiveDate"), System.currentTimeMillis())
            cached = fresh
            Prefs(context).fxRates = fresh
            fresh
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            old
        }
    }

    /**
     * Przelicza cenę z USD na wybraną walutę przez złotówki: USD → PLN → waluta.
     * Zwraca null, gdy brak kursu NBP dla tej waluty.
     */
    fun convert(usd: Double, currency: String, rates: Rates?): Double? {
        if (currency == "usd") return usd
        val r = rates ?: return null
        val usdPln = r.mids["USD"] ?: return null
        if (currency == "pln") return usd * usdPln
        val target = r.mids[currency.uppercase(Locale.ROOT)] ?: return null
        return usd * usdPln / target
    }

    /** Ile jednostek waluty kosztuje 1 USD wg NBP, np. 3,6512 PLN albo 0,9123 EUR. */
    fun usdRate(currency: String, rates: Rates?): Double? = convert(1.0, currency, rates)
}
