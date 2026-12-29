package com.juge.app

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.RectF
import android.view.View
import android.widget.AnalogClock
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.RemoteViews
import com.juge.app.data.WidgetDisplaySize
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetShape
import com.juge.app.data.WidgetStyle
import com.juge.app.render.ClockRenderer
import com.juge.app.render.ShapeFamily
import com.juge.app.render.family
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
import kotlin.math.abs

/**
 * 2026-12-27 新增的 4×2 经典风格「奶油闹钟」：
 *
 * - 左侧 38% 是一只双铃奶油色小闹钟，表盘 / 时针 / 分针是独立位图素材；
 * - 桌面组件由 RemoteViews 布局里的原生 `AnalogClock` 按系统时间走针（不依赖进程刷新），
 *   位图只烘表盘与装饰、不烘指针；App 内预览固定 10:10 以便截图与基线稳定；
 * - 右侧 62% 排正文；太阳/云/花枝等装饰已去除，只保留内虚线框与竖向虚线分隔。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CreamClockStyleTest {

    private val context = RuntimeEnvironment.getApplication()

    private fun decode(resId: Int): Bitmap {
        val options = BitmapFactory.Options().apply { inScaled = false }
        return context.resources.openRawResource(resId).use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: error("素材无法解码：$resId")
    }

    private fun alphaBounds(bitmap: Bitmap): IntArray {
        var minX = bitmap.width
        var minY = bitmap.height
        var maxX = -1
        var maxY = -1
        for (y in 0 until bitmap.height) {
            for (x in 0 until bitmap.width) {
                if (Color.alpha(bitmap.getPixel(x, y)) <= 8) continue
                if (x < minX) minX = x
                if (x > maxX) maxX = x
                if (y < minY) minY = y
                if (y > maxY) maxY = y
            }
        }
        return intArrayOf(minX, minY, maxX, maxY)
    }

    @Test
    fun `表盘与指针素材保持 1024 画布 四角透明`() {
        for (resId in listOf(
            R.drawable.clock_dial,
            R.drawable.clock_hand_hour,
            R.drawable.clock_hand_minute,
        )) {
            val bmp = decode(resId)
            try {
                assertEquals(1024, bmp.width)
                assertEquals(1024, bmp.height)
                for (corner in intArrayOf(
                    bmp.getPixel(0, 0),
                    bmp.getPixel(1023, 0),
                    bmp.getPixel(0, 1023),
                    bmp.getPixel(1023, 1023),
                )) {
                    assertTrue("素材四角必须透明", Color.alpha(corner) <= 8)
                }
            } finally {
                bmp.recycle()
            }
        }
    }

    @Test
    fun `表盘中心是浅色表面 指针在中轴线上有深色像素`() {
        val dial = decode(R.drawable.clock_dial)
        try {
            // 表面中心被金色轴心盖住，取轴心外一点的表面
            val face = dial.getPixel(512, 420)
            assertEquals("表面应不透明", 255, Color.alpha(face))
            assertTrue("表面应为暖白色", Color.red(face) >= 235 && Color.green(face) >= 225 && Color.blue(face) >= 200)
            // 铃铛（表壳上方）应存在珊瑚色像素
            val bell = dial.getPixel(350, 100)
            assertTrue("左上铃铛应为不透明珊瑚色", Color.alpha(bell) >= 240 && Color.red(bell) > 220 && Color.green(bell) < 190)
            // 整幅表盘的可视主体应铺满画布九成
            val b = alphaBounds(dial)
            assertTrue("表盘可视宽度不足", (b[2] - b[0] + 1) / 1024f >= 0.80f)
            assertTrue("表盘可视高度不足", (b[3] - b[1] + 1) / 1024f >= 0.90f)
        } finally {
            dial.recycle()
        }

        for ((resId, tipY, shaftY) in listOf(
            Triple(R.drawable.clock_hand_hour, 340, 400),
            Triple(R.drawable.clock_hand_minute, 240, 300),
        )) {
            val hand = decode(resId)
            try {
                // 指向 12 点的针杆在中轴线上；转轴中心与针杆都是不透明的深色
                val center = hand.getPixel(512, 512)
                assertEquals("指针轴心应不透明", 255, Color.alpha(center))
                val shaft = hand.getPixel(512, shaftY)
                assertEquals("针杆应不透明", 255, Color.alpha(shaft))
                assertTrue("指针应为深可可色", Color.red(shaft) < 130 && Color.green(shaft) < 110)
                assertTrue("针尖处应有像素", Color.alpha(hand.getPixel(512, tipY)) >= 240)
                assertEquals("针尖两侧应为透明", 0, Color.alpha(hand.getPixel(512 - 90, tipY)))
            } finally {
                hand.recycle()
            }
        }
    }

    @Test
    fun `占位表盘全透明 装饰层四角透明且铺满整卡`() {
        val blank = decode(R.drawable.clock_dial_blank)
        try {
            assertEquals(1024, blank.width)
            assertEquals(1024, blank.height)
            // 抽样全透明即可（整张表盘 100 万像素全扫太慢，取边角 + 中心 + 四边中点）
            for ((x, y) in listOf(0 to 0, 512 to 512, 1023 to 0, 0 to 1023, 1023 to 1023, 512 to 10)) {
                assertEquals("占位表盘 ($x,$y) 必须全透明", 0, Color.alpha(blank.getPixel(x, y)))
            }
        } finally {
            blank.recycle()
        }
        val decor = decode(R.drawable.clock_decor)
        try {
            assertEquals(2048, decor.width)
            assertEquals(1024, decor.height)
            assertEquals("装饰层四角应透明", 0, Color.alpha(decor.getPixel(0, 0)))
            assertEquals("装饰层右下角之外应透明", 0, Color.alpha(decor.getPixel(2047, 1023)))
            // 内虚线框（30px 处，虚线有间隔，扫一段找实线段）与竖向虚线分隔应有像素
            var dashHit = false
            for (y in 250..350) {
                for (x in 28..32) {
                    if (Color.alpha(decor.getPixel(x, y)) > 0) dashHit = true
                }
            }
            assertTrue("内虚线框左沿应有像素", dashHit)
            var dividerHit = false
            for (y in 250..350) {
                for (x in 842..846) {
                    if (Color.alpha(decor.getPixel(x, y)) > 0) dividerHit = true
                }
            }
            assertTrue("竖向虚线分隔应有像素", dividerHit)
            assertEquals("右上太阳已去除", 0, Color.alpha(decor.getPixel(1876, 152)))
            assertEquals("右下花枝已去除", 0, Color.alpha(decor.getPixel(1878, 902)))
            assertEquals("云朵已去除", 0, Color.alpha(decor.getPixel(1720, 188)))
            assertEquals("星星已去除", 0, Color.alpha(decor.getPixel(890, 254)))
            assertEquals("正文区中部应为透明（不干扰换色）", 0, Color.alpha(decor.getPixel(1200, 500)))
        } finally {
            decor.recycle()
        }
    }

    @Test
    fun `风格归入经典行 默认四比二且为会员专属`() {
        val (listedName, style) = WidgetStyle.CLASSIC_PRESETS.single { it.second.presetId == "p_cream_clock" }
        assertEquals("奶油闹钟", listedName)
        assertEquals(WidgetShape.CREAM_CLOCK, style.shape)
        assertEquals(WidgetDisplaySize.WIDE_4X2, style.bestDisplaySize)
        assertEquals("奶油闹钟", WidgetStyle.presetDisplayName(style))
        assertEquals("—— 奶油闹钟", style.authorSignature)
        assertEquals(WidgetFont.LXGW_WENKAI, style.font)
        assertEquals(18f, style.fontSizeSp)
        assertEquals(Color.parseColor("#5A4334"), style.fontColor)
        assertEquals(Color.parseColor("#FFF4DC"), style.backgroundColor)
        assertEquals(5f, style.cornerRadiusDp)
        assertTrue("奶油闹钟应为会员专属", WidgetStyle.isProPreset(style))
        assertTrue(
            "奶油闹钟只应出现在经典风格行",
            WidgetStyle.PET_PRESETS.none { it.second.presetId == "p_cream_clock" } &&
                WidgetStyle.POSTCARD_CODE_PRESETS.none { it.second.presetId == "p_cream_clock" } &&
                WidgetStyle.POSTCARD_RENDERED_PRESETS.none { it.second.presetId == "p_cream_clock" },
        )
        assertEquals(1, WidgetStyle.PRESETS.count { it.presetId == "p_cream_clock" })
        assertEquals("新预设只能追加在末尾，避免旧下标错位", "p_cream_clock", WidgetStyle.PRESETS.last().presetId)
    }

    @Test
    fun `经典闹钟卡面可换色 圆角可调且不使用整卡贴图`() {
        val shape = WidgetShape.CREAM_CLOCK
        val traits = shape.traits()
        assertEquals(ShapeFamily.CLOCK, shape.family())
        assertTrue("卡面底色可换", WidgetStyle.supportsBackgroundColor(shape))
        assertFalse("底色作用于整卡，不是文本显示区", WidgetStyle.hasTextAreaBackground(shape))
        assertTrue("圆角步进器可用", canAdjustCardCorner(shape))
        assertFalse("不强制直角", traits.forcesSquareCorners)
        assertFalse("不是透明底卡", traits.transparentCard)
        assertFalse("卡面由管线铺底色，不是整卡素材", traits.drawsOwnBackground)
        assertTrue("可内缩（本预设无投影，实际为 0）", traits.insetCapable)
    }

    @Test
    fun `时钟区是左侧三成八栏里的居中正方形 正文落在右侧`() {
        val outer = RectF(0f, 0f, 2048f, 1024f)
        val clock = ClockRenderer.clockRect(outer)
        assertEquals(0.38f * 2048f / 2f, clock.centerX(), 0.01f)
        assertEquals(512f, clock.centerY(), 0.01f)
        assertEquals(clock.width(), clock.height(), 0.01f)
        assertEquals(0.38f * 2048f, clock.width(), 0.01f)

        val rect = ClockRenderer.textRect(outer)
        assertEquals(0.44f * 2048f, rect.left, 1f)
        assertEquals(0.17f * 1024f, rect.top, 1f)
        assertEquals(0.95f * 2048f, rect.right, 1f)
        assertEquals(0.83f * 1024f, rect.bottom, 1f)
        assertTrue("正文区必须完全在时钟栏右侧", rect.left > clock.right)
        assertTrue("正文宽度充足", rect.width() / outer.width() >= 0.48f)
        assertTrue("正文高度充足", rect.height() / outer.height() >= 0.63f)

        val obstacles = ClockRenderer.obstacleRects(outer)
        assertEquals("装饰已去除，不再登记障碍块", 0, obstacles.size)
    }

    @Test
    fun `时针分针角度按系统时间连续转动`() {
        // 整点
        assertEquals(0f, ClockRenderer.hourHandAngle(0, 0), 0.01f)
        assertEquals(0f, ClockRenderer.hourHandAngle(12, 0), 0.01f)
        assertEquals(90f, ClockRenderer.hourHandAngle(3, 0), 0.01f)
        assertEquals(180f, ClockRenderer.hourHandAngle(6, 0), 0.01f)
        assertEquals(270f, ClockRenderer.hourHandAngle(9, 0), 0.01f)
        // 时针随分钟连续推进（3:30 → 105°，而不是停在 90°）
        assertEquals(105f, ClockRenderer.hourHandAngle(3, 30), 0.01f)
        assertEquals(202.5f, ClockRenderer.hourHandAngle(6, 45), 0.01f)
        // 24 小时制取模：23:30 与 11:30 同向（345°）
        assertEquals(345f, ClockRenderer.hourHandAngle(23, 30), 0.01f)
        assertEquals(ClockRenderer.hourHandAngle(11, 30), ClockRenderer.hourHandAngle(23, 30), 0.01f)
        // 秒的小数也参与时针角度（与原生 AnalogClock 的 mHour 公式一致）
        assertEquals(30.5f, ClockRenderer.hourHandAngle(1, 1, 0f), 0.01f)
        assertEquals(0.25f, ClockRenderer.hourHandAngle(0, 0, 30f), 0.01f)
        assertEquals(180f, ClockRenderer.minuteHandAngle(30), 0.01f)
        assertEquals(90f, ClockRenderer.minuteHandAngle(15), 0.01f)
        assertEquals(0f, ClockRenderer.minuteHandAngle(60), 0.01f)
        assertEquals(6f, ClockRenderer.minuteHandAngle(1), 0.01f)
        // 预览固定 10:10：时针 305°、分针 60°
        assertEquals(305f, ClockRenderer.hourHandAngle(ClockRenderer.PREVIEW_HOUR, ClockRenderer.PREVIEW_MINUTE), 0.01f)
        assertEquals(60f, ClockRenderer.minuteHandAngle(ClockRenderer.PREVIEW_MINUTE), 0.01f)
        // 角度始终归一化到 [0, 360)
        for (h in 0..23) for (m in 0..59) {
            val ha = ClockRenderer.hourHandAngle(h, m)
            val ma = ClockRenderer.minuteHandAngle(m)
            assertTrue(abs(ha) >= 0f && ha < 360f)
            assertTrue(abs(ma) >= 0f && ma < 360f)
        }
    }

    @Test
    fun `时钟布局可经 RemoteViews 加载 含原生 AnalogClock 与整卡位图`() {
        val views = RemoteViews(context.packageName, R.layout.widget_clock_layout)
        val parent = FrameLayout(context)
        val root = views.apply(context, parent)
        assertNotNull(root)
        val image = root.findViewById<ImageView>(R.id.widget_image_view)
        assertNotNull("整卡位图 ImageView 必须存在", image)
        assertEquals("位图要铺满整卡才能和时钟栏对齐", ImageView.ScaleType.FIT_XY, image.scaleType)
        val clock = root.findViewById<AnalogClock>(R.id.widget_clock_view)
        assertNotNull("左侧必须挂原生 AnalogClock（系统时间走针）", clock)
        assertEquals("时钟控件可见", View.VISIBLE, clock.visibility)
        val overlay = root.findViewById<View>(R.id.widget_clock_overlay)
        assertEquals(View.VISIBLE, overlay.visibility)
        val spacer = root.findViewById<View>(R.id.widget_clock_spacer)
        assertNotNull(spacer)
    }

    @Test
    fun `预览位图烘焙 10 点 10 分指针 桌面位图不烘焙指针`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_cream_clock" }
        val preview = WidgetCanvasRenderer.render(context, 250, 110, "", style)
        val desktop = WidgetCanvasRenderer.renderForWidget(context, 250, 110, "", style)
        try {
            assertEquals(preview.width, desktop.width)
            assertEquals(preview.height, desktop.height)
            val outer = RectF(0f, 0f, preview.width.toFloat(), preview.height.toFloat())
            val clock = ClockRenderer.clockRect(outer)
            // 时针针杆方向（10:10 → 时针 305°）上取一点：预览是深色指针，桌面（无指针）是浅色表盘
            val dialScale = clock.width() / 1024f
            val hourRad = Math.toRadians(ClockRenderer.hourHandAngle(10, 10).toDouble())
            val px = (clock.centerX() + 170f * dialScale * kotlin.math.sin(hourRad)).toInt()
            val py = (clock.centerY() - 170f * dialScale * kotlin.math.cos(hourRad)).toInt()
            val p = preview.getPixel(px, py)
            val d = desktop.getPixel(px, py)
            assertTrue("预览时针处应为深色指针色（实际 #${Integer.toHexString(p)}）", Color.red(p) < 140 && Color.green(p) < 120)
            assertTrue("桌面位图同位置应是浅色表盘（实际 #${Integer.toHexString(d)}）", Color.red(d) > 220 && Color.green(d) > 210)
            // 指针展开方向上也应存在成片差异
            var diffInClock = 0
            val x0 = clock.left.toInt()
            val y0 = clock.top.toInt()
            for (y in y0 until clock.bottom.toInt() step 2) {
                for (x in x0 until clock.right.toInt() step 2) {
                    if (preview.getPixel(x, y) != desktop.getPixel(x, y)) diffInClock++
                }
            }
            assertTrue("预览与桌面位图应在指针区域有差异（$diffInClock）", diffInClock > 200)
            // 时钟区之外两者逐像素一致（正文区留白 == 奶油底色）
            val bx = (preview.width * 0.70f).toInt()
            val by = (preview.height * 0.50f).toInt()
            assertEquals(preview.getPixel(bx, by), desktop.getPixel(bx, by))
            assertEquals(Color.parseColor("#FFF4DC"), desktop.getPixel(bx, by))
        } finally {
            preview.recycle()
            desktop.recycle()
        }
    }

    @Test
    fun `卡面底色可换色 正文与出处能正常渲染`() {
        val style = WidgetStyle.PRESETS.single { it.presetId == "p_cream_clock" }
        val tinted = Color.rgb(255, 236, 214)
        val changed = WidgetCanvasRenderer.render(context, 250, 110, "", style.copy(backgroundColor = tinted))
        try {
            assertEquals(tinted, changed.getPixel((changed.width * 0.70f).toInt(), (changed.height * 0.5f).toInt()))
        } finally {
            changed.recycle()
        }
        val blank = WidgetCanvasRenderer.render(context, 250, 110, "", style)
        val filled = WidgetCanvasRenderer.render(
            context, 250, 110, "生活明朗，万物可爱。", style, "—— 奶油闹钟",
        )
        try {
            var diff = 0
            for (y in 0 until filled.height) {
                for (x in 0 until filled.width) {
                    if (filled.getPixel(x, y) != blank.getPixel(x, y)) diff++
                }
            }
            assertTrue("正文与出处应画出可见像素", diff > 50)
        } finally {
            blank.recycle()
            filled.recycle()
        }
    }
}
