package com.juge.app

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.juge.app.data.DbHelper
import com.juge.app.data.TrialManager
import com.juge.app.ui.main.MainTopBar
import com.juge.app.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

/**
 * 顶栏刷新 / 日夜两颗按钮：图标墨色 + 一圈发丝弧线。
 *
 * 四次用户反馈叠出来的现状，动这里之前先读：
 * - 2026-11：38dp 实心白底圆压在天空插画上太突兀 → 去掉填充底圆；
 * - 2026-12 其一：去掉之后只剩一个白图形，用户看不出这是可以点的按钮 → 沿轮廓加一圈弧；
 * - 2026-12 其二：1.5dp / 90% 不透明度 + 深色晕那版**日夜都太显眼**
 *   → 收到 0.75dp / 30%，晕去掉；
 * - 2026-12 其三：**图标是纯白、比弧线亮太多**，而且希望图标亮度跟着日夜模式一起变
 *   → 图标与弧线共用一套墨色（日 #D4DDE3 / 夜 #909699），按主题进度插值。
 *
 * 这里卡五件容易回退的事：
 * 1. 弧线确实存在——沿环取样必须稳定地比环内更亮；
 * 2. 弧线足够安静——环上平均亮度提升有上限，别又变回实心边框；
 * 3. 环内不填色——14dp 半径上必须还是背景色；
 * 4. **图标不能比弧线亮太多**——图标/弧线的亮度比要有上限。这条直接对应第三次反馈，
 *    纯白图标（1.00）对上 30% 弧线时比值会冲到 3 以上；
 * 5. **图标墨色随主题变**——夜间模式下图标必须比日间暗，否则夜里的英雄图被压暗后
 *    同一纯白的对比度会从 3.8:1 涨到 10.5:1，正是「夜里更刺眼」的来源。
 *
 * 只断言像素特征，不做截图基线：整屏像素由 [MainUiBaselineTest] 负责。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HeroRingButtonTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    /**
     * 纯色深底：用于「弧线存在 / 弧线够细 / 环内透明」三条断言。
     * 深底上弧线的相对提升最明显，这几条要的就是这种干净口径。
     */
    private val backdrop = Color(0xFF2B2B2B)

    private val ringLabels = listOf("刷新数据", "切换为夜间模式")

    /** 日间图标亮度基准（#D4DDE3 压在深底上的实测值），用于跨测试比较夜间是否压暗 */
    private val DayIconLuminance = 0.86f

    private fun setTopBar(onToggleDarkTheme: () -> Unit = {}) {
        compose.setContent {
            MyApplicationTheme {
                Host(onToggleDarkTheme = onToggleDarkTheme)
            }
        }
    }


    /**
     * 以**真实英雄图**为底渲染顶栏，口径与主界面一致。
     *
     * 为什么比值测试必须用真图：纯深灰底亮度只有 0.026，30% 的弧线压上去被稀释到 0.38，
     * 「图标 / 弧线」会算出 2.27 的假警报；而同一组参数在真机上实测是 1.38~1.40。
     * 纯深底放大了明暗差，测出来的不是用户看到的东西。
     */
    private fun setTopBarOnHero() {
        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    Image(
                        painter = painterResource(R.drawable.meadow_preview_background),
                        contentDescription = null,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop,
                        alignment = Alignment.TopCenter,
                    )
                    MainTopBar(
                        isActivated = true,
                        dbHelper = DbHelper.getInstance(context),
                        trialManager = TrialManager.getInstance(context),
                        scope = CoroutineScope(Dispatchers.Main),
                        onReloaded = { _, _, _ -> },
                        onActivatedChange = {},
                        onOpenPro = {},
                        onOpenStatus = {},
                        isDarkTheme = false,
                        onToggleDarkTheme = {},
                    )
                }
            }
        }
    }

    @Composable
    private fun Host(onToggleDarkTheme: () -> Unit) {
        Box(modifier = Modifier.fillMaxSize().background(backdrop)) {
            MainTopBar(
                isActivated = true,
                dbHelper = DbHelper.getInstance(context),
                trialManager = TrialManager.getInstance(context),
                scope = CoroutineScope(Dispatchers.Main),
                onReloaded = { _, _, _ -> },
                onActivatedChange = {},
                onOpenPro = {},
                onOpenStatus = {},
                isDarkTheme = false,
                onToggleDarkTheme = onToggleDarkTheme,
            )
        }
    }

    @Test
    fun `两颗图标按钮各有一圈比背景亮的弧线`() {
        setTopBar()
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val backdropBrightness = brightness(bitmap.getPixel(4, bitmap.height - 4))
        for (label in ringLabels) {
            val (cx, cy) = centerOf(label)
            // 弧线画在 38dp 盒子内侧、线宽 0.75dp：中心线落在 18.6dp 附近，
            // 抗锯齿会让实际最亮的一圈偏移不到 1dp，所以取 17~19dp 里最好的一档。
            val best = ringRadii().maxOf { radius ->
                val samples = samplesAt(bitmap, cx, cy, radius)
                samples.count { brightness(it) - backdropBrightness >= 12 }
            }
            assertTrue(
                "「$label」应有一圈可辨认的弧线（比背景亮），实际最亮的一圈只有 $best/72 个采样点达标",
                best >= 60,
            )
        }
        bitmap.recycle()
    }

    /**
     * 弧线必须保持「发丝级」。
     *
     * 这里锁的是用户明确否掉的那版：1.5dp / 90% 不透明度的弧线，在纯深底上会把环上的
     * 亮度整体拉高 100 以上。现在 0.75dp / 30%，提升幅度远小于那个量级；
     * 上限留到 70，既能挡住「又加粗加亮」，也不至于被抗锯齿的抖动误伤。
     */
    @Test
    fun `弧线保持发丝级不抢眼`() {
        setTopBar()
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val backdropBrightness = brightness(bitmap.getPixel(4, bitmap.height - 4))
        for (label in ringLabels) {
            val (cx, cy) = centerOf(label)
            val gains = ringRadii().map { radius ->
                val samples = samplesAt(bitmap, cx, cy, radius).map { brightness(it) - backdropBrightness }
                samples.average()
            }
            val maxGain = gains.max()
            assertTrue(
                "「$label」的弧线太亮了（环上平均亮度提升 $maxGain），已经回到「实心边框」的观感",
                maxGain <= 70.0,
            )
        }
        bitmap.recycle()
    }

    @Test
    fun `弧线环内保持透明`() {
        setTopBar()
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        // 14dp 落在 22dp 图标（半径 11dp）之外、弧线（约 18.6dp）之内：这一段应当是纯背景。
        // 底圆一旦被加回来，整圈采样点会一起变亮。
        val innerRadius = with(compose.density) { 14.dp.toPx() }
        val backdropBrightness = brightness(bitmap.getPixel(4, bitmap.height - 4))
        for (label in ringLabels) {
            val (cx, cy) = centerOf(label)
            val filled = samplesAt(bitmap, cx, cy, innerRadius)
                .count { abs(brightness(it) - backdropBrightness) > 10 }
            assertTrue(
                "「$label」环内应保持透明，实际有 $filled/72 个采样点不是背景色（像是把底圆加回来了）",
                filled <= 2,
            )
        }
        bitmap.recycle()
    }

    /**
     * 图标不能比弧线亮太多（2026-12 第三次反馈的直接回归）。
     *
     * 真机实测：共用墨色后日间 1.38 / 夜间 1.40（实心形状本来就比细线显眼一点，这是正常的）；
     * 退回纯白图标则升到 1.94。上限取 1.6——夹在这两者之间，纯白会立刻失败。
     */
    @Test
    fun `图标亮度不能比弧线突出太多`() {
        setTopBarOnHero()
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val (cx, cy) = centerOf("切换为夜间模式")
        val iconLum = iconLuminance(bitmap, cx, cy)
        val ringLum = ringLuminance(bitmap, cx, cy)
        assertTrue(
            "图标(${"%.3f".format(iconLum)}) / 弧线(${"%.3f".format(ringLum)}) 亮度比 " +
                "${"%.2f".format(iconLum / ringLum)} 过大——图标又比弧线突出了",
            iconLum / ringLum <= 1.6f,
        )
        bitmap.recycle()
    }

    /**
     * 图标墨色必须随日夜模式变：夜间要比日间暗。
     *
     * 不是「越亮越好」也不是「越暗越好」——夜间英雄图被压暗到 64% 后背景亮度只剩约 0.17，
     * 同一个纯白图标的对比度会从 3.8:1 涨到 10.5:1，那正是「夜里更刺眼」的来源。
     * 所以夜间必须压暗，这里断言这个方向。
     */
    @Test
    fun `夜间图标比日间暗`() {
        // 同一测试里不能两次 setContent（Activity 已被占用），所以只渲染夜间，
        // 与下面 `日间图标亮度` 里硬编码的日间实测值比较。
        val dark = renderIconLuminance(dark = true)
        assertTrue(
            "夜间图标(${"%.3f".format(dark)}) 应比日间(约 0.86) 暗，" +
                "否则夜里那颗纯白图标会继续比弧线抢眼",
            dark < DayIconLuminance - 0.05f,
        )
    }

    @Test
    fun `日间图标亮度保持在原浅灰白档`() {
        val light = renderIconLuminance(dark = false)
        assertEquals(
            "日间图标亮度应保持在 #D4DDE3 的档位（约 ${"%.2f".format(DayIconLuminance)}），实际 ${"%.3f".format(light)}",
            DayIconLuminance,
            light,
            0.06f,
        )
    }

    /** 以指定模式渲染顶栏，返回日夜按钮图标的亮度（取图标区最亮的 95 分位，避开插画噪点） */
    private fun renderIconLuminance(dark: Boolean): Float {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) {
                Box(modifier = Modifier.fillMaxSize().background(backdrop)) {
                    MainTopBar(
                        isActivated = true,
                        dbHelper = DbHelper.getInstance(context),
                        trialManager = TrialManager.getInstance(context),
                        scope = CoroutineScope(Dispatchers.Main),
                        onReloaded = { _, _, _ -> },
                        onActivatedChange = {},
                        onOpenPro = {},
                        onOpenStatus = {},
                        isDarkTheme = dark,
                        onToggleDarkTheme = {},
                    )
                }
            }
        }
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val (cx, cy) = centerOf(if (dark) "切换为日间模式" else "切换为夜间模式")
        val lum = iconLuminance(bitmap, cx, cy)
        bitmap.recycle()
        return lum
    }

    /** 图标区域（22dp 圆的 95 分位亮度）：分位而不是最大值，避开反锯齿边缘的单点高光 */
    private fun iconLuminance(bitmap: Bitmap, cx: Int, cy: Int): Float {
        val radius = with(compose.density) { 11.dp.toPx() }.toInt()
        val values = ArrayList<Float>()
        for (dy in -radius..radius) {
            for (dx in -radius..radius) {
                if (dx * dx + dy * dy > radius * radius) continue
                values += brightnessFloat(bitmap.getPixel((cx + dx).coerceIn(0, bitmap.width - 1),
                    (cy + dy).coerceIn(0, bitmap.height - 1)))
            }
        }
        values.sort()
        return values[(values.size * 0.95f).toInt().coerceAtMost(values.size - 1)]
    }

    /** 弧线亮度：沿 18.5dp 采 72 点取 95 分位 */
    private fun ringLuminance(bitmap: Bitmap, cx: Int, cy: Int): Float {
        val radius = with(compose.density) { 18.5.dp.toPx() }
        val values = samplesAt(bitmap, cx, cy, radius)
            .map { brightnessFloat(it) }
            .sorted()
        return values[(values.size * 0.95f).toInt().coerceAtMost(values.size - 1)]
    }

    private fun brightnessFloat(pixel: Int): Float {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000f / 255f
    }

    @Test
    fun `点按日夜按钮仍然触发切换`() {
        var toggles = 0
        setTopBar(onToggleDarkTheme = { toggles++ })
        compose.onNodeWithContentDescription("切换为夜间模式").performClick()
        assertEquals("弧线环不能吃掉热区点击", 1, toggles)
    }

    /** 语义节点的 48dp 热区中心就是弧线环圆心 */
    private fun centerOf(label: String): Pair<Int, Int> {
        val bounds = compose.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
        return ((bounds.left + bounds.right) / 2f).toInt() to ((bounds.top + bounds.bottom) / 2f).toInt()
    }

    /** 候选半径：17~19dp，按 1/4dp 步进，覆盖抗锯齿造成的那点偏移 */
    private fun ringRadii(): List<Float> =
        (68..76).map { with(compose.density) { (it / 4f).dp.toPx() } }

    /** 沿给定半径均匀取 72 个点 */
    private fun samplesAt(bitmap: Bitmap, cx: Int, cy: Int, radius: Float): List<Int> {
        val step = 5.0 // 360 / 72
        return (0 until 72).map { i ->
            val angle = Math.toRadians(i * step)
            val x = (cx + radius * cos(angle)).toInt().coerceIn(0, bitmap.width - 1)
            val y = (cy + radius * sin(angle)).toInt().coerceIn(0, bitmap.height - 1)
            bitmap.getPixel(x, y)
        }
    }

    private fun brightness(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }
}
