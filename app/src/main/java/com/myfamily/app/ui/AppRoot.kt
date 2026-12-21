package com.myfamily.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myfamily.app.AppViewModel
import com.myfamily.app.Screen
import com.myfamily.app.data.Member

@Composable
fun AppRoot(vm: AppViewModel) {
    val authed by vm.authed.collectAsState()
    val loaded by vm.membersLoaded.collectAsState()
    val members by vm.members.collectAsState()
    val myId by vm.myId.collectAsState()
    val me = members.firstOrNull { it.id == myId }

    Box(Modifier.fillMaxSize().background(Bg)) {
        when {
            !authed -> SetupScreen(vm)
            !loaded -> LoadingScreen()
            me == null -> PickMemberScreen(vm)
            else -> Shell(vm, me)
        }
    }
}

@Composable
fun LoadingScreen() {
    Column(
        Modifier.fillMaxSize().background(HeaderBrush),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text("💜", fontSize = 64.sp)
        Spacer(Modifier.height(12.dp))
        Text("My Family", color = Color.White, fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
        Spacer(Modifier.height(20.dp))
        CircularProgressIndicator(color = Color.White)
        Spacer(Modifier.height(12.dp))
        Text("بنوصل بالعيلة…", color = Color.White.copy(alpha = 0.9f))
    }
}

@Composable
private fun Shell(vm: AppViewModel, me: Member) {
    val screenState by vm.screen.collectAsState()
    val permsDone by vm.permsDone.collectAsState()
    val cur: Screen = if (!permsDone) Screen.Permissions else screenState

    BackHandler(enabled = cur != Screen.Home) {
        if (permsDone) vm.screen.value = Screen.Home
    }

    val isTab = cur is Screen.Home || cur is Screen.Chat || cur is Screen.Places || cur is Screen.Settings
    Scaffold(
        containerColor = Bg,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            if (cur !is Screen.Home) {
                val title = when (cur) {
                    is Screen.Chat -> "💬 الشات"
                    is Screen.Places -> "🗺️ الخريطة"
                    is Screen.Settings -> "⚙️ الإعدادات"
                    else -> "🔐 الصلاحيات"
                }
                TopBar(title, onBack = if (permsDone) ({ vm.screen.value = Screen.Home }) else null)
            }
        },
        bottomBar = {
            if (me.isParent && isTab) ParentNav(cur) { vm.screen.value = it }
        },
    ) { pad ->
        Box(Modifier.padding(pad).consumeWindowInsets(pad).fillMaxSize()) {
            when (cur) {
                Screen.Home -> if (me.isParent) ParentHome(vm, me) else ChildHome(vm, me)
                is Screen.Chat -> ChatScreen(vm, me, cur.to)
                is Screen.Places -> MapScreen(vm, me, cur.focus)
                Screen.Settings -> SettingsScreen(vm, me)
                Screen.Permissions -> PermissionsScreen(vm)
            }
        }
    }
}

@Composable
private fun TopBar(title: String, onBack: (() -> Unit)?) {
    Row(
        Modifier
            .fillMaxWidth()
            .background(HeaderBrush)
            .statusBarsPadding()
            .padding(horizontal = 8.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "رجوع", tint = Color.White)
            }
        } else Spacer(Modifier.width(12.dp))
        Text(title, color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.ExtraBold)
    }
}

@Composable
private fun ParentNav(cur: Screen, go: (Screen) -> Unit) {
    NavigationBar(containerColor = Color.White) {
        val items = listOf(
            Triple("🏠", "الرئيسية", Screen.Home as Screen),
            Triple("💬", "الشات", Screen.Chat("all") as Screen),
            Triple("🗺️", "الخريطة", Screen.Places(null) as Screen),
            Triple("⚙️", "الإعدادات", Screen.Settings as Screen),
        )
        items.forEach { (emoji, label, target) ->
            val selected = when (target) {
                is Screen.Chat -> cur is Screen.Chat
                is Screen.Places -> cur is Screen.Places
                else -> cur == target
            }
            NavigationBarItem(
                selected = selected,
                onClick = { go(target) },
                icon = { Text(emoji, fontSize = 22.sp) },
                label = { Text(label, fontSize = 12.sp, fontWeight = FontWeight.Bold) },
                colors = NavigationBarItemDefaults.colors(
                    indicatorColor = Color(0xFFE6E0FF),
                    selectedTextColor = Violet,
                    unselectedTextColor = Soft,
                ),
            )
        }
    }
}
