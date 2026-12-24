package com.juge.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.juge.app.data.AppPrefs
import com.juge.app.data.DbHelper
import com.juge.app.ui.adjust.AdjustSaveBar
import com.juge.app.ui.adjust.SaveBarMode
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.After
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
 * Robolectric 同一 sandbox 内多个测试类共用静态单例：`DbHelper.instance` 与
 * `MainActivity._dbHelper` 可能来自前面的测试（不同的 Application / 数据库文件），
 * 导致「播种写进一个库、Activity 读另一个库」。两者一起清掉，下一次 getInstance /
 * onCreate 会按当前测试的 Application 重新建库并写入种子数据。
 */
private fun resetSharedDbSingleton() {
    val dbInstance = DbHelper::class.java.getDeclaredField("instance").apply { isAccessible = true }
    (dbInstance.get(null) as? DbHelper)?.close()
    dbInstance.set(null, null)
    MainActivity::class.java.getDeclaredField("_dbHelper")
        .apply { isAccessible = true }
        .set(null, null)
}

/**
 * 不同屏幕条件与系统字体缩放下的主界面适配回归。
 *
 * 2026-12 UI 审查指出：现有 UI 基线全部固定在 `w411dp-h891dp-xxhdpi`、100% 字体，
 * 没有覆盖系统大字体、小屏、横屏与长文本——「截图看起来好」不等于所有条件都成立。
 * 每个用例都真正启动 [MainActivity]，断言三个页签与各页首屏关键操作可见且落在窗口内：
 * - 系统字体 130% / 200%（Android 14+ 支持最高 200% 非线性缩放）；
 * - 360dp 小屏（及小屏叠加 200% 字体的最坏组合）；
 * - 横屏（曾出现「只剩插画与半截页签、列表整块不渲染」的真机回归）；
 * - 小屏 + 较大字体下的长分类名 / 长金句（由 [UiAdaptationLongTextTest] 单独播种数据）；
 * - 保存条按钮在 200% 字体下完整显示（由 [LargeFontSaveBarTest] 直接锁组件）。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiAdaptationTest {

    @get:Rule(order = 0)
    val acceptPrivacy = object : ExternalResource() {
        override fun before() {
            val ctx = RuntimeEnvironment.getApplication()
            AppPrefs.setPrivacyAccepted(ctx)
            resetSharedDbSingleton()
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    private fun tab(label: String) = compose.onNode(
        hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Tab)
    )

    private fun radio(label: String) = compose.onNode(
        hasText(label) and SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.RadioButton)
    )

    private fun assertWithinWindow(node: SemanticsNodeInteraction, label: String) {
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "$label 超出窗口：$bounds，窗口 $root",
            bounds.left >= root.left &&
                bounds.top >= root.top &&
                bounds.right <= root.right &&
                bounds.bottom <= root.bottom
        )
    }

    /**
     * 金句库在 Dispatchers.IO 上读库、再切回主线程写状态；Robolectric 下要反复
     * waitForIdle + 让出线程才能等到结果（与 UiSnapshot.settle 同一套等待方式）。
     */
    private fun waitForText(text: String) {
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            compose.waitForIdle()
            val found = compose.onAllNodesWithText(text, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
            if (found) return
            Thread.sleep(50)
        }
        error("等待超时：文本「$text」始终未出现")
    }

    /** 三页签都可见且在窗口内；每一页首屏的关键入口可见、可点、不越界 */
    private fun assertMainScreensUsable() {
        compose.waitForIdle()
        waitForText("life is hard")

        // 「跃然纸上」：三段页签、分类条右端「全部金句」、底部「录入新句」、种子金句
        listOf("跃然纸上", "个性定制", "我的").forEach { label ->
            tab(label).assertIsDisplayed()
            assertWithinWindow(tab(label), "页签「$label」")
        }
        compose.onNodeWithContentDescription("全部金句").assertIsDisplayed()
        assertWithinWindow(compose.onNodeWithContentDescription("全部金句"), "「全部金句」")
        compose.onNodeWithText("录入新句").assertIsDisplayed()
        assertWithinWindow(compose.onNodeWithText("录入新句"), "「录入新句」")
        compose.onNodeWithText("life is hard", substring = true).assertIsDisplayed()

        // 「个性定制」：教程卡（首屏第一条入口）
        compose.onNodeWithText("个性定制").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("桌面组件添加教程").assertIsDisplayed()

        // 「我的」：主题与字体大小三档（可滚动到）
        compose.onNodeWithText("我的").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("主题").performScrollTo().assertIsDisplayed()
        radio("浅色").performScrollTo().assertIsDisplayed().assertIsSelected()
        assertWithinWindow(radio("浅色"), "主题选择器「浅色」")
        compose.onNodeWithText("字体大小").performScrollTo().assertIsDisplayed()
        radio("标准").performScrollTo().assertIsDisplayed().assertIsSelected()
    }

    @Test
    @Config(fontScale = 1.3f)
    fun `系统字体放大 1点3倍时三页签与首屏关键控件可用`() {
        assertMainScreensUsable()
    }

    @Test
    @Config(fontScale = 2.0f)
    fun `系统字体放大 2 倍时三页签与首屏关键控件可用`() {
        assertMainScreensUsable()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi")
    fun `小屏 360dp 时三页签与首屏关键控件可用`() {
        assertMainScreensUsable()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 2.0f)
    fun `小屏叠加 2 倍系统字体时三页签与首屏关键控件可用`() {
        assertMainScreensUsable()
    }

    @Test
    @Config(qualifiers = "w891dp-h411dp-xxhdpi")
    fun `横屏时三页签内容不被压扁`() {
        assertMainScreensUsable()
    }
}

