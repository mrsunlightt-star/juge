package com.juge.app

import android.graphics.Color
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.juge.app.data.ColorPresets
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.adjust.ColorSection
import com.juge.app.ui.adjust.ColorTextureCard
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 「色彩与质感艺术」里文字背景颜色一栏的交互回归。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextBackgroundColorUiTest {

    @get:Rule
    val compose = createComposeRule()

    private val presets = ColorPresets.TEXT_BACKGROUND_COLORS.map(Color::parseColor)
    private var style by mutableStateOf(WidgetStyle())
    private var deleteSection by mutableStateOf<ColorSection?>(null)
    private var textBackgroundPresets by mutableStateOf(presets)
    private var picked = 0

    private fun setContent() {
        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    ColorTextureCard(
                        selectedStyle = style,
                        selectedContent = "",
                        selectedWidgetId = 1,
                        selectedReminderId = -1L,
                        fontColorPresets = listOf(Color.parseColor("#434446")),
                        backgroundColorPresets = listOf(Color.parseColor("#FFFFFF")),
                        onStyleStateChange = { picked++; style = it },
                        onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                        onRequestAddFontColor = {},
                        onRequestAddBackgroundColor = {},
                        onDeleteFontColor = {},
                        onDeleteBackgroundColor = {},
                        onBackgroundColorBlocked = {},
                        deleteSection = deleteSection,
                        onDeleteSectionChange = { deleteSection = it },
                        textBackgroundColorPresets = textBackgroundPresets,
                        onRequestAddTextBackgroundColor = {},
                        onDeleteTextBackgroundColor = { color ->
                            textBackgroundPresets = textBackgroundPresets.filterNot { it == color }
                        },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `文字背景栏展示并选中颜色_点色块写回样式`() {
        setContent()
        compose.onNodeWithText("文字背景颜色").assertExists()
        // 默认未设置 → 走透明的「无文字背景」项
        compose.onNodeWithContentDescription("无文字背景").assertExists()

        compose.onNodeWithContentDescription("颜色 #FFF2A8").performClick()
        compose.waitForIdle()
        assertEquals(Color.parseColor("#FFF2A8"), style.textBackgroundColor)
        assertEquals(1, picked)
    }

    @Test
    fun `透明无背景不参与长按删除_进入删除模式后也不显示删除符号`() {
        setContent()
        compose.onNodeWithContentDescription("无文字背景").performTouchInput { longClick() }
        compose.waitForIdle()
        assertNull("透明项不应触发删除模式", deleteSection)

        compose.onNodeWithContentDescription("颜色 #FFF2A8").performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals(ColorSection.TEXT_BACKGROUND, deleteSection)
        // 4 个彩色项各有一个删除符号；透明的「无背景」不显示
        val deleteButtons = presets.drop(1).sumOf { color ->
            compose.onAllNodesWithContentDescription("删除颜色 #%06X".format(0xFFFFFF and color))
                .fetchSemanticsNodes().size
        }
        assertEquals(presets.size - 1, deleteButtons)
    }
}
