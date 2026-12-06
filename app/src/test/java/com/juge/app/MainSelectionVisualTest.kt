package com.juge.app

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.AppMenuItem
import com.juge.app.ui.CheckChip
import com.juge.app.ui.AddColorPresetButton
import com.juge.app.ui.library.ContextMenuOverlay
import com.juge.app.ui.main.SubTabSwitcher
import com.juge.app.ui.theme.AppPalette
import com.juge.app.ui.theme.LocalAppHaptics
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlin.math.abs
import kotlin.math.roundToInt

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MainSelectionVisualTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `顶部页签选中块使用全局浅蓝`() {
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
                    SubTabSwitcher(pagerState = pagerState, onSelectTab = {})
                }
            }
        }
        compose.onNodeWithText("跃然纸上").assertIsDisplayed()
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val bandTop = with(compose.density) { 8.dp.roundToPx() }
        val bandBottom = with(compose.density) { 40.dp.roundToPx() }
        val leftSegmentRight = bitmap.width * 0.45f
        var lightBluePixels = 0
        for (y in bandTop until minOf(bandBottom, bitmap.height)) {
            for (x in (bitmap.width * 0.1f).roundToInt() until leftSegmentRight.roundToInt()) {
                val pixel = bitmap.getPixel(x, y)
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                if (abs(red - 0x42) <= 2 && abs(green - 0xB8) <= 2 && abs(blue - 0xEC) <= 2) {
                    lightBluePixels++
                }
            }
        }
        assertTrue(
            "顶部页签选中块应大面积使用 selectBlue #42B8EC，实际仅 $lightBluePixels 个像素",
            lightBluePixels > 5_000,
        )
        bitmap.recycle()
    }

    /**
     * 用户 2026-12 定档：轨道保持 cardBg 纯白（与金句卡片文本栏同色），
     * 外轮廓改由 1dp borderBlue 发丝边交代——白轨道贴白毛玻璃不会融成一片。
     * 这里取右半段（未选中侧）轨道中心点的像素，必须与 cardBg 完全一致。
     */
    @Test
    fun `顶部页签轨道使用纯白加细描边`() {
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 2 })
                    SubTabSwitcher(pagerState = pagerState, onSelectTab = {})
                }
            }
        }
        compose.onNodeWithText("个性定制").assertIsDisplayed()
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        val y = with(compose.density) { 24.dp.roundToPx() }
        // 轨道左右各留 24dp 页面边距：取右侧「边距内 6dp」，仍在圆角胶囊内且远离蓝色滑块
        val x = bitmap.width - with(compose.density) { (24 + 6).dp.roundToPx() } - 1
        val actual = bitmap.getPixel(x, y)
        val expected = AppPalette.Light.cardBg.toArgb()
        assertEquals(
            "顶部页签轨道应为 cardBg 纯白，实际 #${Integer.toHexString(actual)}",
            expected,
            actual,
        )
        bitmap.recycle()
    }

    /** 分类胶囊未选中态同样改成卡片亮白（用户要求与文本栏一致），不再是 surfaceSubtle 浅灰 */
    @Test
    fun `分类胶囊未选中使用卡片亮白`() {
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize().background(Color.Black)) {
                    AppFilterChip(
                        selected = false,
                        onClick = {},
                        label = "文学",
                        modifier = Modifier.testTag("chip-under-test"),
                    )
                }
            }
        }
        val chip = compose.onNodeWithTag("chip-under-test")
        chip.assertIsDisplayed()
        compose.waitForIdle()

        val bounds = chip.fetchSemanticsNode().boundsInRoot
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        // 胶囊左内侧、垂直中心：避开文字与圆角
        val x = (bounds.left + with(compose.density) { 4.dp.toPx() }).roundToInt()
        val y = ((bounds.top + bounds.bottom) / 2f).roundToInt()
        val actual = bitmap.getPixel(x, y)
        val expected = AppPalette.Light.cardBg.toArgb()
        assertEquals(
            "分类胶囊未选中底应为 cardBg 亮白，实际 #${Integer.toHexString(actual)}",
            expected,
            actual,
        )
        bitmap.recycle()
    }

    @Test
    fun `长按菜单不给页面铺灰色遮罩`() {
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize().background(Color.Red)) {
                    ContextMenuOverlay(
                        anchorInRoot = Offset.Zero,
                        items = listOf(
                            AppMenuItem(
                                iconRes = R.drawable.ic_symbol_edit_square,
                                label = "编辑金句",
                                iconTint = Color.Blue,
                                onClick = {},
                            )
                        ),
                        onDismiss = {},
                    )
                }
            }
        }
        compose.onNodeWithText("编辑金句").assertIsDisplayed()
        compose.waitForIdle()

        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        // 菜单固定在指尖附近，右下角远离菜单与阴影；页面不压暗时这里必须仍是纯红。
        val pixel = bitmap.getPixel(bitmap.width - 2, bitmap.height - 2)
        assertEquals("长按菜单不应给页面铺灰色遮罩", 0xFFFF0000.toInt(), pixel)
        bitmap.recycle()
    }

    /**
     * 点击回弹：松手后必须先放大过 1、再落回原位。
     *
     * 只断「按下缩小」不够——[AppFilterChip] 原来就有按压缩放，但松手只是平滑复位。
     * 这里按帧截取胶囊（选中浅蓝底）的可见高度：过冲帧应高于静止高度，
     * 动画结束后又必须回到静止高度，证明「弹一下」既有过冲也能收尾。
     */
    @Test
    fun `点击胶囊后先弹大再落回原尺寸`() {
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize().background(Color.White)) {
                    AppFilterChip(
                        selected = true,
                        onClick = {},
                        label = "文学",
                        modifier = Modifier.testTag("bouncy-chip"),
                    )
                }
            }
        }
        compose.mainClock.advanceTimeBy(600)
        compose.waitForIdle()
        val restHeight = blueHeight()

        val chip = compose.onNodeWithTag("bouncy-chip")
        chip.performTouchInput {
            down(center)
            advanceEventTime(120)
        }
        compose.mainClock.advanceTimeBy(120)
        chip.performTouchInput { up() }

        var maxHeight = restHeight
        var sawShrink = false
        repeat(40) {
            compose.mainClock.advanceTimeBy(16)
            val height = blueHeight()
            if (height < restHeight) sawShrink = true
            maxHeight = maxOf(maxHeight, height)
        }
        compose.mainClock.advanceTimeBy(800)
        val settledHeight = blueHeight()

        assertTrue("按下应缩小（松手前最高 $maxHeight，静止 $restHeight）", sawShrink)
        assertTrue("松手后应放大过冲：最高 $maxHeight，静止 $restHeight", maxHeight > restHeight)
        assertEquals("动画结束后应落回原尺寸", restHeight, settledHeight)
    }

    /**
     * 真实点按只能触发一次 onClick。
     *
     * 用户反馈：系统默认 / 思源黑体 / 加粗 / 左对齐这类胶囊按下后会「变两次色」，
     * 像被触发了两次。这里用真实触摸注入 + 可切换的选中态复现：
     * 单击一次若最终回到未选中，就说明 onClick 被调用了两次（或等价的双重切换）。
     */
    @Test
    fun `CheckChip 单次点按只切换一次`() {
        var checked by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyApplicationTheme {
                CheckChip(
                    checked = checked,
                    label = "加粗",
                    onClick = { checked = !checked },
                )
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val chip = compose.onNodeWithText("加粗")
        chip.performTouchInput {
            down(center)
            advanceEventTime(80)
            up()
        }
        compose.mainClock.advanceTimeBy(1200)
        assertEquals("单击一次应只切换一次", true, checked)
    }

    @Test
    fun `AppFilterChip 单次点按只切换一次`() {
        var checked by mutableStateOf(false)
        compose.mainClock.autoAdvance = false
        compose.setContent {
            MyApplicationTheme {
                AppFilterChip(
                    selected = checked,
                    label = "文学",
                    onClick = { checked = !checked },
                )
            }
        }
        compose.mainClock.advanceTimeBy(500)
        val chip = compose.onNodeWithText("文学")
        chip.performTouchInput {
            down(center)
            advanceEventTime(80)
            up()
        }
        compose.mainClock.advanceTimeBy(1200)
        assertEquals("单击一次应只切换一次", true, checked)
    }

    /**
     * 颜色添加入口要和其它添加入口一样：点一次 = 一次回调 + 一记触感。
     *
     * 这两个「+」原先既没有触感也没有按下回弹，用户反馈「和别的添加按钮不一致」。
     */
    @Test
    fun `颜色添加按钮点击触发一次回调与触感`() {
        val haptics = RecordingHaptics()
        var clicks = 0
        compose.setContent {
            CompositionLocalProvider(LocalAppHaptics provides haptics) {
                MyApplicationTheme {
                    AddColorPresetButton(
                        onClick = { clicks++ },
                        modifier = Modifier.testTag("add-color"),
                    )
                }
            }
        }
        compose.onNodeWithTag("add-color").performClick()
        compose.waitForIdle()

        assertEquals("应只触发一次回调", 1, clicks)
        assertEquals("应给一记触感", 1, haptics.ticks)
    }

    /**
     * 当前截图中选中胶囊的蓝色可见高度（按行统计蓝色像素）。
     *
     * 判定用「蓝通道明显高于红/绿」而不是精确色值：按下时 Material 水波纹会把
     * #42B8EC 压暗，精确色差会把整颗胶囊误判成 0。
     */
    private fun blueHeight(): Int {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        var top = Int.MAX_VALUE
        var bottom = -1
        for (y in 0 until bitmap.height) {
            var count = 0
            for (x in 0 until bitmap.width step 2) {
                val pixel = bitmap.getPixel(x, y)
                val red = (pixel shr 16) and 0xFF
                val green = (pixel shr 8) and 0xFF
                val blue = pixel and 0xFF
                if (blue > 150 && blue - red > 60) count++
            }
            if (count >= 4) {
                if (y < top) top = y
                if (y > bottom) bottom = y
            }
        }
        bitmap.recycle()
        return if (bottom >= top) bottom - top + 1 else 0
    }
}
