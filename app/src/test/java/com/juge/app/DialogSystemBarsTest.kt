package com.juge.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.adjust.StyleLibraryScreen
import com.juge.app.ui.library.AllQuotesScreen
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/**
 * 全屏 Dialog 的系统栏图标明暗回归。
 *
 * Compose 的 Dialog 是独立 Window：它不会继承 MainActivity 给 Activity 窗口设置的
 * `isAppearanceLightStatusBars`。此前「全部风格」「全部金句」两页在日间主题下
 * 状态栏图标停在默认白色，压在暖纸底 #F6F1E5 上几乎不可见。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DialogSystemBarsTest {

    @get:Rule
    val compose = createComposeRule()

    private val category = Category(id = 1L, name = "诗歌", sortOrder = 0)
    private val reminder = Reminder(
        id = 11L,
        content = "你站在桥上看风景",
        categoryId = category.id,
        createdAt = 100L,
        sortOrder = 0,
    )

    private fun setFullscreenDialog(
        darkTheme: Boolean,
        content: @androidx.compose.runtime.Composable () -> Unit,
    ) {
        compose.setContent {
            MyApplicationTheme(darkTheme = darkTheme) {
                Dialog(
                    onDismissRequest = {},
                    properties = DialogProperties(
                        usePlatformDefaultWidth = false,
                        decorFitsSystemWindows = false,
                    ),
                ) {
                    content()
                }
            }
        }
        compose.waitForIdle()
    }

    private fun assertDialogSystemBars(darkTheme: Boolean) {
        val window = ShadowDialog.getLatestDialog().window
            ?: error("全屏 Dialog 应该已经创建窗口")
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        // 浅色主题要深色图标（isAppearanceLight* = true），深色主题保持浅色图标
        assertEquals(!darkTheme, controller.isAppearanceLightStatusBars)
        assertEquals(!darkTheme, controller.isAppearanceLightNavigationBars)
    }

    @Test
    fun `全部风格页 日间主题状态栏使用深色图标`() {
        setFullscreenDialog(darkTheme = false) {
            StyleLibraryScreen(
                selectedStyle = WidgetStyle.DEFAULT,
                onApply = {},
                onDismiss = {},
            )
        }
        assertDialogSystemBars(darkTheme = false)
    }

    @Test
    fun `全部风格页 夜间主题状态栏保持浅色图标`() {
        setFullscreenDialog(darkTheme = true) {
            StyleLibraryScreen(
                selectedStyle = WidgetStyle.DEFAULT,
                onApply = {},
                onDismiss = {},
            )
        }
        assertDialogSystemBars(darkTheme = true)
    }

    @Test
    fun `全部金句页 日间主题状态栏使用深色图标`() {
        setFullscreenDialog(darkTheme = false) {
            AllQuotesScreen(
                reminders = listOf(reminder),
                categories = listOf(category),
                onPick = {},
                onRenameCategory = {},
                onDeleteCategory = {},
                onDismiss = {},
            )
        }
        assertDialogSystemBars(darkTheme = false)
    }

    @Test
    fun `全部金句页 夜间主题状态栏保持浅色图标`() {
        setFullscreenDialog(darkTheme = true) {
            AllQuotesScreen(
                reminders = listOf(reminder),
                categories = listOf(category),
                onPick = {},
                onRenameCategory = {},
                onDeleteCategory = {},
                onDismiss = {},
            )
        }
        assertDialogSystemBars(darkTheme = true)
    }
}
