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

    /** Zwiększany przy każdym onResume – ekrany odświeżają wtedy status uprawnień. */
    private var resumeTick by mutableIntStateOf(0)

    private val notifPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            resumeTick++
            if (!granted) {
                Toast.makeText(this, R.string.toast_notifications_denied, Toast.LENGTH_LONG).show()
            }
        }

    override fun attachBaseContext(newBase: Context) {
        // Język i tryb jasny/ciemny wybrane w aplikacji (na nowszych Androidach robi to system).
        super.attachBaseContext(AppTheme.wrap(AppLanguage.wrap(newBase)))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        // Pasek stanu przezroczysty, ikony jasne albo ciemne zależnie od trybu.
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
     * Pokazuje systemowe okno zgody. Jeśli użytkownik już wcześniej odmówił
     * (system nie pokaże okna ponownie), otwiera ustawienia powiadomień aplikacji.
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
        // Usługa trybu na żywo startuje od nowa, żeby powiadomienie też zmieniło język.
        MonitorController.restart(applicationContext)
        // Android 13+ odtwarza aktywność sam; na starszych robimy to ręcznie.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) recreate()
    }

    private fun changeTheme(mode: String) {
        if (mode == AppTheme.current(this)) return
        AppTheme.set(this, mode)
        // Android 12+ odtwarza aktywność sam; na starszych robimy to ręcznie.
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) recreate()
    }
}
