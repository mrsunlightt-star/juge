package com.juge.app.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.foundation.layout.systemBars
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juge.app.R
import com.juge.app.ui.glass.LiquidGlassBackdrop
import com.juge.app.ui.glass.LiquidGlassBackdropHost
import com.juge.app.ui.glass.rememberLiquidGlassBackdrop
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.hazeSource
import com.juge.app.ui.theme.AppPalette
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.LocalAppDarkThemeProgress
import com.juge.app.ui.theme.darkBg

/**
 * 主界面底板：顶部森林草地插画 + 平坦页面底色，内部套 Scaffold 与纵向 Column。
 * Scaffold 只消费 `systemBars` 的顶部与左右安全区，底部让抽屉面板一直铺到屏幕最底端
 * （露出系统导航条区域也是抽屉的 `sheetBg` + 纸纹，不再有一条页面底色色差块）；
 * 各页内容自己用 `navigationBarsPadding()` 避让底部导航栏。插画画在 Scaffold 之外、
 * 从屏幕最顶端开始——这是 edge-to-edge 下的官方推荐分工（MainActivity 在所有 Android
 * 版本显式 `enableEdgeToEdge()`，旧系统行为与 15+ 一致）。
 *
 * 顶部预览区（顶栏 + 组件预览 + 提示行）固定铺森林草地插画，图像顶部是蓝天，
 * 因此顶栏文字保持白色并加一层暗压与文字阴影；页面其余部分是平坦的页面底色，
 * 底部抽屉照旧压在图像下缘。
 *
 * [heroHeight] 是顶部图片的高度，由调用方测量抽屉上沿后传入，图片下缘与抽屉上沿对齐；
 * 测到之前可先传估算值，测量完成后会自动贴合。
 * 素材是 1:1 构图：左侧树冠、右侧月亮，运行时使用 `TopCenter` 裁切并保留天空留白。
 *
 * 图片底部不做渐隐、也不做额外压暗：画面直接铺满到抽屉上沿，由抽屉的亮面与图片的
 * 明暗落差本身形成边界。
 */
@Composable
fun MainScreenBackground(
    heroHeight: Dp = 380.dp,
    /**
     * 抽屉是否仍是毛玻璃。
     *
     * 正式包恒为实底，这里传 null，背景层既不做模糊源、也不上 tint——省掉整屏每帧的
     * 实时模糊。Design Lab 包里切回毛玻璃时可传 [HazeState]，用于真机对比。
     */
    hazeState: HazeState?,
    content: @Composable ColumnScope.(LiquidGlassBackdrop) -> Unit
) {
    // 主视觉同步圆钮的液态玻璃采样源。只录 hero 一屏宽 × hero 高，
    // 不录抽屉与列表；传输到下方 pager 后按圆钮所在位置截取。
    val liquidGlassBackdrop = rememberLiquidGlassBackdrop()
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = darkBg
    ) {
        // 页面底色令牌在组合期解析成局部量：drawBehind 是绘制期 lambda，
        // 不能直接调用 @Composable 取色。
        val pageBg = darkBg
        Box(modifier = Modifier.fillMaxSize()) {
            // 背景层单独作为 hazeSource：它必须是抽屉的兄弟而不是祖先。
            // Haze 只采样「zIndex 低于最近祖先 source」的区域；source 作为祖先时
            // 它自己的区域会被过滤掉，抽屉的 hazeEffect 会静默失效（不模糊、也不上 tint）。
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (hazeState != null) Modifier.hazeSource(hazeState) else Modifier)
                    .drawBehind {
                        // 整屏平坦页面底色
                        drawRect(color = pageBg)
                    }
            ) {
                LiquidGlassBackdropHost(
                    backdrop = liquidGlassBackdrop,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    HeroBackdrop(
                        height = heroHeight,
                    )
                }
            }

            Scaffold(
                containerColor = Color.Transparent,
                // 只让出顶部/左右系统栏；底部留给抽屉铺满到屏幕边缘，避免最底部露出 darkBg 色块
                contentWindowInsets = WindowInsets.systemBars.only(
                    WindowInsetsSides.Top + WindowInsetsSides.Horizontal
                ),
            ) { innerPadding ->
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    content(liquidGlassBackdrop)
                }
            }
        }
    }
}

