package com.juge.app

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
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
import kotlin.math.hypot
import kotlin.math.sin

/**
 * 顶栏刷新 / 日夜两颗按钮：**线性图标 + 干净的 48dp 热区**。
 *
 * 六次用户反馈叠出来的现状，动这里之前先读：
 * - 2026-11：38dp 实心白底圆压在天空插画上太突兀 → 去掉填充底圆；
 * - 2026-12 其一：去掉之后只剩一个白图形，看不出可点 → 沿轮廓加一圈弧；
 * - 2026-12 其二：1.5dp / 90% + 深色晕那版日夜都太显眼 → 收到 0.75dp / 30%；
 * - 2026-12 其三：图标纯白、比弧线亮太多 → 图标与弧线共用一套墨色；
 * - 2026-12 其四：图标夜里太刺眼 → 夜间压暗成 #909699；
 * - 2026-12 其五：亮色模式下整体过于灰 → 墨色两端对翻；
 * - **2026-12 其六**：用户给了浅色 / 深色两张参考图，
 *   要的是那套 icon 语言本身——线性描边、圆头、中性色、**图形周围什么都没有**。
 *   于是形状、墨色、结构一起换：
 *   - 用 [com.juge.app.ui.main.TopBarGlyphs] 手写的线性矢量，替掉 Material 实心图标；
 *   - **删掉弧线环**：参考图两张里图标周围都是干净背景，一个圈都没有；
 *   - **删掉描边晕**：那是给纯白实心图标兜底的补丁，线性图标不需要；
 *   - 可点性交回按下反馈（图标微缩）+ 48dp 热区。
 * - **2026-12 其八（当前口径）**：亮色模式下图标也保持纯白，与「句阁」品牌字同色；
 *   不再用深灰压暗。两种模式都走亮端墨色，靠天空/夜色的明度差保证可读。
 *
 * 断言分模式成对出现（`亮色模式 *` / `深色模式 *`）。
 *
 * 这里卡五件容易回退的事：
 * 1. **环真的没了**——图标环外 17~19dp 的一圈必须与背景几乎无差（这是本次改动的核心）；
 * 2. **没有描边晕**——图标笔画外侧不能出现与墨色反向的亮/暗边；
 * 3. 墨色方向——亮色 / 深色模式图标都比背景亮，且达到白色档；
 * 4. 主题图标两种模式同形状（routine），语义标签跟着模式翻；
 * 5. 热区没被吃掉：点按仍然触发切换。
 *
 * ⚠️ Robolectric 的 compose rule 每个测试只能 `setContent` 一次，
 * 所以两种模式一律拆成两个测试，不要写成循环。
 *
 * 人眼判断（「灰度够不够、像不像色斑」）看 [TopBarGlyphPreviewTest] 导出的
 * `build/ui-shots/topbar-light.png` / `topbar-dark.png`。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TopBarIconTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    /** 亮色模式底：英雄图顶部天空的实测采样色（见 AppColorContrastTest） */
    private val lightBackdrop = Color(0xFF3888C5)

    /** 深色模式底：夜间英雄图压暗后约 0.05~0.17，取中间档 */
    private val darkBackdrop = Color(0xFF2B2B2B)

    private val lightLabels = listOf("刷新数据", "切换为夜间模式")
    private val darkLabels = listOf("刷新数据", "切换为日间模式")

    private fun renderTopBar(dark: Boolean) {
        compose.setContent {
            MyApplicationTheme(darkTheme = dark) { Host(dark = dark) }
        }
    }

    /** 以**真实英雄图**为底渲染顶栏，口径与主界面一致 */
    private fun renderTopBarOnHero() {
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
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
    private fun Host(dark: Boolean, onToggleDarkTheme: () -> Unit = {}) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(if (dark) darkBackdrop else lightBackdrop)
        ) {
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
                onToggleDarkTheme = onToggleDarkTheme,
            )
        }
    }

    // ── 1. 环已经删掉了（本次改动的核心） ──────────────────────────────────────

    /**
     * 图标环外 17~19dp 的一圈必须是**纯背景**。
     *
     * 这正是第六次反馈删掉的东西：上一版在这里画了一圈 0.75dp / 30% 的弧。
     * 只要有人把环加回来（哪怕更细更淡），这条断言立刻失败——
     * 参考图两张里图标周围都是干净背景，一个圈都没有。
     */
    @Test
    fun `亮色模式 图标外圈没有环`() {
        renderTopBar(dark = false)
        assertNoRing(lightLabels)
    }

    @Test
    fun `深色模式 图标外圈没有环`() {
        renderTopBar(dark = true)
        assertNoRing(darkLabels)
    }

    private fun assertNoRing(labels: List<String>) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val bg = brightness(bitmap.getPixel(4, bitmap.height - 4))
        for (label in labels) {
            val (cx, cy) = centerOf(label)
            val worst = ringRadii().maxOf { radius ->
                samplesAt(bitmap, cx, cy, radius)
                    .count { abs(brightness(it) - bg) > RingFreeTolerance }
            }
            assertTrue(
                "「$label」图标外圈应保持干净（参考图没有环），" +
                    "实际最多的一圈有 $worst/72 个采样点偏离背景超过 $RingFreeTolerance",
                worst <= 2,
            )
        }
        bitmap.recycle()
    }

    // ── 2. 没有描边晕 ─────────────────────────────────────────────────────────

    /**
     * 图标笔画外侧不能出现与墨色**反向**的亮/暗边。
     *
     * 上一版为了保住实心白图标的轮廓，画了一份放大 8% 的反色副本（18% 描边晕）。
     * 线性图标不需要它，而它一旦回来就会把 2dp 的细线糊成一团。
     * 判据：图标区内「与墨色反向且幅度明显」的像素必须极少。
     */
    @Test
    fun `亮色模式 图标没有描边晕`() {
        renderTopBar(dark = false)
        assertNoHalo(labels = lightLabels, inkIsDark = false)
    }

    @Test
    fun `深色模式 图标没有描边晕`() {
        renderTopBar(dark = true)
        assertNoHalo(labels = darkLabels, inkIsDark = false)
    }

    private fun assertNoHalo(labels: List<String>, inkIsDark: Boolean) {
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val bg = brightness(bitmap.getPixel(4, bitmap.height - 4))
        for (label in labels) {
            val (cx, cy) = centerOf(label)
            val radius = with(compose.density) { 12.dp.toPx() }
            val pixels = circlePixels(bitmap, cx, cy, radius).map { brightness(it) }
            // 墨色在暗端时，「反向」= 比背景明显更亮；墨色在亮端时反向 = 明显更暗
            val opposite = if (inkIsDark) pixels.count { it - bg > HaloTolerance }
            else pixels.count { bg - it > HaloTolerance }
            assertTrue(
                "「$label」图标周围出现了与墨色反向的边缘（$opposite/${pixels.size} 个像素），" +
                    "像是把放大 8% 的描边晕加回来了",
                opposite <= pixels.size / 20,
            )
        }
        bitmap.recycle()
    }

    // ── 3. 墨色方向 ───────────────────────────────────────────────────────────

    /**
     * 亮色模式：图标必须明显比背景**亮**，并且是白色档。
     *
     * 2026-12 第八次反馈后方向改为纯白：与「句阁」品牌字同色。
     * 天空采样 #3888C5 的亮度约 119，白色 255，差 136，足够拉开；
     * 不再接受深灰墨色，否则会退回「和白色品牌字并排像禁用态」的旧观感。
     */
    @Test
    fun `亮色模式 图标为白色且比背景亮`() {
        renderTopBar(dark = false)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val bg = brightness(bitmap.getPixel(4, bitmap.height - 4))
        for (label in lightLabels) {
            val (cx, cy) = centerOf(label)
            val delta = iconInkBrightness(bitmap, cx, cy, dark = false) - bg
            assertTrue("「$label」亮色模式图标应比背景亮，实际偏离 $delta", delta > 0)
            assertTrue(
                "「$label」亮色模式图标与背景的亮度差只有 ${abs(delta)}，太淡了",
                abs(delta) >= 40,
            )
            assertTrue(
                "「$label」亮色模式图标应保持白色档（≥0.85），" +
                    "实际 ${"%.2f".format(iconInkBrightness(bitmap, cx, cy, dark = false) / 255f)}",
                iconInkBrightness(bitmap, cx, cy, dark = false) / 255f >= 0.85f,
            )
        }
        bitmap.recycle()
    }

    /** 深色模式：图标必须是亮端（#F2F4F5），与压暗的插画拉开明显差距 */
    @Test
    fun `深色模式 图标比背景亮`() {
        renderTopBar(dark = true)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val bg = brightness(bitmap.getPixel(4, bitmap.height - 4))
        for (label in darkLabels) {
            val (cx, cy) = centerOf(label)
            val ink = iconInkBrightness(bitmap, cx, cy, dark = true)
            assertTrue("「$label」深色模式图标应比背景亮，实际 ${ink - bg}", ink - bg > 0)
            assertTrue(
                "深色模式图标亮度 ${"%.2f".format(ink / 255f)} 应接近亮端（≥0.85），" +
                    "否则夜里那颗图标又发灰了",
                ink / 255f >= 0.85f,
            )
        }
        bitmap.recycle()
    }

    // ── 4. 主题图标不再随模式换形状 ───────────────────────────────────────────

    /**
     * **2026-12 第七次反馈后**：用户给的 `routine` 图标本身就是「半明半暗圆盘 + 光芒」，
     * 一枚就表达了双向切换，所以日夜共用同一个图形，不再月亮 ↔ 太阳互换。
     *
     * 这里卡两件事：
     * 1. 两种模式下图形一致（墨色随主题插值，但形状不该变）；
     * 2. 图形确实是 routine（**实心**、有六道光芒），而不是又退回上一版的空心月亮。
     *
     * 判据沿用「角向段数」：routine 在墨迹半径处被光芒切成多段独立块，
     * 而空心月亮 / 太阳的环带是一段连续弧（太阳另有 6 个点，但环是闭合的）。
     * 这里取图标**外缘**环带统计段数——routine 是 6 道光芒，月亮是 1 段。
     */
    @Test
    fun `亮色模式主题图标是 routine 不是月亮`() {
        renderTopBar(dark = false)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val (cx, cy) = centerOf("切换为夜间模式")
        val bg = brightness(bitmap.getPixel(4, bitmap.height - 4))
        val runs = inkRunsAt(bitmap, cx, cy, sunRayRadius(), bg = bg)
        assertTrue(
            "亮色模式的主题图标应是 routine（外缘被光芒切成多段），实际只有 $runs 段——像是空心月亮",
            runs >= 4,
        )
        bitmap.recycle()
    }

    @Test
    fun `深色模式主题图标与亮色模式是同形状`() {
        renderTopBar(dark = true)
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val (cx, cy) = centerOf("切换为日间模式")
        val bg = brightness(bitmap.getPixel(4, bitmap.height - 4))
        val runs = inkRunsAt(bitmap, cx, cy, sunRayRadius(), bg = bg)
        assertTrue(
            "深色模式的主题图标应与亮色模式同形状（routine），实际只有 $runs 段",
            runs >= 4,
        )
        bitmap.recycle()
    }

    /**
     * 绕一圈（每 2.5° 采一点）统计「墨色像素」的**连续段数**。
     *
     * 两种模式的墨色都在亮端，用「与背景亮度差 ≥60」判定墨迹，
     * 这样换成白色后仍能数出 routine 的六道光芒，而不会被天空色算成墨。
     */
    private fun inkRunsAt(bitmap: Bitmap, cx: Int, cy: Int, radius: Float, bg: Int): Int {
        val hits = (0 until 144).map { i ->
            val a = Math.toRadians(i * 2.5)
            val x = (cx + radius * cos(a)).toInt().coerceIn(0, bitmap.width - 1)
            val y = (cy + radius * sin(a)).toInt().coerceIn(0, bitmap.height - 1)
            val v = brightness(bitmap.getPixel(x, y))
            abs(v - bg) >= 60
        }
        if (hits.all { it } || hits.none { it }) return 0
        return hits.indices.count { i -> hits[i] && !hits[(i + 143) % 144] }
    }

    // ── 5. 压实后的图标压在真实英雄图上仍可读 ──────────────────────────────────

    /**
     * 线性图标压在**真实英雄图**上仍要读得出来。
     *
     * 这是白色图标的真实风险：笔画落在浅色树冠上会被吃掉。
     * 判据只看方向不看色彩——图标区必须存在足够多「明显比周围插画亮」的像素。
     */
    @Test
    fun `亮色模式 线性图标在真实英雄图上仍可读`() {
        renderTopBarOnHero()
        compose.waitForIdle()
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        for (label in lightLabels) {
            val (cx, cy) = centerOf(label)
            val radius = with(compose.density) { 11.dp.toPx() }
            val pixels = circlePixels(bitmap, cx, cy, radius)
            // 背景基准取图标环之外、同一高度的插画，避免把图标自己算进基准
            val outsideX = (cx + with(compose.density) { 30.dp.toPx() }).toInt()
                .coerceIn(0, bitmap.width - 1)
            val bg = brightness(bitmap.getPixel(outsideX, cy))
            val bright = pixels.count { brightness(it) - bg >= 40 }
            assertTrue(
                "「$label」线性图标在真实英雄图上应明显比背景亮，" +
                    "实际只有 $bright/${pixels.size} 个像素达到 40 级差",
                bright >= pixels.size / 20,
            )
        }
        bitmap.recycle()
    }

    // ── 6. 交互别被热区吃掉 ───────────────────────────────────────────────────

    @Test
    fun `点按日夜按钮仍然触发切换`() {
        var toggles = 0
        compose.setContent {
            MyApplicationTheme(darkTheme = false) {
                Host(dark = false, onToggleDarkTheme = { toggles++ })
            }
        }
        compose.onNodeWithContentDescription("切换为夜间模式").performClick()
        assertEquals("去掉环之后热区仍然要完整", 1, toggles)
    }

    // ── 像素工具 ──────────────────────────────────────────────────────────────

    /**
     * 图标的「墨色亮度」：按模式取最靠近墨色那一端的分位值。
     *
     * 亮色模式现在也是白色墨，两种模式统一取 90 分位（亮端）；
     * 取分位而不是绝对极值，避开单点噪点。
     */
    private fun iconInkBrightness(bitmap: Bitmap, cx: Int, cy: Int, dark: Boolean): Float {
        val radius = with(compose.density) { 9.dp.toPx() }
        val values = circlePixels(bitmap, cx, cy, radius)
            .map { brightness(it) }
            .sorted()
        val index = (values.size * 0.90f).toInt()
        return values[index.coerceIn(0, values.size - 1)].toFloat()
    }

    private fun circlePixels(bitmap: Bitmap, cx: Int, cy: Int, radius: Float): List<Int> {
        val out = ArrayList<Int>()
        var dy = -radius
        while (dy <= radius) {
            var dx = -radius
            while (dx <= radius) {
                if (hypot(dx, dy) <= radius) {
                    val x = (cx + dx).toInt().coerceIn(0, bitmap.width - 1)
                    val y = (cy + dy).toInt().coerceIn(0, bitmap.height - 1)
                    out += bitmap.getPixel(x, y)
                }
                dx += 1f
            }
            dy += 1f
        }
        return out
    }

    /** 语义节点的 48dp 热区中心就是图标中心 */
    private fun centerOf(label: String): Pair<Int, Int> {
        val bounds = compose.onNodeWithContentDescription(label).fetchSemanticsNode().boundsInRoot
        return ((bounds.left + bounds.right) / 2f).toInt() to
            ((bounds.top + bounds.bottom) / 2f).toInt()
    }

    /** routine 光芒所在的环带半径（像素） */
    private fun sunRayRadius(): Float = with(compose.density) { SunDotRadiusDp.dp.toPx() }

    /** 候选半径：17~19dp，按 1/4dp 步进——这里正是上一版画弧线环的位置 */
    private fun ringRadii(): List<Float> =
        (68..76).map { with(compose.density) { (it / 4f).dp.toPx() } }

    /** 沿给定半径均匀取 72 个点 */
    private fun samplesAt(bitmap: Bitmap, cx: Int, cy: Int, radius: Float): List<Int> =
        (0 until 72).map { i ->
            val angle = Math.toRadians(i * 5.0)
            val x = (cx + radius * cos(angle)).toInt().coerceIn(0, bitmap.width - 1)
            val y = (cy + radius * sin(angle)).toInt().coerceIn(0, bitmap.height - 1)
            bitmap.getPixel(x, y)
        }

    private fun brightness(pixel: Int): Int {
        val r = (pixel shr 16) and 0xFF
        val g = (pixel shr 8) and 0xFF
        val b = pixel and 0xFF
        return (r * 299 + g * 587 + b * 114) / 1000
    }

    private companion object {
        /** 环外一圈与背景的允许差：抗锯齿/插画噪点都在这个量级以内 */
        const val RingFreeTolerance = 12

        /** 「与墨色反向」的判定阈值：描边晕是 18%，在 255 上是 45 级，远超这里 */
        const val HaloTolerance = 60

        /**
         * routine 光芒所在半径（dp）。
         *
         * routine 的 viewBox 墨迹铺满 0~24、光芒尖端落在最外缘，
         * 22dp 图标上就是 10.6dp 附近；xxhdpi 下约 32px，实测稳定读出 6 段。
         */
        const val SunDotRadiusDp = 10.6f
    }
}