/**
 * 小屏 + 较大字体下的长文本：长分类名与长金句都要正常换行，不能挤掉分类条右端
 * 「全部金句」或底部「录入新句」。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", fontScale = 1.3f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UiAdaptationLongTextTest {

    private val longCategory = "一个特别特别长的分类目录名称用来检查窄屏上的截断与布局是否越界"
    private val longQuote =
        "这是一句非常非常长的金句，用来检查窄屏大字号下正文的换行与省略是否正常，" +
            "不应该出现裁切、重叠或把旁边的控件挤出屏幕的情况。".repeat(4)
    private var seededCategoryId = -1L
    private var seededReminderId = -1L

    @get:Rule(order = 0)
    val seed = object : ExternalResource() {
        override fun before() {
            val ctx = RuntimeEnvironment.getApplication()
            AppPrefs.setPrivacyAccepted(ctx)
            // 清掉可能来自其他测试类的数据库单例缓存，保证播种与随后启动的
            // MainActivity 读的是同一个库。
            resetSharedDbSingleton()
            val db = DbHelper.getInstance(ctx)
            seededCategoryId = db.insertCategory(longCategory)
            seededReminderId = db.insertReminder(longQuote, seededCategoryId)
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    /**
     * Robolectric 同一个 sandbox 内多个测试类会共用同一个 DB 单例与数据文件；
     * 不清理的话长金句会排在最前，把别的测试依赖的种子金句挤出视口。
     */
    @After
    fun removeSeededData() {
        val db = DbHelper.getInstance(RuntimeEnvironment.getApplication())
        if (seededReminderId != -1L) db.deleteReminder(seededReminderId)
        if (seededCategoryId != -1L) db.deleteCategory(seededCategoryId)
    }

    private fun assertWithinWindow(node: SemanticsNodeInteraction, label: String) {
        val bounds = node.fetchSemanticsNode().boundsInRoot
        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        assertTrue(
            "$label 超出窗口：$bounds，窗口 $root",
            bounds.left >= root.left &&
                bounds.top >= root.top &&
                bounds.right <= root.right &&
                bounds.bottom <= root.bottom
        )
    }

    @Test
    fun `小屏大字体下长分类名与长金句不挤掉关键控件`() {
        compose.waitForIdle()
        // 同 UiAdaptationTest：金句库异步读库，反复 waitForIdle + 让出线程等种子条目出现。
        // 不能等分类名——分类条里的同名 chip 会先出现（在横向滚动区末尾，屏幕外不可见）。
        var appeared = false
        val deadline = System.currentTimeMillis() + 5_000
        while (System.currentTimeMillis() < deadline) {
            compose.waitForIdle()
            val found = compose.onAllNodesWithText(longQuote, substring = true)
                .fetchSemanticsNodes().isNotEmpty()
            if (found) {
                appeared = true
                break
            }
            Thread.sleep(50)
        }
        assertTrue("等待长金句条目出现超时", appeared)

        // 列表条目的合并语义同时包含分类标题与正文：长分类名和长金句都要随条目显示出来
        val quoteItem = compose.onNodeWithText(longQuote, substring = true)
        quoteItem.assertIsDisplayed()
        val texts = quoteItem.fetchSemanticsNode().config[SemanticsProperties.Text].map { it.text }
        assertTrue(
            "长分类名应随条目一起显示：$texts",
            texts.any { it.contains(longCategory) }
        )

        val openAll = compose.onNodeWithContentDescription("全部金句")
        openAll.assertIsDisplayed()
        assertWithinWindow(openAll, "「全部金句」")

        val addQuote = compose.onNodeWithText("录入新句")
        addQuote.assertIsDisplayed()
        assertWithinWindow(addQuote, "「录入新句」")
    }
}

/**
 * 保存条在 200% 系统字体下：按钮文案与状态文案完整显示、不越出窗口。
 *
 * 回归背景：按钮曾写死 132dp 宽，1.5x 字体下「保存并应用」就被折成两行；现在宽度随字号增长。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi", fontScale = 2.0f)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LargeFontSaveBarTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `2 倍系统字体下保存条按钮与状态文案完整可见且不越界`() {
        compose.setContent {
            MyApplicationTheme {
                Box(Modifier.fillMaxSize()) {
                    AdjustSaveBar(
                        unsavedChanges = 1,
                        mode = SaveBarMode.PREVIEW_PRO,
                        onSave = {},
                    )
                }
            }
        }
        compose.waitForIdle()

        val root = compose.onRoot().fetchSemanticsNode().boundsInRoot
        listOf("保存并应用", "预览中，保存后生效").forEach { text ->
            val node = compose.onNodeWithText(text)
            node.assertIsDisplayed()
            val bounds = node.fetchSemanticsNode().boundsInRoot
            assertTrue(
                "「$text」超出窗口：$bounds，窗口 $root",
                bounds.left >= root.left &&
                    bounds.top >= root.top &&
                    bounds.right <= root.right &&
                    bounds.bottom <= root.bottom
            )
        }
    }
}
