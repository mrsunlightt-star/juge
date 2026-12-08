package com.juge.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import com.juge.app.ui.adjust.AdjustSaveBarHost
import com.juge.app.ui.adjust.SaveBarMode
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 吸底保存条的键盘让位行为。
 *
 * 用户反馈：在正文输入框打字时，保存条贴在键盘上方，把输入区压成一条窄缝。
 * 期望是「键盘可见时整条隐藏，其余时候常驻」。这里直接注入 IME 两态，
 * 不依赖真机键盘的弹出时序。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdjustSaveBarVisibilityTest {

    @get:Rule
    val compose = createComposeRule()

    private fun host(imeVisible: Boolean) {
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize()) {
                    AdjustSaveBarHost(
                        unsavedChanges = 1,
                        mode = SaveBarMode.SYNCED,
                        onSave = {},
                        imeVisible = imeVisible,
                    )
                }
            }
        }
    }

    @Test
    fun `键盘收起时保存条常驻`() {
        host(imeVisible = false)

        compose.onNodeWithText("已同步到桌面").assertIsDisplayed()
        compose.onNodeWithText("本次 1 项修改已生效").assertIsDisplayed()
        // 已落库时不再出现第二个「保存」按钮——这正是这次修的矛盾点
        compose.onAllNodesWithText("保存并应用").assertCountEquals(0)
    }

    @Test
    fun `键盘弹起时保存条隐藏`() {
        host(imeVisible = true)

        // AnimatedVisibility 退出动画走完后节点会从布局与语义树移除
        compose.mainClock.advanceTimeBy(1_000)
        compose.onNodeWithText("已同步到桌面").assertIsNotDisplayed()
        compose.onNodeWithText("本次 1 项修改已生效").assertIsNotDisplayed()
    }
}
