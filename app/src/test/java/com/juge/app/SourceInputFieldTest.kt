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
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import com.juge.app.data.QuoteText
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.adjust.TextStyleCard
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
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

    @Test
    fun `先改样式再点出处行时落库使用最新样式且只识别一次`() {
        var content by mutableStateOf("生活不止眼前的苟且。——高晓松《生活不止眼前的苟且》")
        var source by mutableStateOf("")
        var style by mutableStateOf(WidgetStyle())
        val saves = mutableListOf<Pair<QuoteText, WidgetStyle>>()
        setCard(
            content = { content },
            source = { source },
            onContent = { content = it },
            onSource = { source = it },
            style = { style },
            onStyleState = { style = it },
            onStyleChange = { text, newStyle -> saves += text to newStyle },
        )
        compose.waitForIdle()
        assertEquals(
            "初始组合不应自动识别出处；saves=" +
                saves.joinToString { "${it.first.content}|${it.first.source}|bold=${it.second.fontBold}" },
            0,
            saves.size,
        )

        compose.onNodeWithText("加粗").performClick()
        compose.waitForIdle()
        assertTrue(style.fontBold)
        val fields = compose.onAllNodes(hasSetTextAction())
        fields[1].performTouchInput { click() }
        compose.waitForIdle()

        assertEquals("生活不止眼前的苟且。", content)
        assertEquals("高晓松《生活不止眼前的苟且》", source)
        val detectionSaves = saves.filter {
            it.first.content == "生活不止眼前的苟且。" &&
                it.first.source == "高晓松《生活不止眼前的苟且》"
        }
        assertEquals(
            "同一次聚焦只应识别并落库一次；saves=" +
                saves.joinToString { "${it.first.content}|${it.first.source}|bold=${it.second.fontBold}" },
            1,
            detectionSaves.size,
        )
        assertTrue("识别落库必须使用刚改过的样式", detectionSaves.single().second.fontBold)
        assertTrue("最新样式不能被旧闭包覆盖", style.fontBold)
    }

    @Test
    fun `出处超过 120 字时截断并给出提示`() {
        var content by mutableStateOf("")
        var source by mutableStateOf("")
        setCard(
            content = { content },
            source = { source },
            onContent = { content = it },
            onSource = { source = it },
        )

        val fields = compose.onAllNodes(hasSetTextAction())
        fields[1].performTextReplacement("作".repeat(130))
        compose.waitForIdle()

        assertEquals("作".repeat(120), source)
        compose.onNodeWithText("最多 120 字", substring = true).assertExists()
    }

    private fun setCard(
        content: () -> String,
        source: () -> String,
        onContent: (String) -> Unit,
        onSource: (String) -> Unit,
        style: () -> WidgetStyle = { WidgetStyle() },
        onStyleState: (WidgetStyle) -> Unit = {},
        onStyleChange: (QuoteText, WidgetStyle) -> Unit = { _, _ -> },
    ) {
        compose.setContent {
            MyApplicationTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    TextStyleCard(
                        selectedStyle = style(),
                        selectedContent = content(),
                        selectedWidgetId = 1,
                        selectedReminderId = 0L,
                        onStyleStateChange = onStyleState,
                        onContentStateChange = onContent,
                        onSourceStateChange = onSource,
                        onStyleChange = { _, _, text: QuoteText, newStyle ->
                            onStyleChange(text, newStyle)
                            SaveOutcome.SAVED
                        },
                        selectedSource = source(),
                    )
                }
            }
        }
    }
}
