package com.juge.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import com.juge.app.ui.AppIcons
import com.juge.app.ui.glass.LiquidGlassBackdropHost
import com.juge.app.ui.glass.LiquidGlassIconButton
import com.juge.app.ui.glass.rememberLiquidGlassBackdrop
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 液态玻璃同步钮的回退路径与无障碍语义。
 *
 * 真正的 RuntimeShader 只在真机/硬件加速环境验证（见开发说明）；这里锁三件事：
 *  - 预览/旧系统走实底回退时不崩、仍显示；
 *  - 48dp 热区对应的按钮语义仍叫「同步数据」；
 *  - 可用/禁用状态下的点击行为与旧 SheetGlyphButton 一致。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LiquidGlassButtonTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `回退路径仍可显示并触发同步`() {
        var clicks = 0
        compose.setContent {
            GlassStage(onClick = { clicks++ })
        }

        compose.onNodeWithContentDescription("同步数据").assertIsDisplayed().performClick()
        assertEquals("玻璃回退路径不能丢掉同步点击", 1, clicks)
    }

    @Test
    fun `同步禁用时保留标签但不触发点击`() {
        var clicks = 0
        compose.setContent {
            GlassStage(enabled = false, onClick = { clicks++ })
        }

        compose.onNodeWithContentDescription("同步数据")
            .assertIsDisplayed()
            .assertIsNotEnabled()
            .performClick()
        assertEquals("禁用态重复点按不应发起同步", 0, clicks)
    }

    @Composable
    private fun GlassStage(
        enabled: Boolean = true,
        onClick: () -> Unit,
    ) {
        MyApplicationTheme {
            // 强制预览模式：哪怕测试机 API 35，也走实底回退，避免 Robolectric
            // 没有真实 RuntimeShader 导致基线噪声。
            CompositionLocalProvider(LocalInspectionMode provides true) {
                val backdrop = rememberLiquidGlassBackdrop()
                Box(modifier = Modifier.size(180.dp)) {
                    LiquidGlassBackdropHost(
                        backdrop = backdrop,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(Color(0xFF3D9AE8)),
                        )
                    }
                    LiquidGlassIconButton(
                        backdrop = backdrop,
                        icon = AppIcons.refresh,
                        contentDescription = "同步数据",
                        onClick = onClick,
                        enabled = enabled,
                        modifier = Modifier.align(Alignment.BottomEnd),
                    )
                }
            }
        }
    }
}
