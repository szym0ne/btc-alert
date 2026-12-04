package pl.btcalert

import android.app.UiModeManager
import android.content.Context
import android.content.res.Configuration
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance

/**
 * App appearance: system (as on the phone), light or dark.
 *
 * Android 12+: the mode is set in the system for this app (UiModeManager), so the window has
 * the right background from the start – no white flash. Android 8–11: the activity context is
 * wrapped with the chosen mode. In both cases Compose reads the result via isSystemInDarkTheme().
 */
object AppTheme {
    const val SYSTEM = "system"
    const val LIGHT = "light"
    const val DARK = "dark"

    fun current(context: Context): String = Prefs(context).themeMode

    fun set(context: Context, mode: String) {
        Prefs(context).themeMode = mode
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // The system recreates the activity in the new mode by itself.
            context.getSystemService(UiModeManager::class.java).setApplicationNightMode(
                when (mode) {
                    DARK -> UiModeManager.MODE_NIGHT_YES
                    LIGHT -> UiModeManager.MODE_NIGHT_NO
                    else -> UiModeManager.MODE_NIGHT_AUTO
                }
            )
        }
    }

    /** Context with the chosen mode (on Android 12+ the system does this). */
    fun wrap(base: Context): Context {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) return base
        val mode = Prefs(base).themeMode
        if (mode != LIGHT && mode != DARK) return base
        val config = Configuration(base.resources.configuration)
        val night = if (mode == DARK) Configuration.UI_MODE_NIGHT_YES else Configuration.UI_MODE_NIGHT_NO
        config.uiMode = (config.uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or night
        return base.createConfigurationContext(config)
    }
}

/** App colors in light and dark mode. */
object AppColors {
    val Light = lightColorScheme(primary = Color(0xFFE07B00))
    val Dark = darkColorScheme(primary = Color(0xFFFFB870), onPrimary = Color(0xFF4A2800))

    @Composable
    fun isDark(): Boolean = MaterialTheme.colorScheme.surface.luminance() < 0.5f

    @Composable
    fun successContainer(): Color = if (isDark()) Color(0xFF1E3A22) else Color(0xFFDFF3E0)

    @Composable
    fun onSuccessContainer(): Color = if (isDark()) Color(0xFFA5D6A7) else Color(0xFF1B5E20)

    @Composable
    fun success(): Color = if (isDark()) Color(0xFF81C784) else Color(0xFF2E7D32)

    /** Color of the connection state dot. */
    @Composable
    fun status(state: ConnState): Color {
        val dark = isDark()
        return when (state) {
            ConnState.LIVE -> if (dark) Color(0xFF81C784) else Color(0xFF2E7D32)
            ConnState.CONNECTING, ConnState.RECONNECTING -> if (dark) Color(0xFFFFD54F) else Color(0xFFF9A825)
            ConnState.NO_NETWORK -> if (dark) Color(0xFFEF9A9A) else Color(0xFFC62828)
            ConnState.POLLING -> if (dark) Color(0xFF90CAF9) else Color(0xFF1565C0)
            ConnState.STOPPED -> Color(0xFF9E9E9E)
        }
    }
}

@Composable
fun BtcAlertTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = if (isSystemInDarkTheme()) AppColors.Dark else AppColors.Light,
        content = content,
    )
}
