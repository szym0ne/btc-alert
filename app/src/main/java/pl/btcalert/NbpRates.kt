package pl.btcalert

import android.content.Context
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.json.JSONArray
import java.util.Locale

/**
 * NBP average rates (table A) for converting the BTC price from USD to PLN and other currencies.
 *
 * NBP publishes table A on working days (around 12:00). The app refreshes the rate
 * at most once an hour; on weekends and holidays the API returns the last published table.
 * The last fetched rate is remembered, so a temporary NBP outage does not block alerts.
 */
object NbpRates {

    data class Rates(
        /** How much 1 unit of the currency costs in PLN, e.g. "USD" → 4.0835, "JPY" → 0.0256. */
        val mids: Map<String, Double>,
        /** Date of the NBP table (YYYY-MM-DD). */
        val date: String,
        /** When the rate was fetched (System.currentTimeMillis). */
        val fetchedAt: Long,
    )

    private const val URL = "https://api.nbp.pl/api/exchangerates/tables/A/?format=json"
    private const val MAX_AGE_MS = 60 * 60 * 1000L

    @Volatile
    private var cached: Rates? = null
    private val mutex = Mutex()

    fun current(context: Context): Rates? =
        cached ?: Prefs(context).fxRates?.also { cached = it }

    /** Fetches a new rate if the remembered one is older than an hour. On error returns the old one (or null). */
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
     * Converts a price from USD to the given currency through PLN: USD → PLN → currency.
     * Returns null when there is no NBP rate for that currency.
     */
    fun convert(usd: Double, currency: String, rates: Rates?): Double? {
        if (currency == "usd") return usd
        val r = rates ?: return null
        val usdPln = r.mids["USD"] ?: return null
        if (currency == "pln") return usd * usdPln
        val target = r.mids[currency.uppercase(Locale.ROOT)] ?: return null
        return usd * usdPln / target
    }

    /** How many units of the currency 1 USD costs according to NBP, e.g. 3.6512 PLN or 0.9123 EUR. */
    fun usdRate(currency: String, rates: Rates?): Double? = convert(1.0, currency, rates)
}
