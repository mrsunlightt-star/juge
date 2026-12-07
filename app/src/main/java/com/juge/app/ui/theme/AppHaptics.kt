package com.juge.app.ui.theme

import android.content.Context
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.view.View
import androidx.annotation.RequiresApi
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView

/**
 * 数值步进器与颜色添加按钮的触感——**全 App 保留触感的两类地方**。
 *
 * ## 为什么只剩这一处
 *
 * 2026-12 用户反馈：「似乎所有的按钮都采用了震感反馈，这个是不对的。」
 *
 * 触感的价值在于**稀有**：它是「这个值的刻度变了」的物理回执，一旦每个按钮、
 * 每个链接、每次翻页都震一下，它就从信号退化成噪音——手指被持续打扰，
 * 真正需要被感知的「值动了」反而淹在里面。所以这里做了减法：
 *
 * - 按钮、链接、菜单项、页签、胶囊选项、图标按钮：**一律不震**。可点性由按压缩放、
 *   底色变化、水波纹表达，这些视觉回执已经足够；
 * - 「个性定制」页的五条数值调节（字号、行距、字间距、外框圆角、背景不透明度）
 *   在**每走一格**时给一下——它不是「点了按钮」，而是「数值跨了一档」；
 * - 「色彩与质感艺术」里字体颜色 / 背景颜色两行的「+」在**创建新的预设入口**时
 *   给一下——用户要求这两个添加入口和分类「添加」按钮保持一致。
 *
 * ## 强度：最低档
 *
 * 用户要求这五处的强度取最低。系统常量（`CLOCK_TICK` / `SEGMENT_TICK`）的强弱由
 * 厂商映射决定——一加 ColorOS 会把 `SEGMENT_TICK` 映射成 TICK(STRONG)，pop 感明显，
 * 所以这里不走常量，改用 [Vibrator] 自绘一段极轻的振动：
 * `VibrationEffect.createOneShot(8ms, amplitude = 1)`，amplitude 1/255 是硬件允许的
 * 最小非零振幅，读起来是「哒」而不是「咚」。
 *
 * 三个必须自己兜的边界：
 *
 * 1. **没有振幅控制的设备**（老转子马达、部分低端机）：退回 `performHapticFeedback(CLOCK_TICK)`，
 *    这是系统里最轻的一档；
 * 2. **用户关了触感**：`performHapticFeedback` 会被系统自动拦掉，但直连 [Vibrator]
 *    不会——所以这里自己读设置项 `haptic_feedback_enabled`，为 0 就整条静默。
 *    不这么写，关掉触感的用户会被这个控件独一份地打扰；
 * 3. **振动权限**：直连 [Vibrator] 需要 `android.permission.VIBRATE`（普通权限，安装即授予），
 *    已在 manifest 声明。
 */
interface AppHaptics {

    /**
     * 走一格：步进器刚把一个值推进下一档。
     *
     * 只在值**真的变了**之后调用（端点的禁用按钮走不到这里），否则「震了但没动」
     * 比不震更糟。
     */
    fun tick()
}

/**
 * 系统触感总开关的设置键。
 *
 * 用字面量而不是 `Settings.System.HAPTIC_FEEDBACK_ENABLED`：那个常量在 API 37 上已被
 * 标记 deprecated（平台没有给出替代的公开查询口——`Vibrator` 上没有「触感是否开启」
 * 的 API），但**设置键本身没变**，仍是系统里唯一的触感开关。写常量会吃一条废弃警告，
 * 而这个键自 API 3 起就没改过，字面量比那个常量更稳定。
 */
private const val HAPTIC_FEEDBACK_ENABLED_KEY = "haptic_feedback_enabled"

/**
 * 一次刻度的振动时长：8ms。再短马达来不及起振（等于没震），再长就从「哒」变成「嗡」。
 */
private const val TICK_DURATION_MS = 8L

/**
 * 振幅：1/255，硬件允许的**最小非零档**。
 *
 * 用户要求这五处取最低强度。不能填 0——0 等于不震；1 是「震感存在但最轻」的下限。
 */
internal const val TICK_AMPLITUDE = 1

/**
 * 刻度振动效果：把「最轻的一记」定义在一个地方，测试直接断言它的时长与振幅，
 * 不必去反解 `Vibrator` 收到的对象。
 *
 * [VibrationEffect] 与 `createOneShot` 都是 API 26 才有的：minSdk 是 24，所以这里
 * 必须标注 [RequiresApi]，由调用方（[SystemAppHaptics.tick]）负责 SDK_INT 判断——
 * 不标的话 lintDebug 直接报 NewApi 错误，CI 的 Android 任务会红。
 */
@RequiresApi(Build.VERSION_CODES.O)
internal fun minTickEffect(): VibrationEffect =
    VibrationEffect.createOneShot(TICK_DURATION_MS, TICK_AMPLITUDE)

/** 生产实现：最轻的一记「哒」 */
internal class SystemAppHaptics(
    private val view: View,
    private val vibrator: Vibrator?,
) : AppHaptics {

    private fun hapticFeedbackEnabled(): Boolean =
        Settings.System.getInt(
            view.context.contentResolver,
            HAPTIC_FEEDBACK_ENABLED_KEY,
            // 读不到时按「开着」处理：宁可震一下，也不要因为 ROM 缺这个键就整条失效
            1,
        ) != 0

    override fun tick() {
        if (!hapticFeedbackEnabled()) return

        val canAmplitude = vibrator != null &&
            Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            vibrator.hasAmplitudeControl()

        if (canAmplitude) {
            // API 26+：完全可控的最轻档，不吃厂商对系统常量的强度映射
            vibrator.vibrate(minTickEffect())
        } else {
            // 退回系统最轻的一档：跟随系统触感强度设置
            view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
        }
    }
}

/**
 * 测试/预览用的触感接管点：默认 null = 走 [SystemAppHaptics]。
 *
 * 只在测试里 provide，生产代码不设默认实现——默认实现会让「忘了接触感」悄悄通过。
 */
val LocalAppHaptics = staticCompositionLocalOf<AppHaptics?> { null }

/** 在组合里取 [AppHaptics]：步进器每走一格 `haptics.tick()` 一行接入 */
@Composable
fun rememberAppHaptics(): AppHaptics {
    val override = LocalAppHaptics.current
    if (override != null) return override
    val view = LocalView.current
    val context = LocalContext.current
    return remember(view, context) {
        SystemAppHaptics(view, resolveVibrator(context))
    }
}

private fun resolveVibrator(context: Context): Vibrator? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)
            ?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }
