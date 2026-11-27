package com.declic.app.ui

import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import com.declic.app.engine.MonitorService

sealed interface Screen {
    data object Home : Screen
    data class EditProfile(val id: String?) : Screen
    data class EditTask(val id: String?) : Screen
    data object Permissions : Screen
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        MonitorService.sync(this)
        setContent {
            DeclicTheme { DeclicRoot() }
        }
    }
}

@Composable
fun DeclicTheme(content: @Composable () -> Unit) {
    val dark = isSystemInDarkTheme()
    val ctx = LocalContext.current
    val scheme = when {
        Build.VERSION.SDK_INT >= 31 && dark -> dynamicDarkColorScheme(ctx)
        Build.VERSION.SDK_INT >= 31 -> dynamicLightColorScheme(ctx)
        dark -> darkColorScheme(primary = Color(0xFFA5B4FC))
        else -> lightColorScheme(primary = Color(0xFF4F46E5))
    }
    MaterialTheme(colorScheme = scheme, content = content)
}

@Composable
fun DeclicRoot() {
    var stack by remember { mutableStateOf(listOf<Screen>(Screen.Home)) }
    var homeTab by remember { mutableStateOf(0) }
    fun push(s: Screen) { stack = stack + s }
    fun pop() { if (stack.size > 1) stack = stack.dropLast(1) }

    BackHandler(enabled = stack.size > 1) { pop() }

    when (val screen = stack.last()) {
        Screen.Home -> HomeScreen(
            tab = homeTab,
            onTab = { homeTab = it },
            open = { push(it) },
        )
        is Screen.EditProfile -> ProfileEditorScreen(screen.id, onDone = { pop() }, onNewTask = { push(Screen.EditTask(null)) })
        is Screen.EditTask -> TaskEditorScreen(screen.id, onDone = { pop() })
        Screen.Permissions -> PermissionsScreen(onBack = { pop() })
    }
}
