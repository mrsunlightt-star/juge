package com.juge.app

import android.content.Context
import com.juge.app.data.AppFontSize
import com.juge.app.data.AppPrefs
import com.juge.app.data.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * 主题偏好从两态升到三态时的兼容行为。
 *
 * 重点是升级路径：老用户只存过 `ui_theme_dark=false`，不能因为新增「系统」档
 * 就在深色设备上突然变黑；反之存过 true 的用户也必须继续停在深色。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ThemeModePrefsTest {

    private val context: Context get() = RuntimeEnvironment.getApplication()

    @Before
    fun resetPrefs() {
        AppPrefs.user(context).edit().clear().commit()
    }

    @Test
    fun `全新安装默认浅色而不是跟随系统`() {
        assertEquals(ThemeMode.LIGHT, AppPrefs.themeMode(context))
        assertFalse(AppPrefs.isDarkTheme(context))
    }

    @Test
    fun `旧版开关 false 迁移为浅色`() {
        AppPrefs.user(context).edit().putBoolean("ui_theme_dark", false).commit()

        assertEquals(ThemeMode.LIGHT, AppPrefs.themeMode(context))
        assertFalse(AppPrefs.isDarkTheme(context))
    }

    @Test
    fun `旧版开关 true 迁移为深色`() {
        AppPrefs.user(context).edit().putBoolean("ui_theme_dark", true).commit()

        assertEquals(ThemeMode.DARK, AppPrefs.themeMode(context))
        assertTrue(AppPrefs.isDarkTheme(context))
    }

    @Test
    fun `选择新档位后写入字符串并清掉旧布尔键`() {
        AppPrefs.user(context).edit().putBoolean("ui_theme_dark", true).commit()

        AppPrefs.setThemeMode(context, ThemeMode.SYSTEM)

        assertEquals(ThemeMode.SYSTEM, AppPrefs.themeMode(context))
        val prefs = AppPrefs.user(context)
        assertEquals("system", prefs.getString("ui_theme_mode", null))
        assertFalse("旧键留着会让下次读回 true→深色", prefs.contains("ui_theme_dark"))
    }

    @Test
    fun `系统档读取当前 uiMode 的日夜`() {
        AppPrefs.setThemeMode(context, ThemeMode.SYSTEM)

        // @Config 默认是日间；同一份偏好只改资源限定符，结果应跟着系统走
        assertFalse(AppPrefs.isDarkTheme(context))
    }

    @Test
    fun `字号默认标准并可按三档读写`() {
        assertEquals(AppFontSize.STANDARD, AppPrefs.fontSize(context))
        assertEquals(0.9f, AppPrefs.fontSizeScale(AppFontSize.SMALL))
        assertEquals(1f, AppPrefs.fontSizeScale(AppFontSize.STANDARD))
        assertEquals(1.15f, AppPrefs.fontSizeScale(AppFontSize.LARGE))

        AppPrefs.setFontSize(context, AppFontSize.LARGE)
        assertEquals(AppFontSize.LARGE, AppPrefs.fontSize(context))
        assertEquals("large", AppPrefs.user(context).getString("ui_font_size", null))
    }
}
