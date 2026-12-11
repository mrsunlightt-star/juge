package com.juge.app

import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.juge.app.data.AppPrefs
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.adjust.AdjustTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「桌面组件添加教程」只在手机还没有任何桌面组件时出现。
 *
 * 用户成功把第一个组件放上桌面后，这条教程已经完成使命，继续占着首屏只会挤压
 * 风格预览；教程卡随 [AdjustTabContent] 的 appWidgetIds 非空自动离场。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TutorialCardVisibilityTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    @Before
    fun resetTutorialPref() {
        // 每个用例都从「从未完成引导」开始，避免测试之间共享持久偏好
        AppPrefs.user(context).edit().clear().apply()
    }

    private fun setAdjustPage(appWidgetIds: IntArray) {
        compose.setContent {
            MyApplicationTheme {
                AdjustTabContent(
                    isActivated = true,
                    appWidgetIds = appWidgetIds,
                    selectedWidgetId = appWidgetIds.firstOrNull() ?: -1,
                    selectedReminderId = if (appWidgetIds.isNotEmpty()) 1L else -1L,
                    selectedStyle = WidgetStyle.DEFAULT,
                    selectedContent = "",
                    onStyleStateChange = {},
                    onContentStateChange = {},
                    onSelectPreset = { _, _, _ -> },
                    onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                    onApplyToDesktop = { _, _, _, _ -> SaveOutcome.SAVED },
                    onRequestPro = {},
                    onOpenDoc = {},
                    onSwipeBack = {},
                    pagerState = rememberPagerState(pageCount = { 2 }),
                )
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `没有桌面组件时显示教程卡`() {
        setAdjustPage(intArrayOf())

        compose.onNodeWithText("桌面组件添加教程").assertIsDisplayed()
    }

    @Test
    fun `成功添加第一个组件后教程卡消失`() {
        setAdjustPage(intArrayOf(920))

        compose.onNodeWithText("桌面组件添加教程").assertDoesNotExist()
    }

    @Test
    fun `添加过组件后即使全部删除也不再显示教程卡`() {
        var widgetIds by mutableStateOf(intArrayOf(920))

        compose.setContent {
            MyApplicationTheme {
                AdjustTabContent(
                    isActivated = true,
                    appWidgetIds = widgetIds,
                    selectedWidgetId = widgetIds.firstOrNull() ?: -1,
                    selectedReminderId = if (widgetIds.isNotEmpty()) 1L else -1L,
                    selectedStyle = WidgetStyle.DEFAULT,
                    selectedContent = "",
                    onStyleStateChange = {},
                    onContentStateChange = {},
                    onSelectPreset = { _, _, _ -> },
                    onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                    onApplyToDesktop = { _, _, _, _ -> SaveOutcome.SAVED },
                    onRequestPro = {},
                    onOpenDoc = {},
                    onSwipeBack = {},
                    pagerState = rememberPagerState(pageCount = { 2 }),
                )
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("桌面组件添加教程").assertDoesNotExist()
        assertTrue(AppPrefs.isWidgetTutorialDone(context))

        compose.runOnIdle { widgetIds = intArrayOf() }
        compose.waitForIdle()

        compose.onNodeWithText("桌面组件添加教程").assertDoesNotExist()
    }
}
