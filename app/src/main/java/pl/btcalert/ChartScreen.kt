package pl.btcalert

import android.annotation.SuppressLint
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Resources
import android.os.Build
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.gestures.scrollable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsIgnoringVisibility
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.DateRangePickerDefaults
import androidx.compose.material3.DateRangePickerState
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.changedToUp
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale
import kotlin.math.ceil
import androidx.compose.material3.R as MaterialR

private val ChartPeriod.label: Int
    get() = when (this) {
        ChartPeriod.DAY -> R.string.chart_24h
        ChartPeriod.WEEK -> R.string.chart_7d
        ChartPeriod.MONTH -> R.string.chart_30d
        ChartPeriod.QUARTER -> R.string.chart_90d
        ChartPeriod.YEAR -> R.string.chart_1y
        ChartPeriod.FIVE_YEARS -> R.string.chart_5y
        ChartPeriod.ALL -> R.string.chart_all
    }

/** How much of an old chart is seen while a new one is loading, or when it could not be downloaded. */
private const val OUTDATED_ALPHA = 0.4f

/** How long the price stays on screen after a tap. */
private const val TAP_SHOWN_MS = 3_000L

/** How much of the period buttons an arrow in full screen covers. */
private val ARROW_WIDTH = 44.dp

/**
 * The price chart: price and change, buttons with periods and the calendar, the chart, the lowest and highest price,
 * the source. In full screen only the first three, with the chart as big as possible.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ChartScreen(
    state: ChartState,
    currency: String,
    alerts: AlertSettings,
    fullScreen: Boolean,
    onFullScreen: (Boolean) -> Unit,
    onRange: (ChartRange) -> Unit,
    onRetry: () -> Unit,
    onBack: () -> Unit,
    /** The calendar opens with these days: also after a period from a button the ones picked before. */
    days: ChartRange.Days? = state.range as? ChartRange.Days,
) {
    val locale = LocalContext.current.appLocale()
    val format = remember(locale, state.history) { ChartFormat(locale) }
    // After a failed download an older chart of the same period stays, but not one of another period.
    val history = state.history?.takeIf { it.points.isNotEmpty() && (state.error == null || state.historyRange == state.range) }
    val outdated = state.loading || state.error != null
    // Nothing to choose while loading: another chart is on its way. One without internet may stay for a day (since 1.2.8).
    var selected by remember(history, state.loading) { mutableStateOf<Int?>(null) }
    var pickingDays by rememberSaveable { mutableStateOf(false) }
    val rangeText = when (val range = state.range) {
        is ChartRange.Last -> stringResource(range.period.label)
        is ChartRange.Days -> format.range(range)
    }

    // "Range…", and after the choice the days, which the same button changes. On the background of the price card, like
    // the buttons there: as a plain text in the corner it was overlooked (until 1.2.10).
    val daysButton: @Composable (Modifier) -> Unit = { modifier ->
        TextButton(
            onClick = { pickingDays = true },
            modifier = modifier.heightIn(min = 32.dp), // as high as the buttons of the periods
            shape = MaterialTheme.shapes.large, // round ends, but with two lines no text outside of them
            colors = ButtonDefaults.textButtonColors(containerColor = CardDefaults.cardColors().containerColor),
            contentPadding = PaddingValues(horizontal = if (fullScreen) 6.dp else 12.dp, vertical = 6.dp),
        ) {
            if (state.range is ChartRange.Days) {
                // The line may end after the dash, never inside a date.
                Text(rangeText.replace("–", "–\u200B"), textAlign = TextAlign.Center)
            } else {
                Icon(painterResource(R.drawable.ic_calendar), null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(stringResource(R.string.chart_range))
            }
        }
    }
    val header: @Composable (Modifier) -> Unit = { modifier ->
        PriceHeader(history?.points, selected, currency, format, fullScreen, modifier.alpha(if (outdated && selected == null) OUTDATED_ALPHA else 1f))
    }
    val chart: @Composable (Modifier) -> Unit = { modifier ->
        Column(modifier) {
            Box(Modifier.fillMaxWidth().height(4.dp)) {
                if (state.loading) LinearProgressIndicator(Modifier.fillMaxWidth())
            }
            if (history == null) {
                val size = if (fullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().aspectRatio(2f)
                Message(state, currency, format, onRetry, size)
            } else {
                if (state.error != null) ErrorLine(state.error, history, currency, fullScreen, format, onRetry)
                PriceChart(
                    history = history,
                    currency = currency,
                    alerts = alerts,
                    format = format,
                    selected = selected,
                    onSelect = { if (!state.loading) selected = it },
                    periodText = rangeText,
                    fullScreen = fullScreen,
                    onFullScreen = onFullScreen,
                    alpha = if (outdated) OUTDATED_ALPHA else 1f,
                )
            }
        }
    }

    if (fullScreen) {
        Column(Modifier.fillMaxSize().safeDrawingPadding().padding(horizontal = 16.dp, vertical = 8.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                header(Modifier.upToThird())
                // At the right edge: where all the periods fit, nothing to the left of them moves them.
                Row(Modifier.weight(1f), Arrangement.End, Alignment.CenterVertically) {
                    // Inside and outside 24 dp together, as much as the plain text had until 1.2.10: beside the dates
                    // all the periods just fit on a phone 868 dp wide.
                    daysButton(Modifier.upToHalf().padding(start = 4.dp, end = 8.dp))
                    PeriodRow(state.range, onRange, Modifier.weight(1f, fill = false))
                }
            }
            chart(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            // With a large font long dates go below the title, like the buttons of the price card.
            FlowRow(Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp), horizontalArrangement = Arrangement.SpaceBetween) {
                Row(Modifier.align(Alignment.CenterVertically), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.chart_back)) }
                    Text("BTC/${currency.uppercase(Locale.ROOT)}", style = MaterialTheme.typography.titleLarge)
                }
                daysButton(Modifier.padding(start = 12.dp).align(Alignment.CenterVertically))
            }
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                header(Modifier)
                PeriodButtons(state.range, onRange)
                chart(Modifier.fillMaxWidth())
                if (history != null) {
                    Details(history, currency, alerts, format, outdated, state.loading)
                }
            }
        }
    }

    if (pickingDays) {
        DaysDialog(
            currency = currency,
            onlyLastYear = state.onlyLastYear,
            picked = days,
            format = format,
            onDismiss = { pickingDays = false },
            onSelect = {
                pickingDays = false
                onRange(it)
            },
        )
    }
}

