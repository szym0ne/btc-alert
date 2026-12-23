package pl.btcalert

import android.content.Context
import android.content.Intent
import android.content.pm.ActivityInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

/**
 * Price chart in the currency of the price card. A separate screen on top of [MainActivity], so the main
 * screen keeps its unsaved changes; it only reads the alert settings and the card's price and never touches price checks.
 */
class ChartActivity : ComponentActivity() {

    private lateinit var model: ChartModel

    override fun attachBaseContext(newBase: Context) {
        // Language and light/dark mode chosen in the app – as in MainActivity, needed up to Android 12.
        super.attachBaseContext(AppTheme.wrap(AppLanguage.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        PriceState.restore(this)
        val prefs = Prefs(this)
        val currency = intent.getStringExtra(EXTRA_CURRENCY)?.takeIf { Currencies.of(it) != null } ?: prefs.currency
        val picked = prefs.chartDays?.takeIf { it.keptAt(System.currentTimeMillis()) }
        // The model survives rotation. The saved range is for the case when Android closed the app in the background.
        val range = savedInstanceState?.getString(STATE_RANGE)?.let(ChartRange::decode)
            ?: picked?.toOpen(HistorySources.firstDate(currency, onlyLastYear = false, LocalDate.now()))
            ?: ChartRange.Last(prefs.chartPeriod)
        model = ViewModelProvider(this, viewModelFactory {
            initializer { ChartModel(currency, range, days = picked?.days) }
        })[ChartModel::class.java]
        setContent {
            var fullScreen by rememberSaveable { mutableStateOf(false) }
            LaunchedEffect(fullScreen) { applyFullScreen(fullScreen) }
            BackHandler(enabled = fullScreen) { fullScreen = false }
            // "Stop" in the notification removes the threshold lines at once; new prices do not redraw the screen.
            val price by PriceState.state.collectAsState()
            val monitoring by remember { derivedStateOf { price.monitoring } }
            val alerts = remember(monitoring) { AlertSettings(monitoring, prefs.currency, prefs.minPrice, prefs.maxPrice) }
            BtcAlertTheme {
                Surface(Modifier.fillMaxSize()) {
                    ChartScreen(
                        state = model.state,
                        currency = currency,
                        alerts = alerts,
                        fullScreen = fullScreen,
                        onFullScreen = { fullScreen = it },
                        onRange = {
                            if (it is ChartRange.Last) prefs.chartPeriod = it.period
                            model.show(it)
                        },
                        onRetry = model::retry,
                        onBack = ::finish,
                        days = model.days,
                    )
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        model.onShown(PriceState.state.value)
    }

    override fun onPause() {
        // Not in onStop: that may come only after the chart has been opened again.
        model.days?.let { Prefs(this).chartDays = PickedDays(it, model.state.range is ChartRange.Days, System.currentTimeMillis()) }
        super.onPause()
    }

    override fun onStop() {
        if (!isChangingConfigurations) model.onHidden()
        super.onStop()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_RANGE, model.state.range.encode())
    }

    /** Sideways also when auto-rotate is off, without the system bars (a swipe from the edge shows them for a moment). */
    private fun applyFullScreen(on: Boolean) {
        requestedOrientation =
            if (on) ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        WindowCompat.getInsetsController(window, window.decorView).apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (on) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
        }
    }

    companion object {
        private const val EXTRA_CURRENCY = "currency"
        private const val STATE_RANGE = "range"

        fun intent(context: Context, currency: String): Intent =
            Intent(context, ChartActivity::class.java).putExtra(EXTRA_CURRENCY, currency)
    }
}

/** What the chart screen shows. */
data class ChartState(
    /** The period chosen on screen. */
    val range: ChartRange,
    /** The last downloaded prices and the period they are of – until new ones come, not necessarily [range]. */
    val history: PriceHistory? = null,
    val historyRange: ChartRange? = null,
    val loading: Boolean = false,
    val error: Exception? = null,
) {
    /** Binance was unavailable at the last look, so only prices of the last year can be chosen (from CoinGecko). */
    val onlyLastYear: Boolean get() = error is ChartException.OnlyLastYear || history?.source == ChartSource.COINGECKO
}

/** Downloads prices for the chart; lives through rotation and full screen, so they do not interrupt it. */
class ChartModel(
    private val currency: String,
    range: ChartRange,
    private val sources: HistorySources = HistorySources.shared,
    days: ChartRange.Days? = null,
) : ViewModel() {

    var state by mutableStateOf(ChartState(range))
        private set

    /** The days last picked, also with a period from a button on screen – the calendar opens with them. */
    var days by mutableStateOf(range as? ChartRange.Days ?: days)
        private set

    private var job: Job? = null
    private var shown = false

    /** When the price on the card was downloaded, as of the last opening or return; 0 – there is none. */
    private var cardAt = 0L

    /**
     * The screen appeared – opened or returned to, not rotated. Old prices, e.g. older than the one on the [card], are
     * downloaded again ([HistorySources.isUpToDate]). What the card gets later does not count: in real time it has a
     * new price every second, so every change of the period would mean another download.
     */
    fun onShown(card: PriceState.Snapshot) {
        if (shown) return
        shown = true
        cardAt = card.priceIn(currency, card.fx)?.at ?: 0
        if (job?.isActive != true && !upToDate()) load()
    }

    fun onHidden() {
        shown = false
    }

    fun show(range: ChartRange) {
        if (range is ChartRange.Days) days = range
        if (range == state.range && (job?.isActive == true || upToDate())) return
        state = state.copy(range = range, error = null)
        load()
    }

    /** "Try again": the message disappears for at least a moment, so that it is clear that something happened. */
    fun retry() {
        state = state.copy(loading = true, error = null)
        load(atLeastMs = 500)
    }

    private fun upToDate(): Boolean {
        val history = state.history ?: return false
        return state.error == null && state.historyRange == state.range && sources.isUpToDate(history, currency, cardAt)
    }

    /** Downloads the chosen period; a download of another one stops, so its answer cannot replace this one. */
    private fun load(atLeastMs: Long = 0) {
        job?.cancel()
        val range = state.range
        job = viewModelScope.launch {
            // Prices kept in memory come at once – without this delay the screen would blink.
            val progress = launch {
                delay(150)
                state = state.copy(loading = true)
            }
            val least = launch { delay(atLeastMs) }
            try {
                val history = sources.load(currency, range, ZoneId.systemDefault(), cardAt)
                state = ChartState(range, history, range)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "No chart: $currency ${range.encode()}", e) // for adb; the screen shows a plain message
                least.join()
                // The last chart of this period stays under the message for a day. Without one only the message is
                // left; a chart of another period waits until that one is chosen again.
                val last = sources.last(currency, range, ZoneId.systemDefault())
                val before = if (last == null && state.historyRange != range) state else ChartState(range, last, range)
                state = before.copy(loading = false, error = e)
            } finally {
                progress.cancel()
                least.cancel()
            }
        }
    }

    private companion object {
        const val TAG = "Chart"
    }
}
