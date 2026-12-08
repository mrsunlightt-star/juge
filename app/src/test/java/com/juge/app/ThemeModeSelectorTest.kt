package com.juge.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.data.ThemeMode
import com.juge.app.ui.main.MineTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「我的 / 外观」里的主题三档控件。
 *
 * 断言落点：
 * - 三档在同一控件里，且带单选语义（读屏能报「已选中」而不是三个普通按钮）；
 * - 点未选中的档位只回传该档，不会自己改状态（状态由 Activity 持有）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ThemeModeSelectorTest {

    @get:Rule
    val compose = createComposeRule()

    private fun radio(label: String) =
        compose.onNode(hasText(label) and SemanticsMatcher.expectValue(
            androidx.compose.ui.semantics.SemanticsProperties.Role,
            Role.RadioButton,
        ))

    @Test
    fun `三档都可见且当前档带选中语义`() {
        compose.setContent {
            MyApplicationTheme {
                MineTabContent(
                    isActivated = true,
                    themeMode = ThemeMode.LIGHT,
                    activationRecord = null,
                    isRecovering = false,
                    isExportingQuotes = false,
                    onThemeModeChange = {},
                    onActivate = {},
                    onRecover = {},
                    onExportQuotes = {},
                    onOpenDoc = {},
                )
            }
        }

        radio("系统").assertIsDisplayed().assertIsNotSelected()
        radio("浅色").assertIsDisplayed().assertIsSelected()
        radio("深色").assertIsDisplayed().assertIsNotSelected()
        compose.onNodeWithText("主题").assertIsDisplayed()
    }

    @Test
    fun `点深色与系统回传对应档位`() {
        var selected by mutableStateOf(ThemeMode.LIGHT)
        val changes = ArrayList<ThemeMode>()
        compose.setContent {
            MyApplicationTheme {
                MineTabContent(
                    isActivated = true,
                    themeMode = selected,
                    activationRecord = null,
                    isRecovering = false,
                    isExportingQuotes = false,
                    onThemeModeChange = {
                        changes += it
                        selected = it
                    },
                    onActivate = {},
                    onRecover = {},
                    onExportQuotes = {},
                    onOpenDoc = {},
                )
            }
        }

        radio("深色").performClick()
        assertEquals(listOf(ThemeMode.DARK), changes)
        radio("深色").assertIsSelected()
        radio("浅色").assertIsNotSelected()

        radio("系统").performClick()
        assertEquals(listOf(ThemeMode.DARK, ThemeMode.SYSTEM), changes)
        radio("系统").assertIsSelected()
    }
}
