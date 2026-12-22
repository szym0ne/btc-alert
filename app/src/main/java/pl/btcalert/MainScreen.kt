package pl.btcalert

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun MainScreen(
    prefs: Prefs,
    resumeTick: Int,
    currentLanguage: String,
    onLanguageChange: (String) -> Unit,
    currentTheme: String,
    onThemeChange: (String) -> Unit,
    onOpenWizard: () -> Unit,
) {
    val context = LocalContext.current
    val locale = context.appLocale()
    val (groupingSep, decimalSep) = remember(locale) { AmountInput.symbols(locale) }
    val amountTransformation = remember(groupingSep, decimalSep) {
        ThousandsSeparatorTransformation(groupingSep, decimalSep)
    }
    val snap by PriceState.state.collectAsState()
    val scope = rememberCoroutineScope()

    /** Currency selected on screen (saved only after "Save"). */
    var currency by remember { mutableStateOf(prefs.currency) }

    /** Currency the min and max amounts are entered in – equal to [currency] after conversion. */
    var fieldsCurrency by remember { mutableStateOf(prefs.currency) }
    val fieldDigits = Currencies.of(fieldsCurrency)?.fractionDigits ?: 2
    var minText by remember {
        mutableStateOf(prefs.minPrice?.let { AmountInput.toRaw(it, decimalSep, fieldDigits) } ?: "")
    }
    var maxText by remember {
        mutableStateOf(prefs.maxPrice?.let { AmountInput.toRaw(it, decimalSep, fieldDigits) } ?: "")
    }
    var converting by remember { mutableStateOf(false) }
    var conversionFailed by remember { mutableStateOf(false) }
    var conversionJob by remember { mutableStateOf<Job?>(null) }

    /** Number of the last conversion – only that one unlocks the "Save" button. */
    var conversionSeq by remember { mutableIntStateOf(0) }
    var recentCurrency by remember { mutableStateOf(prefs.recentCurrency) }
    val localCurrency = remember { Currencies.local(context) }

    var interval by remember { mutableStateOf(prefs.checkInterval) }
    var statusNotification by remember { mutableStateOf(prefs.statusNotificationEnabled) }
    var checkOnUnlock by remember { mutableStateOf(prefs.checkOnUnlock) }
    var hidePrice by remember { mutableStateOf(prefs.hidePriceInRange) }
    var errorRes by remember { mutableStateOf<Int?>(null) }
    var saveTick by remember { mutableIntStateOf(0) }
    var showIntervalDialog by remember { mutableStateOf(false) }
    var showLanguageDialog by remember { mutableStateOf(false) }
    var showThemeDialog by remember { mutableStateOf(false) }
    var showCurrencyDialog by remember { mutableStateOf(false) }

    val liveRunning = snap.monitoring && prefs.checkInterval.isLive
    val missing = resumeTick.let { PermissionHelper.missingPermissions(context, needExactAlarms = !interval.isLive) }
    val settingIssues = resumeTick.let {
        PermissionHelper.settingIssues(context, needBackgroundData = !interval.isLive && !statusNotification)
    }
    val exactAllowed = resumeTick.let { PermissionHelper.exactAlarmsAllowed(context) }
    val activeSummary = remember(saveTick, snap.monitoring) { activeAlertsSummary(context, prefs, locale) }
    val shownPrice = snap.priceIn(currency, snap.fx)?.value
    // "📉 BTC below your minimum" in the price card, like the ongoing notification (saved thresholds).
    val cardZone = AlertLogic.cardZone(
        snap.monitoring, currency, prefs.currency, shownPrice, prefs.minPrice, prefs.maxPrice,
    )

    // The min and max fields do not get the cursor when the app opens: the whole screen holds focus,
    // and a field gets it only when tapped.
    val screenFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val leaveFields: () -> Unit = {
        screenFocus.requestFocus()
        keyboard?.hide()
    }
    LaunchedEffect(Unit) { screenFocus.requestFocus() }

    // A fresh price every time the app is opened or returned to – at most once a minute
    // (in real time the service provides it). This does not move the next background check.
    // An alert that is no longer on the list (e.g. tapped) counts as removed, and the ones still on it
    // are posted again – HyperOS 3 may have folded them when unlocking.
    LaunchedEffect(resumeTick) {
        AlertChecker.noteRemoved(context)
        if (prefs.monitoring) Notifications.repostAlertsSilently(context)
        if (!liveRunning) MonitorController.refreshOnOpen(context)
    }

    /**
     * Currency change: "Current price" in the new currency right away, and min and max converted
     * proportionally – by the ratio of current BTC prices in both currencies, from the same sources
     * as the price on screen (e.g. USD → PLN at the ECB rate, USD → EUR by BTC/EUR ÷ BTC/USDT from Binance).
     */
    val selectCurrency: (String) -> Unit = select@{ newCurrency ->
        if (newCurrency == currency) return@select
        if (newCurrency !in setOf("usd", "eur", localCurrency)) {
            recentCurrency = newCurrency
            prefs.recentCurrency = newCurrency
        }
        currency = newCurrency
        // Cancel a running conversion – the amounts stay in [fieldsCurrency] then.
        conversionJob?.cancel()
        val seq = ++conversionSeq
        val from = fieldsCurrency
        conversionFailed = false
        if (from == newCurrency) {
            // Back to the currency the amounts are already in (e.g. quick USD → EUR → USD) – no conversion.
            converting = false
            conversionJob = null
            return@select
        }
        converting = true
        conversionJob = scope.launch {
            try {
                PriceProcessor.refreshForDisplay(context, listOf(from, newCurrency))
                ensureActive() // another currency was selected meanwhile – the next job will convert
                val s = PriceState.state.value
                val oldPrice = s.priceIn(from, s.fx)?.value
                val newPrice = s.priceIn(newCurrency, s.fx)?.value
                if (oldPrice != null && newPrice != null && oldPrice > 0) {
                    val ratio = newPrice / oldPrice
                    minText = AmountInput.convert(minText, ratio, decimalSep)
                    maxText = AmountInput.convert(maxText, ratio, decimalSep)
                } else if (minText.isNotBlank() || maxText.isNotBlank()) {
                    conversionFailed = true
                }
                fieldsCurrency = newCurrency
            } finally {
                // A job interrupted by another currency choice does not unlock "Save" during the new conversion.
                if (seq == conversionSeq) converting = false
            }
        }
    }

    /**
     * "Refresh now": a check of the saved currency. With another one on the card the same check asks for both, because
     * EUR, JPY, MXN, BRL, TRY and ARS have their own pairs – up to 1.2.6 their price stayed as it was until "Save".
     * If that fails, the usual check follows: it shows what is wrong and plans the next try.
     */
    val refresh: () -> Unit = {
        val picked = currency
        if (picked == prefs.currency) MonitorController.refreshNow(context)
        else scope.launch {
            if (!PriceProcessor.refreshForDisplay(context, listOf(picked))) MonitorController.refreshNow(context)
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .focusRequester(screenFocus)
            .focusable()
            .pointerInput(Unit) { detectTapGestures(onTap = { leaveFields() }) } // tap outside the field
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        if (missing.isNotEmpty() || settingIssues.isNotEmpty()) {
            MissingPermissionsCard(
                missing = missing,
                issues = settingIssues,
                onFix = onOpenWizard,
                onOpenSetting = { PermissionHelper.openFix(context, it) },
            )
        }

        PriceCard(
            snap = snap,
            currency = currency,
            zone = cardZone,
            locale = locale,
            loading = converting,
            showRefresh = !liveRunning,
            onRefresh = refresh,
            onChart = { context.startActivity(ChartActivity.intent(context, currency)) },
        )

        // Buttons: USD, EUR, the phone country's currency, the last one picked from the list; others under "More".
        Text(stringResource(R.string.main_currency), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            quickCurrencies(localCurrency, recentCurrency, currency).forEach { c ->
                FilterChip(selected = currency == c, onClick = { selectCurrency(c) }, label = { Text(c.uppercase()) })
            }
            FilterChip(
                selected = false,
                onClick = { showCurrencyDialog = true },
                label = { Text(stringResource(R.string.main_currency_more) + " ▾") },
            )
        }

        OutlinedTextField(
            value = minText,
            onValueChange = { minText = AmountInput.sanitize(it, groupingSep, decimalSep, fieldDigits) },
            label = { Text(stringResource(R.string.main_min_label)) },
            placeholder = examplePlaceholder(shownPrice?.times(0.9), locale),
            suffix = { Text(fieldsCurrency.uppercase()) },
            singleLine = true,
            visualTransformation = amountTransformation,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { leaveFields() }),
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = maxText,
            onValueChange = { maxText = AmountInput.sanitize(it, groupingSep, decimalSep, fieldDigits) },
            label = { Text(stringResource(R.string.main_max_label)) },
            placeholder = examplePlaceholder(shownPrice?.times(1.1), locale),
            suffix = { Text(fieldsCurrency.uppercase()) },
            singleLine = true,
            visualTransformation = amountTransformation,
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { leaveFields() }),
            modifier = Modifier.fillMaxWidth(),
        )
        if (converting && (minText.isNotBlank() || maxText.isNotBlank())) {
            Text(stringResource(R.string.main_thresholds_converting), style = MaterialTheme.typography.bodySmall)
        }
        if (conversionFailed) {
            Text(
                stringResource(R.string.error_convert_thresholds),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
            )
        }

        SettingRow(
            title = stringResource(R.string.interval_title),
            value = stringResource(interval.label),
            onClick = { showIntervalDialog = true },
        )
        if (!interval.isLive) {
            DependentSwitchRow(
                title = R.string.main_unlock_check,
                onText = R.string.main_unlock_check_on,
                offText = R.string.main_unlock_check_off,
                checked = checkOnUnlock,
                available = statusNotification,
                onChange = {
                    checkOnUnlock = it
                    prefs.checkOnUnlock = it
                    Notifications.showStatus(context.applicationContext) // "+ 🔓" in the notification right away (or without it)
                },
            )
        }

        errorRes?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }

        Button(
            enabled = !converting,
            onClick = {
                leaveFields()
                val min = if (minText.isBlank()) null else AmountInput.parse(minText)
                val max = if (maxText.isBlank()) null else AmountInput.parse(maxText)
                val error = when {
                    minText.isNotBlank() && min == null -> R.string.error_invalid_min
                    maxText.isNotBlank() && max == null -> R.string.error_invalid_max
                    min == null && max == null -> R.string.error_no_threshold
                    min != null && max != null && min >= max -> R.string.error_min_ge_max
                    else -> null
                }
                errorRes = error
                if (error == null) {
                    PriceState.onCurrencyChanged(currency)
                    // The alerts of the previous thresholds leave the list (since 1.2.5) and both start anew.
                    AlertChecker.save(context, prefs) {
                        prefs.minPrice = min
                        prefs.maxPrice = max
                        prefs.currency = currency
                        prefs.checkInterval = interval
                    }
                    val digits = Currencies.of(currency)?.fractionDigits ?: 2
                    minText = min?.let { AmountInput.toRaw(it, decimalSep, digits) } ?: ""
                    maxText = max?.let { AmountInput.toRaw(it, decimalSep, digits) } ?: ""
                    conversionFailed = false
                    saveTick++
                    MonitorController.start(context)
                    Toast.makeText(context, R.string.toast_saved, Toast.LENGTH_SHORT).show()
                }
            },
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(if (snap.monitoring) R.string.main_save_changes else R.string.main_save_start))
        }

        if (snap.monitoring) {
            OutlinedButton(onClick = { MonitorController.stop(context) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.main_stop))
            }
            activeSummary?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
        }

        HorizontalDivider()
        StatusNotificationRow(
            enabled = statusNotification,
            liveSelected = interval.isLive,
            onChange = {
                statusNotification = it
                prefs.statusNotificationEnabled = it
                MonitorController.applyStatusNotificationSetting(context)
            },
            onOpenSettings = { PermissionHelper.openStatusNotificationSettings(context) },
        )
        DependentSwitchRow(
            title = R.string.main_hide_price,
            onText = R.string.main_hide_price_on,
            offText = R.string.main_hide_price_off,
            checked = hidePrice,
            available = statusNotification,
            onChange = {
                hidePrice = it
                prefs.hidePriceInRange = it
                Notifications.showStatus(context.applicationContext) // new look of the notification right away
            },
        )
        SettingRow(
            title = stringResource(R.string.main_theme),
            value = stringResource(themeLabel(currentTheme)),
            onClick = { showThemeDialog = true },
        )
        SettingRow(
            title = stringResource(R.string.main_language),
            value = languageOptionLabel(currentLanguage),
            onClick = { showLanguageDialog = true },
        )
        TextButton(onClick = onOpenWizard) { Text(stringResource(R.string.main_wizard)) }
        // Version number – when testing on several phones it shows at once which one is installed.
        Text(
            "${stringResource(R.string.app_name)} ${BuildConfig.VERSION_NAME}",
            modifier = Modifier.align(Alignment.CenterHorizontally),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    if (showCurrencyDialog) {
        CurrencyDialog(
            current = currency,
            locale = locale,
            onDismiss = { showCurrencyDialog = false },
            onSelect = {
                showCurrencyDialog = false
                selectCurrency(it)
            },
        )
    }
    if (showIntervalDialog) {
        IntervalDialog(
            current = interval,
            exactAllowed = exactAllowed,
            onDismiss = { showIntervalDialog = false },
            onConfirm = {
                interval = it
                showIntervalDialog = false
            },
        )
    }
    if (showLanguageDialog) {
        LanguageDialog(
            current = currentLanguage,
            onDismiss = { showLanguageDialog = false },
            onSelect = {
                showLanguageDialog = false
                onLanguageChange(it)
            },
        )
    }
    if (showThemeDialog) {
        ThemeDialog(
            current = currentTheme,
            onDismiss = { showThemeDialog = false },
            onSelect = {
                showThemeDialog = false
                onThemeChange(it)
            },
        )
    }
}

