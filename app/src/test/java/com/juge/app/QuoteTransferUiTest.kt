package com.juge.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.data.AppPrefs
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
}
