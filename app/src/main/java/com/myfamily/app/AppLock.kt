package com.myfamily.app

import android.content.Context
import androidx.biometric.BiometricManager

object AppLock {
    /** بصمة/وجه، أو PIN/نمط الموبايل نفسه. */
    const val AUTH = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

    fun available(c: Context): Boolean =
        BiometricManager.from(c).canAuthenticate(AUTH) == BiometricManager.BIOMETRIC_SUCCESS
}
