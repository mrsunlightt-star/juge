package com.juge.app

import com.juge.app.data.WidgetStyle
import com.juge.app.ui.main.widgetSizeHintFor
import com.juge.app.ui.main.widgetSizeHintText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 「风格声明的尺寸 vs 桌面组件实际尺寸」的提示判定与文案。 */
class WidgetSizeHintTest {

    private val squareStyle = WidgetStyle.PRESETS.first { it.presetId == "p_kite_girl" } // 4×4
    private val tallStyle = WidgetStyle.PRESETS.first { it.presetId == "p_weather_box" } // 4×3
    private val wideStyle = WidgetStyle.PRESETS.first { it.presetId == "p_blue_whale" }  // 4×2
    private val petPark = WidgetStyle.PRESETS.first { it.presetId == "p_pet_park" }      // 4×4
    private val dialogue = WidgetStyle.PRESETS.first { it.presetId == "p_dialogue" }     // 4×2

    @Test
    fun `4x2 组件应用 4x4 风格时提示拉成 4x4`() {
        val hint = widgetSizeHintFor(squareStyle, WIDE_W, WIDE_H)
        assertEquals("4×4", hint?.target)
        assertTrue("4×2 → 4×4 要把组件拉高", hint?.grow == true)
    }

    @Test
    fun `4x4 组件应用 4x4 风格不提示`() {
        assertNull(widgetSizeHintFor(squareStyle, SQUARE_W, SQUARE_H))
    }

    @Test
    fun `4x4 组件应用 4x2 风格时提示压成 4x2`() {
        val hint = widgetSizeHintFor(wideStyle, SQUARE_W, SQUARE_H)
        assertEquals("4×2", hint?.target)
        assertFalse("4×4 → 4×2 要把组件收矮", hint?.grow == true)
    }

    @Test
    fun `4x2 组件应用 4x2 风格不提示`() {
        assertNull(widgetSizeHintFor(wideStyle, WIDE_W, WIDE_H))
    }

    @Test
    fun `4x2 组件应用 4x3 风格时提示拉成 4x3`() {
        val hint = widgetSizeHintFor(tallStyle, WIDE_W, WIDE_H)
        assertEquals("4×3", hint?.target)
        assertTrue("4×2 → 4×3 要把组件拉高", hint?.grow == true)
        assertTrue("文案要写出 3 行高", widgetSizeHintText(hint!!).contains("3 行高"))
    }

    @Test
    fun `4x3 组件应用 4x3 风格不提示`() {
        assertNull(widgetSizeHintFor(tallStyle, TALL_W, TALL_H))
    }

    @Test
    fun `4x2 风格允许把组件拉高到 4x3`() {
        assertNull(widgetSizeHintFor(wideStyle, TALL_W, TALL_H))
        // 真机 ColorOS 的 4×3 实际占比约 338×216dp（1.57:1），也应按允许范围放过
        assertNull(widgetSizeHintFor(wideStyle, 338, 216))
    }

    /**
     * 回归：真机 ColorOS 的一格约 92×81dp，4×4 组件上报 338×294dp。
     * 旧实现按「每格 70dp」反推会算成 5×4，于是把方形组件提示成「拉到 4×4」；
     * 按比例判定后它必须被认成方形，既不弹窗也不说出不存在的列数。
     */
    @Test
    fun `非 70dp 网格的 4x4 组件不误判成长条`() {
        assertNull(widgetSizeHintFor(squareStyle, 338, 294))
        val hint = widgetSizeHintFor(wideStyle, 338, 294)!!
        assertEquals("4×2", hint.target)
        assertFalse("方形组件换成 4×2 风格要把组件收矮，而不是拉高", hint.grow)
    }

    @Test
    fun `同一台设备上的 4x2 组件按比例认成长条`() {
        // 同一套 92×81dp 网格：4 列 2 行约 338×145dp
        assertNull(widgetSizeHintFor(wideStyle, 338, 145))
        assertTrue(widgetSizeHintFor(squareStyle, 338, 145)?.grow == true)
    }

    @Test
    fun `4x3 等中间尺寸按行数偏差提示`() {
        assertEquals("4×4", widgetSizeHintFor(squareStyle, 338, 216)?.target)
        assertEquals("4×3", widgetSizeHintFor(tallStyle, 338, 294)?.target)
    }

