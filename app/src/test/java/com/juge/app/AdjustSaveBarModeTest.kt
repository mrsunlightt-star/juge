package com.juge.app

import com.juge.app.data.WidgetStyle
import com.juge.app.ui.adjust.SaveBarMode
import com.juge.app.ui.adjust.saveBarMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * 保存条的状态必须和真实落库行为一一对应。
 *
 * 回归背景：状态条曾一边写「全部修改已保存 / 桌面已实时同步」，一边摆着「保存并应用」，
 * 用户会以为改动只有点了按钮才生效。更糟的是会员风格在未激活时**根本没有落库**
 * （`persistStyle` 返回 `PREVIEW_ONLY`），也照样显示「已保存」。
 */
class AdjustSaveBarModeTest {

    private val freeStyle = WidgetStyle.PRESETS.first { it.presetId == "p_pure_round" }
    private val proStyle = WidgetStyle.PRESETS.first { it.presetId == "p_big_eye_cat" }

    @Test
    fun `绑定桌面且无付费限制时是已同步`() {
        assertEquals(
            SaveBarMode.SYNCED,
            saveBarMode(freeStyle, isActivated = false, widgetId = 42, configId = 7L),
        )
    }

    @Test
    fun `会员风格未激活时只能是预览`() {
        assertEquals(
            SaveBarMode.PREVIEW_PRO,
            saveBarMode(proStyle, isActivated = false, widgetId = 42, configId = 7L),
        )
    }

    @Test
    fun `会员风格激活后按正常落库处理`() {
        assertEquals(
            SaveBarMode.SYNCED,
            saveBarMode(proStyle, isActivated = true, widgetId = 42, configId = 7L),
        )
    }

    @Test
    fun `自定义背景图未激活时也是预览`() {
        assertEquals(
            SaveBarMode.PREVIEW_PRO,
            saveBarMode(
                freeStyle.copy(backgroundImagePath = "/tmp/bg.webp"),
                isActivated = false,
                widgetId = 42,
                configId = 7L,
            ),
        )
    }

    @Test
    fun `既没有桌面组件也没有配置行时只能预览`() {
        assertEquals(
            SaveBarMode.PREVIEW_UNBOUND,
            saveBarMode(freeStyle, isActivated = false, widgetId = -1, configId = -1L),
        )
    }

    @Test
    fun `没有桌面组件但有配置行时是已保存而不是已同步`() {
        // 预览页在还没放组件时也会带出第一条配置，这时改动是真写库的，
        // 但没有任何桌面组件被刷新——不能写「同步到桌面」，也不该写「预览中」。
        assertEquals(
            SaveBarMode.SAVED_NO_WIDGET,
            saveBarMode(freeStyle, isActivated = false, widgetId = -1, configId = 7L),
        )
    }
}
