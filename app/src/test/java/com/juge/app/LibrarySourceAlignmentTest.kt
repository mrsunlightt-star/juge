package com.juge.app

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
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
 * 跃然纸上列表里「出处」的显示位置（用户 2026-12-26 定案）：
 * 出处在文本栏内一律贴右端，不再贴左端；其余样式（独立一行、caption 档、破折号前缀）不变。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibrarySourceAlignmentTest {

    @get:Rule
    val compose = createComposeRule()

    private val poetry = Category(id = 1L, name = "诗歌")
    private val reminders = listOf(
        Reminder(
            id = 11L,
            content = "短句",
            categoryId = poetry.id,
            source = "余秀华",
        ),
    )

    private fun setContent() {
        compose.setContent {
            MyApplicationTheme {
                LibraryTabContent(
                    categories = listOf(poetry),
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
    fun `出处铺满文本栏并贴右对齐`() {
        setContent()

        val source = compose.onNodeWithText("—— 余秀华", useUnmergedTree = true)
        val rootRight = compose.onRoot().getBoundsInRoot().right.value
        val bounds = source.getBoundsInRoot()
        // 文本栏左右各扣掉页面边距 20dp + 条目内边距 2dp：出处节点应与文本栏同宽。
        assertEquals(22f, bounds.left.value, 1f)
        assertEquals(rootRight - 22f, bounds.right.value, 1f)

        // 短出处也要落在右端：右端贴齐布局宽，左侧留白 > 0（而不是贴左）。
        val layouts = mutableListOf<TextLayoutResult>()
        source.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { getLayout ->
            getLayout(layouts)
        }
        val layout = layouts.single()
        val line = layout.lineCount - 1
        assertEquals(layout.size.width.toFloat(), layout.getLineRight(line), 1f)
        assertTrue("短出处不应贴在左端", layout.getLineLeft(line) > 0f)
    }
}
