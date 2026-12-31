package com.juge.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.library.AllQuotesScreen
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 「全部金句」页新增的整理能力：收藏筛选、排序与多选。
 *
 * 这三条正是鸿蒙版 ad747b0 带过来的核心变化；这里只钉行为，不锁像素。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class AllQuotesScreenTest {

    @get:Rule
    val compose = createComposeRule()

    private val poetry = Category(id = 1L, name = "诗歌", sortOrder = 0)
    private val prose = Category(id = 2L, name = "文学", sortOrder = 1)
    private val first = Reminder(
        id = 11L,
        content = "第一句",
        categoryId = poetry.id,
        createdAt = 100L,
        sortOrder = 0,
    )
    private val second = Reminder(
        id = 12L,
        content = "第二句",
        categoryId = prose.id,
        createdAt = 300L,
        sortOrder = 1,
    )
    private val third = Reminder(
        id = 13L,
        content = "第三句",
        categoryId = poetry.id,
        createdAt = 200L,
        sortOrder = 2,
    )

    private fun setScreen(
        items: () -> List<Reminder> = { listOf(first, second, third) },
        isLoaded: () -> Boolean = { true },
        onToggleFavorite: (Reminder) -> Unit = {},
        onAdd: () -> Unit = {},
    ) {
        compose.setContent {
            MyApplicationTheme {
                AllQuotesScreen(
                    reminders = items(),
                    categories = listOf(poetry, prose),
                    isLoaded = isLoaded(),
                    onPick = {},
                    onAddReminder = onAdd,
                    onToggleFavorite = onToggleFavorite,
                    onRenameCategory = {},
                    onDeleteCategory = {},
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun `条目菜单可收藏并只看收藏`() {
        var items by mutableStateOf(listOf(first, second, third))
        setScreen(
            items = { items },
            onToggleFavorite = { target ->
                items = items.map {
                    if (it.id == target.id) it.copy(isFavorite = !it.isFavorite) else it
                }
            },
        )

        compose.onNodeWithText("第一句").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("收藏").performClick()
        compose.onNodeWithText("★ 收藏 1").assertIsDisplayed()

        compose.onNodeWithText("★ 收藏 1").performClick()
        compose.onNodeWithText("第一句").assertIsDisplayed()
        compose.onNodeWithText("第二句").assertDoesNotExist()
        compose.onNodeWithText("第三句").assertDoesNotExist()
    }

    @Test
    fun `排序菜单切换为按添加时间`() {
        setScreen()

        compose.onNodeWithText("排序：当前顺序").performClick()
        compose.onNodeWithText("按添加时间").performClick()
        compose.onNodeWithText("排序：按添加时间").assertIsDisplayed()

        // 最近添加的「第二句」应排在最前
        val secondTop = compose.onNodeWithText("第二句").fetchSemanticsNode().boundsInRoot.top
        val firstTop = compose.onNodeWithText("第一句").fetchSemanticsNode().boundsInRoot.top
        assert(secondTop < firstTop) { "按添加时间应把最新的金句排在最前" }
    }

    @Test
    fun `菜单进入多选后可全选并打开批量删除`() {
        setScreen()

        compose.onNodeWithText("第一句").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("多选").performClick()
        compose.onAllNodesWithText("已选择 1 条").onFirst().assertIsDisplayed()

        compose.onNodeWithText("全选").performClick()
        compose.onAllNodesWithText("已选择 3 条").onFirst().assertIsDisplayed()

        compose.onNodeWithText("删除").performClick()
        compose.onNodeWithText("删除这 3 条金句？").assertIsDisplayed()
    }

    @Test
    fun `右下角加号打开录入`() {
        var adds = 0
        setScreen(onAdd = { adds++ })

        compose.onNodeWithContentDescription("录入新句").performClick()
        assertEquals(1, adds)
    }

    @Test
    fun `收藏筛选开启时点全部会清空筛选恢复全部金句`() {
        val items = listOf(first.copy(isFavorite = true), second, third)
        setScreen(items = { items })

        compose.onNodeWithText("★ 收藏 1").performClick()
        compose.waitForIdle()
        compose.onNodeWithText("第二句").assertDoesNotExist()

        compose.onNodeWithText("全部 3").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("第一句").assertExists()
        compose.onNodeWithText("第二句").assertExists()
        compose.onNodeWithText("第三句").assertExists()
    }

    @Test
    fun `空态查看全部金句同时清空搜索关键字`() {
        val items = listOf(first.copy(isFavorite = true), second, third)
        setScreen(items = { items })

        compose.onNodeWithText("★ 收藏 1").performClick()
        compose.onNode(hasSetTextAction()).performTextReplacement("不存在")
        compose.waitForIdle()
        compose.onNodeWithText("没有匹配的金句").assertExists()

        compose.onNodeWithText("查看全部金句").performClick()
        compose.waitForIdle()

        compose.onNodeWithText("没有匹配的金句").assertDoesNotExist()
        compose.onNodeWithText("第二句").assertExists()
    }

    @Test
    fun `多选行带复选框语义和选中状态`() {
        setScreen()

        compose.onNodeWithText("第一句").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("多选").performClick()
        compose.waitForIdle()

        compose.onNode(hasText("第一句") and isToggleable()).assertIsOn()
        compose.onNode(hasText("第二句") and isToggleable()).assertIsOff().performClick()
        compose.onNode(hasText("第二句") and isToggleable()).assertIsOn()
        compose.onAllNodesWithText("已选择 2 条").onFirst().assertIsDisplayed()
    }

    @Test
    fun `旋转重建首帧列表未加载时不清空已选集合`() {
        val restoration = StateRestorationTester(compose)
        var items by mutableStateOf(listOf(first, second, third))
        var loaded by mutableStateOf(true)
        restoration.setContent {
            MyApplicationTheme {
                AllQuotesScreen(
                    reminders = items,
                    categories = listOf(poetry, prose),
                    isLoaded = loaded,
                    onPick = {},
                    onRenameCategory = {},
                    onDeleteCategory = {},
                    onDismiss = {},
                )
            }
        }
        compose.onNodeWithText("第一句").performTouchInput { longClick() }
        compose.waitForIdle()
        compose.onNodeWithText("多选").performClick()
        compose.waitForIdle()
        compose.onAllNodesWithText("已选择 1 条").onFirst().assertIsDisplayed()

        // 模拟旋转：新组合首帧库列表还没读回来（isLoaded=false、reminders 为空）
        loaded = false
        items = emptyList()
        compose.waitForIdle()
        restoration.emulateSavedInstanceStateRestore()
        compose.waitForIdle()
        compose.onAllNodesWithText("已选择 1 条").onFirst().assertExists()

        // 读库完成，列表回来，选中项仍保留
        items = listOf(first, second, third)
        loaded = true
        compose.waitForIdle()
        compose.onAllNodesWithText("已选择 1 条").onFirst().assertIsDisplayed()
    }
}
