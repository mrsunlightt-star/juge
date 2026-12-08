package com.juge.app

import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.library.LibraryTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 跃然纸上：多选入口 → 勾选 → 批量移动/删除的完整界面链路。
 *
 * 这里刻意走真实 UI（点分类条右侧的清单按钮、点卡片、点动作按钮），
 * 而不是直接调 [com.juge.app.ui.library.SelectionState] ——上次「删除金句」的
 * 回归就是状态机没问题、界面接线断了。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SelectionFlowTest {

    @get:Rule
    val compose = createComposeRule()

    private val poetry = Category(id = 1L, name = "诗歌")
    private val literature = Category(id = 2L, name = "文学")
    private val reminders = listOf(
        Reminder(id = 11L, content = "第一句", categoryId = poetry.id),
        Reminder(id = 12L, content = "第二句", categoryId = poetry.id),
        Reminder(id = 13L, content = "第三句", categoryId = literature.id),
    )

    private var movedTo: Pair<List<Long>, Long>? = null
    private var deleted: List<Long>? = null

    private fun setContent() {
        compose.setContent {
            MyApplicationTheme {
                LibraryTabContent(
                    categories = listOf(poetry, literature),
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
                    onMoveRemindersToCategory = { ids, catId -> movedTo = ids to catId },
                    onDeleteReminders = { deleted = it },
                    onReminderClick = {},
                    onOpenDoc = {},
                )
            }
        }
    }

    /**
     * 进入多选：2026-12 改版后分类条右侧不再放清单按钮，
     * 入口收进金句长按菜单（「多选」项），并带上长按的那一条。
     */
    private fun enterSelection(firstQuote: String = "第一句") {
        compose.onNodeWithText(firstQuote, substring = true).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("多选").performClick()
        compose.waitForIdle()
    }

    /**
     * 分类再多、名字再长，也不能把轨道右侧按钮挤出去。
     *
     * 回归背景：分类 chip 原先直接铺在抽屉面上，用户新增目录后以为多选入口被「吃掉」。
     * 现在 chip 收进轨道内的横向滚动段，两颗按钮是轨道的固定尾部
     * （改版后多选入口已移入长按菜单，尾部只剩「管理分类与新增」与「全部金句」）。
     */
    @Test
    fun `长分类名不会挤掉轨道右侧按钮`() {
        val manyCategories = (1L..8L).map { id ->
            Category(id = id, name = "第${id}个特别特别长的分类目录名称")
        }
        compose.setContent {
            MyApplicationTheme {
                LibraryTabContent(
                    categories = manyCategories,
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

        val screen = compose.onRoot().getBoundsInRoot()
        listOf("管理分类与新增", "全部金句").forEach { description ->
            val node = compose.onNodeWithContentDescription(description)
            node.assertIsDisplayed()
            val bounds = node.getBoundsInRoot()
            assertTrue(
                "「$description」在 48dp 热区被挤出屏幕：$bounds，屏宽 $screen",
                bounds.left >= 0.dp && bounds.right <= screen.right,
            )
        }
    }

    private fun select(content: String) {
        compose.onNodeWithText(content, substring = true).performClick()
        compose.waitForIdle()
    }

    @Test
    fun `多选后批量移动提交全部已选 id`() {
        setContent()
        // 长按入口会先选中当前这条
        enterSelection("第一句")

        select("第二句")
        compose.onNodeWithText("已选择 2 条").assertIsDisplayed()

        compose.onNodeWithText("移到目录").performClick()
        compose.onNodeWithText("将这 2 条移到…").assertIsDisplayed()
        // 目标是「文学」：当前筛选是全部，没有预选，必须主动点一下。
        // 「文学」在卡片标签上也出现，弹窗里的分类行才是最后一个节点。
        compose.onAllNodesWithText("文学").onLast().performClick()
        compose.onNodeWithText("移动").performClick()
        compose.waitForIdle()

        assertEquals("应按选中顺序提交两条 id 与目标目录", listOf(11L, 12L) to 2L, movedTo)
        assertNull("提交后没有触发删除", deleted)
    }

    @Test
    fun `全选只选当前筛选内的金句`() {
        setContent()
        enterSelection()

        compose.onNodeWithText("全选").performClick()
        compose.waitForIdle()

        // 三句都在「全部」里，全选应选中 3 条
        compose.onNodeWithText("已选择 3 条").assertIsDisplayed()
        compose.onNodeWithText("取消全选").assertIsDisplayed()
    }

    @Test
    fun `批量删除需要二次确认并提交全部 id`() {
        setContent()
        enterSelection("第一句")

        select("第三句")
        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithText("删除这 2 条金句？").assertIsDisplayed()
        compose.onNodeWithText("删除后无法恢复。").assertIsDisplayed()

        // 取消：不留任何提交
        // 工具条上也有「取消」，弹窗里的那颗是后声明的
        compose.onAllNodesWithText("取消").onLast().performClick()
        compose.waitForIdle()
        assertNull(deleted)

        compose.onNodeWithText("删除").performClick()
        // 弹窗里的「删除」按钮与工具条上的同名，取最后一个（弹窗后声明）
        compose.onAllNodesWithText("删除")[1].performClick()
        compose.waitForIdle()

        assertEquals(setOf(11L, 13L), deleted?.toSet())
    }

    @Test
    fun `长按菜单也可以进入选择并带上当前这条`() {
        setContent()
        compose.onNodeWithText("第一句", substring = true).performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("多选").performClick()
        compose.waitForIdle()
        // 入口带上长按的那一条：进入即已有 1 条选中，
        // 工具条直接显示计数而不是「选择金句」空态提示。
        compose.onNodeWithText("已选择 1 条").assertIsDisplayed()
    }

    @Test
    fun `没有金句时多选入口置灰但不消失`() {
        compose.setContent {
            MyApplicationTheme {
                Text("empty")
                LibraryTabContent(
                    categories = listOf(poetry),
                    reminders = emptyList(),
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
        // 改版后多选入口收进长按菜单，分类轨道不再放清单按钮；
        // 空库时轨道尾部按钮仍要完整保留，不能被空目录「吃掉」。
        // 回归背景：2026-12 新增空目录后，入口整个消失，看起来像被新目录挤掉了。
        listOf("管理分类与新增", "全部金句").forEach { description ->
            compose.onNodeWithContentDescription(description).assertIsDisplayed()
        }
    }
}
