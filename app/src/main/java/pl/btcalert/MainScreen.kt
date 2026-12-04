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

    /** Waluta zaznaczona na ekranie (zapisuje się dopiero po „Zapisz”). */
    var currency by remember { mutableStateOf(prefs.currency) }

    /** Waluta, w której są wpisane kwoty min i max – po przeliczeniu równa [currency]. */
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

    /** Numer ostatniego przeliczenia – tylko ono zdejmuje blokadę przycisku „Zapisz”. */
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

    // Pola min i max nie dostają kursora przy otwarciu aplikacji: fokus trzyma cały ekran,
    // a pole dostaje go dopiero po kliknięciu.
    val screenFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val leaveFields: () -> Unit = {
        screenFocus.requestFocus()
        keyboard?.hide()
    }
    LaunchedEffect(Unit) { screenFocus.requestFocus() }

    // Przy każdym otwarciu aplikacji, także po powrocie do niej, świeża cena – najwyżej raz na minutę
    // (w trybie na żywo dostarcza ją usługa). Następnego sprawdzenia w tle to nie przesuwa.
    // Alert, którego nie ma już na liście (np. dotknięty), liczy się jako usunięty.
    LaunchedEffect(resumeTick) {
        AlertChecker.noteRemoved(context)
        if (!liveRunning) MonitorController.refreshOnOpen(context)
    }

    /**
     * Zmiana waluty: „Aktualna cena” od razu w nowej walucie, a kwoty min i max przeliczone
     * proporcjonalnie – przez stosunek aktualnych cen BTC w obu walutach, z tych samych źródeł
     * co cena na ekranie (np. USD → PLN po kursie NBP, USD → EUR wg BTC/EUR ÷ BTC/USDT z Binance).
     */
    val selectCurrency: (String) -> Unit = select@{ newCurrency ->
        if (newCurrency == currency) return@select
        if (newCurrency !in setOf("usd", "eur", localCurrency)) {
            recentCurrency = newCurrency
            prefs.recentCurrency = newCurrency
        }
        currency = newCurrency
        // Trwające przeliczenie przerywamy – kwoty zostają wtedy w walucie [fieldsCurrency].
        conversionJob?.cancel()
        val seq = ++conversionSeq
        val from = fieldsCurrency
        conversionFailed = false
        if (from == newCurrency) {
            // Powrót do waluty, w której już są kwoty (np. szybkie USD → EUR → USD) – bez przeliczania.
            converting = false
            conversionJob = null
            return@select
        }
        converting = true
        conversionJob = scope.launch {
            try {
                PriceProcessor.refreshForDisplay(context, listOf(from, newCurrency))
                ensureActive() // w międzyczasie wybrano inną walutę – przeliczy kolejne zadanie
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
                // Zadanie przerwane kolejnym wyborem waluty nie odblokowuje „Zapisz” w trakcie nowego przeliczenia.
                if (seq == conversionSeq) converting = false
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .focusRequester(screenFocus)
            .focusable()
            .pointerInput(Unit) { detectTapGestures(onTap = { leaveFields() }) } // dotknięcie poza polem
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
            locale = locale,
            loading = converting,
            showRefresh = !liveRunning,
            onRefresh = { MonitorController.refreshNow(context) },
        )

        // Przyciski: USD, EUR, waluta kraju telefonu, ostatnio wybrana z listy; reszta pod „Więcej”.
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
                    Notifications.showStatus(context.applicationContext) // od razu „+ 🔓” w powiadomieniu (albo bez)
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
                    prefs.minPrice = min
                    prefs.maxPrice = max
                    prefs.currency = currency
                    prefs.checkInterval = interval
                    prefs.resetAlerts() // oba alerty znowu aktywne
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
                Notifications.showStatus(context.applicationContext) // od razu nowy wygląd powiadomienia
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
        // Numer wersji – przy testach na kilku telefonach od razu widać, która jest zainstalowana.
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

/** USD, EUR, waluta kraju telefonu i (jeśli jest) ostatnio wybrana z listy albo aktualnie zaznaczona. */
private fun quickCurrencies(local: String, recent: String?, selected: String): List<String> {
    val list = mutableListOf("usd", "eur")
    if (local !in list) list += local
    val extra = selected.takeIf { it !in list } ?: recent?.takeIf { it !in list }
    if (extra != null) list += extra
    return list
}

/** Podpowiedź w polu z kwotą, np. „np. 350 000” – ok. ±10% od aktualnej ceny, zaokrąglone. */
@Composable
private fun examplePlaceholder(value: Double?, locale: Locale): (@Composable () -> Unit)? {
    if (value == null || value <= 0) return null
    val step = 10.0.pow(floor(log10(value)) - 1) // dwie cyfry znaczące
    val rounded = Math.round(value / step) * step
    val text = stringResource(R.string.main_amount_placeholder, NumberFormat.getIntegerInstance(locale).format(rounded))
    return { Text(text) }
}

@Composable
private fun PriceCard(
    snap: PriceState.Snapshot,
    currency: String,
    locale: Locale,
    loading: Boolean,
    showRefresh: Boolean,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    // Cena w walucie zaznaczonej na ekranie (także przed zapisaniem).
    val shown = snap.priceIn(currency, snap.fx)
    val noPriceMessage = PriceProcessor.noPriceMessage(context, currency)

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.main_current_price), style = MaterialTheme.typography.labelLarge)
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
            // Przy „nieudane” wyżej techniczna treść błędu nic nie wnosi – zostaje tylko brak kursu.
            snap.error?.takeIf { !failed || it == noPriceMessage }?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
            if (showRefresh) {
                TextButton(onClick = onRefresh) { Text(stringResource(R.string.main_refresh)) }
            }
        }
    }
}

