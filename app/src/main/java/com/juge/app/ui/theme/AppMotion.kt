package com.juge.app.ui.theme

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.gestures.FlingBehavior
import androidx.compose.foundation.gestures.ScrollScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import kotlin.math.abs
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.TweenSpec
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.IntSize

/**
 * 全 App 的动效令牌。
 *
 * 统一原则：
 * - **位移类动效一律走弹簧**（[standard]/[emphasized]/[entrance]/[resize]）。
 *   Tween 没有速度概念，动画到终点就硬生生停住，物体没有质量；
 *   弹簧的起止速度连续，这是「跟手」「活」的物理来源（iOS 全线弹簧的用意）。
 * - 颜色、透明度这类无位置变化的状态过渡仍走 tween（[color]/[fast]），
 *   颜色插值不需要惯性，弹簧反而拖尾。
 * - 按压缩放走 [press]，松手带回一点回弹，是「按到了实体」的触觉暗示。
 */
object AppMotion {

    /**
     * 系统是否允许播放动画。
     *
     * 用户在开发者选项把「动画时长缩放」关掉、或在无障碍里开「移除动画」时，
     * `ANIMATOR_DURATION_SCALE` 会是 0。此时按压回弹、菜单放大、翻页弹簧
     * 都应当**直接落位**，而不是照原速播完——不然「去除动画」这个系统偏好
     * 在本 App 里等于没有生效。
     *
     * 在 [com.juge.app.JugeApplication.onCreate] 里按进程读一次：这是设备级设置，
     * 不是界面状态；用户改完设置再回到 App 会走一次新的进程启动。
     */
    @Volatile
    var systemAnimationsEnabled: Boolean = true
        private set

    /** 读一次系统动画开关（API 24+ 都有 ANIMATOR_DURATION_SCALE，比 areAnimatorsEnabled 覆盖面广） */
    fun refreshSystemAnimations(context: android.content.Context) {
        val scale = runCatching {
            android.provider.Settings.Global.getFloat(
                context.contentResolver,
                android.provider.Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            )
        }.getOrDefault(1f)
        systemAnimationsEnabled = scale != 0f
    }

    /** 颜色过渡时长（tween 专用档位） */
    const val FastMs = 140
    const val StandardMs = 220
    /** 全屏日夜切换：大块明暗变化需要比普通控件颜色过渡更从容 */
    const val ThemeMs = 420

    /** 按压缩放：轻微回弹，只做触感提示 */
    const val PressedScale = 0.97f

    val easing = FastOutSlowInEasing
    val decelerate = LinearOutSlowInEasing

    /**
     * 标准弹簧：临界阻尼、中等刚度。选中态、边框宽度、指示器位移等
     * 「点到即止」的位移都走这一档——到位干脆，不弹跳、不拖沓。
     */
    fun <T> standard(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 380f,
    )

    /** 强调弹簧：更低的刚度拉长过程，展开/收起等大块内容的运动感 */
    fun <T> emphasized(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessLow,
    )

    /** 进场弹簧：一次性入场，稍带一点点柔（比 standard 更缓） */
    fun <T> entrance(): SpringSpec<T> = spring(
        dampingRatio = 0.9f,
        stiffness = Spring.StiffnessMediumLow,
    )

    /**
     * 列表重排让位：比标准弹簧更硬，且完全不回弹。
     *
     * 拖拽排序时相邻卡片会连续、反复地换位；用 [entrance] 那种带阻尼比的软弹簧，
     * 一次让位要弹四百毫秒，快速拖过几行时多张卡同时朝不同方向回弹，画面会读成
     * 「抖/眼花」。这一档只负责「快速挪开让路」：无过冲、约 150ms 到位。
     * 拖拽项本身仍由 graphicsLayer 钉在指尖，不参与这个动画。
     */
    fun <T> reorder(): SpringSpec<T> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = 900f,
    )

    /** 按压缩放：按下瞬间跟手、松手轻微回弹 */
    val press: AnimationSpec<Float> = spring(
        dampingRatio = 0.6f,
        stiffness = Spring.StiffnessMedium,
    )

    /** 点击落点：松手后先过冲到 [PressedReleaseOvershoot]，再回到 1（「弹一下」） */
    const val PressedReleaseOvershoot = 1.03f

    val releaseBounce: AnimationSpec<Float> = spring(
        dampingRatio = 0.3f,
        stiffness = Spring.StiffnessMedium,
    )

    /** 颜色过渡（选中态、边框、文字色）：无位移，不需要惯性 */
    val color: TweenSpec<Color> = tween(durationMillis = StandardMs, easing = easing)

    /** 短促淡入淡出：折叠面板的 fade 等次要透明度过渡 */
    fun <T> fast(): TweenSpec<T> = tween(durationMillis = FastMs, easing = easing)

    /** 高度自适应：控件显示/隐藏时不要瞬移 */
    val resize: FiniteAnimationSpec<IntSize> = spring(
        dampingRatio = Spring.DampingRatioNoBouncy,
        stiffness = Spring.StiffnessMediumLow,
    )

    /**
     * 滚动惯性摩擦系数。Compose 默认用 splineBasedDecay（原生 feel），
     * 但 ColorOS 系统应用的滑行更长更缓——手一松还能多滑半屏，参照系差异会读成"不够顺"。
     * 这里用指数衰减并取更低的摩擦（<1 滑得更远），向系统手感靠拢；数值经真机对比调校。
     */
    private const val FlingFrictionMultiplier = 0.75f

    /**
     * 全 App 列表统一的 fling 行为：指数衰减 + 滚动边界判定。
     * 用法：LazyColumn(flingBehavior = rememberAppFlingBehavior())
     */
    @Composable
    fun rememberAppFlingBehavior(): FlingBehavior = remember {
        object : FlingBehavior {
            override suspend fun ScrollScope.performFling(initialVelocity: Float): Float {
                var lastValue = 0f
                val state = AnimationState(initialValue = 0f, initialVelocity = initialVelocity)
                state.animateDecay(exponentialDecay(FlingFrictionMultiplier)) {
                    val delta = value - lastValue
                    val consumed = scrollBy(delta)
                    lastValue = value
                    // 撞到内容边界：吃掉剩余惯性，不要继续空转
                    if (abs(delta - consumed) > 0.5f) cancelAnimation()
                }
                return state.velocity
            }
        }
    }
}
