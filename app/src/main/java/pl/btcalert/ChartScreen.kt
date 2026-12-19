package pl.btcalert

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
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
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.Locale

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

/**
 * The price chart: price and change, period buttons, the chart, the lowest and highest price, the source.
 * In full screen only the first three, with the chart as big as possible.
 */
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
) {
    val locale = LocalContext.current.appLocale()
    val format = remember(locale, state.history) { ChartFormat(locale) }
    // After a failed download an older chart of the same period stays, but not one of another period.
    val history = state.history?.takeIf { it.points.isNotEmpty() && (state.error == null || state.historyRange == state.range) }
    val outdated = state.loading || state.error != null
    var selected by remember(history, outdated) { mutableStateOf<Int?>(null) }
    var pickingDays by rememberSaveable { mutableStateOf(false) }
    val rangeText = when (val range = state.range) {
        is ChartRange.Last -> stringResource(range.period.label)
        is ChartRange.Days -> format.range(range)
    }

    val header: @Composable (Modifier) -> Unit = { modifier ->
        PriceHeader(history?.points, selected, currency, format, fullScreen, modifier.alpha(if (outdated) OUTDATED_ALPHA else 1f))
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
                if (state.error != null) ErrorLine(state.error, currency, format, onRetry)
                PriceChart(
                    history = history,
                    currency = currency,
                    alerts = alerts,
                    format = format,
                    selected = selected,
                    onSelect = { if (!outdated) selected = it },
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
                // A fixed share of the width: the buttons must not move with every price under the finger.
                header(Modifier.weight(0.5f))
                Spacer(Modifier.width(16.dp))
                if (state.range is ChartRange.Days) {
                    Text(rangeText, style = MaterialTheme.typography.labelLarge)
                    Spacer(Modifier.width(16.dp))
                }
                PeriodButtons(state.range, onRange, Modifier.weight(1f))
            }
            chart(Modifier.weight(1f))
        }
    } else {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(painterResource(R.drawable.ic_back), stringResource(R.string.chart_back)) }
                Text("BTC/${currency.uppercase(Locale.ROOT)}", style = MaterialTheme.typography.titleLarge)
                Box(Modifier.weight(1f), contentAlignment = Alignment.CenterEnd) {
                    TextButton(onClick = { pickingDays = true }) {
                        Text(if (state.range is ChartRange.Days) rangeText else stringResource(R.string.chart_range), textAlign = TextAlign.End)
                    }
                }
            }
            Column(
                Modifier.verticalScroll(rememberScrollState()).padding(start = 16.dp, end = 16.dp, bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                header(Modifier)
                PeriodButtons(state.range, onRange)
                chart(Modifier.fillMaxWidth())
                if (history != null) {
                    Details(history, currency, alerts, format, Modifier.alpha(if (outdated) OUTDATED_ALPHA else 1f))
                }
            }
        }
    }

    if (pickingDays) {
        DaysDialog(
            currency = currency,
            current = state.range as? ChartRange.Days,
            onDismiss = { pickingDays = false },
            onSelect = {
                pickingDays = false
                onRange(it)
            },
        )
    }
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
                stringResource(R.string.chart_change, amount, percent),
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

@Composable
private fun PeriodButtons(range: ChartRange, onRange: (ChartRange) -> Unit, modifier: Modifier = Modifier) {
    val chosen = ChartPeriod.entries.indexOfFirst { range == ChartRange.Last(it) }
    // They do not all fit on a phone: begin with the one before the chosen one.
    val begin = (chosen - 1).coerceAtLeast(0)
    val place = rememberLazyListState(begin)
    LaunchedEffect(chosen) {
        // Tapped while cut off by the edge – show all of it.
        val button = place.layoutInfo.visibleItemsInfo.firstOrNull { it.index == chosen } ?: return@LaunchedEffect
        if (button.offset < 0 || button.offset + button.size > place.layoutInfo.viewportEndOffset) place.animateScrollToItem(begin)
    }
    LazyRow(modifier, place, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        items(ChartPeriod.entries) { period ->
            FilterChip(
                selected = range == ChartRange.Last(period),
                onClick = { onRange(ChartRange.Last(period)) },
                label = { Text(stringResource(period.label)) },
            )
        }
    }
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

/** Above an older chart that could not be refreshed. */
@Composable
private fun ErrorLine(error: Exception, currency: String, format: ChartFormat, onRetry: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(
            errorText(error, currency, format),
            Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.error,
        )
        Spacer(Modifier.width(8.dp))
        RetryButton(error, onRetry)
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
        is ChartException.TooManyRequests -> stringResource(R.string.chart_error_wait, formatTime(error.retryAt, format.locale))
        // "HTTP 451" may help to find the reason; other technical texts are only in the log.
        else -> stringResource(R.string.chart_error) + error.message?.takeIf { it.startsWith("HTTP ") }?.let { " ($it)" }.orEmpty()
    }
}

