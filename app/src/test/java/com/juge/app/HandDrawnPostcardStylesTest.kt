package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.RenderScene
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 两款新增的手绘明信片：恐龙梦想（`p_dino_dream`）与放风筝的小女孩（`p_kite_girl`）。
 *
 * 产品要求（2026-12-03）：
 * 1. 两款的默认尺寸都是 **4:4**；
 * 2. 都归类到**明信片风格**；
 * 3. 素材是设计稿原样（250×250 画布 → 2048×2048），卡面自己画了 rx=5 的圆角，
 *    因此不铺背景色、不叠加代码投影、强制直角；
 * 4. 正文落在素材划分好的留白里：恐龙梦想落米色面板、小女孩落画面上半的深灰留白。
 *
 * 设计稿坐标（250 画布）：
 * - 恐龙梦想：粉底 `rect 250×250 rx=5 fill=#F485A1`（100% 不透明，见 `恐龙梦想的粉底必须
 *   是不透明的设计稿粉色`）；米色面板
 *   `rect x=9 y=9 w=232 h=127 rx=5 fill=#EDE1E1`（x 3.6%~96.4% / y 3.6%~54.4%）；
 *   恐龙线稿 x 13.9%~87.8% / y 57.6%~98.6%；
 * - 放风筝的小女孩：深灰底 `rect 250×250 rx=5 fill=#5C5E62`；线稿实测
 *   x 39.5%~64.3% / y 64.2%~98.4%，画面上半是整片留白。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class HandDrawnPostcardStylesTest {

    private val context = RuntimeEnvironment.getApplication()

    private data class Case(
        val presetId: String,
        val displayName: String,
        val shape: WidgetShape,
        val resName: String,
        val drawableId: Int,
        /** 正文安全区的上沿（占卡高比例），宽卡与方卡各自一份 */
        val squareTop: Float,
        val squareHeight: Float,
        val wideTop: Float,
        val wideHeight: Float,
        /** 正文区下沿不得越过这条线，否则会压到画上的线稿 */
        val artworkTop: Float,
    )

    private val cases = listOf(
        Case(
            presetId = "p_dino_dream",
            displayName = "恐龙梦想",
            shape = WidgetShape.DINO_DREAM,
            resName = "dino_dream",
            drawableId = R.drawable.dino_dream,
            squareTop = 0.07f,
            squareHeight = 0.44f,
            wideTop = 0.04f,
            wideHeight = 0.46f,
            artworkTop = 0.5761f, // 恐龙线稿最高点
        ),
        Case(
            presetId = "p_kite_girl",
            displayName = "放风筝的小女孩",
            shape = WidgetShape.KITE_GIRL,
            resName = "kite_girl",
            drawableId = R.drawable.kite_girl,
            squareTop = 0.08f,
            squareHeight = 0.48f,
            wideTop = 0.08f,
            wideHeight = 0.48f,
            artworkTop = 0.6421f, // 线稿最高点（风筝）
        ),
    )

    private fun styleOf(case: Case): WidgetStyle =
        WidgetStyle.PRESETS.single { it.presetId == case.presetId }

    private fun textBox(case: Case, width: Int, height: Int): CardTextRenderer.TextBox {
        val scene = RenderScene(
            context = context,
            content = "",
            style = styleOf(case),
            scale = 1f,
            densityScale = 1f,
            targetWidth = width,
            targetHeight = height,
            bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888),
        )
        return CardTextRenderer.textBoxFor(scene)
    }

    // ── 分类 / 尺寸 ────────────────────────────────────────────────────

    @Test
    fun `两款都归类明信片风格且默认四比四`() {
        for (case in cases) {
            val style = styleOf(case)
            assertNotNull(
                "${case.displayName} 应出现在明信片风格行",
                WidgetStyle.POSTCARD_RENDERED_PRESETS.firstOrNull { it.first == case.displayName },
            )
            assertEquals(WidgetDisplaySize.SQUARE_4X4, style.bestDisplaySize)
            assertEquals(case.shape, style.shape)
            assertEquals(case.resName, style.presetImageResName)
            assertEquals(case.displayName, WidgetStyle.presetDisplayName(style))
            assertTrue("${case.displayName} 是会员风格", WidgetStyle.isProPreset(style))
        }
    }

    // ── 素材 ────────────────────────────────────────────────────────────

    @Test
    fun `素材为 2048 方图且四角真透明`() {
        for (case in cases) {
            val options = BitmapFactory.Options().apply { inScaled = false }
            val bitmap = context.resources.openRawResource(case.drawableId).use {
                BitmapFactory.decodeStream(it, null, options)
            } ?: error("${case.displayName} 素材无法解码")
            try {
                assertEquals("${case.displayName} 素材应为 2048×2048 方图", 2048, bitmap.width)
                assertEquals("${case.displayName} 素材应为 2048×2048 方图", 2048, bitmap.height)
                val corners = listOf(
                    bitmap.getPixel(0, 0),
                    bitmap.getPixel(bitmap.width - 1, 0),
                    bitmap.getPixel(0, bitmap.height - 1),
                    bitmap.getPixel(bitmap.width - 1, bitmap.height - 1),
                )
                assertTrue(
                    "${case.displayName} 四角必须为真透明（rx=5 的卡角外是透明区），" +
                        "实际 alpha=${corners.map(Color::alpha)}",
                    corners.all { Color.alpha(it) < 16 },
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    /**
     * 恐龙梦想的粉色卡面必须是**不透明**的 #F485A1。
     *
     * 设计稿 SVG 里那条粉底带 `fill-opacity="0.37"`，第一版素材按原样栅格化，
     * 于是 37% 的透明度被烘进了图片：预览区压在浅色背景上偏白、桌面压在壁纸上
     * 又偏暗，同一款风格换处显示就换一种颜色（用户 2026-12-04 报的问题）。
     * 卡面的浓度由 `backgroundOpacity` 控制，不该由素材自带 alpha 决定。
     */
    @Test
    fun `恐龙梦想的粉底是不透明的设计稿粉色`() {
        val options = BitmapFactory.Options().apply { inScaled = false }
        val bitmap = context.resources.openRawResource(R.drawable.dino_dream).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("恐龙梦想素材无法解码")
        try {
            // 左下角一片纯粉底（避开米色面板与恐龙线稿）
            val samples = listOf(
                bitmap.getPixel(60, bitmap.height - 60),
                bitmap.getPixel(bitmap.width / 2, bitmap.height - 20),
                bitmap.getPixel(bitmap.width - 60, bitmap.height - 60),
            )
            for ((index, color) in samples.withIndex()) {
                assertEquals("粉色卡面第 $index 个取样点必须不透明", 255, Color.alpha(color))
                assertEquals(
                    "粉色卡面应保持设计稿色相 #F485A1（红）",
                    0xF4.toDouble(),
                    Color.red(color).toDouble(),
                    3.0,
                )
                assertEquals(
                    "粉色卡面应保持设计稿色相 #F485A1（绿）",
                    0x85.toDouble(),
                    Color.green(color).toDouble(),
                    4.0,
                )
                assertEquals(
                    "粉色卡面应保持设计稿色相 #F485A1（蓝）",
                    0xA1.toDouble(),
                    Color.blue(color).toDouble(),
                    4.0,
                )
            }
        } finally {
            bitmap.recycle()
        }

        // 走一遍真渲染：卡面像素必须是不透明粉，不再由壁纸/预览底色决定
        val rendered = WidgetCanvasRenderer.render(
            context, 250, 250, "晚安，做个好梦。", styleOf(cases.first()),
        )
        try {
            val pink = rendered.getPixel(rendered.width - 40, rendered.height * 7 / 8)
            assertEquals("渲染结果的粉底必须不透明", 255, Color.alpha(pink))
            assertEquals("渲染结果的粉底应保持 #F485A1", 0xF4.toDouble(), Color.red(pink).toDouble(), 3.0)
        } finally {
            rendered.recycle()
        }
    }

    // ── 可调项 ──────────────────────────────────────────────────────────

    @Test
    fun `卡面在素材里 不铺底色且强制直角`() {
        for (case in cases) {
            val style = styleOf(case)
            assertEquals(Color.TRANSPARENT, style.backgroundColor)
            assertFalse(
                "${case.displayName} 的卡面就是素材本身，不能设背景色",
                WidgetStyle.supportsBackgroundColor(case.shape),
            )
            assertFalse(
                "底色铺整卡会给圆角外露出一圈方角色块，不是文本区专用底板",
                WidgetStyle.hasTextAreaBackground(case.shape),
            )
            assertTrue("${case.displayName} 应跳过整卡投影", case.shape.traits().transparentCard)
            assertTrue("${case.displayName} 应强制直角", case.shape.traits().forcesSquareCorners)
            assertFalse(
                "${case.displayName} 强制直角时圆角步进器必须禁用",
                canAdjustCardCorner(case.shape),
            )
            assertFalse("${case.displayName} 不应声明整卡投影", case.shape.traits().cardShadow != null)
        }
    }

    // ── 正文落点 ────────────────────────────────────────────────────────

    @Test
    fun `正文安全区落在留白里 不压线稿`() {
        for (case in cases) {
            // 4×4 方卡：设计稿原生比例
            val square = textBox(case, 250, 250)
            assertEquals(case.squareTop, square.top / 250f, 0.001f)
            assertEquals(case.squareHeight, square.height / 250f, 0.001f)

            // 4×2 宽卡：整幅素材被纵向压缩，安全区按各自策略上探（恐龙梦想只看面板，小女孩前半片全是留白）
            val wide = textBox(case, 250, 110)
            assertEquals(case.wideTop, wide.top / 110f, 0.001f)
            assertEquals(case.wideHeight, wide.height / 110f, 0.001f)

            for ((名称, box, cardsHigh) in listOf(
                Triple("4×4", square, 250f),
                Triple("4×2", wide, 110f),
            )) {
                val bottom = (box.top + box.height) / cardsHigh
                assertTrue(
                    "${case.displayName} 的 $名称 正文下沿 $bottom 越过了线稿上沿 ${case.artworkTop}",
                    bottom <= case.artworkTop,
                )
                assertTrue(
                    "${case.displayName} 的 $名称 正文区应保留足够宽度",
                    box.width / (if (名称 == "4×4") 250f else 250f) >= 0.80f,
                )
            }
        }
    }

    @Test
    fun `宽卡上仍排得下一行正文`() {
        // 两款都是按 4×4 画的方版稿：拖到 4×2 上整幅素材纵向压到 43%~44%，
        // 安全区若按方卡比例照搬就只剩十几 dp、一行正文都放不下。这里钉住「至少一行」。
        for (case in cases) {
            val style = styleOf(case)
            val box = textBox(case, 250, 110)
            // 与 drawContent 同一套行高换算：fontSizeSp × scale（=1f）× FONT_SIZE_SCALE × 1.2 行距
            val lineHeight = style.fontSizeSp * CardTextRenderer.FONT_SIZE_SCALE * 1.2f
            assertTrue(
                "${case.displayName} 宽卡安全区高 ${box.height} 放不下一行 ${lineHeight}px 的正文",
                box.height >= lineHeight,
            )
        }
    }

    @Test
    fun `零尺寸与极端比例不崩`() {
        // 渲染管线在组件被拖到 1dp 时也会走到正文排版，不能除零、不能返回负高度
        for (case in cases) {
            for ((w, h) in listOf(1 to 1, 250 to 20, 20 to 250)) {
                val box = textBox(case, w, h)
                assertTrue("${case.displayName} ${w}x$h 安全区宽度非正", box.width > 0f)
                assertTrue("${case.displayName} ${w}x$h 安全区高度非正", box.height > 0f)
            }
        }
    }

    @Test
    fun `渲染出的卡片在尺寸内铺满且四角透明`() {
        for (case in cases) {
            val style = styleOf(case)
            // 渲染尺寸由密度换算（xxhdpi 下 250dp → 1125px），所以断言按比例取点
            val bitmap = WidgetCanvasRenderer.render(context, 250, 250, "晚安，做个好梦。", style)
            try {
                val w = bitmap.width
                val h = bitmap.height
                // 卡面铺满：中心一定是不透明像素（面板 / 深灰底）
                assertTrue(
                    "${case.displayName} 卡面中心应不透明",
                    Color.alpha(bitmap.getPixel(w / 2, h / 2)) > 200,
                )
                // 四角保持透明：素材自带的 rx=5 圆角不该被代码填成方角
                val corners = listOf(
                    bitmap.getPixel(0, 0),
                    bitmap.getPixel(w - 1, 0),
                    bitmap.getPixel(0, h - 1),
                    bitmap.getPixel(w - 1, h - 1),
                )
                assertTrue(
                    "${case.displayName} 渲染结果四角应保持透明，实际 alpha=${corners.map(Color::alpha)}",
                    corners.all { Color.alpha(it) < 24 },
                )
            } finally {
                bitmap.recycle()
            }
        }
    }

    @Test
    fun `4×4 与 4×2 都能渲染出内容`() {
        for (case in cases) {
            val style = styleOf(case)
            for ((w, h) in listOf(250 to 250, 250 to 110)) {
                val bitmap = WidgetCanvasRenderer.render(context, w, h, "生活不止眼前的苟且。", style)
                try {
                    // 位图宽高比必须与请求的组件比例一致（像素尺寸由密度换算）
                    assertEquals(
                        "${case.displayName} ${w}x$h 渲染宽高比不符",
                        w.toFloat() / h,
                        bitmap.width.toFloat() / bitmap.height,
                        0.01f,
                    )
                    assertTrue(
                        "${case.displayName} ${w}x$h 渲染结果全透明，疑似渲染失败",
                        hasOpaquePixel(bitmap),
                    )
                } finally {
                    bitmap.recycle()
                }
            }
        }
    }

    private fun hasOpaquePixel(bitmap: Bitmap): Boolean {
        val step = 4
        for (y in 0 until bitmap.height step step) {
            for (x in 0 until bitmap.width step step) {
                if (Color.alpha(bitmap.getPixel(x, y)) > 32) return true
            }
        }
        return false
    }
}
