package com.arc.launcher.system

import android.app.Activity
import android.app.KeyguardManager
import android.content.Intent
import android.os.Build
import androidx.activity.result.ActivityResultLauncher
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Confirms the user's identity before opening or unlocking a locked app. */
interface AppAuthenticator {
    /** False when the phone has no screen lock, so there is nothing to check against. */
    fun isAvailable(): Boolean
    fun authenticate(title: String, onSuccess: () -> Unit)
}

/**
 * Android 10+: androidx BiometricPrompt (fingerprint/face, with PIN/pattern/password fallback).
 * Android 8–9: the system "confirm your PIN/pattern" screen from KeyguardManager — androidx's
 * fingerprint dialog on those versions needs an AppCompat theme, which a launcher doesn't use.
 * Must be created during the activity's onCreate (it registers an activity-result launcher).
 */
class SystemAppAuthenticator(private val activity: FragmentActivity) : AppAuthenticator {
    private val keyguard = activity.getSystemService(KeyguardManager::class.java)
    private var pending: (() -> Unit)? = null

    private val confirmCredential: ActivityResultLauncher<Intent> =
        activity.registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            val done = pending
            pending = null
            if (result.resultCode == Activity.RESULT_OK) done?.invoke()
        }

    private val prompt: BiometricPrompt? = if (useBiometricPrompt) {
        BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val done = pending
                pending = null
                done?.invoke()
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) { pending = null }
        })
    } else null

    override fun isAvailable(): Boolean {
        if (keyguard?.isDeviceSecure == true) return true
        return useBiometricPrompt &&
            BiometricManager.from(activity).canAuthenticate(BIOMETRIC_WEAK or DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
    }

    override fun authenticate(title: String, onSuccess: () -> Unit) {
        pending = onSuccess
        if (prompt != null) {
            val info = BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle("Arc app lock")
                .setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
                .build()
            prompt.authenticate(info)
        } else {
            @Suppress("DEPRECATION")
            val intent = keyguard?.createConfirmDeviceCredentialIntent(title, "Arc app lock")
            if (intent == null) { pending = null; return }
            confirmCredential.launch(intent)
        }
    }

    private companion object {
        val useBiometricPrompt get() = Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
    }
}
