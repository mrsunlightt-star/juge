package com.juge.app.ui

import android.graphics.Color
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import com.juge.app.ui.theme.LocalAppDarkTheme

/**
 * 全屏 Dialog 的状态栏 / 导航栏图标明暗跟随应用主题。
 *
 * Compose 的 Dialog 是独立 Window，不会继承 `MainActivity.applySettledTheme` 给
 * Activity 窗口设置的 `isAppearanceLightStatusBars` / `isAppearanceLightNavigationBars`：
 * Activity 用的是浅色（深色图标）系统栏，而 Dialog 窗口仍是默认的深色底 + 白色图标。
 * 全屏 Dialog 又用 `decorFitsSystemWindows = false` 把页面底色画到了状态栏下面，
 * 日间暖纸底（#F6F1E5）上白色状态栏图标几乎看不见。
 *
 * 这里在 Dialog 自己的窗口上补同样的外观配置，并把状态栏底色置为透明，让页面底色
 * 透到状态栏后面（Activity 的 `enableEdgeToEdge()` 只管 Activity 窗口，管不到
 * Compose Dialog 的独立窗口；低版本不设置的话状态栏会盖一层主题默认的灰底，与页面底色割裂）。
 * 关闭 Dialog 后系统会自动回落到 Activity 窗口的配置，不需要手动恢复。
 */
@Composable
internal fun DialogSystemBarsFollowTheme() {
    val view = LocalView.current
    val darkTheme = LocalAppDarkTheme.current
    LaunchedEffect(view, darkTheme) {
        // Dialog 内容的 LocalView 挂在 Compose 的 DialogLayout 下，它实现了 DialogWindowProvider
        val window = (view.parent as? DialogWindowProvider)?.window ?: return@LaunchedEffect
        @Suppress("DEPRECATION")
        window.statusBarColor = Color.TRANSPARENT
        WindowCompat.getInsetsController(window, window.decorView).apply {
            isAppearanceLightStatusBars = !darkTheme
            isAppearanceLightNavigationBars = !darkTheme
        }
    }
}