/**
 * Skąd jest cena:
 *  - prosto z giełdy: „Źródło: Binance BTC/USDT (REST) · 14:05:12”, „Źródło: Binance BTC/JPY (WebSocket) · …”,
 *  - przeliczona przez NBP: „Na podstawie BTC/USDT z Binance WebSocket · 14:05:12”
 *    i „przeliczone po kursie NBP (2026-11-25): 1 USD = 3,6512 PLN”.
 */
@Composable
private fun SourceLines(shown: DisplayPrice, currency: String, fx: NbpRates.Rates?, locale: Locale) {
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
        val rate = NbpRates.usdRate(currency, fx)
        if (fx != null && rate != null) {
            Text(
                stringResource(R.string.main_fx_converted, fx.date, formatRate(rate, locale), currency.uppercase()),
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

/** Lista wszystkich walut (w kolejności według renomy) z nazwą i źródłem ceny. */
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
                                    ?: stringResource(R.string.currency_source_nbp),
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
            // W trybie na żywo powiadomienie jest wymagane – może je zminimalizować tylko użytkownik.
            Text(stringResource(R.string.main_status_notif_live_note), style = MaterialTheme.typography.bodySmall)
            TextButton(onClick = onOpenSettings) { Text(stringResource(R.string.main_status_notif_open)) }
        }
    }
}

/**
 * Przełącznik zależny od stałego powiadomienia: „Sprawdzaj też po odblokowaniu” (o odblokowaniu
 * dowiaduje się tylko usługa tego powiadomienia) i „Ukryj cenę między min a max”. Bez stałego
 * powiadomienia nieaktywny i wyłączony na ekranie, z podpisem „Wymaga stałego powiadomienia”.
 * Zapisany wybór wraca po ponownym włączeniu powiadomienia.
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
 * Brakujące uprawnienia ([missing] – poprawia je kreator, przycisk „Napraw”) i ustawienia, których
 * kreator nie obejmuje ([issues] – kanał alertów, oszczędzanie danych), każde z własnym przyciskiem.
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
        Text("▾", fontSize = 19.sp) // ok. 20% większy niż wcześniej (16 sp)
    }
}

/** Rozbudowany wybór częstotliwości: tryb na żywo albo jeden z interwałów okresowych. */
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
                // Lista idzie od „co minutę” do „co tydzień” – jedno zdanie zamiast grafiki zużycia.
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
