package com.juge.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import com.juge.app.data.AppPrefs
import com.juge.app.data.WidgetFont
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「个性定制」页右滑返回「跃然纸上」的手势回归测试。
 *
 * 逐类面板各起一次手势：普通卡片、横向预设行、输入框、数值步进行、步进按钮。
 * 页面里的滑条已全部换成「数值行 + 步进器」，手势冲突的源头消失；这些用例防止
 * 以后又把横向拖动控件放回 pager，或步进器按钮挡住右滑。
 *
 * 屏幕特意设得很高，让整页设置都参与布局，测试不必先滚动——滚动本身会重建
 * LazyColumn 语义节点，手势用例里容易引入与手势无关的噪声。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3000dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AdjustSwipeBackTest {

    @get:Rule(order = 0)
    val acceptPrivacy = object : ExternalResource() {
        override fun before() {
            AppPrefs.setPrivacyAccepted(RuntimeEnvironment.getApplication())
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    /** 普通卡片区域右滑：必须翻回「跃然纸上」 */
    @Test
    fun `普通面板右滑返回跃然纸上`() {
        openAdjust()
        // 改版去掉了「文本内容与字形定制」区块标题，改用卡片内第一行标签定位
        rightSwipeAt(centerOf("选择金句字体"))
        assertOnLibrary()
    }

    /** 字号 / 行距 / 字间距三行只展示数值，不把 sp / 倍 / em 等单位写进界面 */
    @Test
    fun `字号行距字间距只显示数值不显示单位`() {
        openAdjust()
        val style = com.juge.app.data.WidgetStyle.DEFAULT
        compose.onNodeWithText("${style.fontSizeSp.toInt()}").assertIsDisplayed()
        compose.onNodeWithText("%.1f".format(style.lineSpacingMultiplier)).assertIsDisplayed()
        compose.onNodeWithText("%.2f".format(style.letterSpacing)).assertIsDisplayed()
        listOf(
            "${style.fontSizeSp.toInt()} sp",
            "%.1fx".format(style.lineSpacingMultiplier),
            "%.2f em".format(style.letterSpacing),
        ).forEach { withUnit ->
            compose.onAllNodesWithText(withUnit).assertCountEquals(0)
        }
    }

    /** 金句输入框区域右滑：必须翻回「跃然纸上」 */
    @Test
    fun `金句输入框右滑返回跃然纸上`() {
        openAdjust()
        // 正文与出处各有一个输入框；这里测的是正文框（第一个）
        val field = compose.onAllNodes(hasSetTextAction())[0].fetchSemanticsNode()
        rightSwipeAt(field.boundsInRoot.center)
        assertOnLibrary()
    }

    /** 横向预设行（行已滚到最左端）右滑：必须翻回「跃然纸上」 */
    @Test
    fun `风格行右滑返回跃然纸上`() {
        openAdjust()
        rightSwipeAt(centerOf("经典风格"))
        assertOnLibrary()
    }

    /**
     * 色板区域右滑：必须翻回「跃然纸上」。
     *
     * 色板行已改为流式换行（不再横向滚动，见 ColorPresetFlow），这一层仍保留：
     * 色板是页面里最密集的点击区域，右滑起手落在色块上也要能翻页。
     */
    @Test
    fun `色板行右滑返回跃然纸上`() {
        openAdjust()
        val label = compose.onNodeWithText("字体颜色").fetchSemanticsNode().boundsInRoot
        rightSwipeAt(Offset(label.center.x, label.bottom + 60f))
        assertOnLibrary()
    }

    /** 文本面板的数值步进行右滑：必须翻回「跃然纸上」，且不能误触步进 */
    @Test
    fun `文本面板步进行右滑返回跃然纸上`() {
        openAdjust()
        val before = centerOf("字间距")
        rightSwipeAt(before)
        assertOnLibrary()
        // 回到定制页确认值没被这次滑动改掉（界面只显示数值，不带单位）
        compose.onNodeWithText("个性定制").performClick()
        compose.waitForIdle()
        compose.onNodeWithText(
            "%.2f".format(com.juge.app.data.WidgetStyle.DEFAULT.letterSpacing)
        ).assertIsDisplayed()
    }

    /** 形状面板的数值步进行右滑：必须翻回「跃然纸上」 */
    @Test
    fun `形状面板步进行右滑返回跃然纸上`() {
        openAdjust()
        rightSwipeAt(centerOf("背景不透明度"))
        assertOnLibrary()
    }

    /** 从「+」按钮上起手、滑出按钮的右滑：按钮取消点击，页面照常翻回 */
    @Test
    fun `步进按钮上起手右滑也能返回跃然纸上`() {
        openAdjust()
        val plus = compose.onNodeWithContentDescription("增大字体大小")
            .fetchSemanticsNode().boundsInRoot.center
        rightSwipeAt(plus)
        assertOnLibrary()
    }

    /**
     * 普通面板区域的短左滑：必须和右滑一样灵敏地翻到「我的」。
     *
     * 回归背景：右滑有一条 6dp 的轻量判据，左滑却只能靠 pager 的半页距离 / fling，
     * 同样的短距离左滑毫无反应——用户在不同模块里反复试，感受就是「时而有效、时而无效」。
     */
    @Test
    fun `普通面板左滑进入我的页`() {
        openAdjust()
        leftSwipeAt(centerOf("字间距"))
        assertOnMine()
    }

    /** 字体横滑行自己还能滚时，左滑只滚字体、不能翻页 */
    @Test
    fun `字体行左滑只滚字体不翻页`() {
        openAdjust()
        leftSwipeAt(centerOf("系统默认"))
        compose.onNodeWithText("选择金句字体").assertIsDisplayed()
        compose.onNodeWithText("主题").assertIsNotDisplayed()
    }

    /** 字体行滚到最右端后，再左滑：行已无事可做，交给翻页 */
    @Test
    fun `字体行滚到最右端后左滑进入我的页`() {
        openAdjust()
        // 先把字体行滚到最右端：这一步是行自己在滚，不该翻页
        val lastFont = WidgetFont.optionsInDisplayOrder.last().displayName
        compose.onNodeWithText(lastFont).performScrollTo()
        compose.onNodeWithText("选择金句字体").assertIsDisplayed()
        // 行已到最右端：再来一次左滑，应翻到「我的」
        leftSwipeAt(centerOf(lastFont), distance = 300f)
        assertOnMine()
    }

    /**
     * 真机起手先往下沉再横划（斜向弧线）也要能翻页。
     *
     * 旧逻辑在纵向先越过 slop 时就永久放弃，同一段横向占优的手势会时灵时不灵；
     * 现在按整段手势的累计位移判方向。
     */
    @Test
    fun `斜向起手左滑仍进入我的页`() {
        openAdjust()
        arcSwipeAt(centerOf("字间距"), horizontalDistance = -300f)
        assertOnMine()
    }

    /** 反方向同理：斜向起手的右滑仍返回「跃然纸上」 */
    @Test
    fun `斜向起手右滑仍返回跃然纸上`() {
        openAdjust()
        arcSwipeAt(centerOf("字间距"), horizontalDistance = 300f)
        assertOnLibrary()
    }

    private fun openAdjust() {
        compose.onNodeWithText("个性定制").performClick()
        compose.waitForIdle()
    }

    private fun centerOf(text: String): Offset {
        val node = compose.onNodeWithText(text, substring = true).fetchSemanticsNode()
        return node.boundsInRoot.center
    }

    private fun rightSwipeAt(start: Offset, distance: Float = 300f) {
        drag(start, distance / 6f)
    }

    private fun leftSwipeAt(start: Offset, distance: Float = 300f) {
        drag(start, -distance / 6f)
    }

    /** 先纵向沉 40px（超过 touch slop），再横向划：模拟真机常见的斜向起手 */
    private fun arcSwipeAt(start: Offset, horizontalDistance: Float) {
        compose.onRoot().performTouchInput {
            down(start)
            repeat(2) {
                advanceEventTime(16)
                moveBy(Offset(0f, 20f))
            }
            repeat(6) {
                advanceEventTime(16)
                moveBy(Offset(horizontalDistance / 6f, 0f))
            }
            up()
        }
        compose.waitForIdle()
    }

    /** 分多段移动，贴近真机事件节奏 */
    private fun drag(start: Offset, stepX: Float) {
        compose.onRoot().performTouchInput {
            down(start)
            var x = start.x
            repeat(6) {
                advanceEventTime(16)
                x += stepX
                moveTo(Offset(x, start.y))
            }
            up()
        }
        compose.waitForIdle()
    }

    private fun assertOnLibrary() {
        compose.onNodeWithText("全部").assertIsDisplayed()
    }

    private fun assertOnMine() {
        compose.onNodeWithText("主题").assertIsDisplayed()
        compose.onNodeWithText("经典风格").assertIsNotDisplayed()
    }
}
