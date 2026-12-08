package com.juge.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.PresetRow
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.adjust.PostcardPresetsRow
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 风格条目的点击热区必须覆盖缩略图和名称。
 *
 * 回归背景：此前只有缩略图 Box 挂 clickable。4×4 风格的名称位于图片下方，
 * 第一次点名称不会选中，用户只能再点一次图片，表现为“有时要点两次”。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PresetHitTargetTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `经典与萌宠行点击名称即可选中`() {
        val pureRound = WidgetStyle.PRESETS.first { it.presetId == "p_pure_round" }
        val tornPaper = WidgetStyle.PRESETS.first { it.presetId == "p_torn_paper" }
        var selected by mutableStateOf(pureRound)

        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.fillMaxWidth()) {
                    PresetRow(
                        presets = listOf(
                            "纯色圆角" to pureRound,
                            "拟物撕纸" to tornPaper,
                        ),
                        isSelected = { it.presetId == selected.presetId },
                        onPresetClick = { _, preset -> selected = preset },
                    )
                }
            }
        }

        compose.onNodeWithText("拟物撕纸")
            .assertHasClickAction()
            .performClick()

        compose.runOnIdle {
            assertEquals(tornPaper.presetId, selected.presetId)
        }
    }

    @Test
    fun `明信片行点击名称即可选中`() {
        val weatherBox = WidgetStyle.POSTCARD_LEADING_PRESETS.first().second
        var selected by mutableStateOf(WidgetStyle.DEFAULT)

        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.fillMaxWidth()) {
                    PostcardPresetsRow(
                        selectedStyle = selected,
                        selectedContent = "",
                        isActivated = false,
                        selectedWidgetId = 1,
                        selectedReminderId = -1L,
                        onSelectPreset = { _, _, style -> selected = style },
                        onStyleStateChange = { selected = it },
                        onStyleChange = { _, _, _, _ -> SaveOutcome.PREVIEW_ONLY },
                    )
                }
            }
        }

        compose.onNodeWithText("天气盒子")
            .assertHasClickAction()
            .performClick()

        compose.runOnIdle {
            assertEquals(weatherBox.presetId, selected.presetId)
        }
    }

    /**
     * 选中不能只靠描边换色（WCAG 1.4.1）：视觉上加了勾选角标，
     * 读屏侧则由点击标签「已选中」承担同一信息。这里钉住标签随选中态切换。
     */
    @Test
    fun `选中态带上已选中的无障碍标签`() {
        val pureRound = WidgetStyle.PRESETS.first { it.presetId == "p_pure_round" }
        val tornPaper = WidgetStyle.PRESETS.first { it.presetId == "p_torn_paper" }
        var selected by mutableStateOf(pureRound)

        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.fillMaxWidth()) {
                    PresetRow(
                        presets = listOf(
                            "纯色圆角" to pureRound,
                            "拟物撕纸" to tornPaper,
                        ),
                        isSelected = { it.presetId == selected.presetId },
                        onPresetClick = { _, preset -> selected = preset },
                    )
                }
            }
        }

        fun clickLabel(): String? = compose.onNodeWithText("纯色圆角")
            .fetchSemanticsNode()
            .config[SemanticsActions.OnClick].label

        compose.runOnIdle {
            assertEquals("已选中", clickLabel())
        }

        compose.onNodeWithText("拟物撕纸").performClick()
        compose.waitForIdle()

        compose.runOnIdle {
            assertEquals(tornPaper.presetId, selected.presetId)
            // 选中转移后，原来的条目标签要退回普通点击语义
            assertEquals(null, clickLabel())
        }
    }
}
