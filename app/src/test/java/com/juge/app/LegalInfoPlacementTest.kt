package com.juge.app

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import com.juge.app.data.AppPrefs
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.library.LibraryTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Rule
import org.junit.Test
import org.junit.rules.ExternalResource
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 协议、许可与备案入口的摆放位置（2026-12 用户要求）。
 *
 * - 用户协议 / 隐私政策 / 字体许可：只保留在「我的 → 关于」；
 * - 备案号：只放在「我的」页底部；
 * - 「跃然纸上」「个性定制」不再出现这些内容（首次启动的隐私弹窗除外）。
 */

/** 文库页：独立组合 LibraryTabContent，避免其他页签的节点混进断言 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryWithoutLegalFooterTest {

    @get:Rule
    val compose = createComposeRule()

    private val category = Category(id = 1L, name = "诗歌")

    private val reminders = (1..12).map { index ->
        Reminder(
            id = index.toLong(),
            content = "第 ${index} 句金句，用来把列表撑到超过一屏，验证底部不再出现协议页脚。",
            categoryId = category.id,
        )
    }

    @Test
    fun `滚到底不再出现协议与备案`() {
        compose.setContent {
            MyApplicationTheme {
                LibraryTabContent(
                    categories = listOf(category),
                    reminders = reminders,
                    isLoaded = true,
                    selectedCategory = null,
                    editingReminder = null,
                    onEditReminderRequest = {},
                    onCategorySelect = {},
                    onAddCategory = { error("unused") },
                    onDeleteCategory = {},
                    onRenameCategory = { _, _ -> },
                    onReorderReminders = {},
                    onReorderCategories = {},
                    onAddReminder = { _, _ -> },
                    onEditReminderSave = { _, _, _ -> },
                    onDeleteReminder = {},
                    onMoveRemindersToCategory = { _, _ -> },
                    onDeleteReminders = {},
                    onReminderClick = {},
                    onOpenDoc = {},
                )
            }
        }
        compose.waitForIdle()

        // 纵向金句列表（页面上还有一条横向分类筛选条）
        val list = compose.onNode(
            hasScrollToIndexAction() and
                SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
        )
        list.performScrollToIndex(11)
        compose.waitForIdle()
        repeat(6) {
            list.performTouchInput { swipeUp() }
            compose.waitForIdle()
        }

        compose.onAllNodesWithText("《用户协议》").assertCountEquals(0)
        compose.onAllNodesWithText("《隐私政策》").assertCountEquals(0)
        compose.onAllNodesWithText("《字体许可》").assertCountEquals(0)
        compose.onAllNodesWithText("赣ICP备2026021624号-2A").assertCountEquals(0)
    }
}

/** 「我的」页：走真实 MainActivity，验证备案号在页面底部可见 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MineIcpNumberTest {

    @get:Rule(order = 0)
    val acceptPrivacy = object : ExternalResource() {
        override fun before() {
            AppPrefs.setPrivacyAccepted(RuntimeEnvironment.getApplication())
        }
    }

    @get:Rule(order = 1)
    val compose = createAndroidComposeRule<MainActivity>()

    @Test
    fun `我的页底部展示备案号`() {
        compose.onNodeWithText("我的").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("赣ICP备2026021624号-2A")
            .performScrollTo()
            .assertIsDisplayed()
    }
}
