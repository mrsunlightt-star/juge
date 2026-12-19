package com.juge.app

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.juge.app.data.AppPrefs
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「我的」页右滑返回的手势边界。
 *
 * 主题三档是横向分段控件，用户按着它拖动（点按起手带一点平移也算）时，本意是切换
 * 主题而不是离开这一页。回归用例钉两件事：
 * - 在主题三档上横向拖动，页面留在「我的」；
 * - 页面上其他区域右滑，照常退回「个性定制」。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h3000dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MineSwipeBackTest {

    @get:Rule(order = 0)
    val acceptPrivacy = object : ExternalResource() {
        override fun before() {
            AppPrefs.setPrivacyAccepted(RuntimeEnvironment.getApplication())
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    /** 主题三档上起手的右滑：不能把页面退回「个性定制」 */
    @Test
    fun `主题选择器上右滑不离开我的页`() {
        openMine()
        rightSwipeAt(centerOf("深色"))
        compose.onNodeWithText("主题").assertIsDisplayed()
        compose.onNodeWithText("组件风格").assertIsNotDisplayed()
    }

    /**
     * 主题三档上带速度的右滑：同样不能翻页。
     *
     * 慢拖（不越过半页）本来就会回弹，掩盖了问题；带速度的一划会把外层
     * HorizontalPager 直接甩到上一页——用户看到的就是「切个主题跳回个性定制」。
     */
    @Test
    fun `主题选择器上快速右滑不离开我的页`() {
        openMine()
        fastRightSwipeAt(centerOf("系统"))
        compose.onNodeWithText("主题").assertIsDisplayed()
        compose.onNodeWithText("组件风格").assertIsNotDisplayed()
    }

    /** 页面上其他区域右滑：仍应退回「个性定制」 */
    @Test
    fun `我的页普通区域右滑返回个性定制`() {
        openMine()
        rightSwipeAt(centerOf("用户协议"))
        compose.onNodeWithText("组件风格").assertIsDisplayed()
    }

    private fun openMine() {
        compose.onNodeWithText("我的").performClick()
        compose.waitForIdle()
    }

    private fun centerOf(text: String): Offset {
        val node = compose.onNode(hasText(text)).fetchSemanticsNode()
        return node.boundsInRoot.center
    }

    private fun rightSwipeAt(start: Offset, distance: Float = 120f) {
        drag(start, distance / 6f)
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

    /** 带速度的右滑：短时间走完 300px，pager 会当成一次 fling */
    private fun fastRightSwipeAt(start: Offset, distance: Float = 300f) {
        compose.onRoot().performTouchInput {
            down(start)
            var x = start.x
            repeat(3) {
                advanceEventTime(16)
                x += distance / 3f
                moveTo(Offset(x, start.y))
            }
            up()
        }
        compose.waitForIdle()
    }
}
