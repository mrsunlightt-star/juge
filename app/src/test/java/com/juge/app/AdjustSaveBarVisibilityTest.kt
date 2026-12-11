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
 * 吸底保存条的可见性。
 *
 * 用户反馈：在正文输入框打字时，保存条贴在键盘上方，把输入区压成一条窄缝。
 * 期望是「键盘可见时整条隐藏」。另一条反馈是「没有新改动时别常驻」——保存条
 * 只在有未应用改动、会员预览或尺寸提示时出现。这里直接注入两态，不依赖真机时序。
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
    fun `有未应用改动时键盘收起后保存条可见`() {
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

    @Test
    fun `没有新改动时保存条不出现`() {
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize()) {
                    AdjustSaveBarHost(
                        unsavedChanges = 0,
                        mode = SaveBarMode.SAVED_NO_WIDGET,
                        onSave = {},
                        imeVisible = false,
                    )
                }
            }
        }

        compose.onAllNodesWithText("已保存").assertCountEquals(0)
        compose.onAllNodesWithText("添加桌面组件后即可显示").assertCountEquals(0)
    }
}
