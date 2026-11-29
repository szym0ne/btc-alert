package pl.btcalert

import android.annotation.SuppressLint
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.annotation.StringRes
import androidx.core.app.NotificationManagerCompat
import java.util.Locale

/** Sprawdzanie uprawnień i otwieranie odpowiednich ekranów ustawień. */
object PermissionHelper {

    /** Marki, które mają własne ustawienia działania w tle (autostart itp.). */
    enum class Brand { XIAOMI, HUAWEI, HONOR, OPPO, REALME, ONEPLUS, VIVO, SAMSUNG, OTHER }

    /** Krok kreatora dla danej marki: tytuł, opis i strona z instrukcją na dontkillmyapp.com. */
    data class BackgroundGuide(
        @StringRes val title: Int,
        @StringRes val text: Int,
        val dontKillMyAppSlug: String,
    )

    val brand: Brand by lazy { detectBrand() }

    val isXiaomi: Boolean get() = brand == Brand.XIAOMI

    private fun detectBrand(): Brand {
        val m = Build.MANUFACTURER.lowercase(Locale.ROOT)
        val b = Build.BRAND.lowercase(Locale.ROOT)
        return when {
            m == "xiaomi" || b in setOf("xiaomi", "redmi", "poco") -> Brand.XIAOMI
            m == "honor" || b == "honor" -> Brand.HONOR // przed Huawei: starsze Honory mają producenta "HUAWEI"
            m == "huawei" || b == "huawei" -> Brand.HUAWEI
            m == "oneplus" || b == "oneplus" -> Brand.ONEPLUS
            m == "realme" || b == "realme" -> Brand.REALME
            m == "oppo" || b == "oppo" -> Brand.OPPO
            m == "vivo" || b == "vivo" || b == "iqoo" -> Brand.VIVO
            m == "samsung" -> Brand.SAMSUNG
            else -> Brand.OTHER
        }
    }

    /** null = czysty Android (np. Pixel) – nie ma dodatkowych ustawień, krok w kreatorze jest pomijany. */
    fun backgroundGuide(): BackgroundGuide? = when (brand) {
        Brand.XIAOMI -> BackgroundGuide(R.string.guide_xiaomi_title, R.string.guide_xiaomi_text, "xiaomi")
        Brand.HUAWEI -> BackgroundGuide(R.string.guide_huawei_title, R.string.guide_huawei_text, "huawei")
        // dontkillmyapp.com nie ma osobnej strony dla Honor – ustawienia są takie jak w Huawei.
        Brand.HONOR -> BackgroundGuide(R.string.guide_huawei_title, R.string.guide_huawei_text, "huawei")
        Brand.OPPO -> BackgroundGuide(R.string.guide_oppo_title, R.string.guide_oppo_text, "oppo")
        Brand.REALME -> BackgroundGuide(R.string.guide_oppo_title, R.string.guide_oppo_text, "realme")
        Brand.ONEPLUS -> BackgroundGuide(R.string.guide_oppo_title, R.string.guide_oppo_text, "oneplus")
        Brand.VIVO -> BackgroundGuide(R.string.guide_vivo_title, R.string.guide_vivo_text, "vivo")
        Brand.SAMSUNG -> BackgroundGuide(R.string.guide_samsung_title, R.string.guide_samsung_text, "samsung")
        Brand.OTHER -> null
    }

    fun notificationsEnabled(context: Context): Boolean =
        NotificationManagerCompat.from(context).areNotificationsEnabled()

    fun batteryUnrestricted(context: Context): Boolean =
        context.getSystemService(PowerManager::class.java)
            .isIgnoringBatteryOptimizations(context.packageName)

    fun exactAlarmsAllowed(context: Context): Boolean = AlarmScheduler.canScheduleExact(context)

    /** Android 12+: dokładne alarmy mogą wymagać zgody użytkownika (od Androida 14 domyślnie są wyłączone). */
    fun exactAlarmsNeedUserGrant(context: Context): Boolean =
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && !exactAlarmsAllowed(context)

