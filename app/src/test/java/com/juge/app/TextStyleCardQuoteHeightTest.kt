package com.juge.app

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.AppTextField
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.adjust.TextStyleCard
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「个性定制 → 文本内容与字形定制」金句输入框的默认高度。
 *
 * 用户反馈三行高只够看半句，默认要能一眼看到五行；而且这只是**起点**：
 * 输入超过五行时框必须继续长高，不能退化成框内滚动藏文本。
 *
 * 断言用同参数的三行框做参照（少两行正好矮两个行高），不写死像素值——
 * 字号或行距调档时这条规则仍然成立。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TextStyleCardQuoteHeightTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `金句输入框默认五行高 且内容变多继续长高`() {
        var content by mutableStateOf("")
        compose.setContent {
            MyApplicationTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    // 参照框：与金句框同字号、同内边距，只是回到旧的三行规格
                    AppTextField(
                        value = "",
                        onValueChange = {},
                        modifier = Modifier.testTag("three-line-reference"),
                        textStyle = AppType.body,
                        minLines = 3,
                        maxLines = Int.MAX_VALUE,
                    )
                    TextStyleCard(
                        selectedStyle = WidgetStyle(),
                        selectedContent = content,
                        selectedWidgetId = 1,
                        selectedReminderId = 0L,
                        onStyleStateChange = {},
                        onContentStateChange = { content = it },
                        onStyleChange = { _, _, _, _ -> SaveOutcome.SAVED },
                    )
                }
            }
        }
        compose.waitForIdle()

        // 只量内层输入区（BasicTextField），两边口径一致；参照框排在前面
        val fields = compose.onAllNodes(hasSetTextAction())
        val threeLines = fields[0].getUnclippedBoundsInRoot().height
        val field = fields[1]
        val initialHeight = field.getUnclippedBoundsInRoot().height

        // 每行行高 21dp（AppType.body）；五行比三行高出两行
        val twoLines = 21.dp * 2
        assertTrue(
            "金句输入框默认应为五行高：三行参照 $threeLines，五行实测 $initialHeight，" +
                "差值应约等于两行（$twoLines）",
            initialHeight >= threeLines + twoLines - 1.dp &&
                initialHeight <= threeLines + twoLines + 1.dp,
        )

        field.performTextReplacement(
            "第一行\n第二行\n第三行\n第四行\n第五行\n第六行\n第七行\n第八行"
        )
        compose.waitUntil(5_000L) { content.contains("第八行") }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()

        val grownHeight = field.getUnclippedBoundsInRoot().height
        assertTrue("内容超过五行时输入框应继续长高：$initialHeight → $grownHeight", grownHeight > initialHeight)
    }
}
