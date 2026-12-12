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
import androidx.compose.ui.test.performScrollTo
import com.juge.app.data.AppFontSize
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

/** 「我的 / 外观」里的字号三档：可见、带单选语义、点击回传对应档位。 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FontSizeSelectorTest {

    @get:Rule
    val compose = createComposeRule()

    private fun radio(label: String) =
        compose.onNode(
            hasText(label) and SemanticsMatcher.expectValue(
                androidx.compose.ui.semantics.SemanticsProperties.Role,
                Role.RadioButton,
            )
        )

    @Test
    fun `字号三档可见且默认选中标准`() {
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

        compose.onNodeWithText("字体大小").performScrollTo().assertIsDisplayed()
        radio("小").assertIsDisplayed().assertIsNotSelected()
        radio("标准").assertIsDisplayed().assertIsSelected()
        radio("大号").assertIsDisplayed().assertIsNotSelected()
    }

    @Test
    fun `点大号回传 LARGE`() {
        var selected by mutableStateOf(AppFontSize.STANDARD)
        val changes = ArrayList<AppFontSize>()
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
                    fontSize = selected,
                    onFontSizeChange = {
                        changes += it
                        selected = it
                    },
                )
            }
        }

        radio("大号").performScrollTo().performClick()
        assertEquals(listOf(AppFontSize.LARGE), changes)
        radio("大号").assertIsSelected()
        radio("标准").assertIsNotSelected()
    }
}
