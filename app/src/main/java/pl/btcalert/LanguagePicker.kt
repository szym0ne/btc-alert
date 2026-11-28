package pl.btcalert

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Lista wyboru języka – wspólna dla kreatora (pierwszy krok) i ekranu głównego. */
@Composable
fun LanguageOptions(current: String, onSelect: (String) -> Unit) {
    Column {
        (listOf(AppLanguage.SYSTEM) + AppLanguage.tags).forEach { tag ->
            Row(
                Modifier
                    .fillMaxWidth()
                    .selectable(selected = tag == current, role = Role.RadioButton, onClick = { onSelect(tag) })
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RadioButton(selected = tag == current, onClick = null)
                Spacer(Modifier.width(12.dp))
                Text(languageOptionLabel(tag))
            }
        }
    }
}

/**
 * Nazwa języka w tym języku („Deutsch”, „日本語”), żeby każdy znalazł swój,
 * albo „Systemowy (Polski)” – język telefonu, w którym aplikacja faktycznie się pokaże.
 */
@Composable
fun languageOptionLabel(tag: String): String = when (tag) {
    "cs" -> stringResource(R.string.language_cs)
    "de" -> stringResource(R.string.language_de)
    "en" -> stringResource(R.string.language_en)
    "es" -> stringResource(R.string.language_es)
    "fr" -> stringResource(R.string.language_fr)
    "it" -> stringResource(R.string.language_it)
    "pl" -> stringResource(R.string.language_pl)
    "pt-BR" -> stringResource(R.string.language_pt)
    "tr" -> stringResource(R.string.language_tr)
    "uk" -> stringResource(R.string.language_uk)
    "ja" -> stringResource(R.string.language_ja)
    "zh-CN" -> stringResource(R.string.language_zh)
    else -> {
        // Język telefonu, a nie aplikacji – po wybraniu np. tureckiego nadal „Systemowy (Polski)”.
        val context = LocalContext.current
        val systemName = remember(LocalConfiguration.current) { AppLanguage.systemLanguageName(context) }
        stringResource(R.string.language_system_with, systemName)
    }
}
