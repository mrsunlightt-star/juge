package com.juge.app

import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 风格名的回归测试。
 *
 * 背景：尺寸提示弹窗原先用 `style.shape.displayName` 当风格名，而形状只是**渲染家族**——
 * `SPLIT_CARD` 一款形状对应晨曦日出 / 治愈落日 / 星空森林 / 搏击俱乐部 / 绝命毒师五款风格，
 * `RECTANGLE` 对应纯色圆角。用户套用不同风格时，弹窗都说着同一个名字，
 * 看起来就像「文案是写死的、没跟着风格走」。
 *
 * 这里钉住两件事：
 * 1. 每一条预设都有手写的风格名（新增预设忘了加会当场失败）；
 * 2. 风格名互不重复，且与形状名不是同一套说法（防止有人又改回 shape.displayName）。
 */
class PresetDisplayNameTest {

    @Test
    fun `每条预设都有手写的风格名`() {
        val declared = WidgetStyle.presetDisplayNames()
        val missing = WidgetStyle.PRESETS
            .mapNotNull { it.presetId }
            .filter { it !in declared }
        assertEquals("这些预设没在 PRESET_DISPLAY_NAMES 里登记风格名", emptyList<String>(), missing)
    }

    @Test
    fun `风格名与预设一一对应 互不重复`() {
        val names = WidgetStyle.PRESETS.map { WidgetStyle.presetDisplayName(it) }
        assertEquals("风格名重复了，弹窗会分不清是哪一款", names.size, names.toSet().size)
    }

    @Test
    fun `同一形状下的多款风格各有各的名字`() {
        val sharedShapes = WidgetStyle.PRESETS
            .filter { it.presetId != null }
            .groupBy { it.shape }
            .filterValues { it.size > 1 }

        assertTrue("本测试的前提是存在共用形状", sharedShapes.isNotEmpty())
        sharedShapes.forEach { (shape, styles) ->
            val names = styles.map { WidgetStyle.presetDisplayName(it) }
            assertEquals(
                "形状 $shape 下的风格名不能撞车（实际 $names）",
                names.size,
                names.toSet().size,
            )
        }
        // 至少有一款风格的名字不是直接照抄形状名——否则说明映射又退回了 shape.displayName
        val renamed = WidgetStyle.PRESETS.count {
            it.presetId != null && WidgetStyle.presetDisplayName(it) != it.shape.displayName
        }
        assertTrue("多数风格应当有独立于形状名的名字，实际只有 $renamed 款", renamed > 1)
    }

    @Test
    fun `自定义样式没有 presetId 时退回形状名`() {
        val custom = WidgetStyle()
        assertEquals(null, custom.presetId)
        assertEquals(custom.shape.displayName, WidgetStyle.presetDisplayName(custom))
    }
}
