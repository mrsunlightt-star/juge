package com.juge.app

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import com.juge.app.data.DbHelper
import com.juge.app.data.TrialManager
import com.juge.app.ui.main.MainTopBar
import com.juge.app.ui.theme.MyApplicationTheme
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * 顶栏图标对照图：把「压着真实英雄图」的顶栏按日夜两种模式渲染到 `build/ui-shots/`。
 *
 * 为什么单独一份：`HeroRingButtonTest` 只做像素断言（弧线分得出来、墨色方向对），
 * 断言过了不代表**看起来对**——「图标太灰 / 太亮 / 像一块色斑」这类判断只能人眼看。
 * 这里固定导出两张 411dp 宽的顶栏截图，改图标形状或墨色前后各跑一次就能直接比。
 *
 * 运行：`./gradlew :app:testDebugUnitTest --tests "com.juge.app.TopBarGlyphPreviewTest"`
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TopBarGlyphPreviewTest {

    @get:Rule
    val compose = createComposeRule()

    private val context get() = RuntimeEnvironment.getApplication()

    @Test
    fun `导出浅色模式的顶栏`() {
        compose.setContent {
            MyApplicationTheme(darkTheme = false) { Stage(dark = false) }
        }
        compose.waitForIdle()
        save("topbar-light")
    }

    @Test
    fun `导出深色模式的顶栏`() {
        compose.setContent {
            MyApplicationTheme(darkTheme = true) { Stage(dark = true) }
        }
        compose.waitForIdle()
        save("topbar-dark")
    }

    @Composable
    private fun Stage(dark: Boolean) {
        Box(modifier = Modifier.fillMaxSize()) {
            Image(
                painter = painterResource(R.drawable.meadow_preview_background),
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop,
                alignment = Alignment.TopCenter,
            )
            // 与 MainScreenBackground 的夜间压暗同口径：夜间把英雄图整体压到 64%/52%/40%，
            // 色从纯黑过渡到页面底 #1A1A1A。少了这一层，深色模式的预览会比真机亮一大截，
            // 「白图标够不够」就判断不准。
            val dimInk = if (dark) Color(0xFF1A1A1A) else Color.Black
            fun alpha(light: Float, darkValue: Float): Float = if (dark) darkValue else light
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            0.00f to dimInk.copy(alpha = alpha(0.38f, 0.64f)),
                            0.16f to dimInk.copy(alpha = alpha(0.20f, 0.52f)),
                            0.32f to dimInk.copy(alpha = alpha(0f, 0.40f)),
                            1.00f to dimInk.copy(alpha = alpha(0f, 0.48f)),
                        )
                    )
            )
            MainTopBar(
                isActivated = true,
                dbHelper = DbHelper.getInstance(context),
                trialManager = TrialManager.getInstance(context),
                scope = CoroutineScope(Dispatchers.Main),
                onReloaded = { _, _, _ -> },
                onActivatedChange = {},
                onOpenPro = {},
                onOpenStatus = {},
                isDarkTheme = dark,
                onToggleDarkTheme = {},
            )
        }
    }

    private fun save(name: String) {
        val bitmap = compose.onRoot().captureToImage().asAndroidBitmap()
        // 只要顶部一条：整屏 891dp 里顶栏占不到 100dp，其余是插画与抽屉
        val topHeight = with(compose.density) { 104.dp.toPx() }.toInt()
            .coerceAtMost(bitmap.height)
        val cropped = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, topHeight)
        val outDir = File("build/ui-shots").apply { mkdirs() }
        File(outDir, "$name.png").outputStream().use {
            cropped.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        cropped.recycle()
        bitmap.recycle()
    }
}