/**
 * 顶部森林草地插画。
 *
 * - 从屏幕最顶端开始绘制，因此状态栏区域也是蓝天；
 * - 素材是正方形构图，运行时 `TopCenter` + `Crop` 保留左侧树冠、月亮和大面积天空；
 * - 顶部加一层暗压、保证白色顶栏文字在亮蓝天空上也能读；
 * - 插画在日间经 0.85 饱和度滤镜（代码滤镜，不重编码素材）：暖纸优化后蓝天的彩度
 *   回落到与暖纸底、暖灰文字同一色温，方便以同一张图做回退对比；夜间随主题进度回到
 *   1.0，保持原图与夜间基线不变。液态玻璃录制的是本 HeroBackdrop 的绘制结果，
 *   圆钮采样源因此同步跟随当前的饱和度，不会与背景打架；
 * - 图片高度取「绘制盒高度」与「可见 hero × [HERO_IMAGE_OVERSCAN]」的较大值：
 *   前者保证圆角缺口不漏底，后者只在特别高的 hero 上保留一点构图余量；
 * - 绘制区比可见 hero 多出一个抽屉圆角高度：抽屉顶部左右圆角切出的缺口必须露出背景图。
 *   缺口若露出页面底色，它会和面板几乎同色，整块面板就被读成直角（真机反馈）。
 *   多出来的部分被面板本体盖住，只有两个圆角缺口能看见；
 * - 图片本身也至少画满这个扩展后的绘制盒：图片若在缺口下缘提前结束，剩下的几 dp 会露出
 *   浅蓝方格底，在圆角处形成一条横穿缺口的直线截断（真机反馈）；
 * - 抽屉上沿以下不再对图片做透明度渐隐：图片直接铺到扩展盒底部，被实底面板盖住，
 *   只有左右圆角缺口露出背景图；
 * - 图片底部不做压暗渐变，顶部暗压只为保证顶栏白字可读。
 */
@Composable
private fun HeroBackdrop(
    height: Dp,
) {
    val density = LocalDensity.current
    val visibleHeightPx = with(density) { height.toPx() }
    val cornerRadius = AppShape.sheetCornerRadius
    // 日间饱和度 0.85、夜间 1.0（原图），随主题进度平滑插值；
    // 夜间进度到 1 时直接不给滤镜，保证夜间像素基线与原图完全一致。
    val themeProgress = LocalAppDarkThemeProgress.current.coerceIn(0f, 1f)
    val heroSaturationFilter = remember(themeProgress) {
        if (themeProgress >= 1f) {
            null
        } else {
            ColorFilter.colorMatrix(
                ColorMatrix().apply { setToSaturation(0.85f + 0.15f * themeProgress) }
            )
        }
    }
    // 绘制盒比可见 hero 多一个抽屉圆角：圆角缺口露出的就是这张图。
    val boxHeight = height + cornerRadius
    // 图片必须盖满整个绘制盒。只按「可见高度 × 倍率」画，在常见屏幕上会比盒高少几个 dp，
    // 缺口最下缘就露出页面底色，圆角处出现一条直线截断。按盒高等比放大的额外裁切不到 2%，
    // 远不如缺口露底显眼。
    val imageHeight = maxOf(height * HERO_IMAGE_OVERSCAN, boxHeight)
    Box(
        modifier = Modifier
            .fillMaxWidth()
            // 多画一个抽屉圆角的高度：圆角缺口必须露出背景图，露页面底色就会被读成直角。
            // 多出来的部分被面板本体盖住，只有左右两个圆角缺口可见。
            .height(boxHeight)
            .clipToBounds(),
    ) {
        // requiredHeight 用来撑开绘制区：外层盒高度固定，普通 height 会被父约束收敛回原高，
        // 多绘制的高度根本不会发生（画面也就不会下移）。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeight(imageHeight),
        ) {
            Image(
                painter = painterResource(R.drawable.meadow_preview_background),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
                colorFilter = heroSaturationFilter,
                modifier = Modifier.fillMaxSize(),
            )
            // 夜间模式同一张插画整体加深压暗：顶栏白字本就带阴影，压暗后依然可读；
            // 画面变夜色森林，同时与深色抽屉玻璃的接缝落差也保持住。
            //
            // 这里必须按主题动画进度插值，不能直接读 LocalAppDarkTheme：
            // 布尔值在点击瞬间翻转，会让整块英雄图先跳到终态，而抽屉仍在渐变，
            // 用户看到的就是页面闪一下。压暗色从日间纯黑过渡到夜间页面底 #1A1A1A。
            val progress = LocalAppDarkThemeProgress.current.coerceIn(0f, 1f)
            val dimInk = lerp(Color.Black, AppPalette.Dark.darkBg, progress)
            fun alpha(light: Float, dark: Float): Float = light + (dark - light) * progress
            val heroDimStops = listOf(
                0.00f to dimInk.copy(alpha = alpha(0.38f, 0.64f)),
                0.16f to dimInk.copy(alpha = alpha(0.20f, 0.52f)),
                0.32f to dimInk.copy(alpha = alpha(0f, 0.40f)),
                1.00f to dimInk.copy(alpha = alpha(0f, 0.40f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            *heroDimStops.toTypedArray(),
                            // 渐变以可见 hero 为终点；0.32 之后保持同一压暗度到 1.00，
                            // 底部不再叠加额外压暗。
                            startY = 0f,
                            endY = visibleHeightPx,
                        )
                    ),
            )
        }
    }
}

/** 图片相对 hero 区多画的高度倍率：底部约 7% 的高光草带被裁掉，画面视觉上下移 */
private const val HERO_IMAGE_OVERSCAN = 1.07f
