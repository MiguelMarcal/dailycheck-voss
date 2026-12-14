package app.dailycheck

import android.os.Bundle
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

/** Lives as long as the process: survives rotation, resets if Android kills the app. */
private object LockState {
    var unlocked by mutableStateOf(false)
    var backgroundSince = 0L
}

private const val RELOCK_AFTER_MS = 30_000L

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
                if (!data.settings.lockEnabled || LockState.unlocked) {
                    AppRoot()
                } else {
                    LockScreen(onUnlock = ::authenticate)
                }
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val since = LockState.backgroundSince
        if (since != 0L && System.currentTimeMillis() - since > RELOCK_AFTER_MS) LockState.unlocked = false
        LockState.backgroundSince = 0L
        if (Repo.data.value.settings.lockEnabled && !LockState.unlocked) authenticate()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations && !authenticating) {
            LockState.backgroundSince = System.currentTimeMillis()
        }
    }

    private fun authenticate() {
        if (authenticating || LockState.unlocked) return
        val allowed = BIOMETRIC_WEAK or DEVICE_CREDENTIAL
        if (BiometricManager.from(this).canAuthenticate(allowed) != BiometricManager.BIOMETRIC_SUCCESS) {
            // The phone has no screen lock at all, so there is nothing to verify against.
            Toast.makeText(this, "Set a screen lock on your phone to use the app lock", Toast.LENGTH_LONG).show()
            LockState.unlocked = true
            return
        }
        authenticating = true
        val prompt = BiometricPrompt(
            this,
            ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    authenticating = false
                    LockState.unlocked = true
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    authenticating = false // stay on the lock screen; user can tap Unlock
                }
            },
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("Unlock Daily Check")
                .setSubtitle("Fingerprint, face or phone PIN")
                .setAllowedAuthenticators(allowed)
                .build()
        )
    }
}
