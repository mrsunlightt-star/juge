package com.juge.app

import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.main.WidgetPage
import com.juge.app.ui.main.WidgetPreviewPager
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 预览区的多组件切换提示：左右箭头 + 左下角「组件 N」名称。
 *
 * 只卡行为：多组件时箭头与名称出现、点箭头能翻页并刷新名称、单组件时不出现。
 * 位置与不挤占既有布局由叠加在预览盒上的绝对定位保证（见 WidgetPreviewPager）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewMultiWidgetIndicatorTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `多组件时显示箭头与组件名称且可翻页`() {
        compose.setContent {
            MyApplicationTheme { PreviewStage(count = 2) }
        }

        compose.onNodeWithText("组件 1").assertIsDisplayed()
        compose.onNodeWithContentDescription("当前第 1 个组件，共 2 个").assertIsDisplayed()
        // 第一页：没有上一个箭头，有下一个箭头
        compose.onNodeWithContentDescription("上一个组件").assertDoesNotExist()
        compose.onNodeWithContentDescription("下一个组件").assertIsDisplayed()

        compose.onNodeWithContentDescription("下一个组件").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("组件 2").assertIsDisplayed()
        compose.onNodeWithContentDescription("当前第 2 个组件，共 2 个").assertIsDisplayed()
        compose.onNodeWithContentDescription("上一个组件").assertIsDisplayed()
        compose.onNodeWithContentDescription("下一个组件").assertDoesNotExist()
    }

    @Test
    fun `单组件时不显示切换提示`() {
        compose.setContent {
            MyApplicationTheme { PreviewStage(count = 1) }
        }

        compose.onNodeWithText("组件 1").assertDoesNotExist()
        compose.onNodeWithContentDescription("上一个组件").assertDoesNotExist()
        compose.onNodeWithContentDescription("下一个组件").assertDoesNotExist()
    }

    @Composable
    private fun PreviewStage(count: Int) {
        val ids = IntArray(count) { 7 + it }
        val pagerState = rememberPagerState(pageCount = { count })
        WidgetPreviewPager(
            pagerState = pagerState,
            appWidgetIds = ids,
            widgetPages = ids.map { id ->
                WidgetPage(
                    widgetId = id,
                    configId = id.toLong(),
                    content = "life is hard, always",
                    style = WidgetStyle.fromJsonString(null),
                )
            },
            widgetConfigs = emptyList(),
            selectedWidgetId = ids.first(),
            currentStyle = WidgetStyle.fromJsonString(null),
            textContentState = "life is hard, always",
            previewBoxHeightDp = 150,
            previewHeightForPage = { _, _ -> 132 },
            onEditClick = {},
        )
    }
}
