package com.juge.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.unit.dp
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.library.LibraryTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 文库页脚不能被「录入新句」浮动按钮压住。
 *
 * 回归背景（2026-12 用户反馈）：金句一多、列表滚到底时，页脚上移贴住屏幕底沿，
 * 《字体许可》正好落在浮动按钮的横向范围里，被盖住一角。页脚与卡片之间原本有
 * 80dp 缓冲区，但它只解决「页脚不提前出现」，不保证滚到底后页脚停在按钮上方。
 *
 * 这里用长列表滚到底，直接比较两个节点的真实边界：
 * - 浮动按钮的热区在屏幕右下；
 * - 页脚三枚链接与备案号必须整个落在按钮上沿以上。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryFooterClearanceTest {

    @get:Rule
    val compose = createComposeRule()

    private val category = Category(id = 1L, name = "诗歌")

    /** 长列表：保证内容高于一屏，滚到底后页脚才进入视口 */
    private val reminders = (1..12).map { index ->
        Reminder(
            id = index.toLong(),
            content = "第 ${index} 句金句，用来把列表撑到超过一屏，验证滚到底时页脚的落点。",
            categoryId = category.id,
        )
    }

    private fun setContent() {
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
    }

    @Test
    fun `滚到底时字体许可完整落在录入新句按钮上方`() {
        setContent()
        compose.waitForIdle()

        // 滚到真正的最大偏移量：performScrollToIndex 只保证最后一项进入视口，
        // 页脚还会随着剩余滑动继续上移。
        scrollToAbsoluteBottom()

        val license = compose.onNodeWithText("《字体许可》")
            .fetchSemanticsNode()
            .boundsInRoot
        val footer = compose.onNodeWithTag("legal_footer")
            .fetchSemanticsNode()
            .boundsInRoot
        val fab = compose.onAllNodesWithText("录入新句").onLast()
            .fetchSemanticsNode()
            .boundsInRoot
        // 32dp = 按钮 16dp 弥散阴影 + 16dp 呼吸区。页脚底板（含自身 28dp 下内边距）
        // 必须整体停在按钮阴影之外，而不是只让文字行勉强不重叠。
        val minGapPx = with(compose.density) { 32.dp.roundToPx() }
        assertTrue(
            "《字体许可》底边 ${license.bottom} 压到了按钮热区顶部 ${fab.top}",
            license.bottom <= fab.top,
        )
        assertTrue(
            "页脚底板底边 ${footer.bottom} 距离按钮热区顶部 ${fab.top} " +
                "只有 ${fab.top - footer.bottom}px（要求至少 ${minGapPx}px）；" +
                "滚到底时页脚必须整体停在浮动按钮及其阴影上方",
            footer.bottom + minGapPx <= fab.top,
        )
    }

    @Test
    fun `滚到底时备案号也完整可见`() {
        setContent()
        compose.waitForIdle()

        scrollToAbsoluteBottom()

        // 备案号必须完整落在视口内，而不是被列表底边裁掉
        compose.onNodeWithText("赣ICP备2026021624号-2A").assertIsDisplayed()
    }

    /**
     * 纵向金句列表。
     *
     * 页面上还有一条横向分类筛选条，两者都带滚动动作；
     * 按 `VerticalScrollAxisRange` 只挑纵向那个（与 MainUiBaselineTest 同一判据）。
     */
    private fun libraryList() = compose.onNode(
        hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    )

    /**
     * 滑到内容真正的末端。
     *
     * `performScrollToIndex(最后一项)` 只保证该项进入视口，并不等于最大滚动量；
     * 用户实际是持续上滑直到列表停下。这里反复上滑，直到页脚位置不再变化。
     */
    private fun scrollToAbsoluteBottom() {
        val list = libraryList()
        list.performScrollToIndex(14)
        compose.waitForIdle()

        var previousTop = footerTop()
        repeat(8) {
            list.performTouchInput { swipeUp() }
            compose.waitForIdle()
            val currentTop = footerTop()
            if (currentTop == previousTop) return
            previousTop = currentTop
        }
    }

    private fun footerTop(): Float =
        compose.onNodeWithTag("legal_footer").fetchSemanticsNode().boundsInRoot.top
}
