package pl.btcalert

import android.content.Context
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private enum class Step { LANGUAGE, WELCOME, NOTIFICATIONS, BATTERY, EXACT_ALARMS, BACKGROUND, DONE }

private fun buildSteps(context: Context): List<Step> = buildList {
    add(Step.LANGUAGE)
    add(Step.WELCOME)
    add(Step.NOTIFICATIONS)
    add(Step.BATTERY)
    // Android 12/13 zwykle ma to uprawnienie domyślnie – wtedy krok jest pomijany.
    if (PermissionHelper.exactAlarmsNeedUserGrant(context)) add(Step.EXACT_ALARMS)
    // Autostart i podobne ustawienia producentów (Xiaomi, Huawei, Samsung…); czysty Android ich nie ma.
    if (PermissionHelper.backgroundGuide() != null) add(Step.BACKGROUND)
    add(Step.DONE)
}

/**
 * Kreator uprawnień pokazywany przy pierwszym uruchomieniu.
 * [resumeTick] zmienia się przy każdym powrocie do aplikacji (np. z ustawień),
 * dzięki czemu statusy uprawnień są odświeżane.
 */
@Composable
fun OnboardingScreen(
    resumeTick: Int,
    currentLanguage: String,
    onLanguageChange: (String) -> Unit,
    onRequestNotifications: () -> Unit,
    onFinish: () -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { Prefs(context) }
    // Lista kroków przetrwa zmianę języka (ekran jest wtedy odtwarzany), więc numer kroku się nie przesunie.
    val stepsKey = rememberSaveable { buildSteps(context).joinToString(",") { it.name } }
    val steps = remember(stepsKey) { stepsKey.split(",").map { Step.valueOf(it) } }
    val guide = remember { PermissionHelper.backgroundGuide() }
    var index by rememberSaveable { mutableIntStateOf(0) }
    var backgroundConfirmed by rememberSaveable { mutableStateOf(prefs.autostartConfirmed) }
    val step = steps[index.coerceIn(0, steps.lastIndex)]

    // Odczyt resumeTick wymusza ponowne sprawdzenie po powrocie z ustawień.
    val notifOk = resumeTick.let { PermissionHelper.notificationsEnabled(context) }
    val batteryOk = resumeTick.let { PermissionHelper.batteryUnrestricted(context) }
    val exactOk = resumeTick.let { PermissionHelper.exactAlarmsAllowed(context) }

    val next: () -> Unit = { if (index < steps.lastIndex) index++ else onFinish() }

    Column(
        Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text(stringResource(R.string.wizard_step, index + 1, steps.size), style = MaterialTheme.typography.labelLarge)
        LinearProgressIndicator(
            progress = { (index + 1) / steps.size.toFloat() },
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))

        when (step) {
            Step.LANGUAGE -> {
                // Tytuł i opis w obu językach – zrozumiałe niezależnie od języka telefonu.
                StepHeader("🌐", stringResource(R.string.wizard_language_title))
                Text(
                    stringResource(R.string.wizard_language_text),
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                LanguageOptions(current = currentLanguage, onSelect = onLanguageChange)
                NextButton(next)
            }

            Step.WELCOME -> {
                StepHeader("₿", stringResource(R.string.wizard_welcome_title))
                Text(stringResource(R.string.wizard_welcome_text))
                Spacer(Modifier.height(8.dp))
                Button(onClick = next, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.wizard_start))
                }
            }

            Step.NOTIFICATIONS -> {
                StepHeader("🔔", stringResource(R.string.wizard_notif_title))
                Text(stringResource(R.string.wizard_notif_text))
                StatusCard(notifOk)
                if (notifOk) {
                    NextButton(next)
                } else {
                    Button(onClick = onRequestNotifications, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.wizard_notif_button))
                    }
                    SkipButton(next)
                }
            }

            Step.BATTERY -> {
                StepHeader("🔋", stringResource(R.string.wizard_battery_title))
                Text(stringResource(R.string.wizard_battery_text))
                StatusCard(batteryOk)
                if (!batteryOk) {
                    Button(
                        onClick = { PermissionHelper.requestBatteryUnrestricted(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.wizard_battery_button)) }
                }
                if (PermissionHelper.isXiaomi) {
                    Text(stringResource(R.string.wizard_battery_xiaomi), style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(
                        onClick = { PermissionHelper.openXiaomiBatterySettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.wizard_battery_xiaomi_button)) }
                }
                if (batteryOk) NextButton(next) else SkipButton(next)
            }

            Step.EXACT_ALARMS -> {
                StepHeader("⏰", stringResource(R.string.wizard_exact_title))
                Text(stringResource(R.string.wizard_exact_text))
                StatusCard(exactOk)
                if (exactOk) {
                    NextButton(next)
                } else {
                    Button(
                        onClick = { PermissionHelper.requestExactAlarms(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.wizard_exact_button)) }
                    SkipButton(next)
                }
            }

            Step.BACKGROUND -> {
                if (guide != null) {
                    StepHeader("🚀", stringResource(guide.title))
                    Text(stringResource(guide.text))
                    Button(
                        onClick = { PermissionHelper.openBackgroundSettings(context) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.wizard_guide_open)) }
                    OutlinedButton(
                        onClick = { PermissionHelper.openDontKillMyApp(context, guide.dontKillMyAppSlug) },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(stringResource(R.string.wizard_guide_link)) }
                    Text(stringResource(R.string.wizard_guide_hint), style = MaterialTheme.typography.bodySmall)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = backgroundConfirmed,
                            onCheckedChange = {
                                backgroundConfirmed = it
                                prefs.autostartConfirmed = it
                            },
                        )
                        Text(stringResource(R.string.wizard_guide_confirm))
                    }
                }
                if (backgroundConfirmed) NextButton(next) else SkipButton(next)
            }

            Step.DONE -> {
                val exactStep = Step.EXACT_ALARMS in steps
                val allOk = notifOk && batteryOk && (!exactStep || exactOk)
                StepHeader(
                    if (allOk) "✅" else "⚠️",
                    stringResource(if (allOk) R.string.wizard_done_title_ok else R.string.wizard_done_title_partial),
                )
                SummaryRow(stringResource(R.string.perm_notifications), notifOk)
                SummaryRow(stringResource(R.string.perm_battery), batteryOk)
                if (exactStep) SummaryRow(stringResource(R.string.perm_exact_alarms), exactOk)
                if (guide != null && Step.BACKGROUND in steps) {
                    SummaryRow(stringResource(guide.title), backgroundConfirmed)
                }
                if (!allOk) {
                    Text(stringResource(R.string.wizard_done_partial_text), style = MaterialTheme.typography.bodySmall)
                }
                Button(onClick = onFinish, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.wizard_finish))
                }
            }
        }

        if (index > 0 && step != Step.DONE) {
            TextButton(onClick = { index-- }) { Text(stringResource(R.string.wizard_back)) }
        }
    }
}

@Composable
private fun NextButton(onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wizard_next)) }
}

@Composable
private fun SkipButton(onClick: () -> Unit) {
    TextButton(onClick = onClick, modifier = Modifier.fillMaxWidth()) { Text(stringResource(R.string.wizard_skip)) }
}

@Composable
private fun StepHeader(emoji: String, title: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(emoji, fontSize = 56.sp)
        Spacer(Modifier.height(8.dp))
        Text(
            title,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
        )
    }
}

@Composable
private fun StatusCard(granted: Boolean) {
    Card(
        colors = CardDefaults.cardColors(
            containerColor = if (granted) AppColors.successContainer() else MaterialTheme.colorScheme.errorContainer
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(
            stringResource(if (granted) R.string.status_granted else R.string.status_not_granted),
            color = if (granted) AppColors.onSuccessContainer() else MaterialTheme.colorScheme.onErrorContainer,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(14.dp),
        )
    }
}

@Composable
private fun SummaryRow(label: String, ok: Boolean) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, modifier = Modifier.weight(1f))
        Text(
            if (ok) "✓" else "✗",
            color = if (ok) AppColors.success() else MaterialTheme.colorScheme.error,
            fontWeight = FontWeight.Bold,
        )
    }
}
