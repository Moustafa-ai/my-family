package com.myfamily.app

import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.biometric.BiometricPrompt
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs
import com.myfamily.app.ui.AppRoot
import com.myfamily.app.ui.CrashDialog
import com.myfamily.app.ui.LockScreen
import com.myfamily.app.ui.MyFamilyTheme

class MainActivity : FragmentActivity() {
    private val vm: AppViewModel by viewModels()
    private val locked = mutableStateOf(false)
    private var leftAt = 0L
    private var prompting = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        locked.value = savedInstanceState?.getBoolean("locked") ?: Prefs.lockEnabled(this)
        vm.handleIntent(intent)
        setContent {
            MyFamilyTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    if (locked.value) LockScreen(onUnlock = { promptAuth() }) else AppRoot(vm)
                    var crash by remember { mutableStateOf(CrashReporter.lastCrash(this@MainActivity)) }
                    val c = crash
                    if (c != null) {
                        CrashDialog(this@MainActivity, c, onDismiss = { crash = null })
                    }
                }
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean("locked", locked.value)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.handleIntent(intent)
    }

    override fun onStart() {
        super.onStart()
        // نقفل التطبيق لو كان في الخلفية أكتر من 30 ثانية
        if (Prefs.lockEnabled(this) && !locked.value && leftAt > 0 &&
            SystemClock.elapsedRealtime() - leftAt > 30_000L
        ) locked.value = true
    }

    override fun onResume() {
        super.onResume()
        UiState.foreground = true
        if (FamilyRepo.signedIn && Prefs.memberId(this).isNotEmpty()) Perms.startService(this)
        CallManager.resetAudioIfIdle(this)
        if (locked.value) promptAuth()
    }

    override fun onPause() {
        UiState.foreground = false
        super.onPause()
    }

    override fun onStop() {
        leftAt = SystemClock.elapsedRealtime()
        super.onStop()
    }

    private fun promptAuth() {
        if (prompting) return
        if (!AppLock.available(this)) { locked.value = false; return }
        prompting = true
        val prompt = BiometricPrompt(
            this, ContextCompat.getMainExecutor(this),
            object : BiometricPrompt.AuthenticationCallback() {
                override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                    prompting = false
                    locked.value = false
                }

                override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                    prompting = false
                }
            }
        )
        prompt.authenticate(
            BiometricPrompt.PromptInfo.Builder()
                .setTitle("My Family 💜")
                .setSubtitle("افتح بالبصمة أو بـ PIN الموبايل")
                .setAllowedAuthenticators(AppLock.AUTH)
                .build()
        )
    }
}