/**
 * The header in full screen: as wide as its texts, at most a third of the row, the rest is for the buttons. Never
 * narrower than before, because on a narrow phone every price under the finger would move them.
 */
@Composable
private fun Modifier.upToThird(): Modifier {
    val before = remember { intArrayOf(0) }
    return layout { measurable, constraints ->
        val third = constraints.maxWidth / 3
        val header = measurable.measure(constraints.copy(minWidth = before[0].coerceAtMost(third), maxWidth = third))
        before[0] = header.width
        layout(header.width, header.height) { header.place(0, 0) }
    }
}

/** With a huge font two dates must leave some place for the periods. */
private fun Modifier.upToHalf() = layout { measurable, constraints ->
    val button = measurable.measure(constraints.copy(maxWidth = constraints.maxWidth / 2))
    layout(button.width, button.height) { button.place(0, 0) }
}

/** Price at the end of the line – or under the finger – and its change since the beginning of the period. */
@Composable
private fun PriceHeader(points: List<PricePoint>?, selected: Int?, currency: String, format: ChartFormat, small: Boolean, modifier: Modifier) {
    val price = points?.let { it[selected ?: it.lastIndex].price }
    // A shorter text under the finger may fit in fewer lines; the chart below must not jump then.
    var lines by remember { mutableIntStateOf(1) }
    Column(modifier) {
        Text(
            price?.let { formatPrice(it, currency, format.locale) } ?: "—",
            fontSize = if (small) 20.sp else 30.sp, fontWeight = FontWeight.Bold,
        )
        if (points == null || price == null) {
            Text("", style = MaterialTheme.typography.bodyMedium)
        } else {
            val first = points.first().price
            val (amount, percent) = format.change(first, price, currency)
            Text(
                // In full screen without "in this period": there the place is for the buttons.
                if (small) "$amount ($percent)" else stringResource(R.string.chart_change, amount, percent),
                minLines = lines,
                onTextLayout = { lines = maxOf(lines, it.lineCount) },
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    price > first -> AppColors.success()
                    price < first -> MaterialTheme.colorScheme.error
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
            )
        }
    }
}

/**
 * All the periods, wrapping like the currencies on the main screen: two rows on most phones. One scrollable row gave
 * no hint that there was more – on some phones it ended exactly with "1 year", as if that were all.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeriodButtons(range: ChartRange, onRange: (ChartRange) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        ChartPeriod.entries.forEach { PeriodButton(it, range, onRange) }
    }
}

/**
 * The same buttons above the full-screen chart: always one row, because there the height is for the chart. An arrow
 * shows that there are more of them to the right or to the left.
 */
@Composable
private fun PeriodRow(range: ChartRange, onRange: (ChartRange) -> Unit, modifier: Modifier) {
    val chosen = ChartPeriod.entries.indexOfFirst { range == ChartRange.Last(it) }
    // They do not all fit on every phone: begin with the one before the chosen one.
    val begin = (chosen - 1).coerceAtLeast(0)
    val place = rememberLazyListState(begin)
    val arrow = with(LocalDensity.current) { ARROW_WIDTH.roundToPx() }
    LaunchedEffect(chosen) {
        // Tapped while partly hidden by the edge or an arrow – show all of it.
        val button = place.layoutInfo.visibleItemsInfo.firstOrNull { it.index == chosen } ?: return@LaunchedEffect
        val from = if (place.canScrollBackward) arrow else 0
        val to = place.layoutInfo.viewportEndOffset - if (place.canScrollForward) arrow else 0
        if (button.offset < from || button.offset + button.size > to) place.animateScrollToItem(begin)
    }
    Box(modifier) {
        LazyRow(state = place, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ChartPeriod.entries) { PeriodButton(it, range, onRange) }
        }
        if (place.canScrollBackward) MoreArrow(place, false, Modifier.align(Alignment.CenterStart))
        if (place.canScrollForward) MoreArrow(place, true, Modifier.align(Alignment.CenterEnd))
    }
}

