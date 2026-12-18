package com.juge.app

import com.juge.app.data.WidgetFont
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetFontOrderTest {

    @Test
    fun `字体选项系统默认和中文字体在前 英文字体在后`() {
        val ordered = WidgetFont.optionsInDisplayOrder
        val firstLatin = ordered.indexOfFirst { it.latinOnly }

        assertEquals(WidgetFont.DEFAULT, ordered.first())
        assertTrue("应至少包含一款英文字体", firstLatin > 0)
        assertFalse(
            "英文字体之前不应再夹着英文字体",
            ordered.take(firstLatin).any { it.latinOnly },
        )
        assertTrue(
            "英文字体之后不应再出现中文字体",
            ordered.drop(firstLatin).all { it.latinOnly },
        )
        assertEquals(WidgetFont.entries.toSet(), ordered.toSet())
    }

    @Test
    fun `中文和英文分组内部保持原有字体顺序`() {
        val expected = WidgetFont.entries.filterNot { it.latinOnly } +
            WidgetFont.entries.filter { it.latinOnly }

        assertEquals(expected, WidgetFont.optionsInDisplayOrder)
    }
}
