package com.myfamily.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.myfamily.app.data.FamilyRepo
import com.myfamily.app.data.Prefs
import com.myfamily.app.ui.AppRoot
import com.myfamily.app.ui.MyFamilyTheme

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        vm.handleIntent(intent)
        setContent {
            MyFamilyTheme {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
                    AppRoot(vm)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.handleIntent(intent)
    }

    override fun onResume() {
        super.onResume()
        UiState.foreground = true
        if (FamilyRepo.signedIn && Prefs.memberId(this).isNotEmpty()) Perms.startService(this)
    }

    override fun onPause() {
        UiState.foreground = false
        super.onPause()
    }
}
