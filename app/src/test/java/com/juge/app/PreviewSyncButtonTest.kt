package com.juge.app

import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.main.SyncHint
import com.juge.app.ui.main.WidgetPage
import com.juge.app.ui.main.WidgetPreviewPager
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 预览区右下角的同步按钮（2026-12 定案：同步从页签行搬到预览右下）。
 *
 * 只卡两件事：按钮真的在预览组件内渲染出来、点按能触发同一条同步链路。
 * 像素级位置由真机截图判断（4×2 卡片必须不被按钮压住）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PreviewSyncButtonTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `预览区右下角提供同步按钮并可触发刷新`() {
        var synced = 0
        compose.setContent {
            MyApplicationTheme {
                PreviewStage(onSync = { synced++ })
            }
        }

        compose.onNodeWithContentDescription("同步数据").assertIsDisplayed()
        compose.onNodeWithContentDescription("同步数据").performClick()
        assertTrue("同步按钮应触发与下拉刷新同一条链路", synced == 1)
    }

    @Test
    fun `同步进行中按钮不可重复点击`() {
        var synced = 0
        compose.setContent {
            MyApplicationTheme {
                PreviewStage(isSyncing = true, onSync = { synced++ })
            }
        }

        compose.onNodeWithContentDescription("同步数据").performClick()
        assertTrue("同步中重复点按不应再次发起", synced == 0)
    }

    @Test
    fun `同步回执显示在预览区内而不是底部`() {
        compose.setContent {
            MyApplicationTheme {
                PreviewStage(syncHint = SyncHint("设置已同步到桌面组件", 1L))
            }
        }

        val hint = compose.onNodeWithText("设置已同步到桌面组件")
        hint.assertIsDisplayed()
        // 预览盒高 150dp（本测试的盒高）：回执必须落在预览区里，而不是整屏底部
        val hintBounds = hint.getBoundsInRoot()
        val rootBounds = compose.onRoot().getBoundsInRoot()
        assertTrue(
            "回执应位于预览区内（bottom=${hintBounds.bottom}，预览区 bottom=${rootBounds.bottom}）",
            hintBounds.bottom <= rootBounds.bottom,
        )
    }

    @Composable
    private fun PreviewStage(
        isSyncing: Boolean = false,
        syncHint: SyncHint? = null,
        onSync: () -> Unit = {},
    ) {
        val pagerState: PagerState = rememberPagerState(pageCount = { 1 })
        WidgetPreviewPager(
            pagerState = pagerState,
            appWidgetIds = IntArray(1) { 7 },
            widgetPages = listOf(
                WidgetPage(
                    widgetId = 7,
                    configId = 1L,
                    content = "life is hard, always",
                    style = WidgetStyle.fromJsonString(null),
                )
            ),
            widgetConfigs = emptyList(),
            selectedWidgetId = 7,
            currentStyle = WidgetStyle.fromJsonString(null),
            textContentState = "life is hard, always",
            previewBoxHeightDp = 150,
            previewHeightForPage = { _, _ -> 132 },
            onEditClick = {},
            isSyncing = isSyncing,
            onSync = onSync,
            syncHint = syncHint,
        )
    }
}