    /**
     * Brakujące uprawnienia, które da się sprawdzić programowo (ustawień producenta, np. Autostartu, nie da się).
     * Dokładne alarmy liczą się tylko w trybie okresowym.
     */
    fun missingPermissions(context: Context, needExactAlarms: Boolean): List<Int> = buildList {
        if (!notificationsEnabled(context)) add(R.string.perm_notifications)
        if (!batteryUnrestricted(context)) add(R.string.perm_battery)
        if (needExactAlarms && !exactAlarmsAllowed(context)) add(R.string.perm_exact_alarms)
    }

    /** Ustawienia, których kreator nie poprawi – w karcie każde ma własny przycisk ([openFix]). */
    enum class SettingIssue(@StringRes val label: Int) {
        /** Kanał „Alerty cenowe” wyłączony w ustawieniach Androida – alerty byłyby niewidoczne. */
        ALERT_CHANNEL(R.string.perm_alert_channel),

        /** „Oszczędzanie danych” blokuje internet w tle – sprawdzenia bez stałego powiadomienia się nie udają. */
        BACKGROUND_DATA(R.string.perm_background_data),
    }

    /**
     * [needBackgroundData] – tryb okresowy bez stałego powiadomienia: tylko wtedy sprawdzenia działają
     * w tle (z usługą stałego powiadomienia aplikacja liczy się jako pierwszoplanowa i ma internet).
     */
    fun settingIssues(context: Context, needBackgroundData: Boolean): List<SettingIssue> = buildList {
        if (notificationsEnabled(context) && alertChannelBlocked(context)) add(SettingIssue.ALERT_CHANNEL)
        if (needBackgroundData && backgroundDataRestricted(context)) add(SettingIssue.BACKGROUND_DATA)
    }

    fun openFix(context: Context, issue: SettingIssue) = when (issue) {
        SettingIssue.ALERT_CHANNEL -> openChannelSettings(context, Notifications.CHANNEL_ALERT)
        SettingIssue.BACKGROUND_DATA -> openBackgroundDataSettings(context)
    }

    /** Kanał alertów wyłączony przez użytkownika (powiadomienia aplikacji mogą być przy tym włączone). */
    private fun alertChannelBlocked(context: Context): Boolean =
        context.getSystemService(NotificationManager::class.java)
            .getNotificationChannel(Notifications.CHANNEL_ALERT)?.importance == NotificationManager.IMPORTANCE_NONE

    /** Android „Oszczędzanie danych” włączone, a aplikacja nie ma „nieograniczonego użycia danych”. */
    private fun backgroundDataRestricted(context: Context): Boolean =
        context.getSystemService(ConnectivityManager::class.java).restrictBackgroundStatus ==
            ConnectivityManager.RESTRICT_BACKGROUND_STATUS_ENABLED

    fun openNotificationSettings(context: Context) {
        val intent = Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
        tryStart(context, intent) || tryStart(context, appDetailsIntent(context))
    }

    /**
     * Ustawienia kanału stałego powiadomienia – tu użytkownik może je zminimalizować albo wyciszyć
     * (aplikacja nie może sama obniżyć ważności powiadomienia usługi działającej w tle).
     */
    fun openStatusNotificationSettings(context: Context) = openChannelSettings(context, Notifications.CHANNEL_MONITOR)

    private fun openChannelSettings(context: Context, channelId: String) {
        Notifications.ensureChannels(context)
        val channel = Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            .putExtra(Settings.EXTRA_CHANNEL_ID, channelId)
        if (!tryStart(context, channel)) openNotificationSettings(context)
    }

    /** „Nieograniczone użycie danych” dla tej aplikacji (wyjątek od oszczędzania danych). */
    private fun openBackgroundDataSettings(context: Context) {
        val intent = Intent(Settings.ACTION_IGNORE_BACKGROUND_DATA_RESTRICTIONS_SETTINGS)
            .setData(Uri.parse("package:${context.packageName}"))
        tryStart(context, intent) || tryStart(context, appDetailsIntent(context))
    }

    /** Systemowe okno „Zezwolić na działanie w tle bez ograniczeń?” dla tej aplikacji. */
    @SuppressLint("BatteryLife")
    fun requestBatteryUnrestricted(context: Context) {
        val direct = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
            .setData(Uri.parse("package:${context.packageName}"))
        tryStart(context, direct) ||
            tryStart(context, Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) ||
            tryStart(context, appDetailsIntent(context))
    }

