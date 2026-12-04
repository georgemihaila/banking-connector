package com.example.moneymatterconnector.ui.lock

import android.content.Context
import android.content.ContextWrapper
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_STRONG
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

private const val AUTHENTICATORS = BIOMETRIC_STRONG or BIOMETRIC_WEAK

/** True when a fingerprint or face can be used right now: the hardware is there and something is enrolled. */
fun biometricsAvailable(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

/** The activity behind a Compose context. The app's activity is a [FragmentActivity], which the biometric prompt needs. */
fun Context.findFragmentActivity(): FragmentActivity =
    generateSequence(this) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<FragmentActivity>()
        .firstOrNull() ?: error("The app lock needs a FragmentActivity")

/**
 * Shows the system fingerprint prompt, with [negativeText] as the button that falls back to the PIN.
 * [onSuccess] runs on a match. [onFallback] runs when the user taps the button or cancels, so the PIN can be shown.
 * [onError] gets the system's message for a failure the user should see, such as a lockout.
 */
fun FragmentActivity.showBiometricPrompt(
    title: String,
    negativeText: String,
    onSuccess: () -> Unit,
    onFallback: () -> Unit,
    onError: (String) -> Unit,
) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            when (errorCode) {
                BiometricPrompt.ERROR_NEGATIVE_BUTTON, BiometricPrompt.ERROR_USER_CANCELED, BiometricPrompt.ERROR_CANCELED -> onFallback()
                else -> {
                    onError(errString.toString())
                    onFallback()
                }
            }
        }
    }
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(title)
        .setAllowedAuthenticators(AUTHENTICATORS)
        .setNegativeButtonText(negativeText)
        .build()
    BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(info)
}
