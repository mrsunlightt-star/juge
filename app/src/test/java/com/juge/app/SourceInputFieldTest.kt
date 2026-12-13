package com.juge.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import com.juge.app.data.QuoteText
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.adjust.TextStyleCard
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 个性定制页的「出处」输入框与正文尾部自动识别。
 *
 * 规则：正文失焦时，若出处框为空，就把正文最后一行尾部的署名拆进出处框；
 * 出处框已有内容时绝不覆盖。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h2000dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SourceInputFieldTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `正文失焦时自动识别尾部署名`() {
        var content by mutableStateOf("")
        var source by mutableStateOf("")
        setCard(
            content = { content },
            source = { source },
            onContent = { content = it },
            onSource = { source = it },
        )
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTouchInput { click() }
        fields[0].performTextReplacement("生活不止眼前的苟且。——高晓松《生活不止眼前的苟且》")
        compose.waitForIdle()
        // 焦点移到出处框 → 正文失焦，触发识别
        fields[1].performTouchInput { click() }
        compose.waitForIdle()

        assertEquals("生活不止眼前的苟且。", content)
        assertEquals("高晓松《生活不止眼前的苟且》", source)
        compose.onNode(hasText("高晓松《生活不止眼前的苟且》")).assertExists()
    }

    @Test
    fun `出处框已有内容时不覆盖`() {
        var content by mutableStateOf("")
        var source by mutableStateOf("苏轼")
        setCard(
            content = { content },
            source = { source },
            onContent = { content = it },
            onSource = { source = it },
        )
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[0].performTouchInput { click() }
        fields[0].performTextReplacement("但愿人长久。——李白")
        compose.waitForIdle()
        fields[1].performTouchInput { click() }
        compose.waitForIdle()

        assertEquals("但愿人长久。——李白", content)
        assertEquals("苏轼", source)
    }

    private fun setCard(
        content: () -> String,
        source: () -> String,
        onContent: (String) -> Unit,
        onSource: (String) -> Unit,
    ) {
        compose.setContent {
            MyApplicationTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextStyleCard(
                        selectedStyle = WidgetStyle(),
                        selectedContent = content(),
                        selectedWidgetId = 1,
                        selectedReminderId = 0L,
                        onStyleStateChange = {},
                        onContentStateChange = onContent,
                        onSourceStateChange = onSource,
                        onStyleChange = { _, _, _: QuoteText, _ -> SaveOutcome.SAVED },
                        selectedSource = source(),
                    )
                }
            }
        }
    }
}