/** USD, EUR, the phone country's currency and (if any) the last one picked or the one selected now. */
private fun quickCurrencies(local: String, recent: String?, selected: String): List<String> {
    val list = mutableListOf("usd", "eur")
    if (local !in list) list += local
    val extra = selected.takeIf { it !in list } ?: recent?.takeIf { it !in list }
    if (extra != null) list += extra
    return list
}

/** Hint in the amount field, e.g. "e.g. 350 000" – about ±10% of the current price, rounded. */
@Composable
private fun examplePlaceholder(value: Double?, locale: Locale): (@Composable () -> Unit)? {
    if (value == null || value <= 0) return null
    val step = 10.0.pow(floor(log10(value)) - 1) // two significant digits
    val rounded = Math.round(value / step) * step
    val text = stringResource(R.string.main_amount_placeholder, NumberFormat.getIntegerInstance(locale).format(rounded))
    return { Text(text) }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PriceCard(
    snap: PriceState.Snapshot,
    currency: String,
    /** Below min / above max ([AlertLogic.cardZone]) – shown instead of "Current price". */
    zone: PriceZone?,
    locale: Locale,
    loading: Boolean,
    showRefresh: Boolean,
    onRefresh: () -> Unit,
    onChart: () -> Unit,
) {
    val context = LocalContext.current
    // Price in the currency selected on screen (also before saving).
    val shown = snap.priceIn(currency, snap.fx)
    val noPriceMessage = PriceProcessor.noPriceMessage(context, currency)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            val title = when (zone) {
                PriceZone.BELOW -> R.string.notif_title_below
                PriceZone.ABOVE -> R.string.notif_title_above
                else -> R.string.main_current_price
            }
            Text(stringResource(title), style = MaterialTheme.typography.labelLarge)
            Text(
                shown?.let { formatPrice(it.value, currency, locale) } ?: "—",
                fontSize = 30.sp, fontWeight = FontWeight.Bold,
            )
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(AppColors.status(snap.status.state))
                )
                Spacer(Modifier.width(8.dp))
                Text(snap.status.label(context), style = MaterialTheme.typography.bodyMedium)
            }
            if (shown != null) SourceLines(shown, currency, snap.fx, locale)
            val failed = snap.monitoring && snap.status.state == ConnState.POLLING && snap.failedAt > 0
            if (failed) {
                Text(
                    stringResource(
                        R.string.main_check_failed,
                        formatTime(snap.failedAt, locale, withSeconds = false),
                        formatTime(snap.nextCheckAt, locale, withSeconds = false),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (snap.status.state == ConnState.POLLING && snap.nextCheckAt > 0) {
                Text(
                    stringResource(R.string.main_next_check, formatTime(snap.nextCheckAt, locale)),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (shown == null && currency != "usd") {
                if (loading) {
                    Text(stringResource(R.string.main_fx_loading), style = MaterialTheme.typography.bodySmall)
                } else if (snap.priceUsd != null && snap.error != noPriceMessage) {
                    Text(noPriceMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
            // With "failed" above, the technical error text adds nothing – only the missing rate stays.
            snap.error?.takeIf { !failed || it == noPriceMessage }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            // Wraps to a second line when the texts do not fit (large font).
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = if (showRefresh) Arrangement.SpaceBetween else Arrangement.End,
            ) {
                if (showRefresh) TextButton(onClick = onRefresh) { Text(stringResource(R.string.main_refresh)) }
                TextButton(onClick = onChart) { Text(stringResource(R.string.chart_open)) }
            }
        }
    }
}

/**
 * Where the price comes from:
 *  - straight from the exchange: "Source: Binance BTC/USDT (REST) · 14:05:12", "Source: Binance BTC/JPY (WebSocket) · …",
 *  - converted at the ECB rate: "Based on BTC/USDT from Binance WebSocket · 14:05:12"
 *    and the ECB rate with its date (2026-12-18): 1 USD = 4.1464 PLN – calculated, because the ECB quotes only EUR,
 *  - "Powered by CoinGecko" under a price from CoinGecko – required by the CoinGecko API terms.
 */
@Composable
private fun SourceLines(shown: DisplayPrice, currency: String, fx: FxRates.Rates?, locale: Locale) {
    val time = formatTime(shown.at, locale)
    val source = shown.source
    if (shown.direct) {
        val pair = if (currency == "usd") source.usdPair else Currencies.of(currency)?.pair ?: "BTC/${currency.uppercase()}"
        val label = "${source.provider} $pair" + (source.channel?.let { " ($it)" } ?: "")
        Text(stringResource(R.string.main_source, label, time), style = MaterialTheme.typography.bodySmall)
    } else {
        Text(
            stringResource(R.string.main_source_converted, source.usdPair, source.label, time),
            style = MaterialTheme.typography.bodySmall,
        )
        val rate = FxRates.usdRate(currency, fx)
        if (fx != null && rate != null) {
            // Never broken inside: when the line is too short, all of it goes to the next one.
            val value = "1 USD = ${formatRate(rate, locale)} ${currency.uppercase()}".replace(' ', '\u00a0')
            Text(
                stringResource(if (fx.isNbp) R.string.main_fx_converted_nbp else R.string.main_fx_converted, fx.dateOf(currency), value),
                style = MaterialTheme.typography.bodySmall,
            )
            if (FxRates.isStale(fx, currency)) {
                Text(
                    stringResource(R.string.main_fx_stale),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
        }
    }
    if (source == PriceSource.COINGECKO) {
        Text(stringResource(R.string.main_powered_by_coingecko), style = MaterialTheme.typography.bodySmall)
    }
}

/** List of all currencies (by importance) with the name and price source. */
@Composable
private fun CurrencyDialog(current: String, locale: Locale, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.main_currency)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Currencies.all.forEach { c ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = c.code == current, role = Role.RadioButton, onClick = { onSelect(c.code) })
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = c.code == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Column {
                            Text("${c.upper} – ${c.displayName(locale)}")
                            Text(
                                c.pair?.let { stringResource(R.string.currency_source_binance, it) }
                                    ?: stringResource(R.string.currency_source_ecb),
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun StatusNotificationRow(
    enabled: Boolean,
    liveSelected: Boolean,
    onChange: (Boolean) -> Unit,
    onOpenSettings: () -> Unit,
) {
    Column {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable { onChange(!enabled) }
                .padding(vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.main_status_notif), style = MaterialTheme.typography.titleSmall)
                Text(
                    stringResource(if (enabled) R.string.main_status_notif_on else R.string.main_status_notif_off),
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Switch(checked = enabled, onCheckedChange = onChange)
        }
        if (!enabled && liveSelected) {
            // In real time the notification is required – only the user can minimize it.
            Text(stringResource(R.string.main_status_notif_live_note), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.main_status_notif_open)) }
        }
    }
}

/**
 * Switch depending on the ongoing notification: "Also check after unlocking" (only this notification's
 * service hears about unlocking) and "Hide the price between min and max". Without the ongoing
 * notification it is inactive and shown as off, with "Requires the ongoing notification".
 * The saved choice returns when the notification is turned on again.
 */
@Composable
private fun DependentSwitchRow(
    title: Int,
    onText: Int,
    offText: Int,
    checked: Boolean,
    available: Boolean,
    onChange: (Boolean) -> Unit,
) {
    val on = checked && available
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = available) { onChange(!checked) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                stringResource(title),
                style = MaterialTheme.typography.titleSmall,
                color = if (available) Color.Unspecified else MaterialTheme.colorScheme.onSurface.copy(alpha = 0.38f),
            )
            Text(
                stringResource(
                    when {
                        !available -> R.string.main_needs_status_notif
                        on -> onText
                        else -> offText
                    },
                ),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        Switch(checked = on, onCheckedChange = onChange, enabled = available)
    }
}

/**
 * Missing permissions ([missing] – fixed by the wizard, the "Fix" button) and settings the wizard
 * does not cover ([issues] – alert channel, Data Saver), each with its own button.
 */
@Composable
private fun MissingPermissionsCard(
    missing: List<Int>,
    issues: List<PermissionHelper.SettingIssue>,
    onFix: () -> Unit,
    onOpenSetting: (PermissionHelper.SettingIssue) -> Unit,
) {
    val textColor = MaterialTheme.colorScheme.onErrorContainer
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(stringResource(R.string.main_missing_title), color = textColor, fontWeight = FontWeight.Bold)
            missing.forEach { res ->
                Text("• " + stringResource(res), color = textColor, style = MaterialTheme.typography.bodySmall)
            }
            if (missing.isNotEmpty()) Button(onClick = onFix) { Text(stringResource(R.string.main_fix)) }
            issues.forEach { issue ->
                Text("• " + stringResource(issue.label), color = textColor, style = MaterialTheme.typography.bodySmall)
                OutlinedButton(onClick = { onOpenSetting(issue) }) { Text(stringResource(R.string.main_open_settings)) }
            }
        }
    }
}

@Composable
private fun SettingRow(title: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleSmall)
            Text(value, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
        }
        Text("▾", fontSize = 19.sp) // about 20% larger than before (16 sp)
    }
}

