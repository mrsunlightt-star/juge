package com.juge.app

import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.ui.unit.IntSize
import com.juge.app.ui.library.ReorderDragState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 长按拖拽排序的核心几何。
 *
 * 2026-12 用户反馈「上拖和下拖体验不一致、拖动不流畅」。根因有两层：
 * 1. 旧实现每次越过一格就重排列表顺序，Lazy 会以首个可见项为锚点重排滚动位置，
 *    整个列表被平移（上方内容消失、下方被顶开），且上下两个方向平移量不同；
 * 2. 快速拖动时还要等布局回写才允许下一次交换，等待期间的事件被丢掉。
 *
 * 现在的模型：**拖拽期间顺序不变**，只维护目标下标；相邻卡片按「被拖卡片高度 + 行距」
 * 整体让位，松手才提交。这里钉住四条不变量：
 * 1. 拖动过程中 [ReorderDragState.items] 始终是原顺序；
 * 2. 让位量等于被跨过的卡片位移量，上下两个方向完全镜像；
 * 3. 目标下标可以一次跨过多格，不依赖布局回写；
 * 4. 松手后提交的顺序 = 按下项插到目标下标。
 */
class ReorderDragStateTest {

    private class Item(
        override val index: Int,
        override val key: Any,
        override val offset: Int,
        override val size: Int,
    ) : LazyListItemInfo {
        override val contentType: Any = "card"
    }

    private val gap = 12

    /** 按给定顺序与高度生成「已布局好」的列表：offset 由高度累加，与真实 Lazy 一致 */
    private fun layoutOf(vararg entries: Pair<String, Int>): LazyListLayoutInfo {
        var offset = 0
        val items = entries.mapIndexed { index, (key, height) ->
            Item(index = index, key = key, offset = offset, size = height)
                .also { offset += height + gap }
        }
        return object : LazyListLayoutInfo {
            override val visibleItemsInfo: List<LazyListItemInfo> = items
            override val viewportStartOffset: Int = 0
            override val viewportEndOffset: Int = 100_000
            override val totalItemsCount: Int = items.size
            override val viewportSize: IntSize = IntSize(0, 100_000)
            override val orientation: Orientation = Orientation.Vertical
            override val reverseLayout: Boolean = false
            override val beforeContentPadding: Int = 0
            override val afterContentPadding: Int = 0
            override val mainAxisItemSpacing: Int = gap
        }
    }

    /** A 高 100、B 高 40、C 高 160 —— 故意让三张卡高度都不同 */
    private fun initial() = layoutOf("A" to 100, "B" to 40, "C" to 160)

    /** 按布局里的真实槽位/高度/行距起步，与调用点完全一致 */
    private fun ReorderDragState<String>.startOn(
        layout: LazyListLayoutInfo,
        order: List<String>,
        key: String,
        grabOffset: Float = 50f,
    ) {
        val item = layout.visibleItemsInfo.first { it.key == key }
        start(
            items = order,
            key = key,
            index = order.indexOf(key),
            grabOffsetPx = grabOffset,
            slotPx = item.offset.toFloat(),
            itemSizePx = item.size.toFloat(),
            itemSpacingPx = layout.mainAxisItemSpacing.toFloat(),
        )
    }

    /** 拖到某个视觉位置并更新目标下标，返回当前目标 */
    private fun ReorderDragState<String>.dragBy(
        layout: LazyListLayoutInfo,
        deltaPx: Float,
    ): Int {
        addTranslation(deltaPx)
        updateTarget(layout)
        return targetIndex
    }

    @Test
    fun `拖动过程中列表顺序不变`() {
        val layout = initial()
        val state = ReorderDragState<String> { it }
        state.startOn(layout, listOf("A", "B", "C"), "A")

        state.dragBy(layout, 90f)

        assertEquals("拖拽期间绝不能重排，否则 Lazy 会重锚滚动位置", listOf("A", "B", "C"), state.items)
        assertEquals(1, state.targetIndex)
    }

    @Test
    fun `下拖时相邻卡片向上让开被拖卡片的一格`() {
        val layout = initial()
        val state = ReorderDragState<String> { it }
        state.startOn(layout, listOf("A", "B", "C"), "A")
        state.dragBy(layout, 90f)

        // A 高 100 + 行距 12：B 必须正好上移一格，不早不晚
        assertEquals(-112f, state.shiftFor(1), 0.001f)
        assertEquals("没被跨过的卡片不动", 0f, state.shiftFor(2), 0.001f)
    }

    @Test
    fun `上拖时相邻卡片向下让开被拖卡片的一格`() {
        val layout = initial()
        val state = ReorderDragState<String> { it }
        state.startOn(layout, listOf("A", "B", "C"), "C")
        state.dragBy(layout, -130f)

        // C 高 160 + 行距 12：B 下移一格
        assertEquals(172f, state.shiftFor(1), 0.001f)
        assertEquals(0f, state.shiftFor(0), 0.001f)
    }

    @Test
    fun `一次手势可以连续跨过多格`() {
        val layout = initial()
        val state = ReorderDragState<String> { it }
        state.startOn(layout, listOf("A", "B", "C"), "A")

        // A 视觉中心一路拖到 C 槽位中心以下：两个邻居都要让位
        state.dragBy(layout, 320f)

        assertEquals(2, state.targetIndex)
        assertEquals(-112f, state.shiftFor(1), 0.001f)
        assertEquals(-112f, state.shiftFor(2), 0.001f)
    }

    @Test
    fun `上下相同位移推进的格数一致`() {
        val layout = initial()

        val down = ReorderDragState<String> { it }
        down.startOn(layout, listOf("A", "B", "C"), "A")
        val downTarget = down.dragBy(layout, 120f)

        val up = ReorderDragState<String> { it }
        up.startOn(layout, listOf("A", "B", "C"), "C")
        val upTarget = up.dragBy(layout, -120f)

        // A 中心 50，B 中心 152：120 只够越一格；C 中心 320，B 中心 152：-120 也只够一格
        assertEquals(1, downTarget)
        assertEquals(1, upTarget)
    }

    @Test
    fun `松手提交按下项插入目标下标的顺序`() {
        val layout = initial()
        val state = ReorderDragState<String> { it }

        state.startOn(layout, listOf("A", "B", "C"), "A")
        state.dragBy(layout, 320f)
        state.settle(
            scope = CoroutineScope(Dispatchers.Unconfined),
            layoutInfoProvider = { layout },
        ) {}

        // 松手立刻算出新顺序（落位动画结束后才交给调用方），顺序必须与目标下标一致
        assertEquals(listOf("B", "C", "A"), state.pendingOrder)
    }

    @Test
    fun `松手后不再接受目标更新`() {
        val layout = initial()
        val state = ReorderDragState<String> { it }
        state.startOn(layout, listOf("A", "B", "C"), "A")
        state.settle(
            scope = CoroutineScope(Dispatchers.Unconfined),
            layoutInfoProvider = { layout },
        ) {}

        val targetAfterSettle = state.targetIndex
        state.dragBy(layout, 320f)

        assertFalse(state.isDragging)
        assertEquals("松手后手指位移不应再改变目标", targetAfterSettle, state.targetIndex)
        assertNotNull(state.items)
    }
}
