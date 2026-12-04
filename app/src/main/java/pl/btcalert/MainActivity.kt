package pl.btcalert

import android.Manifest
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier

class MainActivity : ComponentActivity() {

    /** Incremented on every onResume – screens refresh the permission status then. */
    private var resumeTick by mutableIntStateOf(0)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            resumeTick++
            if (!granted) {
                Toast.makeText(this, R.string.toast_notifications_denied, Toast.LENGTH_LONG).show()
            }
        }

    override fun attachBaseContext(newBase: Context) {
        // Language and light/dark mode chosen in the app (newer Android versions do it themselves).
        super.attachBaseContext(AppTheme.wrap(AppLanguage.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Transparent status bar, light or dark icons depending on the mode.
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        val prefs = Prefs(this)
        PriceState.restore(this)
        setContent {
            var showOnboarding by rememberSaveable { mutableStateOf(!prefs.onboardingDone) }
            BtcAlertTheme {
                Surface(Modifier.fillMaxSize()) {
                    if (showOnboarding) {
                        OnboardingScreen(
                            resumeTick = resumeTick,
                            currentLanguage = AppLanguage.current(this@MainActivity),
                            onLanguageChange = ::changeLanguage,
                            onRequestNotifications = ::requestNotifications,
                            onFinish = {
                                prefs.onboardingDone = true
                                showOnboarding = false
                            },
                        )
                    } else {
                        MainScreen(
                            prefs = prefs,
                            resumeTick = resumeTick,
                            currentLanguage = AppLanguage.current(this@MainActivity),
                            onLanguageChange = ::changeLanguage,
                            currentTheme = AppTheme.current(this@MainActivity),
                            onThemeChange = ::changeTheme,
                            onOpenWizard = { showOnboarding = true },
                        )
                    }
                }
            }
        }
    }

    override fun onResume() {
        super.onResume()
        resumeTick++
        MonitorController.ensureRunning(this)
    }

    /**
     * Shows the system permission dialog. If the user has already refused
     * (the system will not show it again), opens the app's notification settings.
     */
    private fun requestNotifications() {
        val prefs = Prefs(this)
        val canShowDialog = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            (!prefs.notifPermissionAsked ||
                shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS))
        if (canShowDialog) {
            prefs.notifPermissionAsked = true
            notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            PermissionHelper.openNotificationSettings(this)
        }
    }

    private fun changeLanguage(tag: String) {
        if (tag == AppLanguage.current(this)) return
        AppLanguage.set(this, tag)
        // The real-time service restarts so that the notification changes language too.
        MonitorController.restart(applicationContext)
        // Android 13+ recreates the activity itself; on older versions we do it.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recreate()
    }

    private fun changeTheme(mode: String) {
        if (mode == AppTheme.current(this)) return
        AppTheme.set(this, mode)
        // Android 12+ recreates the activity itself; on older versions we do it.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) recreate()
    }
}
