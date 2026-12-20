package com.juge.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.data.AppPrefs
import com.juge.app.ui.main.QuoteTransferManager
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h1600dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class QuoteTransferUiTest {

    @get:Rule(order = 0)
    val acceptPrivacy = object : ExternalResource() {
        override fun before() {
            AppPrefs.setPrivacyAccepted(RuntimeEnvironment.getApplication())
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `我的页进入导入导出选择弹窗`() {
        compose.onNodeWithText("我的").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("金句导入/导出").assertIsDisplayed().performClick()
        compose.waitForIdle()

        compose.onNodeWithText("请选择要执行的操作").assertIsDisplayed()
        compose.onNodeWithText("导入金句").assertIsDisplayed()
        compose.onNodeWithText("导出金句").assertIsDisplayed()
    }

    @Test
    fun `导入进行中旋转后仍显示真实忙碌状态 取消后入口恢复`() {
        QuoteTransferManager.beginImport()
        try {
            compose.onNodeWithText("我的").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("正在导入…").assertIsDisplayed()

            // Activity 重建后不得永久卡在忙碌态，也不得凭空丢失真实在途任务的状态
            compose.activityRule.scenario.recreate()
            compose.waitForIdle()
            compose.onNodeWithText("我的").performClick()
            compose.waitForIdle()
            compose.onNodeWithText("正在导入…").assertIsDisplayed()

            QuoteTransferManager.cancelImport()
            compose.waitForIdle()
            compose.onNodeWithText("金句导入/导出").assertIsDisplayed()
        } finally {
            QuoteTransferManager.cancelImport()
        }
    }
}
