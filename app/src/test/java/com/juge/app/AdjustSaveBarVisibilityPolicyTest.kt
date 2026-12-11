package com.juge.app

import com.juge.app.ui.adjust.SaveBarMode
import com.juge.app.ui.adjust.shouldShowSaveBar
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 悬浮保存条只在「还有待办」时出现：刚进页面、改完并应用完都不该常驻。
 * 预览态与尺寸提示是两个必须保留的例外，否则「保存并应用 / 调整尺寸」入口会消失。
 */
class AdjustSaveBarVisibilityPolicyTest {

    @Test
    fun `无改动时各类完成态都隐藏`() {
        assertFalse(shouldShowSaveBar(0, SaveBarMode.SYNCED, showSizeHintAction = false))
        assertFalse(shouldShowSaveBar(0, SaveBarMode.SAVED_NO_WIDGET, showSizeHintAction = false))
        assertFalse(shouldShowSaveBar(0, SaveBarMode.PREVIEW_UNBOUND, showSizeHintAction = false))
    }

    @Test
    fun `有新改动时出现`() {
        assertTrue(shouldShowSaveBar(1, SaveBarMode.SYNCED, showSizeHintAction = false))
        assertTrue(shouldShowSaveBar(2, SaveBarMode.SAVED_NO_WIDGET, showSizeHintAction = false))
    }

    @Test
    fun `会员预览即使基线已对齐也要保留保存入口`() {
        assertTrue(shouldShowSaveBar(0, SaveBarMode.PREVIEW_PRO, showSizeHintAction = false))
    }

    @Test
    fun `尺寸不匹配时保留调整入口`() {
        assertTrue(shouldShowSaveBar(0, SaveBarMode.SYNCED, showSizeHintAction = true))
    }
}
