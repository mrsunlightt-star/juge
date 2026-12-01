package com.juge.app

import android.content.Context
import android.os.Vibrator
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import com.juge.app.ui.theme.SystemAppHaptics
import com.juge.app.ui.theme.TICK_AMPLITUDE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowView

/**
 * 步进器触感实现的三个边界。
 *
 * 界面层的行为（走一格震一下、端点不震）由 [AppNumberStepperTest] 用
 * `LocalAppHaptics` 接管断言；这里断的是**生产实现**本身：
 *
 * 1. 有振幅控制的设备走 `VibrationEffect` 的最轻档——不走系统常量，因为厂商会把
 *    `SEGMENT_TICK` 映射成 TICK(STRONG)，强度压不到用户要求的最低；
 * 2. 没有振幅控制的老设备退回 `performHapticFeedback(CLOCK_TICK)`，这是系统最轻的一档；
 * 3. 用户关了系统触感时**整条静默**——直连 Vibrator 不会被系统自动拦掉，
 *    这一条不自己兜，关掉触感的用户会被这个控件独一份地打扰。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AppHapticsTest {

    private lateinit var context: Context
    private lateinit var view: View
    private lateinit var vibrator: Vibrator

    /** 刚构造的 View 记下的那个值——用它作为「一次都没震过」的基准 */
    private var untouchedConstant = 0

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        view = View(context)
        @Suppress("DEPRECATION")
        vibrator = context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
        // 默认按「用户开着触感」起测，关掉的分支单独开用例
        setSystemHapticsEnabled(true)
        untouchedConstant = shadowOf(view).lastHapticFeedbackPerformed()
    }

    /**
     * 直接写设置键字面量：`Settings.System.HAPTIC_FEEDBACK_ENABLED` 在 API 37 上已废弃。
     * 生产代码读的也是同一个键（见 `AppHaptics.HAPTIC_FEEDBACK_ENABLED_KEY`），
     * 用例与实现写同一个键名才不会「测试开了、实现读不到」。
     */
    private fun setSystemHapticsEnabled(enabled: Boolean) {
        Settings.System.putInt(
            context.contentResolver,
            "haptic_feedback_enabled",
            if (enabled) 1 else 0,
        )
    }

    private fun shadowVibrator() = shadowOf(vibrator)

    private fun hapticConstant(): Int = shadowOf(view).lastHapticFeedbackPerformed()

    /**
     * 「最低强度」这条要求的落点：振幅常量必须是硬件允许的最小非零档 1/255。
     *
     * 这条断言不测行为、只钉数值，是因为强度就是用户的原始诉求——
     * 哪天有人觉得「1 太小听不见」改成 20，这里必须红。
     */
    @Test
    fun `刻度振幅取硬件最小非零档`() {
        assertEquals("用户要求最低强度：1/255 是下限，0 等于不震", 1, TICK_AMPLITUDE)
    }

    @Test
    fun `有振幅控制时走最轻的一次性振动`() {
        shadowVibrator().setHasAmplitudeControl(true)
        SystemAppHaptics(view, vibrator).tick()

        assertTrue("应发出振动", shadowVibrator().isVibrating)
        assertTrue("时长应在「能起振」的极短区间内", shadowVibrator().milliseconds in 1..20)
        assertEquals(
            "有振幅控制时不应改走系统常量——厂商映射会把强度拉高",
            untouchedConstant,
            hapticConstant(),
        )
    }

    @Test
    fun `没有振幅控制时退回系统最轻常量`() {
        shadowVibrator().setHasAmplitudeControl(false)
        SystemAppHaptics(view, vibrator).tick()

        assertEquals(
            "无振幅控制应退回 CLOCK_TICK",
            HapticFeedbackConstants.CLOCK_TICK,
            hapticConstant(),
        )
    }

    @Test
    fun `用户关闭系统触感时整条静默`() {
        shadowVibrator().setHasAmplitudeControl(true)
        setSystemHapticsEnabled(false)

        SystemAppHaptics(view, vibrator).tick()

        assertFalse("关掉触感后不该直连 Vibrator", shadowVibrator().isVibrating)
        assertEquals(
            "关掉触感后也不该退回常量路径",
            untouchedConstant,
            hapticConstant(),
        )
    }

    /** 自检：刚构造的 View 没有震过，`lastHapticFeedbackPerformed()` 应停在基准值 */
    /**
     * 关掉触感后**连系统常量路径也不能走**——两条路径都必须被同一个开关拦住，
     * 漏一条就等于关不掉。
     */
    @Test
    fun `关闭触感时无振幅控制的设备也不震`() {
        shadowVibrator().setHasAmplitudeControl(false)
        setSystemHapticsEnabled(false)

        SystemAppHaptics(view, vibrator).tick()

        assertEquals(
            "关闭触感后连 CLOCK_TICK 也不该发出",
            untouchedConstant,
            hapticConstant(),
        )
    }

    @Test
    fun `未发出触感时计数器不动`() {
        assertEquals(untouchedConstant, hapticConstant())
    }
}
