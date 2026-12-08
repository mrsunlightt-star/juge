package com.juge.app

import com.juge.app.data.WidgetStyle
import com.juge.app.ui.adjust.countChangedGroups
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 吸底保存条的状态计数（渐进改造补丁 2）回归测试。
 *
 * 状态行必须能回答「改了哪些」而不是数变化字段：拖一次不透明度步进器会触发几十次
 * 字段写入，若按字段计数会长期显示「几十项未保存」，读起来像坏了。
 * 这里钉住「组」的口径，以及「保存后基线跟上即为 0」。
 */
class AdjustSaveBarStateTest {

    private val base = WidgetStyle()

    @Test
    fun `未改动时不计未保存`() {
        assertEquals(0, countChangedGroups(base, base, "同一句", "同一句"))
    }

    @Test
    fun `同一组内多处改动只计一项`() {
        // 字形组：字号 + 加粗 + 对齐同时改，仍只该看到「1 项」
        val changed = base.copy(
            fontSizeSp = 26f,
            fontBold = true,
            textAlign = "LEFT",
        )
        assertEquals(1, countChangedGroups(base, changed, "同一句", "同一句"))

        // 颜色组：字体色 + 底色 + 不透明度
        val colors = base.copy(
            fontColor = 0xFF2563EB.toInt(),
            backgroundColor = 0xFFFEF3C7.toInt(),
            backgroundOpacity = 0.4f,
        )
        assertEquals(1, countChangedGroups(base, colors, "同一句", "同一句"))

        // 两组同时改：字形 +1、颜色 +1
        assertEquals(
            2,
            countChangedGroups(base, changed.copy(fontColor = 0xFF2563EB.toInt()), "同一句", "同一句"),
        )
    }

    @Test
    fun `不同组各计一项`() {
        val changed = base.copy(
            fontSizeSp = 26f,
            fontColor = 0xFF2563EB.toInt(),
            cornerRadiusDp = 0f,
            presetId = "p_torn_paper",
            backgroundImagePath = "/data/bg.webp",
        )
        // 正文 / 字形 / 颜色 / 形状 / 风格 / 背景图 = 6 组
        assertEquals(6, countChangedGroups(base, changed, "旧句", "新句"))
    }

    @Test
    fun `保存后基线跟上即归零`() {
        val changed = base.copy(fontSizeSp = 26f)
        // 字形组 + 正文组
        assertEquals(2, countChangedGroups(base, changed, "旧句", "新句"))
        // 保存成功时调用方把基线换成当前值，状态行回到「全部修改已保存」
        assertEquals(0, countChangedGroups(changed, changed, "新句", "新句"))
    }

    @Test
    fun `正文单独改动计一项`() {
        assertEquals(1, countChangedGroups(base, base, "旧句", "新句"))
    }
}
