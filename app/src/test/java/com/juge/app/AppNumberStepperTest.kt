package com.juge.app

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import com.juge.app.ui.AppNumberStepperRow
import com.juge.app.ui.theme.LocalAppHaptics
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.roundToInt

/**
 * 「数值行 + 步进器」的行为边界。
 *
 * 「个性定制」页已经不再用横向滑条，这组用例钉住替代控件本身：
 * 点一下走一步、端点禁用、拖动不误触、不可调整时显示说明，以及**每一格都带回执**——
 * 全 App 只有这五条步进器会震，且只在**值真的跨了一档**时震：按下去没改值不震，
 * 到端点按不动也不震。
 *
 * 触感用 [RecordingHaptics] 接管（`LocalAppHaptics`），不翻 ShadowView 的计数器：
 * 前者断的是「界面到底有没有发这个动作」，后者只能证明某个 View 收到过某个常量。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AppNumberStepperTest {

    @get:Rule
    val compose = createComposeRule()

    private var value by mutableFloatStateOf(30f)

    private val haptics = RecordingHaptics()

    private fun setRow(initial: Float = 30f, enabled: Boolean = true) {
        value = initial
        compose.setContent {
            CompositionLocalProvider(LocalAppHaptics provides haptics) {
                MyApplicationTheme {
                    AppNumberStepperRow(
                        label = "字体大小",
                        value = value,
                        valueRange = 12f..48f,
                        step = 1f,
                        format = { "${it.roundToInt()} sp" },
                        snap = { it.roundToInt().toFloat() },
                        enabled = enabled,
                        disabledHint = if (enabled) null else "此形状无需调整",
                        onValueChange = { value = it },
                    )
                }
            }
        }
        compose.waitForIdle()
    }

    @Test
    fun `点一下走一步`() {
        setRow()
        compose.onNodeWithContentDescription("增大字体大小").performClick()
        compose.onNodeWithText("31 sp").assertIsDisplayed()
        compose.onNodeWithContentDescription("减小字体大小").performClick()
        compose.onNodeWithText("30 sp").assertIsDisplayed()
    }

    /**
     * 短按一次 = 走一格 = 一记触感。
     *
     * 只震一下是多出来的那一下也不行：按下与走格是同一个动作，
     * 分成两下会读成「哒哒」的双击感，与「值跨了一档」这件事不符。
     */
    @Test
    fun `短按一次只震一下`() {
        setRow()
        compose.onNodeWithContentDescription("增大字体大小").performClick()
        compose.waitForIdle()

        assertEquals("短按走一格应恰好一记触感", 1, haptics.ticks)
        assertEquals("值应前进一步", 31f, value, 0.001f)
    }

    @Test
    fun `到达上限后加号禁用`() {
        setRow(initial = 48f)
        compose.onNodeWithContentDescription("增大字体大小").assertIsNotEnabled()
        compose.onNodeWithContentDescription("减小字体大小").performClick()
        compose.onNodeWithText("47 sp").assertIsDisplayed()
    }

    @Test
    fun `拖动按钮不误触步进`() {
        setRow()
        compose.onNodeWithContentDescription("增大字体大小").performTouchInput {
            down(center)
            // 手指滑出按钮边界：clickable 会取消点击，不能误走一步
            moveTo(Offset(center.x + 200f, center.y))
            up()
        }
        compose.waitForIdle()
        compose.onNodeWithText("30 sp").assertIsDisplayed()
    }

    @Test
    fun `不可调整时显示说明且不渲染按钮`() {
        setRow(enabled = false)
        compose.onNodeWithText("此形状无需调整").assertIsDisplayed()
        compose.onAllNodesWithContentDescription("增大字体大小").assertCountEquals(0)
    }

    /**
     * 长按连发后**拖出按钮**取消，紧接着的一记点击必须照常生效。
     *
     * 回归背景：`repeating` 是「本手势已连发过、松手不再补一步」的**跨手势**旗标，
     * 原先只有 `onClick` 会清它。手指按住后拖出按钮时 `clickable` 走取消分支、不触发
     * `onClick`，旗标就停在 true，下一记点击被误判成「长按已连发过」整次丢弃——
     * 用户看到的就是「这一下点了没反应，得再点一次」。
     *
     * 真机（emulator-5554，Android 15）实证：修复前该场景下后续点击 0/5 生效，
     * 修复后 5/5 生效。
     */
    @Test
    fun `长按拖走后下一次点击仍生效`() {
        setRow()
        val plus = compose.onNodeWithContentDescription("增大字体大小")

        // 按住到连发区间（> 420ms），再拖出按钮边界取消本次手势
        plus.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1000)
        plus.performTouchInput {
            moveTo(Offset(center.x + 400f, center.y))
            up()
        }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()

        val afterCancel = value
        // 关键：down 与 up 之间不推进时钟 —— 与「极快点击 / input tap」同形。
        // 一旦中间跨帧，连发协程就有机会在开头把旗标复位，bug 不再复现。
        plus.performTouchInput {
            down(center)
            up()
        }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()

        assertEquals(
            "拖走取消后的一记点击不能被吞掉",
            afterCancel + 1f,
            value,
            0.001f,
        )
    }

    /** 连发后正常松手：值必须停在连发末值，不能再被补一步 */
    @Test
    fun `长按连发松手后不补步`() {
        setRow()
        val plus = compose.onNodeWithContentDescription("增大字体大小")
        plus.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(1000)
        plus.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()
        val settled = value
        compose.mainClock.advanceTimeBy(500)
        compose.waitForIdle()
        assertEquals("松手后值不应继续变化", settled, value, 0.001f)
    }

    /**
     * 长按连发：值每 70ms 进一步，但触感按 ~7 下/秒限流。
     *
     * 为什么不是「逐格震」：14 步/秒就算强度压到最低，手指也会把一串轻震读成连续的
     * 「嗡」——触觉分辨上限大约 5–10 下/秒。所以这里断的是**两个数一起**：
     * 走格数要多（画面跟手），震的次数要明显少于格数、但又不是零（不是漏震）。
     */
    @Test
    fun `长按连发触感被限流`() {
        setRow()
        val plus = compose.onNodeWithContentDescription("增大字体大小")
        plus.performTouchInput { down(center) }
        compose.mainClock.advanceTimeBy(2000)
        plus.performTouchInput { up() }
        compose.mainClock.advanceTimeBy(32)
        compose.waitForIdle()

        val stepped = (value - 30f).roundToInt()
        assertTrue("长按应走多格，实际只走了 $stepped 格", stepped >= 4)
        assertTrue("连发期间不能一下都不震", haptics.ticks >= 2)
        assertTrue(
            "触感应明显少于格数（限流），实际震 ${haptics.ticks} 次 / 走 $stepped 格",
            haptics.ticks < stepped,
        )
    }

    /**
     * 端点禁用的按钮：手指落下去既不改值，也不给触感。
     *
     * 禁用控件「按了有震动」比没震动更糟——手机会明确告诉用户「按到了」，
     * 而值一点没动。clickable 在 enabled = false 时不发交互事件，这里一并钉住。
     */
    @Test
    fun `端点禁用时按下不给触感`() {
        setRow(initial = 48f)
        compose.onNodeWithContentDescription("增大字体大小").performTouchInput {
            down(center)
            up()
        }
        compose.waitForIdle()

        assertEquals("禁用按钮不该发出触感", 0, haptics.ticks)
        assertEquals("值不应变化", 48f, value, 0.001f)
    }
}
