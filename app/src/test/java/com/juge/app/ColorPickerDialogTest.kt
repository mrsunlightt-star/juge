package com.juge.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.juge.app.ui.ColorPickerDialog
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 取色弹窗的「子页面统一规范」回归：
 * 它曾经是一颗自带窄窗口 / 无阴影 / 左右等分实心按钮的特例，与其它子页面不一致。
 * 现在统一走 AppDialogSurface + AppDialogHeader + 右下角「取消 / 主操作」，
 * 这里锁住标题与动作收口，避免以后又被改回特例。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorPickerDialogTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `取色弹窗使用统一标题与右下角动作`() {
        var confirmed: Int? = null
        var dismissed = false
        compose.setContent {
            MyApplicationTheme {
                ColorPickerDialog(
                    show = true,
                    title = "添加字体颜色预设",
                    initialColor = 0xFF42B8EC.toInt(),
                    onDismiss = { dismissed = true },
                    onConfirm = { confirmed = it },
                )
            }
        }
        compose.waitForIdle()

        compose.onNodeWithText("添加字体颜色预设").assertExists()
        compose.onNodeWithText("颜色编码").assertExists()
        compose.onNodeWithText("取消").assertExists()
        compose.onNodeWithText("添加").performClick()
        compose.waitForIdle()
        assertEquals(0xFF42B8EC.toInt(), confirmed!!)

        compose.onNodeWithText("取消").performClick()
        compose.waitForIdle()
        assertTrue("取消应回调 onDismiss", dismissed)
    }

    /**
     * 手输 #RRGGBB 的回归：输入框在第 3 个字符（#RR 正好是合法的三位简写）时
     * 曾被改写成 `#RRGGBB`，后续按键全被 take(7) 吞掉，只有粘贴整串才正常。
     */
    @Test
    fun `手输六位色值不会被中途改写`() {
        var confirmed: Int? = null
        compose.setContent {
            MyApplicationTheme {
                ColorPickerDialog(
                    show = true,
                    title = "添加字体颜色预设",
                    initialColor = 0xFF42B8EC.toInt(),
                    onDismiss = {},
                    onConfirm = { confirmed = it },
                )
            }
        }
        compose.waitForIdle()

        val field = compose.onNode(hasSetTextAction())
        // 逐位输入，模拟用户一个一个按键
        "#FF8800".forEach { ch ->
            field.performTextInput(ch.toString())
            compose.waitForIdle()
        }
        // 顶部固定预览也会显示同一个色值，所以要直接断言输入框本身，
        // 不能用 onNodeWithText（会同时命中预览与输入框两个节点）。
        field.assertTextContains("#FF8800")

        compose.onNodeWithText("添加").performClick()
        compose.waitForIdle()
        assertEquals(0xFFFF8800.toInt(), confirmed)
    }
}
