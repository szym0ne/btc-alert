package pl.btcalert

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import java.util.Locale

/**
 * Wybór języka aplikacji: systemowy, polski albo angielski.
 *
 * Android 13+: korzystamy z systemowego mechanizmu języka dla aplikacji (LocaleManager) –
 * ten sam wybór jest też dostępny w Ustawieniach → Aplikacje → BTC Alert → Język.
 * Android 8–12: zapisujemy wybór sami i "opakowujemy" kontekst aktywności, usługi i odbiorników.
 */
object AppLanguage {
    const val SYSTEM = "system"
    private val supported = setOf("pl", "en")

    fun current(context: Context): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            if (locales.isEmpty()) SYSTEM else locales.get(0).language.takeIf { it in supported } ?: SYSTEM
        } else {
            Prefs(context).language
        }

    fun set(context: Context, tag: String) {
        Prefs(context).language = tag
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            // System sam odtworzy aktywność w nowym języku.
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag == SYSTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        }
    }

    /**
     * Nazwa języka, którego aplikacja użyje przy opcji „Systemowy”:
     * język telefonu, jeśli to polski lub angielski, w przeciwnym razie angielski.
     */
    fun systemLanguageName(): String {
        val system = Resources.getSystem().configuration.locales.get(0)
        val effective = if (system.language in supported) system else Locale.ENGLISH
        return effective.getDisplayLanguage(effective).replaceFirstChar { it.titlecase(effective) }
    }

    /** Kontekst z wybranym językiem (na Androidzie 13+ system robi to sam). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = Prefs(base).language
        if (tag == SYSTEM || tag !in supported) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return base.createConfigurationContext(config)
    }
}
