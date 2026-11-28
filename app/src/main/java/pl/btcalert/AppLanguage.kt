package pl.btcalert

import android.app.LocaleManager
import android.content.Context
import android.content.res.Configuration
import android.content.res.Resources
import android.os.Build
import android.os.LocaleList
import android.os.SystemClock
import java.util.Locale

/**
 * Wybór języka aplikacji: systemowy albo jeden z 12 języków.
 *
 * Android 13+: korzystamy z systemowego mechanizmu języka dla aplikacji (LocaleManager) –
 * ten sam wybór jest też dostępny w Ustawieniach → Aplikacje → BTC Alert → Język.
 * Android 8–12: zapisujemy wybór sami i "opakowujemy" kontekst aktywności, usługi i odbiorników.
 */
object AppLanguage {
    const val SYSTEM = "system"

    /**
     * Języki w kolejności na liście: alfabetycznie według nazwy w danym języku – najpierw alfabet
     * łaciński, potem cyrylica (Українська), na końcu japoński i chiński.
     */
    val tags = listOf("cs", "de", "en", "es", "fr", "it", "pl", "pt-BR", "tr", "uk", "ja", "zh-CN")

    private val languages: Set<String> = tags.map { Locale.forLanguageTag(it).language }.toSet()

    private fun tagFor(locale: Locale): String? = tags.firstOrNull { Locale.forLanguageTag(it).language == locale.language }

    fun current(context: Context): String =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val locales = context.getSystemService(LocaleManager::class.java).applicationLocales
            if (locales.isEmpty()) SYSTEM else tagFor(locales.get(0)) ?: SYSTEM
        } else {
            Prefs(context).language.takeIf { it in tags } ?: SYSTEM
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
     * Języki ustawione w telefonie, bez języka wybranego w aplikacji.
     *
     * Od Androida 13 Resources.getSystem() i Locale.getDefault() pokazują w aplikacji już jej
     * własny język (np. samo „tr”, bez kraju) – prawdziwe ustawienia telefonu podaje tylko
     * LocaleManager. Wynik pamiętamy przez minutę, bo to zapytanie do systemu, a ceny formatujemy
     * nawet co sekundę. Zmiana konfiguracji aplikacji (np. języka telefonu) unieważnia go od razu.
     */
    fun systemLocales(context: Context): LocaleList {
        val inProcess = Resources.getSystem().configuration.locales
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return inProcess
        val now = SystemClock.elapsedRealtime()
        systemCache?.let { if (it.key == inProcess && now - it.at < SYSTEM_CACHE_MS) return it.locales }
        val fromSystem = runCatching { context.getSystemService(LocaleManager::class.java)?.systemLocales }.getOrNull()
        val locales = fromSystem?.takeUnless { it.isEmpty } ?: inProcess
        systemCache = SystemLocales(inProcess, now, locales)
        return locales
    }

    /** Pierwszy język telefonu, np. pl-PL – z niego jest kraj (domyślna waluta) i nazwa przy „Systemowy”. */
    fun systemLocale(context: Context): Locale =
        systemLocales(context).let { if (it.isEmpty) Locale.getDefault() else it.get(0) }

    private class SystemLocales(val key: LocaleList, val at: Long, val locales: LocaleList)

    @Volatile
    private var systemCache: SystemLocales? = null
    private const val SYSTEM_CACHE_MS = 60_000L

    /**
     * Nazwa języka, którego aplikacja użyje przy opcji „Systemowy”:
     * język telefonu, jeśli aplikacja go ma, w przeciwnym razie angielski.
     */
    fun systemLanguageName(context: Context): String {
        val system = systemLocale(context)
        val effective = if (system.language in languages) system else Locale.ENGLISH
        return effective.getDisplayLanguage(effective).replaceFirstChar { it.titlecase(effective) }
    }

    /** Kontekst z wybranym językiem (na Androidzie 13+ system robi to sam). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = Prefs(base).language
        if (tag == SYSTEM || tag !in tags) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return base.createConfigurationContext(config)
    }
}
