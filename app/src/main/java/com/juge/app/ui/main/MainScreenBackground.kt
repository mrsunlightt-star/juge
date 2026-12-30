package com.juge.app.ui.main

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredHeight
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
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
import com.juge.app.ui.theme.paperTexture

/**
 * 主界面底板：顶部森林草地插画 + 平坦页面底色，内部套 Scaffold 与纵向 Column。
 * Scaffold 用默认的 `contentWindowInsets = systemBars` 消费顶部/底部安全区，而插画画在
 * Scaffold 之外、从屏幕最顶端开始——这是 edge-to-edge 下的官方推荐分工
 * （MainActivity 在所有 Android 版本显式 `enableEdgeToEdge()`，旧系统行为与 15+ 一致）。
 *
 * 顶部预览区（顶栏 + 组件预览 + 提示行）固定铺森林草地插画，图像顶部是蓝天，
 * 因此顶栏文字保持白色并加一层暗压与文字阴影；页面其余部分是平坦的页面底色，
 * 底部抽屉照旧压在图像下缘。
 *
 * [heroHeight] 是顶部图片的高度，由调用方测量抽屉上沿后传入，图片下缘与抽屉上沿对齐；
 * 测到之前可先传估算值，测量完成后会自动贴合。
 * 素材是 1:1 构图：左侧树冠、右侧月亮，运行时使用 `TopCenter` 裁切并保留天空留白。
 *
 * 图片底部不再渐隐到 [darkBg]：那样画面会一路"溶"进抽屉的填充色，接缝两侧色值完全相同，
 * 边界也就消失了。现在改为在最后约 10% 的高度把画面压暗，图片下缘因此比画面整体更深、
 * 抽屉比它更亮，接缝处重新出现明暗落差；这段压暗同时充当抽屉上沿的投影带。
 * 图片下缘以下铺平坦的页面底色：纯色没有渐变可抖，半透明面板后面恢复干净
 * （面板的「透」由顶边模糊的图片带提供）。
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
                    .paperTexture()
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
                containerColor = Color.Transparent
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
 * - 从抽屉上沿往下，图片（连同底部压暗）渐隐到透明：图片下缘的硬边即使正好落在缺口底部，
 *   也会透过毛玻璃显成一条横线，并在圆角最下端与圆弧相交。渐隐只发生在抽屉上沿以下，
 *   接缝处的明暗落差保留；
 * - 接缝两侧必须有色差：页面底色是暖纸底 [darkBg]，图片若淡出到它，边界就没了。现在最后约 10%
 *   改为向下压暗（最深处 20% 黑）：图片下缘比画面整体更深，抽屉的亮面才立得起来，
 *   这段压暗也正好替代抽屉自己的上沿投影。
 */
@Composable
private fun HeroBackdrop(
    height: Dp,
) {
    val density = LocalDensity.current
    val visibleHeightPx = with(density) { height.toPx() }
    val cornerRadius = AppShape.sheetCornerRadius
    val fadeHeightPx = with(density) { cornerRadius.toPx() }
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
        // 画面与底部压暗先合成到同一个离屏层，再整体向下渐隐。
        // 渐隐从抽屉上沿开始，接缝处的色差不受影响。
        // requiredHeight 用来撑开离屏层：外层盒高度固定，普通 height 会被父约束收敛回原高，
        // 多绘制的余量根本不会发生（画面也就不会下移）。
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .requiredHeight(imageHeight)
                .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                .drawWithContent {
                    drawContent()
                    drawRect(
                        brush = Brush.verticalGradient(
                            0f to Color.Black,
                            1f to Color.Transparent,
                            startY = visibleHeightPx,
                            endY = visibleHeightPx + fadeHeightPx,
                        ),
                        blendMode = BlendMode.DstIn,
                    )
                },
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
                0.90f to dimInk.copy(alpha = alpha(0f, 0.40f)),
                1.00f to dimInk.copy(alpha = alpha(0.20f, 0.48f)),
            )
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            *heroDimStops.toTypedArray(),
                            // 渐变以可见 hero 为终点，下方多画的圆角带继续沿用最深压暗色。
                            // 若按扩展后的总高做渐变，面板上沿只走到约 92%，压暗会被稀释掉。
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
