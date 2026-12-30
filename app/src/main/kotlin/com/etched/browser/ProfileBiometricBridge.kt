// Copyright 2026 Etched Browser
// SPDX-License-Identifier: GPL-3.0-only
// Adapted from Tara Browser (https://github.com/Kjell6/Tara-Browser), GPL-3.0

package com.etched.browser

import android.content.Context
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import androidx.activity.ComponentActivity
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Platform biometric / device-credential prompt bridge (API 31+, zero external biometric dep).
 */
internal class ProfileBiometricBridge {
    @Volatile
    private var pageCancellationSignal: CancellationSignal? = null

    fun isAvailable(context: Context): Boolean {
        val manager = context.getSystemService(BiometricManager::class.java) ?: return false
        return manager.canAuthenticate(AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    }

    fun cancelPagePrompt() {
        val signal = pageCancellationSignal
        pageCancellationSignal = null
        signal?.cancel()
    }

    fun authenticate(
        activity: ComponentActivity,
        title: String,
        isPagePrompt: Boolean,
        onResult: (succeeded: Boolean, errorMessage: String?) -> Unit,
    ) {
        val signal = CancellationSignal()
        if (isPagePrompt) {
            pageCancellationSignal?.cancel()
            pageCancellationSignal = signal
        }
        val finished = AtomicBoolean(false)
        fun complete(ok: Boolean, errorMessage: String?) {
            if (isPagePrompt && pageCancellationSignal === signal) {
                pageCancellationSignal = null
            }
            if (finished.compareAndSet(false, true)) {
                onResult(ok, errorMessage)
            }
        }
        runCatching {
            val prompt = BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setAllowedAuthenticators(AUTHENTICATORS)
                .build()
            prompt.authenticate(
                signal,
                activity.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        complete(true, null)
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        val quietCancel = errorCode == BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED ||
                            errorCode == BiometricPrompt.BIOMETRIC_ERROR_CANCELED
                        val message = if (quietCancel) {
                            null
                        } else {
                            errString?.toString()?.trim()?.takeIf { it.isNotEmpty() }
                                ?: "Authentication failed. Try again."
                        }
                        complete(false, message)
                    }
                },
            )
        }.onFailure {
            complete(false, "Couldn't open unlock prompt. Try again.")
        }
    }

    companion object {
        private const val AUTHENTICATORS =
            BiometricManager.Authenticators.BIOMETRIC_WEAK or
                BiometricManager.Authenticators.DEVICE_CREDENTIAL
    }
}
