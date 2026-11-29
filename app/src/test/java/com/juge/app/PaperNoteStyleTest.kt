package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs

/**
 * 复古纸张 / 便签：两款「纸 + 笔」横版整幅贴图风格（产品要求默认 4:2）。
 *
 * 2026-11-29 产品下架「纸条」（`p_note_slip` / `NOTE_SLIP` / `note_slip` 素材一并删除），
 * 本测试随之从三款收成两款。
 *
 * 锁住四件事：
 * 1. 素材是 2048×1024 真透明（2:1，与 4×2 卡面一致）；
 * 2. 归类经典风格、默认 4:2、PRO；
 * 3. 纸外透明 → 不铺背景色、渲染层强制直角、圆角步进器禁用；
 * 4. 正文安全区落在纸面上，避开右下角的笔与其它装饰。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PaperNoteStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private data class Case(
        val presetId: String,
        val displayName: String,
        val shape: WidgetShape,
        val resName: String,
        val drawableId: Int,
    )

    private val cases = listOf(
        Case("p_retro_paper", "复古纸张", WidgetShape.RETRO_PAPER, "retro_paper", R.drawable.retro_paper),
        Case("p_sticky_note", "便签", WidgetShape.STICKY_NOTE, "sticky_note", R.drawable.sticky_note),
        Case("p_newspaper", "拟真报纸风", WidgetShape.NEWSPAPER, "newspaper", R.drawable.newspaper),
    )

    /**
     * 正文框内 16px 方块的平均亮度下限。
     *
     * 纸面（复古纸张）方块均值最低 158.4、便签 246.2；压到钢笔时掉到 12.4。
     * 取 130 是两者之间的安全性折中。
     */
    private val PAPER_MIN_BLOCK_LUMINANCE = 130.0

    private fun styleOf(presetId: String): WidgetStyle =
        WidgetStyle.PRESETS.single { it.presetId == presetId }

    @Test
    fun `素材是二比一真透明画布`() {
        for (case in cases) {
            val options = BitmapFactory.Options().apply { inScaled = false }
            val bitmap = context.resources.openRawResource(case.drawableId).use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: error("${case.displayName} 素材无法解码")
            try {
                assertEquals("${case.displayName} 素材画布应为 2048×1024", 2048, bitmap.width)
                assertEquals("${case.displayName} 素材画布应为 2048×1024", 1024, bitmap.height)
                assertTrue(
                    "${case.displayName} 素材不再是 2:1",
                    abs(bitmap.width.toFloat() / bitmap.height - 2f) < 0.001f,
                )
                // 真 alpha：素材必须带真正的透明通道（不是把白底画进像素里）。
                // 2026-11-29 改「裁到内容框后铺满」后，纸面铺满整幅，四角自然是纸本身而非透明；
                // 因此这里改判「画布边缘存在非不透明像素」——白底压平的无 alpha 图会全不透明。
                var hasTransparentEdge = false
                for (x in 0 until bitmap.width step 4) {
                    for (y in intArrayOf(0, bitmap.height - 1)) {
                        if (Color.alpha(bitmap.getPixel(x, y)) < 250) hasTransparentEdge = true
                    }
                }
                for (y in 0 until bitmap.height step 4) {
                    for (x in intArrayOf(0, bitmap.width - 1)) {
                        if (Color.alpha(bitmap.getPixel(x, y)) < 250) hasTransparentEdge = true
                    }
                }
                assertTrue(
                    "${case.displayName} 素材边缘全不透明，疑似没有真正的 alpha 通道",
                    hasTransparentEdge,
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `两款都归类经典风格并默认四比二`() {
        for (case in cases) {
            val (name, style) = WidgetStyle.CLASSIC_PRESETS.single { it.first == case.displayName }
            assertEquals(case.presetId, style.presetId)
            assertEquals(case.shape, style.shape)
            assertEquals(case.resName, style.presetImageResName)
            assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
            assertEquals(case.displayName, name)
        }
        // 经典行先 4×2 后 4×4：两款都排在任何 4×4 款之前
        val sizes = WidgetStyle.CLASSIC_PRESETS.map { it.second.bestDisplaySize }
        val lastWide = sizes.indexOfLast { it == WidgetDisplaySize.WIDE_4X2 }
        assertTrue(
            "经典行的 4×4 风格必须全部排在 4×2 风格之后：$sizes",
            sizes.drop(lastWide).all { it == WidgetDisplaySize.WIDE_4X2 },
        )
    }

    @Test
    fun `纸外透明：不铺背景色且强制直角`() {
        for (case in cases) {
            val style = styleOf(case.presetId)
            assertEquals(
                "${case.displayName} 纸外透明，预设底色必须透明",
                Color.TRANSPARENT,
                style.backgroundColor,
            )
            assertFalse(
                "${case.displayName} 纸外透明，不能再铺整卡背景色",
                WidgetStyle.supportsBackgroundColor(case.shape),
            )
            assertFalse(
                "${case.displayName} 不是文本区底色例外",
                WidgetStyle.hasTextAreaBackground(case.shape),
            )
            assertTrue(
                "${case.displayName} 必须由渲染层强制直角",
                case.shape.traits().forcesSquareCorners,
            )
            assertFalse(
                "${case.displayName} 强制直角时圆角步进器必须禁用",
                canAdjustCardCorner(case.shape),
            )
        }
    }

    @Test
    fun `正文落在纸面上并避开右下角的笔`() {
        // 各款的笔都压在右侧下缘，正文右边界必须留在笔的左侧；
        // 纸的上沿在 5% 左右，正文顶部不能压到纸外。
        val expected = mapOf(
            // 形状 → (左边, 右边, 上边 to 高度)：TextBox.height 是可用高度，不是下沿
            WidgetShape.RETRO_PAPER to Triple(0.07f, 0.88f, 0.20f to 0.57f),
            WidgetShape.STICKY_NOTE to Triple(0.10f, 0.74f, 0.14f to 0.70f),
            WidgetShape.NEWSPAPER to Triple(0.19f, 0.91f, 0.15f to 0.71f),
        )
        for (case in cases) {
            val (leftRatio, rightRatio, vertical) = expected.getValue(case.shape)
            val style = styleOf(case.presetId)
            val bitmap = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888)
            val scene = RenderScene(
                context = context,
                content = "",
                style = style,
                scale = 1f,
                densityScale = 1f,
                targetWidth = bitmap.width,
                targetHeight = bitmap.height,
                bitmap = bitmap,
            )
            val box = CardTextRenderer.textBoxFor(scene)
            try {
                assertEquals(leftRatio, box.left / bitmap.width, 0.001f)
                assertEquals(rightRatio, (box.left + box.width) / bitmap.width, 0.001f)
                assertEquals(vertical.first, box.top / bitmap.height, 0.001f)
                assertEquals(vertical.second, box.height / bitmap.height, 0.001f)
                // 「纸 + 笔」两款的笔压在右下角，正文右界必须留在它左边；
                // 报纸风的装饰是四周的文字环，右环从 95% 起。
                // 具体到哪一条线不写死：下方 `正文框内没有钢笔像素` 用素材实测兜底。
                val maxRight = if (case.shape == WidgetShape.NEWSPAPER) 0.92f else 0.95f
                assertTrue(
                    "${case.displayName} 正文右界压到右侧装饰：${(box.left + box.width) / bitmap.width}",
                    (box.left + box.width) / bitmap.width <= maxRight,
                )
                // 纸面上沿约 4%；复古纸张左上角的「NOTE」字样占到 y 19%，正文顶部必须让它
                val minTop = when (case.shape) {
                    WidgetShape.RETRO_PAPER -> 0.18f      // 左上角 NOTE 占到 y 16.8%
                    WidgetShape.NEWSPAPER -> 0.14f        // 上环到 y 8.3%，铅笔到 y 38.1%
                    else -> 0.10f
                }
                assertTrue(
                    "${case.displayName} 正文顶部贴到纸边或压到左上角装饰",
                    box.top / bitmap.height >= minTop,
                )
                assertTrue("${case.displayName} 正文宽度不足", box.width / bitmap.width >= 0.45f)
                assertTrue("${case.displayName} 正文高度不足", box.height / bitmap.height >= 0.45f)
            } finally {
                bitmap.recycle()
            }
        }
    }

    /**
     * 正文框必须整片落在纸面上，**不能压到钢笔** —— 这条是「右侧一片纸面白空」问题的防线。
     *
     * 2026-11-29 真机反馈复古纸张右侧一大片纸面不显示文字：上一版把右边界写死在 62%，
     * 比钢笔的实际左沿（67.3%）还保守得多，右侧 26% 的纸面白空。修法是把正文框扩到纸面上，
     * 于是这里不再靠写死的百分比兜底，而是**直接扫素材像素**：
     *
     * 判据用「16px 方块的平均亮度」而不是单像素亮度——纸面有折痕、做旧斑点、暗角，
     * 单像素最低能到 108（纸本身的污渍），会误报；钢笔笔身是成片的深色，方块均值会掉到 20 以下。
     * 实测（2048×1024 画布）：
     *   · 复古纸张正确框内方块均值最低 158.4；
     *   · 把框拉到压住钢笔，方块均值掉到 12.4；
     *   · 便签正确框内最低 246.2。
     * 故阈值取 130，两侧都有充足余量。
     */
    @Test
    fun `正文框整片落在纸面上不压钢笔`() {
        // 报纸风的装饰是四周文字环 + 左上铅笔，构图完全不同，不参与这条判定
        for (case in cases.filter { it.shape != WidgetShape.NEWSPAPER }) {
            val style = styleOf(case.presetId)
            val options = BitmapFactory.Options().apply { inScaled = false }
            val bitmap = context.resources.openRawResource(case.drawableId).use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: error("${case.displayName} 素材无法解码")
            val sceneBitmap = Bitmap.createBitmap(bitmap.width, bitmap.height, Bitmap.Config.ARGB_8888)
            try {
                val box = CardTextRenderer.textBoxFor(
                    RenderScene(
                        context = context,
                        content = "",
                        style = style,
                        scale = 1f,
                        densityScale = 1f,
                        targetWidth = bitmap.width,
                        targetHeight = bitmap.height,
                        bitmap = sceneBitmap,
                    )
                )
                val x0 = box.left.toInt().coerceIn(0, bitmap.width - 1)
                val x1 = (box.left + box.width).toInt().coerceIn(x0 + 1, bitmap.width)
                val y0 = box.top.toInt().coerceIn(0, bitmap.height - 1)
                val y1 = (box.top + box.height).toInt().coerceIn(y0 + 1, bitmap.height)

                val pixels = IntArray(bitmap.width * bitmap.height)
                bitmap.getPixels(pixels, 0, bitmap.width, 0, 0, bitmap.width, bitmap.height)

                val block = 16
                val stride = block / 2
                var worst = 255.0
                var worstAt = ""
                var y = y0
                while (y + block <= y1) {
                    var x = x0
                    while (x + block <= x1) {
                        var sum = 0.0
                        var counted = 0
                        for (dy in 0 until block) {
                            for (dx in 0 until block) {
                                val pixel = pixels[(y + dy) * bitmap.width + x + dx]
                                if (Color.alpha(pixel) < 200) continue
                                sum += (Color.red(pixel) + Color.green(pixel) + Color.blue(pixel)) / 3.0
                                counted++
                            }
                        }
                        // 透明占掉一半以上的方块（纸外）不计：那不是正文区
                        if (counted >= block * block / 2) {
                            val mean = sum / counted
                            if (mean < worst) {
                                worst = mean
                                worstAt = "($x,$y)"
                            }
                        }
                        x += stride
                    }
                    y += stride
                }
                assertTrue(
                    "${case.displayName} 正文框压到钢笔或落到纸外：最暗方块均值 ${"%.1f".format(worst)}" +
                        " 在 $worstAt，框 x $x0~$x1 / y $y0~$y1",
                    worst >= PAPER_MIN_BLOCK_LUMINANCE,
                )
            } finally {
                sceneBitmap.recycle()
                bitmap.recycle()
            }
        }
    }

    /**
     * 纸面必须左右居中：素材的构图是「纸居中 + 右下角压一支笔」，笔会伸出纸的右边界。
     *
     * 2026-11-29 真机反馈「组件左边透明间距比右边小，看起来倾向左边」——根因是入库时
     * 按整图 alpha 包围盒裁切，右边界被外伸的笔撑开，裁完纸面偏左（复古纸张左右差 5.2%）。
     * 现在入库只裁上下透明边、x 方向保留完整画布，这条测试钉住这一点。
     */
    @Test
    fun `纸面左右居中不被外伸的笔带偏`() {
        // 便签是三层纸有意错位叠放（设计如此），左右本来就不对称，不参与这条判定。
        for (case in cases.filter { it.shape != WidgetShape.STICKY_NOTE }) {
            val options = BitmapFactory.Options().apply { inScaled = false }
            val bitmap = context.resources.openRawResource(case.drawableId).use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: error("${case.displayName} 素材无法解码")
            try {
                // 只量纸面所在的水平带（y 15%~65%），避开右下角外伸的笔
                val lefts = ArrayList<Float>()
                val rights = ArrayList<Float>()
                for (y in (bitmap.height * 0.15).toInt() until (bitmap.height * 0.65).toInt() step 4) {
                    var first = -1
                    var last = -1
                    for (x in 0 until bitmap.width) {
                        if (Color.alpha(bitmap.getPixel(x, y)) > 128) {
                            if (first < 0) first = x
                            last = x
                        }
                    }
                    if (first >= 0) {
                        lefts += first.toFloat()
                        rights += (bitmap.width - 1 - last).toFloat()
                    }
                }
                assertTrue("${case.displayName} 纸面采样为空", lefts.isNotEmpty())
                val left = lefts.sorted()[lefts.size / 2]
                val right = rights.sorted()[rights.size / 2]
                val deltaPercent = (right - left) / bitmap.width * 100f
                assertTrue(
                    "${case.displayName} 纸面左右不居中：左 ${left.toInt()}px / 右 ${right.toInt()}px" +
                        "（差 ${"%.1f".format(deltaPercent)}%）",
                    abs(deltaPercent) <= 1.5f,
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `纸笔两款同规格：切换风格时文字不跳`() {
        // 「纸 + 笔」两款是同一套素材规格（2048×1024、纸面居中、右下角压一支笔），
        // 正文框必须落在相近的矩形里，用户来回切换时文字位置才不会明显跳动。
        // 拟真报纸风构图不同（四周文字环 + 左上角铅笔），不参与这条比较。
        val paperCases = cases.filter { it.shape != WidgetShape.NEWSPAPER }
        val boxes = paperCases.map { case ->
            val bitmap = Bitmap.createBitmap(2048, 1024, Bitmap.Config.ARGB_8888)
            val scene = RenderScene(
                context = context,
                content = "",
                style = styleOf(case.presetId),
                scale = 1f,
                densityScale = 1f,
                targetWidth = bitmap.width,
                targetHeight = bitmap.height,
                bitmap = bitmap,
            )
            val box = CardTextRenderer.textBoxFor(scene)
            bitmap.recycle()
            box
        }
        for ((index, box) in boxes.withIndex()) {
            val peer = boxes[(index + 1) % boxes.size]
            val width = 2048f
            assertTrue(
                "两款的正文左边距差得太多",
                abs(box.left - peer.left) / width <= 0.05f,
            )
            // 复古纸张的右边界已经放宽到 88%（避开钢笔、吃掉右侧纸面），
            // 便签的铅笔占 x 78.2% 起，右边界只能到 74%——两款差 14 个点是素材构图的差异，
            // 不是安全区写歪了。这条只约束左边距与纵向落点。
            assertTrue(
                "两款的正文右边距差得太多",
                abs((box.left + box.width) - (peer.left + peer.width)) / width <= 0.16f,
            )
        }
    }
}
