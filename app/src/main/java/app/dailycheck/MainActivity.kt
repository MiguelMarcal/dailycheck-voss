package app.dailycheck

import android.os.Bundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.dailycheck.ui.AppRoot
import app.dailycheck.ui.DailyCheckTheme
import app.dailycheck.ui.LockScreen
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

/** Lives as long as the process: survives rotation, resets if Android kills the app. */
object AppLock {
    var unlocked by mutableStateOf(false)
    private var backgroundSince: Long? = null
    private var relockAfter = 30.seconds

    /** Call before opening the file picker: locking while the user looks for a file would drop the one they pick. */
    fun allowTimeToPickFile() {
        relockAfter = 5.minutes
    }

    fun onBackground() {
        backgroundSince = SystemClock.elapsedRealtime()
    }

    fun onForeground() {
        val away = backgroundSince?.let { (SystemClock.elapsedRealtime() - it).milliseconds }
        if (away != null && away > relockAfter) unlocked = false
        backgroundSince = null
        relockAfter = 30.seconds
    }
}

class MainActivity : FragmentActivity() {
    private var authenticating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        Repo.init(this)
        // Hide content from the recent-apps preview and block screenshots.
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        enableEdgeToEdge()
        setContent {
            DailyCheckTheme {
                val data by Repo.data.collectAsStateWithLifecycle()
                if (!data.settings.lockEnabled || AppLock.unlocked) {
                    AppRoot()
                } else {
                    LockScreen(onUnlock = ::authenticate)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        Reminders.sync(this)
        AppLock.onForeground()
        if (Repo.data.value.settings.lockEnabled && !AppLock.unlocked) authenticate()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !authenticating) AppLock.onBackground()
    }

    private fun authenticate() {
        if (authenticating || AppLock.unlocked) return
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            // The phone has no screen lock at all, so there is nothing to verify against.
            Toast.makeText(this, "Set a screen lock on your phone to use the app lock", Toast.LENGTH_LONG).show()
            AppLock.unlocked = true
            return
        }
        authenticating = true
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    authenticating = false
                    AppLock.unlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    authenticating = false // stay on the lock screen; user can tap Unlock
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock DailyCheck")
                .setSubtitle("Fingerprint, face or phone PIN")
                .setAllowedAuthenticators(allowed)
                .build()
        )
    }
}