    @Test
    fun `各组件的实际比例容差能吞下厂商网格差异`() {
        // 16:9 与 18:9 的手机、4 列 4 行在桌面上的实际占比会略有出入
        for ((w, h) in listOf(250 to 250, 338 to 294, 300 to 280, 420 to 400)) {
            assertNull("${w}×$h 应视为 4×4 尺寸", widgetSizeHintFor(squareStyle, w, h))
        }
        for ((w, h) in listOf(250 to 110, 338 to 145, 300 to 130, 420 to 185)) {
            assertNull("${w}×$h 应视为 4×2 尺寸", widgetSizeHintFor(wideStyle, w, h))
        }
        for ((w, h) in listOf(250 to 180, 338 to 216, 300 to 212, 420 to 315)) {
            assertNull("${w}×$h 应视为 4×3 尺寸", widgetSizeHintFor(tallStyle, w, h))
        }
    }

    @Test
    fun `问不到尺寸时不提示`() {
        assertNull(widgetSizeHintFor(squareStyle, 0, 0))
        assertNull(widgetSizeHintFor(squareStyle, -1, 250))
    }

    @Test
    fun `提示里的风格名是风格自己的名字 不是形状名`() {
        // 回归：这两款形状不同（WITH BOX / 鲸鱼卡），但更要紧的是同形状的两款不能撞名
        assertEquals("放风筝的小女孩", widgetSizeHintFor(squareStyle, WIDE_W, WIDE_H)?.styleName)
        assertEquals("天气盒子", widgetSizeHintFor(tallStyle, WIDE_W, WIDE_H)?.styleName)
        assertEquals("蓝色鲸鱼", widgetSizeHintFor(wideStyle, SQUARE_W, SQUARE_H)?.styleName)
        assertEquals("萌宠乐园", widgetSizeHintFor(petPark, WIDE_W, WIDE_H)?.styleName)
        assertEquals("对话", widgetSizeHintFor(dialogue, SQUARE_W, SQUARE_H)?.styleName)
    }

    @Test
    fun `同一形状下的两款风格给出不同的风格名`() {
        // 回归背景：以前 styleName 取的是 shape.displayName，同一形状的几款风格
        // 说出来的话一模一样，用户看到的就是「文案每次都写在代码里」。
        val a = widgetSizeHintFor(squareStyle, WIDE_W, WIDE_H)!!.styleName
        val b = widgetSizeHintFor(petPark, WIDE_W, WIDE_H)!!.styleName
        assertTrue("两款 4×4 风格不能共用同一句提示名（$a vs $b）", a != b)
    }

    @Test
    fun `文案随目标尺寸与方向变化`() {
        val grow = widgetSizeHintFor(squareStyle, WIDE_W, WIDE_H)!!
        val shrink = widgetSizeHintFor(wideStyle, SQUARE_W, SQUARE_H)!!
        val growText = widgetSizeHintText(grow)
        val shrinkText = widgetSizeHintText(shrink)

        assertTrue("拉高时要说明向下拖动并增加高度", growText.contains("向下拖动边缘") && growText.contains("高度拉高"))
        assertFalse("拉高时不该出现缩短高度的操作", growText.contains("高度缩到"))
        assertTrue("缩短时要说明向上拖动并减少高度", shrinkText.contains("向上拖动边缘") && shrinkText.contains("高度缩到"))
        assertFalse("缩短高度不应误写成收窄宽度", shrinkText.contains("收窄"))
        assertFalse("缩短高度时不该出现「拉高」", shrinkText.contains("拉高"))

        assertTrue(growText.contains("放风筝的小女孩"))
        assertTrue(growText.contains("4×4"))
        assertTrue(shrinkText.contains("蓝色鲸鱼"))
        assertTrue(shrinkText.contains("4×2"))
        assertTrue("文案要写出可照做的行数", growText.contains("4 行高"))
        assertTrue("文案要写出可照做的行数", shrinkText.contains("2 行高"))
        assertTrue("正文要说明当前组件偏扁", growText.contains("比它扁"))
        assertTrue("正文要说明当前组件偏高", shrinkText.contains("比它高"))
    }

    @Test
    fun `目标尺寸来自风格声明 而不是写死的行数`() {
        // 换一款 4×3 风格，文案里的目标与名字都要跟着换——证明没有共用同一份常量
        val text = widgetSizeHintText(widgetSizeHintFor(tallStyle, WIDE_W, WIDE_H)!!)
        assertTrue(text.contains("天气盒子"))
        assertTrue(text.contains("4×3"))
        assertTrue(text.contains("3 行高"))
        assertFalse(text.contains("放风筝的小女孩"))
    }

    private companion object {
        /** 4×4 风格的声明尺寸 */
        const val SQUARE_W = 250
        const val SQUARE_H = 250

        /** 4×3 风格的声明尺寸 */
        const val TALL_W = 250
        const val TALL_H = 180

        /** 4×2 风格的声明尺寸 */
        const val WIDE_W = 250
        const val WIDE_H = 110
    }
}