/** Detailed interval picker: real time or one of the periodic intervals. */
@Composable
private fun IntervalDialog(
    current: CheckInterval,
    exactAllowed: Boolean,
    onDismiss: () -> Unit,
    onConfirm: (CheckInterval) -> Unit,
) {
    var selected by remember { mutableStateOf(current) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.interval_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                IntervalOption(
                    option = CheckInterval.LIVE,
                    selected = selected,
                    subtitle = stringResource(R.string.interval_live_sub),
                    onSelect = { selected = it },
                )
                HorizontalDivider(Modifier.padding(vertical = 8.dp))
                Text(stringResource(R.string.interval_group_periodic), style = MaterialTheme.typography.labelLarge)
                // The list goes from "every minute" to "every week" – one sentence instead of a usage chart.
                Text(stringResource(R.string.interval_periodic_hint), style = MaterialTheme.typography.bodySmall)
                Text(stringResource(R.string.interval_gap_hint), style = MaterialTheme.typography.bodySmall)
                CheckInterval.entries.filter { !it.isLive }.forEach { option ->
                    IntervalOption(option = option, selected = selected, subtitle = null, onSelect = { selected = it })
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    stringResource(if (selected.isLive) R.string.interval_desc_live else R.string.interval_desc_polling),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (!selected.isLive && !exactAllowed) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        stringResource(R.string.interval_desc_no_exact),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(selected) }) { Text(stringResource(R.string.ok)) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun IntervalOption(
    option: CheckInterval,
    selected: CheckInterval,
    subtitle: String?,
    onSelect: (CheckInterval) -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .selectable(selected = option == selected, role = Role.RadioButton, onClick = { onSelect(option) })
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = option == selected, onClick = null)
        Spacer(Modifier.width(12.dp))
        Column {
            Text(stringResource(option.label))
            if (subtitle != null) Text(subtitle, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun LanguageDialog(current: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.main_language)) },
        text = { Column(Modifier.verticalScroll(rememberScrollState())) { LanguageOptions(current = current, onSelect = onSelect) } },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

@Composable
private fun ThemeDialog(current: String, onDismiss: () -> Unit, onSelect: (String) -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.main_theme)) },
        text = {
            Column {
                listOf(AppTheme.SYSTEM, AppTheme.LIGHT, AppTheme.DARK).forEach { mode ->
                    Row(
                        Modifier
                            .fillMaxWidth()
                            .selectable(selected = mode == current, role = Role.RadioButton, onClick = { onSelect(mode) })
                            .padding(vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = mode == current, onClick = null)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(themeLabel(mode)))
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    )
}

private fun themeLabel(mode: String): Int = when (mode) {
    AppTheme.LIGHT -> R.string.theme_light
    AppTheme.DARK -> R.string.theme_dark
    else -> R.string.theme_system
}

private fun activeAlertsSummary(context: Context, prefs: Prefs, locale: Locale): String? {
    val cur = prefs.currency
    val parts = listOfNotNull(
        prefs.minPrice?.let { "≤ " + formatPrice(it, cur, locale) },
        prefs.maxPrice?.let { "≥ " + formatPrice(it, cur, locale) },
    )
    if (parts.isEmpty()) return null
    return context.getString(R.string.main_active_alerts, parts.joinToString(" · "))
}
