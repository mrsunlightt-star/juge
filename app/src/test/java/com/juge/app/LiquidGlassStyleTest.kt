package com.juge.app

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.RectF
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.CardTextRenderer
import com.juge.app.render.LiquidGlassRenderer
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
 * `<rect rx=5 fill=white fill-opacity=0.2>`，即 20% 白的圆角玻璃板，纯代码绘制（路线 A）。
 *
 * 本文件锁住产品要求的四件事：**归类经典风格、默认 4:2**；
 * **板身半透明（真透明，不是白卡）**；**质感层不随不透明度一起消失**；正文不压边。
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
        assertNotNull(
            "液态玻璃应出现在经典风格行",
            WidgetStyle.CLASSIC_PRESETS.firstOrNull { it.first == "液态玻璃" },
        )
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
        assertEquals(0.2f, glassStyle.backgroundOpacity, 0.0001f) // 设计稿 fill-opacity="0.2"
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
    fun `板身是真半透明而不是白卡`() {
        val bitmap = render(glassStyle)
        try {
            // 中心点：玻璃 20% 白 → alpha 约 51/255（±8 容得住抗锯齿与反光叠加）
            val center = bitmap.getPixel(bitmap.width / 2, bitmap.height / 2)
            val alpha = Color.alpha(center)
            assertTrue("玻璃板应是半透明（实际 alpha=$alpha），画成不透明就是白卡", alpha in 20..120)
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
        // 否则组件读起来像「没渲染」。取顶边附近一条像素，应当仍有可见 alpha。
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
        assertEquals(0.2f, applied.backgroundOpacity, 0.0001f)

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
    fun `液态玻璃的 20% 不会串到别的风格上`() {
        // 反向的串味（真机反馈）：先选液态玻璃、再选任意 4×2 风格，
        // 那款风格继承了 20% 不透明度 → 白色卡面半透、壁纸透出来，
        // 看起来就像"别的风格蒙了一层玻璃"。来源侧也必须校验。
        val glassApplied = glassStyle.withInheritedUserTuningFrom(
            WidgetStyle.PRESETS.first { it.presetId == "p_pure_round" }
        )
        assertEquals("套用液态玻璃后应保留稿子的 0.2", 0.2f, glassApplied.backgroundOpacity, 0.0001f)
        assertFalse(
            "液态玻璃的不透明度是材质定义，不是用户偏好，不能传出去",
            WidgetStyle.inheritsBackgroundOpacity(WidgetShape.LIQUID_GLASS),
        )

        // 4×2 的经典款逐条验：1 号卡片 / 2 号卡片 / 对话 / 复古纸张
        val wideClassicPresets = WidgetStyle.CLASSIC_PRESETS
            .filter { it.second.bestDisplaySize == WidgetDisplaySize.WIDE_4X2 }
        assertTrue("本测试的前提是经典行有 4×2 风格", wideClassicPresets.size >= 4)
        wideClassicPresets.forEach { (name, preset) ->
            if (preset.shape == WidgetShape.LIQUID_GLASS) return@forEach
            val afterGlass = preset.withInheritedUserTuningFrom(glassApplied)
            assertEquals(
                "从液态玻璃切到「$name」时不该继承 20% 不透明度",
                preset.backgroundOpacity,
                afterGlass.backgroundOpacity,
                0.0001f,
            )
            assertEquals(
                "「$name」的形状不得变成玻璃",
                preset.shape,
                afterGlass.shape,
            )
        }
    }

    @Test
    fun `所有预设之间的来回切换都不会把不透明度带错`() {
        // 全组合扫一遍：source → target，凡有一侧是液态玻璃，target 必须拿自己的不透明度；
        // 其余组合（双方都是普通风格）才允许继承来源的 20% 之类。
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
        assertEquals(0.2f, glass.backgroundOpacity, 0.0001f)
    }

    @Test
    fun `风格行缩略图垫壁纸 其余风格不垫`() {
        // 缩略图底是近白面板：20% 白的玻璃叠上去同色相叠，屏上就是一张纯白卡（真机复现过）。
        assertTrue(WidgetStyle.needsPreviewBackdrop(WidgetShape.LIQUID_GLASS))
        // 反向哨兵：其余风格一律不垫，避免"给所有缩略图加衬底"这种顺手改法把观感统一改掉
        WidgetShape.entries
            .filter { it != WidgetShape.LIQUID_GLASS }
            .forEach { assertFalse("$it 的缩略图不该加壁纸衬底", WidgetStyle.needsPreviewBackdrop(it)) }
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
        // 渲染管线在极端尺寸下（组件被拉到 1px）也会走到家族绘制，不能除零
        val bitmap = WidgetCanvasRenderer.render(context, 1, 1, "", glassStyle)
        bitmap.recycle()
    }
}
