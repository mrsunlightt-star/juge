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

    private val squareStyle = WidgetStyle.PRESETS.first { it.presetId == "p_weather_box" } // 4×4
    private val wideStyle = WidgetStyle.PRESETS.first { it.presetId == "p_blue_whale" }   // 4×2
    private val petPark = WidgetStyle.PRESETS.first { it.presetId == "p_pet_park" }       // 4×4
    private val dialogue = WidgetStyle.PRESETS.first { it.presetId == "p_dialogue" }      // 4×2

    @Test
    fun `4x2 组件应用 4x4 风格时提示拉成 4x4`() {
        val hint = widgetSizeHintFor(squareStyle, "4*2")
        assertEquals("4×2", hint?.current)
        assertEquals("4×4", hint?.target)
        assertTrue("4×2 → 4×4 要把组件拉高", hint?.grow == true)
    }

    @Test
    fun `4x4 组件应用 4x4 风格不提示`() {
        assertNull(widgetSizeHintFor(squareStyle, "4*4"))
    }

    @Test
    fun `4x4 组件应用 4x2 风格时提示压成 4x2`() {
        val hint = widgetSizeHintFor(wideStyle, "4*4")
        assertEquals("4×4", hint?.current)
        assertEquals("4×2", hint?.target)
        assertFalse("4×4 → 4×2 要把组件收矮", hint?.grow == true)
    }

    @Test
    fun `4x2 组件应用 4x2 风格不提示`() {
        assertNull(widgetSizeHintFor(wideStyle, "4*2"))
    }

    @Test
    fun `4x3 等中间尺寸按行数偏差提示`() {
        assertEquals("4×4", widgetSizeHintFor(squareStyle, "4*3")?.target)
        assertEquals("4×2", widgetSizeHintFor(wideStyle, "4*3")?.target)
    }

    @Test
    fun `异常尺寸字符串不提示`() {
        assertNull(widgetSizeHintFor(squareStyle, "?"))
    }

    @Test
    fun `提示里的风格名是风格自己的名字 不是形状名`() {
        // 回归：这两款形状不同（WITH BOX / 鲸鱼卡），但更要紧的是同形状的两款不能撞名
        assertEquals("天气盒子", widgetSizeHintFor(squareStyle, "4*2")?.styleName)
        assertEquals("蓝色鲸鱼", widgetSizeHintFor(wideStyle, "4*4")?.styleName)
        assertEquals("萌宠乐园", widgetSizeHintFor(petPark, "4*2")?.styleName)
        assertEquals("对话", widgetSizeHintFor(dialogue, "4*4")?.styleName)
    }

    @Test
    fun `同一形状下的两款风格给出不同的风格名`() {
        // 回归背景：以前 styleName 取的是 shape.displayName，同一形状的几款风格
        // 说出来的话一模一样，用户看到的就是「文案每次都写在代码里」。
        val a = widgetSizeHintFor(squareStyle, "4*2")!!.styleName
        val b = widgetSizeHintFor(petPark, "4*2")!!.styleName
        assertTrue("两款 4×4 风格不能共用同一句提示名（$a vs $b）", a != b)
    }

    @Test
    fun `文案随目标尺寸与方向变化`() {
        val grow = widgetSizeHintFor(squareStyle, "4*2")!!
        val shrink = widgetSizeHintFor(wideStyle, "4*4")!!
        val growText = widgetSizeHintText(grow)
        val shrinkText = widgetSizeHintText(shrink)

        assertTrue("拉高时说的是「拉高」", growText.contains("拉高"))
        assertFalse("拉高时不该出现「收窄」", growText.contains("收窄"))
        assertTrue("收矮时说的是「收窄」", shrinkText.contains("收窄"))
        assertFalse("收矮时不该出现「拉高」", shrinkText.contains("拉高"))

        assertTrue(growText.contains("天气盒子"))
        assertTrue(growText.contains("4×4"))
        assertTrue(shrinkText.contains("蓝色鲸鱼"))
        assertTrue(shrinkText.contains("4×2"))
        assertTrue("文案要写出可照做的行数", growText.contains("4 行高"))
        assertTrue("文案要写出可照做的行数", shrinkText.contains("2 行高"))
    }

    @Test
    fun `目标尺寸来自风格声明 而不是写死的行数`() {
        // 换一款同尺寸的风格，文案里的目标与名字都要跟着换——证明没有共用同一份常量
        val modernCity = WidgetStyle.PRESETS.first { it.presetId == "p_modern_city" } // 4×4
        val text = widgetSizeHintText(widgetSizeHintFor(modernCity, "4*2")!!)
        assertTrue(text.contains("现代都市"))
        assertFalse(text.contains("天气盒子"))
    }
}
