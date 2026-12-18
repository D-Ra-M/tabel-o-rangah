package ru.dram.tabel.nativeapp.security

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.fragment.app.FragmentActivity
import java.security.GeneralSecurityException

private const val CHALLENGE_LENGTH = 16
private const val STRONG = BiometricManager.Authenticators.BIOMETRIC_STRONG

internal fun FragmentActivity.hasBiometry(): Boolean =
    BiometricManager.from(this).canAuthenticate(STRONG) == BiometricManager.BIOMETRIC_SUCCESS

internal fun FragmentActivity.authenticate(alias: String, finish: (Boolean) -> Unit) {
    val cipher = try {
        DeviceKeys(alias).encryption()
    } catch (_: GeneralSecurityException) {
        return finish(false)
    } catch (_: IllegalStateException) {
        return finish(false)
    }
    val prompt = BiometricPrompt(
        this,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) = finish(false)

            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                val authorized = result.cryptoObject?.cipher
                val accepted = try {
                    authorized === cipher && cipher.doFinal(randomBytes(CHALLENGE_LENGTH)).isNotEmpty()
                } catch (_: GeneralSecurityException) {
                    false
                }
                finish(accepted)
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("Открыть учебную папку")
        .setAllowedAuthenticators(STRONG)
        .setNegativeButtonText("Отмена")
        .build()
    prompt.authenticate(info, BiometricPrompt.CryptoObject(cipher))
}
