package com.juge.app

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.library.LibraryTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 拖拽排序提交新顺序时，列表的纵向锚点必须保持不动。
 *
 * 回归背景（2026-12 用户反馈）：在「跃然纸上」拖动金句上下排序，松手后整页都会
 * 自动下滑，排到最上面的卡片被顶出屏幕。原因是 LazyColumn 提交换序那一帧按
 * 「原首个可见项的 key」重锚滚动位置——被拖项越过它之后 index 变大，Lazy 为了让
 * 这个 key 仍停在顶部，就把整组内容往上推了一格，视觉上就是页面自己下滑。
 *
 * 这里用长列表压住「首个可见项一定会变」的条件：先把列表滚到非零偏移，
 * 再长按最后一张可见卡片往上拖，松手后断言滚动偏移没有变化。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryReorderAnchorTest {

    @get:Rule
    val compose = createComposeRule()

    private val category = Category(id = 1L, name = "诗歌")

    // 卡片是单行短句，一屏能放下十几张；要滚出「首项不是第 0 项」的局面需要足够长
    private val reminders = (1..40).map { index ->
        Reminder(
            id = index.toLong(),
            content = "第 $index 句：用来把列表撑到超过一屏，验证拖拽排序后的滚动锚点。",
            categoryId = category.id,
        )
    }

    private fun libraryList() = compose.onNode(
        hasScrollToIndexAction() and
            SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange)
    )

    @Test
    fun `把首张可见卡片下拖排序后列表滚动偏移不变`() {
        var order by mutableStateOf(reminders.map { it.id })
        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    LibraryTabContent(
                        categories = listOf(category),
                        reminders = order.map { id -> reminders.first { it.id == id } },
                        isLoaded = true,
                        selectedCategory = null,
                        editingReminder = null,
                        onEditReminderRequest = {},
                        onCategorySelect = {},
                        onAddCategory = { error("unused") },
                        onDeleteCategory = {},
                        onRenameCategory = { _, _ -> },
                        onReorderReminders = { ordered ->
                            order = ordered
                        },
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
        compose.waitForIdle()

        // 先让列表离开顶部：此时首个可见项的 index 不再是 0，
        // 它被拖到下一格后「按 key 重锚」才会产生可观测的滚动位移
        libraryList().performScrollToIndex(10)
        compose.waitForIdle()
        val scrollBefore = scrollOffset()
        assertTrue("测试前提：列表必须先离开顶部（当前滚动量 $scrollBefore）", scrollBefore > 0f)

        val firstVisibleIndex = 10
        val draggedId = order[firstVisibleIndex]

        // 长按首张可见卡片，向下拖过下一张卡片的中心后松手
        val draggedCard = compose.onNodeWithText(reminders[firstVisibleIndex].content)
        // 拖动距离按卡片实际高度算：行高随间距调整后会变，写死 200dp 可能一次跨两格
        val cardHeightPx = draggedCard.fetchSemanticsNode().size.height.toFloat()
        draggedCard.performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(Offset(0f, cardHeightPx * 1.25f))
            up()
        }
        compose.waitForIdle()

        assertEquals(
            "测试前提：拖拽应真正交换一次顺序",
            firstVisibleIndex + 1,
            order.indexOf(draggedId),
        )
        val scrollAfter = scrollOffset()
        assertEquals(
            "拖拽排序提交新顺序时不应改变列表滚动位置（拖拽前 $scrollBefore，拖拽后 $scrollAfter）",
            scrollBefore,
            scrollAfter,
        )
    }

    @Test
    fun `把视口内第二张卡片上拖到顶部后列表滚动偏移不变`() {
        var order by mutableStateOf(reminders.map { it.id })
        compose.setContent {
            MyApplicationTheme {
                Box(modifier = Modifier.fillMaxSize()) {
                    LibraryTabContent(
                        categories = listOf(category),
                        reminders = order.map { id -> reminders.first { it.id == id } },
                        isLoaded = true,
                        selectedCategory = null,
                        editingReminder = null,
                        onEditReminderRequest = {},
                        onCategorySelect = {},
                        onAddCategory = { error("unused") },
                        onDeleteCategory = {},
                        onRenameCategory = { _, _ -> },
                        onReorderReminders = { ordered -> order = ordered },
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
        compose.waitForIdle()

        libraryList().performScrollToIndex(10)
        compose.waitForIdle()
        val scrollBefore = scrollOffset()
        assertTrue("测试前提：列表必须先离开顶部（当前滚动量 $scrollBefore）", scrollBefore > 0f)

        // 第二张可见卡片上拖一格：被拖项跨过视口顶缘，正是会触发「顶掉首张」的方向
        val draggedIndex = 11
        val draggedId = order[draggedIndex]
        val draggedCard = compose.onNodeWithText(reminders[draggedIndex].content)
        val cardHeightPx = draggedCard.fetchSemanticsNode().size.height.toFloat()
        draggedCard.performTouchInput {
            down(center)
            advanceEventTime(700)
            moveBy(Offset(0f, -cardHeightPx * 1.25f))
            up()
        }
        compose.waitForIdle()

        assertEquals(
            "测试前提：拖拽应真正交换一次顺序",
            draggedIndex - 1,
            order.indexOf(draggedId),
        )
        val scrollAfter = scrollOffset()
        assertEquals(
            "上拖排序同样不应改变列表滚动位置（拖拽前 $scrollBefore，拖拽后 $scrollAfter）",
            scrollBefore,
            scrollAfter,
        )
    }

    /** 纵向列表当前的滚动量（语义树里的 dp 值），用来比较拖拽前后是否被重锚 */
    private fun scrollOffset(): Float =
        libraryList()
            .fetchSemanticsNode()
            .config[SemanticsProperties.VerticalScrollAxisRange]
            .value()
}
