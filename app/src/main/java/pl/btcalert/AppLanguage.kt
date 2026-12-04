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
 * App language choice: system default or one of 12 languages.
 *
 * Android 13+: uses the system per-app language mechanism (LocaleManager) –
 * the same choice is also in Settings → Apps → BTC Alert → Language.
 * Android 8–12: we store the choice and wrap the context of the activity, service and receivers.
 */
object AppLanguage {
    const val SYSTEM = "system"

    /**
     * Languages in list order: alphabetically by their own name – Latin alphabet
     * first, then Cyrillic (Українська), Japanese and Chinese last.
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
            // The system recreates the activity in the new language by itself.
            context.getSystemService(LocaleManager::class.java).applicationLocales =
                if (tag == SYSTEM) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
        }
    }

    /**
     * Languages set on the phone, without the one chosen in the app.
     *
     * Since Android 13, Resources.getSystem() and Locale.getDefault() in the app already return its
     * own language (e.g. just "tr", without a country) – only LocaleManager gives the real phone
     * settings. The result is cached for a minute, because it is a call to the system and prices are
     * formatted every second. A configuration change (e.g. phone language) invalidates it at once.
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

    /** First phone language, e.g. pl-PL – gives the country (default currency) and the name by "System". */
    fun systemLocale(context: Context): Locale =
        systemLocales(context).let { if (it.isEmpty) Locale.getDefault() else it.get(0) }

    private class SystemLocales(val key: LocaleList, val at: Long, val locales: LocaleList)

    @Volatile
    private var systemCache: SystemLocales? = null
    private const val SYSTEM_CACHE_MS = 60_000L

    /**
     * Name of the language the app will use with the "System" option:
     * the phone language if the app has it, otherwise English.
     */
    fun systemLanguageName(context: Context): String {
        val system = systemLocale(context)
        val effective = if (system.language in languages) system else Locale.ENGLISH
        return effective.getDisplayLanguage(effective).replaceFirstChar { it.titlecase(effective) }
    }

    /** Context in the chosen language (on Android 13+ the system does this). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) return base
        val tag = Prefs(base).language
        if (tag == SYSTEM || tag !in tags) return base
        val config = Configuration(base.resources.configuration)
        config.setLocales(LocaleList(Locale.forLanguageTag(tag)))
        return base.createConfigurationContext(config)
    }
}
