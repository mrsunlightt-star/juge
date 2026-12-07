package com.juge.app

import com.juge.app.ui.library.SelectionState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 多选状态机：进入/退出、单条切换、全选只作用于当前筛选视图。
 *
 * 这些约束直接对应用户会踩到的两个坑：
 * 1. 在「诗歌」里全选，不能顺带把「文学」的金句也选走（批量删除时就是事故）；
 * 2. 取消最后一个勾，不能自动退出选择模式（用户还想接着选/全选）。
 */
class SelectionStateTest {

    @Test
    fun `进入时带一条初始选中`() {
        val state = SelectionState()
        state.enter(initial = 7L)

        assertTrue(state.active)
        assertEquals(setOf(7L), state.selectedIds)
    }

    @Test
    fun `取消最后一个勾仍停留在选择模式`() {
        val state = SelectionState()
        state.enter()
        state.toggle(1L)
        state.toggle(1L)

        assertTrue(state.active)
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun `全选只作用于当前可见列表`() {
        val state = SelectionState()
        state.enter(initial = 9L) // 9 属于另一个分类
        state.toggleAll(listOf(1L, 2L))

        assertEquals(setOf(9L, 1L, 2L), state.selectedIds)
        state.toggleAll(listOf(1L, 2L))
        assertEquals("取消全选也不该动别的分类", setOf(9L), state.selectedIds)
    }

    @Test
    fun `退出清空全部选中`() {
        val state = SelectionState()
        state.enter(1L)
        state.toggle(2L)
        state.exit()

        assertFalse(state.active)
        assertTrue(state.selectedIds.isEmpty())
    }

    @Test
    fun `快照往返保留选择模式与已选项`() {
        val state = SelectionState()
        state.enter(1L)
        state.toggle(2L)

        val restored = SelectionState().apply { restore(state.saveSnapshot()) }

        assertTrue("重建后仍应停留在选择模式", restored.active)
        assertEquals(setOf(1L, 2L), restored.selectedIds)
    }

    @Test
    fun `损坏的快照退化为空状态而不是崩溃`() {
        // 单个坏字段不连累好字段
        val partial = SelectionState().apply { restore("1|abc,2,,") }
        assertTrue(partial.active)
        assertEquals(setOf(2L), partial.selectedIds)

        val garbage = SelectionState().apply { restore("oops") }
        assertFalse(garbage.active)
        assertTrue(garbage.selectedIds.isEmpty())
    }

    @Test
    fun `已删除的条目从选中集摘掉`() {
        val state = SelectionState()
        state.enter(1L)
        state.toggle(2L)
        state.toggle(3L)

        state.retainExisting(listOf(2L))

        assertEquals(setOf(2L), state.selectedIds)
        assertTrue(state.active)
    }
}
