package com.dotlauncher.app.util

import android.content.Context
import android.os.Build
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.dotlauncher.app.data.LauncherPrefs
import java.security.MessageDigest
import java.security.SecureRandom

object BiometricVaultHelper {
    fun authenticate(activity: FragmentActivity, prefs: LauncherPrefs, onSuccess: () -> Unit, onPinFallback: () -> Unit) {
        val strongBiometric = BiometricManager.Authenticators.BIOMETRIC_STRONG
        val authenticators = if (Build.VERSION.SDK_INT >= 30) {
            strongBiometric or BiometricManager.Authenticators.DEVICE_CREDENTIAL
        } else {
            strongBiometric
        }
        val manager = BiometricManager.from(activity)
        if (manager.canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS) {
            val prompt = BiometricPrompt(activity, ContextCompat.getMainExecutor(activity),
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) = onSuccess()
                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                        if (errorCode == BiometricPrompt.ERROR_NO_BIOMETRICS ||
                            errorCode == BiometricPrompt.ERROR_HW_NOT_PRESENT ||
                            errorCode == BiometricPrompt.ERROR_NO_DEVICE_CREDENTIAL) onPinFallback()
                    }
                })
            val promptInfo = BiometricPrompt.PromptInfo.Builder().setTitle("Unlock hidden apps")
            if (Build.VERSION.SDK_INT >= 30) {
                promptInfo.setAllowedAuthenticators(authenticators)
            } else if (Build.VERSION.SDK_INT >= 29) {
                @Suppress("DEPRECATION")
                promptInfo.setDeviceCredentialAllowed(true)
            } else {
                promptInfo.setAllowedAuthenticators(strongBiometric)
            }
            val info = promptInfo.build()
            prompt.authenticate(info)
        } else {
            onPinFallback()
        }
    }

    fun verifyOrCreatePin(context: Context, prefs: LauncherPrefs, pin: String): Boolean {
        if (!pin.matches(Regex("\\d{4}"))) return false
        if (prefs.pinHash == null) {
            val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
            prefs.pinSalt = salt.joinToString("") { "%02x".format(it) }
            prefs.pinHash = hash(pin, salt)
            return true
        }
        val salt = prefs.pinSalt?.hexToBytes() ?: return false
        return MessageDigest.isEqual(prefs.pinHash!!.toByteArray(), hash(pin, salt).toByteArray())
    }

    private fun hash(pin: String, salt: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(salt + pin.toByteArray()).joinToString("") { "%02x".format(it) }

    private fun String.hexToBytes(): ByteArray = chunked(2).map { it.toInt(16).toByte() }.toByteArray()
}
