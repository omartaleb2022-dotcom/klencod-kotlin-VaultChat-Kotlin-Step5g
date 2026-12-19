package com.vaultchat.app.bridge

import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.vaultchat.app.MainActivity
import com.vaultchat.app.R

/**
 * بديل WebAuthn داخل WebView: قفل البصمة بالتطبيق (lkFpEnroll/lkFpAsk) يستعمل
 * navigator.credentials، فنحوّله لنافذة بصمة النظام الأصلية.
 */
class Biometrics(private val act: MainActivity) {

    fun available(): Boolean =
        BiometricManager.from(act).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    /** يجب استدعاؤها من الخيط الرئيسي */
    fun authenticate(jsId: String) {
        val id = jsId.filter { it.isLetterOrDigit() }.take(40)
        val prompt = BiometricPrompt(act, ContextCompat.getMainExecutor(act), object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                act.runJs("window.__vnBio&&window.__vnBio('$id',true,'')")
            }
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                act.runJs("window.__vnBio&&window.__vnBio('$id',false,'NotAllowedError')")
            }
        })
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(act.getString(R.string.bio_title))
            .setNegativeButtonText(act.getString(R.string.bio_cancel))
            .setAllowedAuthenticators(BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }
}
