package com.juge.app

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.library.LibraryTabContent
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * 内容不足一屏时，页脚位置必须一次落定，不能在两个位置之间反复跳动。
 *
 * 回归背景（2026-12 用户反馈）：切到「诗歌」「激励」这类只有一两条金句的分类，
 * 协议页脚一直上下闪。根因是「缺口补偿量」由页脚当前位置反推
 * （缺口 = 视口高度 − 页脚 offset），而页脚位置又由补偿量决定：
 * 补偿把页脚推下去 → 下一帧缺口变小 → 补偿缩回 → 页脚弹回来，两帧一个循环。
 *
 * 现在补偿量只由正文底部推出，与页脚位置解耦；这里逐帧采样页脚顶端，
 * 任何一帧的漂移都算失败。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class LibraryFooterStabilityTest {

    @get:Rule
    val compose = createComposeRule()

    private val category = Category(id = 1L, name = "诗歌")

    /** 只有两条：内容远不足一屏，页脚补偿逻辑必然被触发 */
    private val reminders = listOf(
        Reminder(id = 1L, content = "你站在桥上看风景，看风景人在楼上看你。", categoryId = category.id),
        Reminder(id = 2L, content = "明月装饰了你的窗子，你装饰了别人的梦。", categoryId = category.id),
    )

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
    fun `短列表下页脚位置逐帧稳定`() {
        compose.mainClock.autoAdvance = false
        setContent()
        // 先让首帧布局与补偿量计算跑完
        compose.mainClock.advanceTimeBy(2000L)
        compose.waitForIdle()

        // 短列表下补偿量会把页脚整体推到视口外；一旦补偿量开始来回振荡，
        // 页脚就会在「差一点露出来 / 被推出去」之间逐帧闪。
        val visible = (0 until 40).map {
            compose.mainClock.advanceTimeByFrame()
            compose.waitForIdle()
            compose.onAllNodesWithTag("legal_footer").fetchSemanticsNodes().isNotEmpty()
        }
        assertEquals(
            "页脚在 ${visible.size} 帧内出现状态反复变化（采样：$visible），应一次落定",
            1,
            visible.distinct().size,
        )
    }
}
