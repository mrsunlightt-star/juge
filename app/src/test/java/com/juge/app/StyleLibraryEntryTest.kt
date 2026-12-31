package com.juge.app

import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import com.juge.app.data.AppPrefs
import com.juge.app.data.WidgetStyle
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「个性定制」三个分类标题右端的「全部 N 款 ›」入口。
 *
 * 2026-12-28 用户定档：不再有单独的「组件风格」标题行；经典 / 可爱活泼 / 明信片三行各自在
 * 标题行右端挂「全部」入口，进入的是同一个「全部风格」页，只是预选的分类标签不同。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class StyleLibraryEntryTest {

    @get:Rule(order = 0)
    val acceptPrivacy = object : ExternalResource() {
        override fun before() {
            AppPrefs.setPrivacyAccepted(RuntimeEnvironment.getApplication())
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun openFromRow(actionText: String, expectedChip: String) {
        compose.onNodeWithTag("adjust_list").performScrollToNode(hasText(actionText))
        compose.onNodeWithText(actionText).performClick()
        compose.waitForIdle()

        compose.onNodeWithText("全部风格").assertIsDisplayed()
        compose.onNodeWithText(expectedChip).assertIsSelected()

        compose.onNodeWithContentDescription("返回个性定制").performClick()
        compose.waitForIdle()
    }

    @Test
    fun `三个分类标题的入口进入同一风格页并预选对应标签`() {
        compose.onNodeWithText("个性定制").performClick()
        compose.waitForIdle()
        // 旧的「组件风格」标题行已删除
        compose.onAllNodesWithText("组件风格").assertCountEquals(0)

        openFromRow(
            actionText = "全部 ${WidgetStyle.CLASSIC_PRESETS.size} 款 ›",
            expectedChip = "经典 ${WidgetStyle.CLASSIC_PRESETS.size}",
        )
        openFromRow(
            actionText = "全部 ${WidgetStyle.PET_PRESETS.size} 款 ›",
            expectedChip = "可爱活泼 ${WidgetStyle.PET_PRESETS.size}",
        )
        openFromRow(
            actionText = "全部 ${WidgetStyle.POSTCARD_LIBRARY_PRESETS.size} 款 ›",
            expectedChip = "明信片 ${WidgetStyle.POSTCARD_LIBRARY_PRESETS.size}",
        )
    }

    /** 搜索框占位态也要保留内层输入：点击能聚焦并输入，从而过滤风格。 */
    @Test
    fun `搜索框占位态可聚焦并能输入过滤`() {
        compose.onNodeWithText("个性定制").performClick()
        compose.waitForIdle()
        compose.onNodeWithTag("adjust_list")
            .performScrollToNode(hasText("全部 ${WidgetStyle.CLASSIC_PRESETS.size} 款 ›"))
        compose.onNodeWithText("全部 ${WidgetStyle.CLASSIC_PRESETS.size} 款 ›").performClick()
        compose.waitForIdle()

        compose.onNodeWithTag("style_search_field")
            .performClick()
            .assertIsFocused()
            .performTextInput("极速")
        compose.waitForIdle()

        compose.onNodeWithTag("style_search_field").assertTextContains("极速")
        compose.onAllNodesWithText("没有匹配的风格").assertCountEquals(0)
    }
}
