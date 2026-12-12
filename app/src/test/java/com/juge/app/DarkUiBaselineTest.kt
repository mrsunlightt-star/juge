package com.juge.app

import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.data.AppPrefs
import com.juge.app.data.ThemeMode
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 夜间视觉基线。
 *
 * 夜间有 37 个令牌、每个都要经过 [com.juge.app.ui.theme.AppPalette.Dark] 插值，
 * 而此前**只有浅色的 5 个场景有基线**——夜间色阶走样、某块底变成蓝紫、
 * 文字掉到读不出来的灰度，没有任何自动化能发现。
 *
 * 这里补三个最常看的场景：「跃然纸上」「个性定制」「我的」。
 * 语义摘要 + 像素指纹与浅色基线同一套机制（删基线重跑需人工确认
 * `build/ui-shots/dark-*.png`）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DarkUiBaselineTest {

    /** 隐私弹窗会挡住整个界面；这里要的是主界面本身。同时把主题锁成深色 */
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
    fun `夜间各页签 与基线一致`() {
        val scenes = LinkedHashMap<String, UiBaseline.Scene>()

        scenes["dark-library"] = snapshot("dark-library")

        compose.onNodeWithText("个性定制").performClick()
        scenes["dark-adjust"] = snapshot("dark-adjust")

        compose.onNodeWithText("我的").performClick()
        scenes["dark-mine"] = snapshot("dark-mine")

        UiBaseline("dark", "DarkUiBaselineTest").verify(scenes)
    }

    private fun snapshot(scene: String): UiBaseline.Scene {
        compose.waitForIdle()
        return UiSnapshot.capture(scene, compose.activity, compose)
    }
}