/** The first button not seen whole on that side moves next to the other arrow, so that none is left out on the way. */
private suspend fun LazyListState.showMore(right: Boolean, arrow: Int) {
    val end = layoutInfo.viewportEndOffset
    val buttons = layoutInfo.visibleItemsInfo
    val by = if (right) buttons.firstOrNull { it.offset > arrow && it.offset + it.size > end - arrow }?.let { it.offset - arrow }
    else buttons.lastOrNull { it.offset < arrow && it.offset + it.size < end - arrow }?.let { it.offset + it.size - (end - arrow) }
    // A button wider than the place for it, with a huge font: just further.
    animateScrollBy((by ?: if (right) end / 2 else -end / 2).toFloat())
}

/** Over the end of the row, which fades under it. Hidden from TalkBack, which moves the row by itself. */
@Composable
private fun MoreArrow(place: LazyListState, right: Boolean, modifier: Modifier) {
    val scope = rememberCoroutineScope()
    val arrow = with(LocalDensity.current) { ARROW_WIDTH.roundToPx() }
    val background = MaterialTheme.colorScheme.surface
    val fade = listOf(background.copy(alpha = 0f), background, background)
    Box(
        modifier
            .size(ARROW_WIDTH, 48.dp)
            .background(Brush.horizontalGradient(if (right) fade else fade.reversed()))
            .clearAndSetSemantics {}
            .clip(MaterialTheme.shapes.small)
            .scrollable(place, Orientation.Horizontal, reverseDirection = true) // a drag that starts here, not on a button
            .clickable { scope.launch { place.showMore(right, arrow) } },
        contentAlignment = if (right) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Icon(painterResource(R.drawable.ic_chevron), null, Modifier.rotate(if (right) 0f else 180f), MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun PeriodButton(period: ChartPeriod, range: ChartRange, onRange: (ChartRange) -> Unit) {
    FilterChip(
        selected = range == ChartRange.Last(period),
        onClick = { onRange(ChartRange.Last(period)) },
        label = { Text(stringResource(period.label)) },
    )
}

/** In place of the chart: nothing yet, no data, or an error with "Try again". */
@Composable
private fun Message(state: ChartState, currency: String, format: ChartFormat, onRetry: () -> Unit, modifier: Modifier) {
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
        if (state.error != null) {
            Text(errorText(state.error, currency, format), color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center)
            RetryButton(state.error, onRetry)
        } else if (state.history != null && !state.loading) {
            Text(stringResource(R.string.chart_no_data), textAlign = TextAlign.Center)
        }
    }
}

/**
 * Above an older chart that could not be refreshed. In full screen also how old it is – otherwise that is below the
 * chart – but only when it fits next to the button, because there the height is for the chart.
 */
@Composable
private fun ErrorLine(error: Exception, history: PriceHistory, currency: String, fullScreen: Boolean, format: ChartFormat, onRetry: () -> Unit) {
    val upTo = if (fullScreen) upTo(history, format) else null
    Layout(
        content = {
            Text(
                errorText(error, currency, format),
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
            )
            RetryButton(error, onRetry)
            if (upTo != null) {
                Text(
                    "${sourceName(history, currency)} · $upTo",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        Modifier.fillMaxWidth().padding(bottom = 8.dp),
    ) { parts, constraints ->
        val button = parts[1].measure(constraints.copy(minWidth = 0, minHeight = 0))
        val place = constraints.copy(minWidth = 0, minHeight = 0, maxWidth = (constraints.maxWidth - button.width - 8.dp.roundToPx()).coerceAtLeast(0))
        val message = parts[0].measure(place)
        val time = parts.getOrNull(2)?.measure(place)?.takeIf { message.height + it.height <= button.height }
        val height = maxOf(message.height, button.height)
        layout(constraints.maxWidth, height) {
            val top = Alignment.CenterVertically.align(message.height + (time?.height ?: 0), height)
            message.place(0, top)
            time?.place(0, top + message.height)
            button.place(constraints.maxWidth - button.width, Alignment.CenterVertically.align(button.height, height))
        }
    }
}

/** Inactive as long as the server told us to wait. */
@Composable
private fun RetryButton(error: Exception, onRetry: () -> Unit) {
    val retryAt = (error as? ChartException.TooManyRequests)?.retryAt ?: 0L
    var waiting by remember(error) { mutableStateOf(retryAt > System.currentTimeMillis()) }
    LaunchedEffect(error) {
        delay(retryAt - System.currentTimeMillis())
        waiting = false
    }
    OutlinedButton(onClick = onRetry, enabled = !waiting) { Text(stringResource(R.string.chart_retry)) }
}

@Composable
private fun errorText(error: Exception, currency: String, format: ChartFormat): String {
    val code = currency.uppercase(Locale.ROOT)
    return when (error) {
        is NoInternetException -> stringResource(R.string.chart_error_offline)
        is ChartException.NoEcbRates -> stringResource(R.string.error_no_fx, code)
        is ChartException.Unavailable -> stringResource(R.string.chart_error_unavailable, code)
        is ChartException.OnlyLastYear -> stringResource(R.string.chart_error_last_year)
        is ChartException.TooManyRequests -> stringResource(R.string.chart_error_wait, formatTime(error.retryAt, format.locale))
        // "HTTP 451" may help to find the reason; other technical texts are only in the log.
        else -> stringResource(R.string.chart_error) + error.message?.takeIf { it.startsWith("HTTP ") }?.let { " ($it)" }.orEmpty()
    }
}

/** Below the chart: the lowest and highest price, notes and the source, which says how old a chart without internet is. */
@Composable
private fun Details(history: PriceHistory, currency: String, alerts: AlertSettings, format: ChartFormat, outdated: Boolean, loading: Boolean) {
    val lowest = remember(history) { history.points.minBy { it.low } }
    val highest = remember(history) { history.points.maxBy { it.high } }
    fun price(value: Double) = formatPrice(value, currency, format.locale, wholeUnits = true)
    val note = MaterialTheme.typography.bodySmall
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Column(Modifier.alpha(if (outdated) OUTDATED_ALPHA else 1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.chart_lowest, price(lowest.low), format.candle(lowest, history.interval)), style = MaterialTheme.typography.bodyMedium)
            Text(stringResource(R.string.chart_highest, price(highest.high), format.candle(highest, history.interval)), style = MaterialTheme.typography.bodyMedium)
            if (ChartMath.alertsInOtherCurrency(alerts, currency)) {
                Text(stringResource(R.string.chart_alerts_currency, alerts.currency.uppercase(Locale.ROOT)), style = note)
            }
            history.dataSince?.let { Text(stringResource(R.string.chart_data_since, format.day(it, history.interval)), style = note) }
        }
        Text(
            sourceText(history, currency, format), Modifier.alpha(if (loading) OUTDATED_ALPHA else 1f),
            style = note, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

/**
 * "Binance BTC/USDT, converted at the ECB reference rate · interval 1 day · 14:05:12". The time is that of the last
 * price: the chart is not refreshed while it is being looked at. "Powered by CoinGecko" is required by its terms.
 */
@Composable
private fun sourceText(history: PriceHistory, currency: String, format: ChartFormat): String {
    val from = sourceName(history, currency)
    val prices = if (Currencies.needsFx(currency)) stringResource(R.string.chart_converted, from) else from
    val text = if (history.source == ChartSource.COINGECKO) "$prices · ${stringResource(R.string.main_powered_by_coingecko)}"
    else stringResource(R.string.chart_interval, prices, format.interval(history.interval))
    return listOfNotNull(text, upTo(history, format)).joinToString(" · ")
}

@Composable
private fun sourceName(history: PriceHistory, currency: String): String =
    if (history.source == ChartSource.COINGECKO) stringResource(R.string.chart_coingecko)
    else "Binance ${Currencies.of(currency)?.takeUnless { it.needsFx }?.pair ?: "BTC/USDT"}"

/** The time of the last price; null for past days, which do not get old. */
private fun upTo(history: PriceHistory, format: ChartFormat): String? =
    if (history.downloadedAt == null) null else formatTime(history.points.last().time, format.locale)

/**
 * The line with its axes, threshold lines and the price under the finger. Outside full screen the area of the
 * line is always 2:1, so the same move of the price looks the same on a narrow and a wide phone.
 */
@Composable
private fun PriceChart(
    history: PriceHistory,
    currency: String,
    alerts: AlertSettings,
    format: ChartFormat,
    selected: Int?,
    onSelect: (Int?) -> Unit,
    periodText: String,
    fullScreen: Boolean,
    onFullScreen: (Boolean) -> Unit,
    alpha: Float,
) {
    val points = history.points
    val colors = MaterialTheme.colorScheme
    val high = AppColors.success()
    val density = LocalDensity.current
    val measurer = rememberTextMeasurer(cacheSize = 32)
    val style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Normal)

    val parts = remember(history) { ChartMath.segments(points, history.interval.millis) }
    val touches = remember(history, alerts, currency) { ChartMath.touches(points, parts, alerts, currency) }
    val axis = remember(points, touches) { ChartMath.priceAxis(ChartMath.axisPrices(points, touches)) }
    val priceLabels = remember(axis, format, style, density) {
        format.axisAmounts(axis.lines) { measurer.measure(it, style).size.width }.map { measurer.measure(it, style) }
    }
    val ticks = remember(points) { ChartMath.timeTicks(points.first().time, points.last().time, ZoneId.systemDefault()) }
    val timeLabels = remember(ticks, format, style, density) { ticks.times.map { measurer.measure(format.tick(it, ticks.unit), style) } }
    val thresholds = remember(alerts, currency, axis) { ChartMath.thresholdLines(alerts, currency, axis) }
    val thresholdLabels = thresholds.map {
        val amount = stringResource(if (it.side == AlertSide.LOW) R.string.range_min else R.string.range_max, format.amount(it.price))
        val arrow = when (it.place) {
            LinePlace.ON_CHART -> ""
            LinePlace.ABOVE -> " ↑"
            LinePlace.BELOW -> " ↓"
        }
        measurer.measure(amount + arrow, style)
    }
    // Under the finger, besides the closing price: how far the price got in a candle with a mark (since 1.2.5).
    val touchTexts = touches.map {
        stringResource(if (it.side == AlertSide.LOW) R.string.chart_candle_low else R.string.chart_candle_high, formatPrice(it.price, currency, format.locale))
    }

    // Prices are to the right of the line and times below it.
    val gap = with(density) { 8.dp.roundToPx() }
    val right = gap + priceLabels.maxOf { it.size.width }
    val below = gap + measurer.measure("0", style).size.height
    val maxHeight = with(density) { (LocalConfiguration.current.screenHeightDp * 0.6f).dp.roundToPx() } // a phone held sideways
    val size = if (fullScreen) Modifier.fillMaxSize() else Modifier.fillMaxWidth().layout { measurable, constraints ->
        val width = constraints.maxWidth
        val height = ((width - right) / 2).coerceIn(0, maxHeight) + below
        val chart = measurable.measure(Constraints.fixed(width, height))
        layout(width, height) { chart.place(0, 0) }
    }

    val (_, change) = format.change(points.first().price, points.last().price, currency)
    val description = stringResource(
        R.string.chart_description, currency.uppercase(Locale.ROOT), periodText,
        formatPrice(points.minOf { it.low }, currency, format.locale, wholeUnits = true),
        formatPrice(points.maxOf { it.high }, currency, format.locale, wholeUnits = true),
        change,
    )

    fun DrawScope.plot() = Plot(points, axis, Size(this.size.width - right, this.size.height - below))

    Box(size) {
        Canvas(
            Modifier
                .fillMaxSize()
                .alpha(alpha)
                .semantics { contentDescription = description }
                .pointAtPrice(points, rightMargin = right, onSelect),
        ) {
            val plot = plot()
            val area = plot.area

            axis.lines.forEachIndexed { i, price ->
                val y = plot.y(price)
                drawLine(colors.outlineVariant, Offset(0f, y), Offset(area.width, y), 1.dp.toPx())
                val label = priceLabels[i]
                val top = (y - label.size.height / 2f).coerceAtMost(area.height - label.size.height) // above the button in the corner
                drawText(label, colors.onSurfaceVariant, Offset(area.width + gap, top))
            }
            drawTimes(ticks, timeLabels, plot, colors.onSurfaceVariant, colors.outlineVariant)

            drawTouches(plot, touches, colors.primary.copy(alpha = 0.6f))
            thresholds.filter { it.place == LinePlace.ON_CHART }.forEach {
                val y = plot.y(it.price)
                val color = if (it.side == AlertSide.LOW) colors.error else high
                drawLine(color.copy(alpha = 0.5f), Offset(0f, y), Offset(area.width, y), 1.5.dp.toPx())
            }
            parts.forEach { drawPrices(plot, it, colors.primary) }
            drawThresholdLabels(thresholds, thresholdLabels, plot, parts, touches, low = colors.error, high = high, background = colors.surface)
        }
        // On its own, so that on an older, dimmed chart it is as easy to read as always.
        selected?.let {
            Canvas(Modifier.fillMaxSize()) {
                val point = points[it]
                val date = measurer.measure(format.moment(point.time, history.interval), style)
                val price = measurer.measure(formatPrice(point.price, currency, format.locale), style.copy(fontWeight = FontWeight.Bold))
                val reached = ChartMath.touchesAt(touches, it).map { i -> measurer.measure(touchTexts[i], style) }
                drawSelected(plot(), point, listOf(date, price) + reached, colors.primary, colors.surface, colors.outline, colors.inverseSurface, colors.inverseOnSurface)
            }
        }
        // In the corner between both axes, where it covers neither the line nor any label.
        val (icon, text) = if (fullScreen) R.drawable.ic_fullscreen_exit to R.string.chart_fullscreen_exit
        else R.drawable.ic_fullscreen to R.string.chart_fullscreen
        val (x, y) = with(density) { (24.dp - (right - gap).toDp() / 2).coerceAtMost(12.dp) to 24.dp - below.toDp() / 2 }
        IconButton(onClick = { onFullScreen(!fullScreen) }, modifier = Modifier.align(Alignment.BottomEnd).offset(x, y)) {
            Icon(painterResource(icon), stringResource(text), tint = colors.onSurfaceVariant)
        }
    }
}

/** Where a time and a price are on the chart. */
private class Plot(val points: List<PricePoint>, private val axis: PriceAxis, val area: Size) {
    private val from = points.first().time
    private val length = points.last().time - from

    fun x(time: Long): Float = if (length <= 0) area.width / 2 else ((time - from).toDouble() / length * area.width).toFloat()
    fun y(price: Double): Float = ((axis.top - price) / (axis.top - axis.bottom) * area.height).toFloat()
    fun at(point: PricePoint) = Offset(x(point.time), y(point.price))

    /** The mark of [touch] ([drawTouches]): across its candle but at least [minWidth] wide, from the line to the lowest (highest) price. */
    fun touchRect(touch: Touch, minWidth: Float): Rect {
        val before = points[touch.index - 1]
        val point = points[touch.index]
        val middle = (x(before.time) + x(point.time)) / 2
        val half = maxOf(x(point.time) - x(before.time), minWidth) / 2
        val line = y((before.price + point.price) / 2)
        val end = y(touch.price).coerceIn(0f, area.height.coerceAtLeast(0f)) // a very low window leaves no room
        return Rect((middle - half).coerceAtLeast(0f), minOf(line, end), (middle + half).coerceAtMost(area.width), maxOf(line, end))
    }
}

/** The line of one [part] without gaps, with a fading fill below it; a lone point is a dot. */
private fun DrawScope.drawPrices(plot: Plot, part: IntRange, color: Color) {
    if (part.first == part.last) {
        drawCircle(color, 2.dp.toPx(), plot.at(plot.points[part.first]))
        return
    }
    val line = Path()
    for (i in part) {
        val (x, y) = plot.at(plot.points[i])
        if (i == part.first) line.moveTo(x, y) else line.lineTo(x, y)
    }
    val fill = Path().apply {
        addPath(line)
        lineTo(plot.x(plot.points[part.last].time), plot.area.height)
        lineTo(plot.x(plot.points[part.first].time), plot.area.height)
        close()
    }
    drawPath(fill, Brush.verticalGradient(listOf(color.copy(alpha = 0.25f), color.copy(alpha = 0f)), endY = plot.area.height))
    drawPath(line, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
}

/**
 * A mark where the price got past a threshold within one candle although the line does not show it: from the middle
 * of the line across that candle to the lowest (highest) price, as wide as the candle but at least 1.5 dp. Lighter
 * than the line and under the threshold lines; one that goes beyond the axis ends at the edge.
 */
private fun DrawScope.drawTouches(plot: Plot, touches: List<Touch>, color: Color) {
    val marks = Path() // one shape: where two marks meet, the colour is not doubled
    for (touch in touches) marks.addRect(plot.touchRect(touch, 1.5.dp.toPx()))
    drawPath(marks, color)
}

/** Times under the chart. If the labels would overlap (large font), only every second or third one is drawn. */
private fun DrawScope.drawTimes(ticks: TimeTicks, labels: List<TextLayoutResult>, plot: Plot, color: Color, markColor: Color) {
    val width = plot.area.width
    val lefts = labels.mapIndexed { i, label ->
        (plot.x(ticks.times[i]) - label.size.width / 2f).coerceIn(0f, (width - label.size.width).coerceAtLeast(0f))
    }
    val space = 8.dp.toPx()
    val every = (1..labels.size.coerceAtLeast(1)).first { n ->
        (labels.indices step n).zipWithNext().all { (a, b) -> lefts[a] + labels[a].size.width + space <= lefts[b] }
    }
    for (i in labels.indices step every) {
        val x = plot.x(ticks.times[i])
        drawLine(markColor, Offset(x, plot.area.height), Offset(x, plot.area.height + 4.dp.toPx()), 1.dp.toPx())
        drawText(labels[i], color, Offset(lefts[i], plot.area.height + 8.dp.toPx()))
    }
}

/**
 * "min 50 000" below its line and "max 80 000" above its own, so that they do not meet when the thresholds are close;
 * a threshold beyond the axis has its label at the edge, with an arrow. A label that would hide part of the line, a lone
 * point or a mark goes along its line to where it hides the least ([ChartMath.labelBoxes]). The background keeps it
 * readable where something is still under it.
 */
private fun DrawScope.drawThresholdLabels(
    lines: List<ThresholdLine>, labels: List<TextLayoutResult>, plot: Plot, parts: List<IntRange>, touches: List<Touch>,
    low: Color, high: Color, background: Color,
) {
    val pad = 3.dp.toPx()
    val drawn = ChartMath.drawn(
        width = ceil(plot.area.width).toInt(),
        lines = parts.filter { it.first != it.last }.map { part ->
            FloatArray(2 * (part.last - part.first + 1)).also { xy ->
                for (i in part) {
                    val (x, y) = plot.at(plot.points[i])
                    xy[2 * (i - part.first)] = x
                    xy[2 * (i - part.first) + 1] = y
                }
            }
        },
        dots = parts.filter { it.first == it.last }.flatMap { val (x, y) = plot.at(plot.points[it.first]); listOf(x, y) }.toFloatArray(),
        radius = 2.dp.toPx(), // as drawn by drawPrices
        rects = touches.map { val r = plot.touchRect(it, 1.5.dp.toPx()); floatArrayOf(r.left, r.top, r.right, r.bottom) },
        half = 1.dp.toPx(), // half the line's stroke
    )
    val boxes = ChartMath.labelBoxes(
        lines, lines.map { plot.y(it.price) }, labels.map { it.size.width + 2 * pad }, labels.map { it.size.height.toFloat() },
        plot.area.width, plot.area.height, drawn, pad, gap = 2 * pad, clear = 2.dp.toPx(),
    )
    boxes.forEachIndexed { i, box ->
        val label = labels[i]
        drawRoundRect(background.copy(alpha = 0.75f), Offset(box.left, box.top), Size(label.size.width + 2 * pad, label.size.height.toFloat()), CornerRadius(pad))
        drawText(label, if (lines[i].side == AlertSide.LOW) low else high, Offset(box.left + pad, box.top))
    }
}

/** A vertical line, a dot and a label with the date and price; the label moves down when the line runs behind it. */
private fun DrawScope.drawSelected(
    plot: Plot, point: PricePoint, texts: List<TextLayoutResult>, dot: Color, ring: Color, line: Color, box: Color, text: Color,
) {
    val at = plot.at(point)
    drawLine(line, Offset(at.x, 0f), Offset(at.x, plot.area.height), 1.dp.toPx())
    drawCircle(ring, 6.dp.toPx(), at)
    drawCircle(dot, 4.dp.toPx(), at)
    val pad = 8.dp.toPx()
    val width = texts.maxOf { it.size.width } + 2 * pad
    val height = texts.sumOf { it.size.height } + pad
    val left = (at.x - width / 2).coerceIn(0f, (plot.area.width - width).coerceAtLeast(0f))
    val top = if (at.y > height + pad) 0f else plot.area.height - height
    drawRoundRect(box, Offset(left, top), Size(width, height), CornerRadius(6.dp.toPx()))
    var y = top + pad / 2
    texts.forEach {
        drawText(it, text, Offset(left + pad, y))
        y += it.size.height
    }
}

/**
 * Chooses the price under the finger: while it is held down and moved, or for a few seconds after a tap.
 * Moving up or down at once scrolls the screen as usual.
 */
@Composable
private fun Modifier.pointAtPrice(points: List<PricePoint>, rightMargin: Int, onSelect: (Int?) -> Unit): Modifier {
    val select by rememberUpdatedState(onSelect)
    val haptic = LocalHapticFeedback.current
    var taps by remember { mutableIntStateOf(0) }
    var held by remember { mutableStateOf(false) }
    LaunchedEffect(taps, held) {
        if (held || taps == 0) return@LaunchedEffect
        delay(TAP_SHOWN_MS)
        select(null)
    }
    return pointerInput(points, rightMargin) {
        fun selectAt(x: Float) {
            val part = (x / (size.width - rightMargin)).coerceIn(0f, 1f)
            val from = points.first().time
            select(ChartMath.nearest(points, from + ((points.last().time - from) * part.toDouble()).toLong()))
        }
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            val press = awaitLongPressOrCancellation(down.id)
            if (press != null) {
                held = true
                try {
                    haptic.performHapticFeedback(HapticFeedbackType.LongPress)
                    selectAt(press.position.x)
                    drag(press.id) {
                        selectAt(it.position.x)
                        it.consume()
                    }
                } finally { // also when new prices come in the meantime
                    held = false
                    select(null)
                }
            } else {
                // Lifted before that and not moved away – a tap.
                val up = currentEvent.changes.firstOrNull { it.id == down.id && it.changedToUp() }
                if (up != null && (up.position - down.position).getDistance() <= viewConfiguration.touchSlop) {
                    selectAt(up.position.x)
                    taps++
                }
            }
        }
    }
}

/** The calendar: whole days from the first one there are prices for to today. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaysDialog(
    currency: String,
    onlyLastYear: Boolean,
    picked: ChartRange.Days?,
    format: ChartFormat,
    onDismiss: () -> Unit,
    onSelect: (ChartRange.Days) -> Unit,
) {
    val today = remember { LocalDate.now() }
    val first = remember { HistorySources.firstDate(currency, onlyLastYear, today) }
    val current = remember { picked?.takeIf { it.last >= first } } // e.g. picked for another currency, which had prices then
    // The calendar counts in milliseconds of midnight UTC.
    fun millis(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun date(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    // Always a possible day, also after a flight west on New Year's Day – any other year would crash the calendar.
    fun initial(date: LocalDate) = millis(date.coerceIn(first, today))
    val calendar = rememberDateRangePickerState(
        initialSelectedStartDateMillis = current?.let { initial(it.first) },
        initialSelectedEndDateMillis = current?.let { initial(it.last) },
        yearRange = first.year..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = date(utcTimeMillis) in first..today
            override fun isSelectableYear(year: Int) = year in first.year..today.year
        },
    )
    // Both days exactly as in the two fields; null – none, unfinished or wrong. The calendar's own memory takes no end
    // without a start: it forgot a typed end when the start was corrected after it, and it kept the old start while
    // the field showed a wrong one – so "OK" drew other days than those on screen.
    var start by rememberSaveable { mutableStateOf(current?.let { initial(it.first) }) }
    var end by rememberSaveable { mutableStateOf(current?.let { initial(it.last) }) }
    // Typed the wrong way round, e.g. a new start later than the end picked before – until that end is changed too.
    fun reversed() = start?.let { s -> end?.let { e -> s > e } } ?: false
    val days = remember(calendar) {
        object : DateRangePickerState by calendar {
            override val selectedStartDateMillis get() = start
            override val selectedEndDateMillis get() = end
            override var displayMode
                get() = calendar.displayMode
                set(mode) {
                    if (reversed()) end = null // the calendar cannot draw such days: only the start is chosen in it
                    calendar.displayMode = mode
                }
            override fun setSelection(startDateMillis: Long?, endDateMillis: Long?) {
                start = startDateMillis
                end = endDateMillis
            }
        }
    }
    val height = heightBetweenBars()
    val wrongOrder = wrongOrderText()
    DatePickerDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.heightIn(max = height),
        confirmButton = {
            TextButton(
                // Only one day tapped in the calendar – the chart of that day. When typing, a missing end may also
                // be a wrong one, so both are needed.
                enabled = start != null && !reversed() && (end != null || days.displayMode == DisplayMode.Picker),
                onClick = { start?.let { onSelect(ChartRange.Days(date(it), date(end ?: it))) } },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        // Two dates do not fit in one line, so it should end between them and not inside one: they stand apart, and
        // the spaces inside a date ("17. 8. 2017") do not break.
        fun text(date: LocalDate) = format.range(ChartRange.Days(date, date)).replace(' ', '\u00a0')
        val from = stringResource(R.string.chart_from)
        val to = stringResource(R.string.chart_to)
        val possible = stringResource(R.string.chart_possible_dates, "${text(first)} – ${text(today)}")
        // On a phone held sideways there is place for only a few weeks: one more instead of the words "Select dates".
        val low = height < 480.dp
        CalendarTexts(from, to, possible) {
            // The margins of both texts are the library's.
            DateRangePicker(
                state = days,
                modifier = Modifier.weight(1f).padding(top = if (low) 8.dp else 16.dp),
                title = if (low) null else {
                    { DateRangePickerDefaults.DateRangePickerTitle(days.displayMode, Modifier.padding(start = 64.dp, end = 12.dp)) }
                },
                // The library puts the two dates side by side, and the second one gets only what the first one left:
                // "End date" was broken after every letter. One text wraps as usual.
                headline = {
                    val margins = Modifier.padding(start = 64.dp, end = 12.dp, bottom = 12.dp)
                    if (reversed()) {
                        Text(wrongOrder, margins, MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyLarge)
                    } else {
                        Text("${start?.let { text(date(it)) } ?: from} – ${end?.let { text(date(it)) } ?: to}", margins)
                    }
                },
            )
        }
    }
}

/**
 * How high the calendar can be: the system bars are there with it, also over full screen. Since Android 15 the height
 * of the screen includes them; the library takes all of it, and on a phone held sideways "OK" was below the window.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun heightBetweenBars(): Dp {
    val screen = LocalConfiguration.current.screenHeightDp.dp
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return screen
    val bars = WindowInsets.systemBarsIgnoringVisibility
    return screen - with(LocalDensity.current) { (bars.getTop(this) + bars.getBottom(this)).toDp() }
}

/**
 * Gives the calendar our own texts where the library has no parameters for them: short labels of the two date fields
 * (with "Start date" and "End date" one field was higher than the other), and the dates that can be chosen instead
 * of just "Date not allowed". The library reads its texts from the resources of [LocalContext].
 *
 * The error about the order of the dates is empty (since 1.2.10), and to the library that means there is none: it checked
 * only the field being typed in, so one date stayed wrong also after the other was changed. [DaysDialog] checks both.
 */
@SuppressLint("PrivateResource") // only as the names of the texts to replace
@Composable
private fun CalendarTexts(from: String, to: String, possibleDates: String, content: @Composable () -> Unit) {
    val context = LocalContext.current
    val own = remember(context, from, to, possibleDates) {
        ContextWithTexts(
            context,
            mapOf(
                MaterialR.string.m3c_date_range_picker_start_headline to from,
                MaterialR.string.m3c_date_range_picker_end_headline to to,
                MaterialR.string.m3c_date_input_invalid_not_allowed to possibleDates,
                MaterialR.string.m3c_date_input_invalid_year_range to possibleDates,
                MaterialR.string.m3c_date_range_input_invalid_range_input to "",
            ),
        )
    }
    CompositionLocalProvider(LocalContext provides own, content = content)
}

@SuppressLint("PrivateResource") // the library's own words, in all its languages
@Composable
private fun wrongOrderText() = stringResource(MaterialR.string.m3c_date_range_input_invalid_range_input)

private class ContextWithTexts(base: Context, texts: Map<Int, String>) : ContextWrapper(base) {
    @Suppress("DEPRECATION") // AppCompat wraps resources the same way; there is no newer one that replaces a text
    private val own = object : Resources(base.assets, base.resources.displayMetrics, base.resources.configuration) {
        override fun getString(id: Int): String = texts[id] ?: super.getString(id)
    }

    override fun getResources(): Resources = own
}
