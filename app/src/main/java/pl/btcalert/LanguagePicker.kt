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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/** Lista wyboru języka – wspólna dla kreatora (pierwszy krok) i ekranu głównego. */
@Composable
fun LanguageOptions(current: String, onSelect: (String) -> Unit) {
    Column {
        listOf(AppLanguage.SYSTEM, "pl", "en").forEach { tag ->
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

/** "Polski", "English" albo "Systemowy (Polski)" – język systemu, w którym aplikacja faktycznie się pokaże. */
@Composable
fun languageOptionLabel(tag: String): String = when (tag) {
    "pl" -> stringResource(R.string.language_pl)
    "en" -> stringResource(R.string.language_en)
    else -> stringResource(R.string.language_system_with, AppLanguage.systemLanguageName())
}