/** Below the chart: the lowest and highest price, notes and the source. */
@Composable
private fun Details(history: PriceHistory, currency: String, alerts: AlertSettings, format: ChartFormat, modifier: Modifier) {
    val lowest = remember(history) { history.points.minBy { it.low } }
    val highest = remember(history) { history.points.maxBy { it.high } }
    fun price(value: Double) = formatPrice(value, currency, format.locale, wholeUnits = true)
    val note = MaterialTheme.typography.bodySmall
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(stringResource(R.string.chart_lowest, price(lowest.low), format.candle(lowest, history.interval)), style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.chart_highest, price(highest.high), format.candle(highest, history.interval)), style = MaterialTheme.typography.bodyMedium)
        if (ChartMath.alertsInOtherCurrency(alerts, currency)) {
            Text(stringResource(R.string.chart_alerts_currency, alerts.currency.uppercase(Locale.ROOT)), style = note)
        }
        history.dataSince?.let { Text(stringResource(R.string.chart_data_since, format.day(it, history.interval)), style = note) }
        Text(sourceText(history, currency, format), style = note, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/**
 * "Binance BTC/USDT, converted at the ECB reference rate · interval 1 day · 14:05:12". The time is that of the last
 * price: the chart is not refreshed while it is being looked at. "Powered by CoinGecko" is required by its terms.
 */
@Composable
private fun sourceText(history: PriceHistory, currency: String, format: ChartFormat): String {
    val pair = Currencies.of(currency)?.takeUnless { it.needsFx }?.pair ?: "BTC/USDT"
    val coinGecko = history.source == ChartSource.COINGECKO
    val from = if (coinGecko) stringResource(R.string.chart_coingecko) else "Binance $pair"
    val prices = if (Currencies.needsFx(currency)) stringResource(R.string.chart_converted, from) else from
    val text = if (coinGecko) "$prices · ${stringResource(R.string.main_powered_by_coingecko)}"
    else stringResource(R.string.chart_interval, prices, format.interval(history.interval))
    val upToNow = history.validUntil != Long.MAX_VALUE
    return if (upToNow) "$text · ${formatTime(history.points.last().time, format.locale)}" else text
}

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

    val axis = remember(points) { ChartMath.priceAxis(points.map { it.price }) }
    val priceLabels = remember(axis, format, style, density) {
        format.axisAmounts(axis.lines) { measurer.measure(it, style).size.width }.map { measurer.measure(it, style) }
    }
    val ticks = remember(points) { ChartMath.timeTicks(points.first().time, points.last().time, ZoneId.systemDefault()) }
    val timeLabels = remember(ticks, format, style, density) { ticks.times.map { measurer.measure(format.tick(it, ticks.unit), style) } }
    val parts = remember(history) { ChartMath.segments(points, history.interval.millis) }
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

    Box(size) {
        Canvas(
            Modifier
                .fillMaxSize()
                .alpha(alpha)
                .semantics { contentDescription = description }
                .pointAtPrice(points, rightMargin = right, onSelect),
        ) {
            val area = Size(this.size.width - right, this.size.height - below)
            val plot = Plot(points, axis, area)

            axis.lines.forEachIndexed { i, price ->
                val y = plot.y(price)
                drawLine(colors.outlineVariant, Offset(0f, y), Offset(area.width, y), 1.dp.toPx())
                val label = priceLabels[i]
                val top = (y - label.size.height / 2f).coerceAtMost(area.height - label.size.height) // above the button in the corner
                drawText(label, colors.onSurfaceVariant, Offset(area.width + gap, top))
            }
            drawTimes(ticks, timeLabels, plot, colors.onSurfaceVariant, colors.outlineVariant)

            thresholds.filter { it.place == LinePlace.ON_CHART }.forEach {
                val y = plot.y(it.price)
                val color = if (it.side == AlertSide.LOW) colors.error else high
                drawLine(color.copy(alpha = 0.5f), Offset(0f, y), Offset(area.width, y), 1.5.dp.toPx())
            }
            parts.forEach { drawPrices(plot, it, colors.primary) }
            drawThresholdLabels(thresholds, thresholdLabels, plot, low = colors.error, high = high, background = colors.surface)

            selected?.let {
                val point = points[it]
                val date = measurer.measure(format.moment(point.time, history.interval), style)
                val price = measurer.measure(formatPrice(point.price, currency, format.locale), style.copy(fontWeight = FontWeight.Bold))
                drawSelected(plot, point, listOf(date, price), colors.primary, colors.surface, colors.outline, colors.inverseSurface, colors.inverseOnSurface)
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
 * "min 50 000" below its line and "max 80 000" above its own, so that they do not meet when the thresholds are
 * close. A threshold beyond the axis has its label at the edge, with an arrow. The background keeps them readable on the price line.
 */
private fun DrawScope.drawThresholdLabels(
    lines: List<ThresholdLine>, labels: List<TextLayoutResult>, plot: Plot, low: Color, high: Color, background: Color,
) {
    val pad = 3.dp.toPx()
    val bottom = plot.area.height
    var other: Pair<Offset, TextLayoutResult>? = null
    lines.indices.forEach { i ->
        val line = lines[i]
        val label = labels[i]
        val height = label.size.height.toFloat()
        val y = plot.y(line.price)
        val aboveLine = y - pad - height
        val belowLine = y + pad
        val top = when (line.place) {
            LinePlace.ABOVE -> 0f
            LinePlace.BELOW -> bottom - height
            LinePlace.ON_CHART ->
                if (line.side == AlertSide.HIGH) aboveLine.takeIf { it >= 0 } ?: belowLine
                else belowLine.takeIf { it + height <= bottom } ?: aboveLine
        }
        // Both at the same edge – side by side.
        val left = other?.takeIf { (at, text) -> top < at.y + text.size.height && at.y < top + height }
            ?.let { (at, text) -> at.x + text.size.width + 4 * pad } ?: pad
        drawRoundRect(background.copy(alpha = 0.75f), Offset(left - pad, top), Size(label.size.width + 2 * pad, height), CornerRadius(pad))
        drawText(label, if (line.side == AlertSide.LOW) low else high, Offset(left, top))
        other = Offset(left, top) to label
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

/** The calendar: whole days from the first one the pair was traded to today. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DaysDialog(currency: String, current: ChartRange.Days?, onDismiss: () -> Unit, onSelect: (ChartRange.Days) -> Unit) {
    val first = HistorySources.firstDate(currency)
    val today = remember { LocalDate.now() }
    // The calendar counts in milliseconds of midnight UTC.
    fun millis(date: LocalDate) = date.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
    fun date(millis: Long) = Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate()
    // Always a possible day, also after a flight west on New Year's Day – any other year would crash the calendar.
    fun initial(date: LocalDate) = millis(date.coerceIn(first, today))
    val days = rememberDateRangePickerState(
        initialSelectedStartDateMillis = current?.let { initial(it.first) },
        initialSelectedEndDateMillis = current?.let { initial(it.last) },
        yearRange = first.year..today.year,
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = date(utcTimeMillis) in first..today
            override fun isSelectableYear(year: Int) = year in first.year..today.year
        },
    )
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(
                enabled = days.selectedStartDateMillis != null,
                onClick = {
                    days.selectedStartDateMillis?.let { start ->
                        // Only one day chosen – the chart of that day.
                        onSelect(ChartRange.Days(date(start), date(days.selectedEndDateMillis ?: start)))
                    }
                },
            ) { Text(stringResource(R.string.ok)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        DateRangePicker(days, Modifier.weight(1f).padding(top = 16.dp))
    }
}
