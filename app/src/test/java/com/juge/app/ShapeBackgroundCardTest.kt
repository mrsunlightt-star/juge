package com.juge.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.adjust.ShapeBackgroundCard
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ShapeBackgroundCardTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `已有背景图只保留更换和清除操作`() {
        compose.setContent {
            MyApplicationTheme {
                ShapeBackgroundCard(
                    isActivated = true,
                    selectedStyle = WidgetStyle.DEFAULT.copy(backgroundImagePath = "/tmp/current.png"),
                    selectedContent = "",
                    selectedWidgetId = 1,
                    selectedReminderId = 1,
                    onStyleStateChange = {},
                    onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                    onPickImage = {},
                )
            }
        }

        compose.onNodeWithText("更换图片").assertIsDisplayed()
        compose.onNodeWithText("清除背景图").assertIsDisplayed()
        compose.onNodeWithText("调整裁切").assertDoesNotExist()

        compose.onNodeWithText("图片填充模式").assertDoesNotExist()
        listOf("平铺", "裁剪", "完整", "拉伸", "铺满").forEach { mode ->
            compose.onNodeWithText(mode).assertDoesNotExist()
        }
    }

    @Test
    fun `单图片容器的风格仍只有一个入口`() {
        val singleSlot = WidgetStyle.PRESETS.single { it.presetId == "p_card_no3" }
        compose.setContent {
            MyApplicationTheme {
                ShapeBackgroundCard(
                    isActivated = true,
                    selectedStyle = singleSlot,
                    selectedContent = "",
                    selectedWidgetId = 1,
                    selectedReminderId = 1,
                    onStyleStateChange = {},
                    onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                    onPickImage = {},
                )
            }
        }

        compose.onNodeWithText("自定义背景图").assertIsDisplayed()
        compose.onNodeWithText("+ 选择本地图片").assertIsDisplayed()
        compose.onNodeWithText("+ 选择右侧图片").assertDoesNotExist()
    }

    @Test
    fun `非会员点选择本地图片直接拉起付费墙`() {
        var proRequested = 0
        var pickRequested = 0
        compose.setContent {
            MyApplicationTheme {
                ShapeBackgroundCard(
                    isActivated = false,
                    selectedStyle = WidgetStyle.DEFAULT,
                    selectedContent = "",
                    selectedWidgetId = 1,
                    selectedReminderId = 1,
                    onStyleStateChange = {},
                    onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                    onPickImage = { pickRequested += 1 },
                    onRequestPro = { proRequested += 1 },
                )
            }
        }

        compose.onNodeWithText("+ 选择本地图片").performClick()

        compose.runOnIdle {
            assertEquals("非会员点击应拉起付费墙", 1, proRequested)
            assertEquals("非会员不应进入选图流程", 0, pickRequested)
        }
    }
}
