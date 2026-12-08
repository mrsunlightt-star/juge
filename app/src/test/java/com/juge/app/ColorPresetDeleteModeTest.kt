package com.juge.app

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

/**
 * 「色彩与质感艺术」色板批量删除的回归用例。
 *
 * 2026-12 用户反馈：长按色块只能单个删除，还要逐个确认。现在改为：
 * 长按任一色块 → 该栏所有色块右上角出现删除符号；点符号直接删；点空白退出。
 *
 * 这里锁住三件事：
 * 1. 长按只点亮**同栏**，另一栏保持普通模式；
 * 2. 删除模式下点色块本身只退出、不改当前样式；
 * 3. 点卡片空白退出。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ColorPresetDeleteModeTest {

    @get:Rule
    val compose = createComposeRule()

    private val fontColors = listOf(0xFF112233.toInt(), 0xFF445566.toInt(), 0xFF778899.toInt())
    private val backgroundColors = listOf(0xFFEEDDCC.toInt(), 0xFFDDCCBB.toInt())

    private var style by mutableStateOf(WidgetStyle())
    private var deleteSection by mutableStateOf<ColorSection?>(null)
    // 预设列表也由测试持有：删除回调要真的把它从列表里移除，
    // 否则删除符号会一直留着，测不出「连续清理」的效果。
    private var font by mutableStateOf(fontColors)
    private var background by mutableStateOf(backgroundColors)
    private val deleted = mutableListOf<Int>()
    private var pickedClicks = 0

    private fun setContent() {
        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.width(320.dp)) {
                    ColorTextureCard(
                        selectedStyle = style,
                        selectedContent = "",
                        selectedWidgetId = 1,
                        selectedReminderId = -1L,
                        fontColorPresets = font,
                        backgroundColorPresets = background,
                        onStyleStateChange = {
                            pickedClicks++
                            style = it
                        },
                        onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                        onRequestAddFontColor = {},
                        onRequestAddBackgroundColor = {},
                        onDeleteFontColor = {
                            deleted += it
                            font = font.filterNot { color -> color == it }
                        },
                        onDeleteBackgroundColor = {
                            deleted += it
                            background = background.filterNot { color -> color == it }
                        },
                        onBackgroundColorBlocked = {},
                        deleteSection = deleteSection,
                        onDeleteSectionChange = { deleteSection = it },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `长按字体色块_只让字体栏进入删除模式`() {
        setContent()
        assertNull("初始应为普通模式", deleteSection)

        compose.onNodeWithContentDescription("颜色 #112233").performTouchInput { longClick() }
        compose.waitForIdle()

        assertEquals(ColorSection.FONT, deleteSection)
        // 字体栏 3 个色块都有删除符号；背景栏 2 个没有
        assertEquals(3, deleteButtonCount())
    }

    @Test
    fun `点删除符号_直接回调删除且保持删除模式`() {
        setContent()
        compose.onNodeWithContentDescription("颜色 #112233").performTouchInput { longClick() }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("删除颜色 #445566").performClick()
        compose.waitForIdle()

        assertEquals(listOf(0xFF445566.toInt()), deleted)
        // 连续清理：删完仍停在删除模式，方便继续点下一个
        assertEquals(ColorSection.FONT, deleteSection)
    }

    @Test
    fun `删除模式下点色块_只退出不改样式`() {
        setContent()
        val styleBefore = style
        compose.onNodeWithContentDescription("颜色 #112233").performTouchInput { longClick() }
        compose.waitForIdle()

        compose.onNodeWithContentDescription("颜色 #445566").performClick()
        compose.waitForIdle()

        assertNull(
            "点色块应退出删除模式，且不能触发拾色（实际 ${pickedClicks} 次）",
            deleteSection,
        )
        assertEquals("误触不应改掉当前字体颜色", styleBefore.fontColor, style.fontColor)
    }

    @Test
    fun `删除模式下点卡片空白_退出删除模式`() {
        setContent()
        compose.onNodeWithContentDescription("颜色 #112233").performTouchInput { longClick() }
        compose.waitForIdle()
        assertEquals(ColorSection.FONT, deleteSection)

        // 「字体颜色」标签属于「空白」：删除符号只挂在色块上
        // （改版已去掉「色彩与质感艺术」卡片标题，改用栏目标签定位）
        compose.onNodeWithText("字体颜色").performClick()
        compose.waitForIdle()

        assertNull(deleteSection)
    }

    /** 当前屏上可见的删除符号个数（每个色块一枚） */
    private fun deleteButtonCount(): Int =
        (fontColors + backgroundColors).sumOf { color ->
            compose.onAllNodesWithContentDescription("删除颜色 #%06X".format(0xFFFFFF and color))
                .fetchSemanticsNodes().size
        }
}
