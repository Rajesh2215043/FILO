package com.filo.filemanager.ui

import com.filo.filemanager.R
import androidx.compose.ui.res.stringResource
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

tailrec fun Context.findFragmentActivity(): FragmentActivity? = when (this) {
    is FragmentActivity -> this
    is ContextWrapper -> baseContext.findFragmentActivity()
    else -> null
}

enum class BiometricAvailability {
    READY,
    NOT_ENROLLED,
    UNAVAILABLE
}

fun checkBiometricAvailability(context: Context): BiometricAvailability {
    val bm = BiometricManager.from(context)
    return when (bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.BIOMETRIC_WEAK)) {
        BiometricManager.BIOMETRIC_SUCCESS -> BiometricAvailability.READY
        BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> BiometricAvailability.NOT_ENROLLED
        else -> BiometricAvailability.UNAVAILABLE
    }
}

fun canAuthenticateDeviceCredential(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return false
    val bm = BiometricManager.from(context)
    return bm.canAuthenticate(BiometricManager.Authenticators.DEVICE_CREDENTIAL) == BiometricManager.BIOMETRIC_SUCCESS
}

/**
 * Triggers Android's BiometricPrompt safely across API 26–36 and Class 2/Class 3 sensors.
 * Uses BIOMETRIC_STRONG | BIOMETRIC_WEAK + negative button (R.string.bio_use_password), which works reliably
 * across all Android versions and fingerprint hardware without IllegalArgumentException.
 * Falls back to DEVICE_CREDENTIAL on API 30+ if no fingerprint is enrolled but screen lock is set.
 * Returns the active BiometricPrompt so callers can cancel if needed, or null if unsupported.
 */
fun launchBiometricPrompt(
    activity: FragmentActivity,
    title: String,
    subtitle: String,
    onSuccess: () -> Unit,
    onFallbackToPassword: (errorMessage: String?) -> Unit
): BiometricPrompt? {
    val availability = checkBiometricAvailability(activity)
    val useDeviceCredentialOnly = availability != BiometricAvailability.READY && canAuthenticateDeviceCredential(activity)

    if (availability != BiometricAvailability.READY && !useDeviceCredentialOnly) {
        val msg = when (availability) {
            BiometricAvailability.NOT_ENROLLED -> activity.getString(R.string.bio_not_enrolled)
            else -> null
        }
        onFallbackToPassword(msg)
        return null
    }

    var failures = 0
    var activePrompt: BiometricPrompt? = null
    val executor = ContextCompat.getMainExecutor(activity)

    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            super.onAuthenticationSucceeded(result)
            onSuccess()
        }

        override fun onAuthenticationFailed() {
            super.onAuthenticationFailed()
            failures++
            if (failures >= 4) {
                try {
                    activePrompt?.cancelAuthentication()
                } catch (_: Exception) {}
                onFallbackToPassword("Fingerprint not recognized. Enter your password.")
            }
        }

        override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
            super.onAuthenticationError(errorCode, errString)
            val msg = when (errorCode) {
                BiometricPrompt.ERROR_NEGATIVE_BUTTON,
                BiometricPrompt.ERROR_USER_CANCELED,
                BiometricPrompt.ERROR_CANCELED -> null
                else -> errString.toString()
            }
            onFallbackToPassword(msg)
        }
    }

    return try {
        val prompt = BiometricPrompt(activity, executor, callback)
        activePrompt = prompt

        val builder = BiometricPrompt.PromptInfo.Builder()
            .setTitle(title)
            .setSubtitle(subtitle)

        if (useDeviceCredentialOnly && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            builder.setAllowedAuthenticators(BiometricManager.Authenticators.DEVICE_CREDENTIAL)
        } else {
            builder
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_STRONG or
                        BiometricManager.Authenticators.BIOMETRIC_WEAK
                )
                .setNegativeButtonText(activity.getString(R.string.bio_use_password))
        }

        prompt.authenticate(builder.build())
        prompt
    } catch (e: Exception) {
        onFallbackToPassword(e.message)
        null
    }
}