    /** Ekran „Alarmy i przypomnienia” dla tej aplikacji (Android 12+). */
    fun requestExactAlarms(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val intent = Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM)
                .setData(Uri.parse("package:${context.packageName}"))
            if (tryStart(context, intent)) return
        }
        tryStart(context, appDetailsIntent(context))
    }

    /** Ustawienia „Oszczędzanie baterii” aplikacji w MIUI / HyperOS (nieoficjalne). */
    fun openXiaomiBatterySettings(context: Context) {
        val miui = component("com.miui.powerkeeper", "com.miui.powerkeeper.ui.HiddenAppsConfigActivity")
            .putExtra("package_name", context.packageName)
            .putExtra("package_label", context.getString(R.string.app_name))
        tryStart(context, miui) || tryStart(context, appDetailsIntent(context))
    }

    /**
     * Ekran ustawień działania w tle właściwy dla marki (autostart, uruchamianie aplikacji itp.).
     * Ścieżki są nieoficjalne i różnią się między wersjami systemu – próbujemy kolejno,
     * a na końcu otwieramy ekran informacji o aplikacji.
     */
    fun openBackgroundSettings(context: Context) {
        (backgroundIntents(context) + appDetailsIntent(context)).firstOrNull { tryStart(context, it) }
    }

    /** Instrukcja krok po kroku dla marki telefonu na dontkillmyapp.com. */
    fun openDontKillMyApp(context: Context, slug: String) {
        tryStart(context, Intent(Intent.ACTION_VIEW, Uri.parse("https://dontkillmyapp.com/$slug")))
    }

    private fun backgroundIntents(context: Context): List<Intent> = when (brand) {
        Brand.XIAOMI -> listOf(
            component("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"),
            Intent("miui.intent.action.APP_PERM_EDITOR")
                .setClassName("com.miui.securitycenter", "com.miui.permcenter.permissions.PermissionsEditorActivity")
                .putExtra("extra_pkgname", context.packageName),
        )
        Brand.HONOR -> listOf(
            component("com.hihonor.systemmanager", "com.hihonor.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        ) + huaweiIntents()
        Brand.HUAWEI -> huaweiIntents()
        Brand.ONEPLUS -> listOf(
            component("com.oneplus.security", "com.oneplus.security.chainlaunch.view.ChainLaunchAppListActivity"),
        ) + colorOsIntents()
        Brand.OPPO, Brand.REALME -> colorOsIntents()
        Brand.VIVO -> listOf(
            component("com.vivo.permissionmanager", "com.vivo.permissionmanager.activity.BgStartUpManagerActivity"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.BgStartUpManager"),
            component("com.iqoo.secure", "com.iqoo.secure.ui.phoneoptimize.AddWhiteListActivity"),
        )
        Brand.SAMSUNG -> listOf(
            component("com.samsung.android.lool", "com.samsung.android.sm.battery.ui.BatteryActivity"),
            component("com.samsung.android.lool", "com.samsung.android.sm.ui.battery.BatteryActivity"),
        )
        Brand.OTHER -> emptyList()
    }

    private fun huaweiIntents() = listOf(
        component("com.huawei.systemmanager", "com.huawei.systemmanager.startupmgr.ui.StartupNormalAppListActivity"),
        component("com.huawei.systemmanager", "com.huawei.systemmanager.appcontrol.activity.StartupAppControlActivity"),
        component("com.huawei.systemmanager", "com.huawei.systemmanager.optimize.process.ProtectActivity"),
    )

    /** ColorOS: Oppo, Realme i nowsze OnePlus. */
    private fun colorOsIntents() = listOf(
        component("com.coloros.safecenter", "com.coloros.safecenter.startupapp.StartupAppListActivity"),
        component("com.coloros.safecenter", "com.coloros.safecenter.permission.startup.StartupAppListActivity"),
        component("com.oppo.safe", "com.oppo.safe.permission.startup.StartupAppListActivity"),
    )

    private fun component(pkg: String, cls: String): Intent = Intent().setComponent(ComponentName(pkg, cls))

    private fun appDetailsIntent(context: Context) =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS)
            .setData(Uri.parse("package:${context.packageName}"))

    private fun tryStart(context: Context, intent: Intent): Boolean = try {
        if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (e: Exception) {
        // ActivityNotFoundException lub SecurityException (ekran nie istnieje albo nie jest dostępny)
        false
    }
}
