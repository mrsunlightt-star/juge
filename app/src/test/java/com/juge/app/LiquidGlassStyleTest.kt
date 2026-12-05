package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.LiquidGlassRenderer
import com.juge.app.render.RenderScene
import com.juge.app.render.traits
import com.juge.app.ui.adjust.canAdjustCardCorner
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 液态玻璃（`p_liquid_glass`）：设计稿 `液态玻璃.svg` 是 250×125 的一块
 * `<rect rx=5 fill=white fill-opacity=0.1>`，即 10% 白的圆角玻璃板，纯代码绘制（路线 A）。
 *
 * 本文件锁住产品要求的四件事：**归类经典风格、默认 4:2**；
 * **板身半透明（真透明，不是白卡）**；**玻璃质感层不随不透明度一起消失**；
 * **正文单独成层、固定 100% 不透明**，不随玻璃浓度 / 投影 / 色彩变化。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiquidGlassStyleTest {

    private val context = RuntimeEnvironment.getApplication()
    private val glassStyle: WidgetStyle = WidgetStyle.PRESETS.single { it.presetId == "p_liquid_glass" }

    private fun render(style: WidgetStyle, content: String = ""): Bitmap =
        WidgetCanvasRenderer.render(context, 250, 125, content, style)

    @Test
    fun `液态玻璃归类经典风格且默认四比二`() {
        val entry = WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "液态玻璃" }
        assertNotNull("液态玻璃应出现在经典风格行", entry)
        assertEquals("p_liquid_glass", entry!!.second.presetId)
        assertEquals(WidgetDisplaySize.WIDE_4X2, glassStyle.bestDisplaySize)
        assertEquals(WidgetShape.LIQUID_GLASS, glassStyle.shape)
        assertTrue("液态玻璃是会员风格", WidgetStyle.isProPreset(glassStyle))
        assertEquals("液态玻璃", WidgetStyle.presetDisplayName(glassStyle))
        // 无素材：路线 A 的玻璃板由代码 + 管线底色画出来
        assertNull(glassStyle.presetImageResName)
        assertNull(glassStyle.presetImageResNameSquare)
    }

    @Test
    fun `板身按设计稿保持半透明且参与透明卡名单`() {
        assertEquals(0.1f, glassStyle.backgroundOpacity, 0.0001f) // 设计稿 fill-opacity="0.1"
        assertEquals(Color.WHITE, glassStyle.backgroundColor)
        assertEquals(5f, glassStyle.cornerRadiusDp, 0.001f) // 设计稿 rx=5 / 250
        assertFalse("整卡投影会把玻璃垫成白卡", glassStyle.showCardShadow)
        // 玻璃板要能换色/调浓度，所以不是「不支持背景色」也不是「文本区专用底色」那一档
        assertTrue(WidgetStyle.supportsBackgroundColor(WidgetShape.LIQUID_GLASS))
        assertFalse(WidgetStyle.hasTextAreaBackground(WidgetShape.LIQUID_GLASS))
        // 圆角跟随用户：不是强制直角的形状
        assertFalse(WidgetShape.LIQUID_GLASS.traits().forcesSquareCorners)
        assertTrue(canAdjustCardCorner(WidgetShape.LIQUID_GLASS))
    }

    @Test
    fun `板身是真半透明而不是白卡且四角透明`() {
        val bitmap = render(glassStyle)
        try {
            // 中心点：玻璃 10% 白 → alpha 约 26/255（±8 容得住抗锯齿与反光叠加）
            val center = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            val alpha = Color.alpha(center)
            assertTrue("玻璃板应是半透明（实际 alpha=$alpha），画成不透明就是白卡", alpha in 10..80)
            // 四角是圆角外，必须完全透明（说明没有方形底）
            assertEquals(0, Color.alpha(bitmap.getPixel(0, 0)))
            assertEquals(0, Color.alpha(bitmap.getPixel(bitmap.width - 1, bitmap.height - 1)))
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `质感层不跟随背景不透明度一起消失`() {
        // 0% 不透明度 = 玻璃里一点白都不掺：板身应当看不见，但高光边还在，
        // 否则组件读起来像「没渲染」。取中线上一条像素，应当仍有可见 alpha。
        val bitmap = render(glassStyle.copy(backgroundOpacity = 0f))
        try {
            var found = false
            val y = (bitmap.height * 0.5f).toInt()
            for (x in bitmap.width / 4 until bitmap.width * 3 / 4) {
                if (Color.alpha(bitmap.getPixel(x, y)) != 0) {
                    found = true
                    break
                }
            }
            assertTrue("0% 不透明度时高光边/镜面仍在，组件不应变成一张空位图", found)
        } finally {
            bitmap.recycle()
        }
    }

    @Test
    fun `正文安全区落在玻璃板内一圈`() {
        val outer = RectF(0f, 0f, 250f, 125f)
        val text = LiquidGlassRenderer.textRect(outer)
        assertEquals(20f, text.left, 0.01f) // x 8%
        assertEquals(230f, text.right, 0.01f) // x 92%
        assertEquals(16f, text.top, 0.01f) // y 12.8%
        assertEquals(109f, text.bottom, 0.01f) // y 87.2%
        assertTrue("正文区应保留足够宽度", text.width() / outer.width() >= 0.80f)
        assertTrue("正文区应保留足够高度", text.height() / outer.height() >= 0.70f)
    }

    @Test
    fun `套用预设时不把上一个风格的不透明度继承过来`() {
        // 真机踩到的坑：套用预设的入口原先一律 copy(backgroundOpacity = selectedStyle.…)。
        // 用户多半停在 100% 的「1 号卡片」上，点液态玻璃 → 玻璃被垫成不透明白卡，
        // 形状/高光/镜面全对，唯独「玻璃」两个字没了。
        val previous = WidgetStyle.PRESETS.single { it.presetId == "p_card_no1" }
        assertEquals(1f, previous.backgroundOpacity, 0.0001f)
        assertFalse(
            "液态玻璃的浓度是材质定义，不该继承上一个风格的档位",
            WidgetStyle.inheritsBackgroundOpacity(WidgetShape.LIQUID_GLASS),
        )
        val applied = glassStyle.withInheritedUserTuningFrom(previous)
        assertEquals(0.1f, applied.backgroundOpacity, 0.0001f)

        // 其余风格照旧继承：用户把不透明度调到 70%，换风格应还是 70%
        val plainRound = WidgetStyle.PRESETS.first { it.presetId == "p_pure_round" }
        assertTrue(WidgetStyle.inheritsBackgroundOpacity(WidgetShape.RECTANGLE))
        val switched = plainRound.withInheritedUserTuningFrom(
            plainRound.copy(backgroundOpacity = 0.7f, cornerRadiusDp = 20f)
        )
        assertEquals(0.7f, switched.backgroundOpacity, 0.0001f)
        assertEquals(20f, switched.cornerRadiusDp, 0.001f)
    }

    @Test
    fun `液态玻璃的 10 percent 不会串到别的风格上`() {
        // 反向的串味（真机反馈）：先选液态玻璃、再选任意 4×2 风格，
        // 那款风格继承了 10% 不透明度 → 白色卡面半透、壁纸透出来，
        // 看起来就像"别的风格蒙了一层玻璃"。来源侧也必须校验。
        val glassApplied = glassStyle.withInheritedUserTuningFrom(
            WidgetStyle.PRESETS.first { it.presetId == "p_pure_round" }
        )
        assertEquals("套用液态玻璃后应保留稿子的 0.1", 0.1f, glassApplied.backgroundOpacity, 0.0001f)
        assertFalse(
            "液态玻璃的不透明度是材质定义，不是用户偏好，不能传出去",
            WidgetStyle.inheritsBackgroundOpacity(WidgetShape.LIQUID_GLASS),
        )

        val wideClassicPresets = WidgetStyle.CLASSIC_PRESETS
            .filter { it.second.bestDisplaySize == WidgetDisplaySize.WIDE_4X2 }
        assertTrue("本测试的前提是经典行有 4×2 风格", wideClassicPresets.size >= 4)
        wideClassicPresets.forEach { (name, preset) ->
            if (preset.shape == WidgetShape.LIQUID_GLASS) return@forEach
            val afterGlass = preset.withInheritedUserTuningFrom(glassApplied)
            assertEquals(
                "从液态玻璃切到「$name」时不该继承 10% 不透明度",
                preset.backgroundOpacity,
                afterGlass.backgroundOpacity,
                0.0001f,
            )
            assertEquals("「$name」的形状不得变成玻璃", preset.shape, afterGlass.shape)
        }
    }

    @Test
    fun `所有预设之间的来回切换都不会把不透明度带错`() {
        val presets = WidgetStyle.PRESETS
        val glass = presets.single { it.presetId == "p_liquid_glass" }
        for (source in presets) {
            for (target in presets) {
                val applied = target.withInheritedUserTuningFrom(source)
                val touchesGlass =
                    source.shape == WidgetShape.LIQUID_GLASS || target.shape == WidgetShape.LIQUID_GLASS
                if (touchesGlass) {
                    assertEquals(
                        "${source.presetId} → ${target.presetId} 串了不透明度",
                        target.backgroundOpacity,
                        applied.backgroundOpacity,
                        0.0001f,
                    )
                } else {
                    assertEquals(
                        "${source.presetId} → ${target.presetId} 应继承用户调的不透明度",
                        source.backgroundOpacity,
                        applied.backgroundOpacity,
                        0.0001f,
                    )
                }
            }
        }
        assertEquals(0.1f, glass.backgroundOpacity, 0.0001f)
    }

    @Test
    fun `风格行缩略图垫壁纸 其余风格不垫`() {
        // 缩略图底是近白面板：10% 白的玻璃叠上去同色相叠，屏上就是一张纯白卡（真机复现过）。
        assertTrue(WidgetStyle.needsPreviewBackdrop(WidgetShape.LIQUID_GLASS))
        // 反向哨兵：其余风格一律不垫，避免"给所有缩略图加衬底"这种顺手改法把观感统一改掉
        WidgetShape.entries
            .filter { it != WidgetShape.LIQUID_GLASS }
            .forEach { assertFalse("$it 的缩略图不该加壁纸衬底", WidgetStyle.needsPreviewBackdrop(it)) }
    }

    @Test
    fun `正文文字层不画阴影且固定满不透明`() {
        val layerStyle = LiquidGlassRenderer.textLayerStyle(glassStyle.copy(shadow = glassStyle.shadow.copy(enabled = true)))
        assertFalse("文字层必须关掉阴影，避免亮度随玻璃质感变化", layerStyle.shadow.enabled)
        assertEquals(255, LiquidGlassRenderer.TEXT_LAYER_ALPHA)
    }

    @Test
    fun `文字层在任意玻璃浓度下都是满不透明像素`() {
        // 同一段文字分别在 10%（预设）、0%（全透玻璃）、100%（不透明白卡）下渲染：
        // 文字层必须始终带有 alpha=255 的像素；最终合成图里的文字也不应被玻璃浓度压暗。
        val sample = "生活不止眼前的苟且"
        listOf(0.1f, 0f, 1f).forEach { opacity ->
            val sceneStyle = glassStyle.copy(backgroundOpacity = opacity)
            val full = render(sceneStyle, sample)
            val layer = LiquidGlassRenderer.drawTextLayer(
                RenderScene(
                    context = context,
                    content = sample,
                    style = sceneStyle,
                    scale = 1f,
                    densityScale = 1f,
                    targetWidth = 250,
                    targetHeight = 125,
                    bitmap = Bitmap.createBitmap(250, 125, Bitmap.Config.ARGB_8888),
                )
            )
            try {
                assertNotNull("文字层不应为空", layer)
                var maxAlpha = 0
                var maxInk = -1
                for (y in 0 until layer!!.height) {
                    for (x in 0 until layer.width) {
                        val pixel = layer.getPixel(x, y)
                        if (Color.alpha(pixel) > maxAlpha) maxAlpha = Color.alpha(pixel)
                        // 找最深的字芯：alpha 满、亮度最低
                        if (Color.alpha(pixel) == 255 && (maxInk < 0 || pixel < maxInk)) maxInk = pixel
                    }
                }
                assertEquals("文字层应有 alpha=255 的字芯（opacity=$opacity）", 255, maxAlpha)
                // 注意 ARGB 0xFF... 在 Int 里是负数，不能拿 >= 0 判断「找到字芯」
                assertTrue("文字层应真的画出了字（opacity=$opacity）", maxInk != -1)

                // 合成图里也应找到 alpha=255 的深色字芯：文字不受玻璃 alpha 影响
                var opaqueInk = false
                for (y in 0 until full.height) {
                    for (x in 0 until full.width) {
                        val pixel = full.getPixel(x, y)
                        if (Color.alpha(pixel) == 255 && Color.red(pixel) < 120 &&
                            Color.green(pixel) < 120 && Color.blue(pixel) < 120
                        ) {
                            opaqueInk = true
                            break
                        }
                    }
                    if (opaqueInk) break
                }
                assertTrue("合成图中的文字应保持满不透明（opacity=$opacity）", opaqueInk)
            } finally {
                if (layer != null && !layer.isRecycled) layer.recycle()
                full.recycle()
            }
        }
    }

    @Test
    fun `玻璃浓度变化不改变文字层的任何一个像素`() {
        // 用户要的是「文字亮度与清晰度跟玻璃分开、保持不变」：
        // 同一段文字在 0% / 10% / 100% 三种玻璃浓度下，**文字层本身**必须逐像素一致。
        val sample = "生活不止眼前的苟且"
        fun layerOf(opacity: Float): Bitmap {
            val sceneStyle = glassStyle.copy(backgroundOpacity = opacity)
            val backing = Bitmap.createBitmap(250, 125, Bitmap.Config.ARGB_8888)
            return try {
                LiquidGlassRenderer.drawTextLayer(
                    RenderScene(
                        context = context,
                        content = sample,
                        style = sceneStyle,
                        scale = 1f,
                        densityScale = 1f,
                        targetWidth = 250,
                        targetHeight = 125,
                        bitmap = backing,
                    )
                ) ?: error("文字层不应为空")
            } finally {
                backing.recycle()
            }
        }

        val base = layerOf(0.1f)
        val transparent = layerOf(0f)
        val opaque = layerOf(1f)
        try {
            assertSamePixels("0% 玻璃下文字层被改动", base, transparent)
            assertSamePixels("100% 玻璃下文字层被改动", base, opaque)
        } finally {
            base.recycle()
            transparent.recycle()
            opaque.recycle()
        }
    }

    private fun assertSamePixels(message: String, expected: Bitmap, actual: Bitmap) {
        assertEquals(message, expected.width, actual.width)
        assertEquals(message, expected.height, actual.height)
        for (y in 0 until expected.height) {
            for (x in 0 until expected.width) {
                val a = expected.getPixel(x, y)
                val b = actual.getPixel(x, y)
                if (a != b) {
                    assertEquals("$message at ($x,$y)", a, b)
                }
            }
        }
    }

    @Test
    fun `正文区底部余量放宽到 4dp`() {
        assertEquals(4f, LiquidGlassRenderer.TEXT_BOTTOM_PADDING_DP, 0.0001f)
        assertTrue(
            LiquidGlassRenderer.TEXT_BOTTOM_PADDING_DP < CardTextRenderer.LINE_BUDGET_BOTTOM_PADDING_DP,
        )
    }

    @Test
    fun `零尺寸不崩`() {
        val bitmap = WidgetCanvasRenderer.render(context, 1, 1, "", glassStyle)
        bitmap.recycle()
    }
}
