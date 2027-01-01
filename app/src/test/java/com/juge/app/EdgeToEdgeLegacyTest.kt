package com.juge.app

import android.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.core.view.WindowCompat
import com.juge.app.data.AppPrefs
import com.juge.app.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 旧版本 Android 的 edge-to-edge 回归（2026-12 UI 审查 P1-3）。
 *
 * Android 15+ 对 targetSdk 35+ 强制 edge-to-edge，但 Android 7–14 不会自动开启；
 * MainActivity 显式调用 enableEdgeToEdge() 让两边一致。这里在 API 27 上验证：
 * - 状态栏底色被置为透明（不再是 Theme.Material.Light 默认的灰底）；
 * - API 26–28 的导航栏遮罩跟随 App 持久化主题（不是系统日夜）；
 * - 主界面状态栏始终压在顶部插画上，使用白色状态栏图标；导航栏图标跟随主题。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkEdgeToEdgeLegacyThemeTest {

    @get:Rule(order = 0)
    val setup = object : ExternalResource() {
        override fun before() {
            val ctx = RuntimeEnvironment.getApplication()
            AppPrefs.setPrivacyAccepted(ctx)
            AppPrefs.setThemeMode(ctx, ThemeMode.DARK)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `Android 8_1 深色主题下状态栏透明且导航栏用深色遮罩配浅色图标`() {
        compose.waitForIdle()
        val window = compose.activity.window
        @Suppress("DEPRECATION")
        assertEquals(Color.TRANSPARENT, window.statusBarColor)
        @Suppress("DEPRECATION")
        assertEquals(0x801B1B1B.toInt(), window.navigationBarColor)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        assertFalse("深色主题状态栏应为浅色图标", controller.isAppearanceLightStatusBars)
        assertFalse("深色主题导航栏应为浅色图标", controller.isAppearanceLightNavigationBars)
    }
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [27], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LightEdgeToEdgeLegacyThemeTest {

    @get:Rule(order = 0)
    val setup = object : ExternalResource() {
        override fun before() {
            val ctx = RuntimeEnvironment.getApplication()
            AppPrefs.setPrivacyAccepted(ctx)
            AppPrefs.setThemeMode(ctx, ThemeMode.LIGHT)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `Android 8_1 浅色主题下状态栏透明且导航栏用浅色遮罩配深色图标`() {
        compose.waitForIdle()
        val window = compose.activity.window
        @Suppress("DEPRECATION")
        assertEquals(Color.TRANSPARENT, window.statusBarColor)
        @Suppress("DEPRECATION")
        assertEquals(0xE6FFFFFF.toInt(), window.navigationBarColor)
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        assertFalse("主界面状态栏应使用白色图标", controller.isAppearanceLightStatusBars)
        assertTrue("浅色主题导航栏应为深色图标", controller.isAppearanceLightNavigationBars)
    }
}
