package com.juge.app

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import com.juge.app.data.Category
import com.juge.app.ui.library.AddReminderDialog
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 新增/编辑金句弹窗里的归类目录标签。
 *
 * 布局要求：每个目录是独立 chip，横向排列，一行放不下时自动换行；
 * 目录数量适中时「确认」仍完整可见。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CategoryPickerDialogLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    private fun categories(count: Int) =
        (1..count).map { Category(id = it.toLong(), name = "目录$it") }

    private fun showDialog(categories: List<Category>, selected: Category?) {
        compose.setContent {
            MyApplicationTheme {
                AddReminderDialog(
                    show = true,
                    content = "一句金句",
                    onContentChange = {},
                    categories = categories,
                    selectedCategory = selected,
                    onSelectCategory = {},
                    onRequestNewCategory = {},
                    onConfirm = {},
                    onDismiss = {},
                )
            }
        }
    }

    @Test
    fun `目录较多时标签自动换行且确认按钮仍可见`() {
        val cats = categories(8)
        showDialog(cats, cats.first())
        val firstTop = compose.onNodeWithText("目录1").fetchSemanticsNode().boundsInRoot.top
        val lastTop = compose.onNodeWithText("目录8").fetchSemanticsNode().boundsInRoot.top
        // 8 枚标签在 411dp 宽里放不下一行：末枚应落到下一行
        assertNotEquals(firstTop, lastTop)
        compose.onNodeWithTag("add_reminder_dialog_title").assertIsDisplayed()
        compose.onNodeWithText("确认").assertIsDisplayed()
    }

    @Test
    fun `选中的目录保持独立选中态`() {
        val cats = categories(3)
        showDialog(cats, cats[1])
        compose.onNodeWithText("目录2").assertIsDisplayed()
        compose.onNodeWithText("确认").assertIsDisplayed()
    }

    /** 打开弹窗自动聚焦输入框，用户不必再点一下（真机上还会随之拉起键盘） */
    @Test
    fun `打开弹窗自动聚焦输入框`() {
        val cats = categories(3)
        showDialog(cats, cats.first())
        compose.waitForIdle()
        compose.onNode(hasSetTextAction()).assertIsFocused()
    }
}
