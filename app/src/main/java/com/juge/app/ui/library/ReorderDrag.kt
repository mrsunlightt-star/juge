package com.juge.app.ui.library

import androidx.compose.animation.core.animate
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import com.juge.app.ui.theme.AppMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * 长按拖拽排序的共享状态机：金句竖列（LazyColumn）与分类横排（LazyRow）共用。
 *
 * ## 拖拽期间不改列表顺序
 *
 * 旧实现每越过一格就重排本地列表，指望 Lazy 重新测量、相邻项靠 animateItem 让位。
 * 真机上这有一个绕不开的副作用：**Lazy 会以首个可见项为锚点重排滚动位置**。拖拽卡片
 * 换到列表上方时锚点跟着变，整张列表被平移一段——上方卡片瞬间消失、下方内容被顶开；
 * 卡片高度不等时，上拖与下拖的平移量还不同，于是同一套手势在两个方向读到两种手感
 * （2026-12 用户反馈「上下不一致、拖动不流畅」）。
 *
 * 现在 [items] 在整个拖拽期间**保持原顺序不变**，只维护 [targetIndex]：
 * - 被拖卡片：`graphicsLayer` 跟手；
 * - 被跨过的相邻卡片：[shiftFor] 给出「让开一格」的绘制位移；
 * - 松手后卡片滑进目标槽位（让位保持展开，目标槽位因此是空的），
 *   落位动画结束的同一帧提交新顺序并撤掉让位，两者互相抵消。
 *
 * 布局自始至终没有重排，滚动锚点不会动；让位只是绘制位移，
 * 上拖与下拖走同一套几何，天然镜像。
 */
internal class ReorderDragState<T : Any>(
    private val keyOf: (T) -> Any
) {
    /** 正在拖拽的项 key；落位动画期间仍非空，新手势不得抢占 */
    var dragKey: Any? by mutableStateOf(null)
        private set

    /** 拖拽期间的列表顺序；null = 未在拖拽 */
    var items: List<T>? by mutableStateOf(null)
        private set

    /** 按下时所在下标 */
    private var dragIndex = -1

    /** 卡片的绘制位移（px）：跟手 */
    var translationPx by mutableFloatStateOf(0f)
        private set

    /** 手指当前覆盖到的目标下标 */
    var targetIndex by mutableStateOf(-1)
        private set

    /** 松手后待提交的新顺序；落位动画结束才把它交给调用方 */
    var pendingOrder: List<T>? by mutableStateOf(null)
        private set

    /**
     * 顺序是否已在当前帧提交。
     *
     * 提交那一帧相邻卡片的让位与列表换序同时发生，让位必须**瞬时**归零；
     * 若仍走弹簧，新位置与残余让位会叠加成一次抖动。
     */
    var committed: Boolean by mutableStateOf(false)
        private set

    /** 拖拽卡片的主轴尺寸（px） */
    private var dragItemSizePx = 0f

    /** 列表主轴行距（px） */
    private var itemSpacingPx = 0f

    /** 手指按进卡片内的主轴位置（px） */
    var grabOffsetPx by mutableFloatStateOf(0f)
        private set

    /** 最近一次绘制时卡片的槽位（px），自动滚动判断指尖位置用 */
    private var slotPx = 0f

    /** 手指是否仍按在屏幕上；落位动画期间为 false */
    var isDragging: Boolean by mutableStateOf(false)
        private set

    private var settling = false

    val isActive: Boolean get() = dragKey != null

    /** 指尖在视口主轴上的位置 */
    val pointerPx: Float
        get() = slotPx + grabOffsetPx + translationPx

    fun start(
        items: List<T>,
        key: Any,
        index: Int,
        grabOffsetPx: Float,
        slotPx: Float,
        itemSizePx: Float,
        itemSpacingPx: Float,
    ) {
        if (dragKey != null) return
        this.items = items.toList()
        dragKey = key
        dragIndex = index
        targetIndex = index
        this.grabOffsetPx = grabOffsetPx
        this.slotPx = slotPx
        dragItemSizePx = itemSizePx
        this.itemSpacingPx = itemSpacingPx
        translationPx = 0f
        isDragging = true
    }

    fun addTranslation(deltaPx: Float) {
        translationPx += deltaPx
    }

    /** 绘制阶段调用：记录本帧卡片的槽位（滚动后指尖位置会随之变化） */
    fun onSlotMeasured(currentSlotPx: Float) {
        slotPx = currentSlotPx
    }

    /** 自动滚动把槽位带走多少，位移就反向补多少，卡片继续停在指尖 */
    fun onSlotScrolled(deltaPx: Float) {
        translationPx -= deltaPx
    }

    /**
     * 某个下标的卡片应额外让开多少（px）：负值向上让、正值向下让。
     *
     * 被跨过的相邻项让开「被拖卡片尺寸 + 行距」；被拖卡片本身是跟手位移。
     * 松手落位期间让位保持展开（目标槽位空着），提交新顺序时一次性撤掉。
     */
    fun shiftFor(index: Int): Float {
        if (dragKey == null || dragIndex < 0) return 0f
        val room = dragItemSizePx + itemSpacingPx
        return when {
            index == dragIndex -> translationPx
            // 只让「已越过」的那一段，而不是按下那一刻就按目标距离整段让开。
            // 手指还没走过下一张卡的中心时，它必须原地不动，否则会与拖拽卡片重叠。
            index in (dragIndex + 1)..targetIndex -> -room
            index in targetIndex..(dragIndex - 1) -> room
            else -> 0f
        }
    }

    /**
     * 按指尖位置更新 [targetIndex]。
     *
     * 阈值只比较「拖拽卡片的视觉中心」与「相邻槽位中心」，上下完全镜像；
     * 用 while 连续推进，快速长拖不必等布局回写，也不会丢掉手势事件。
     * 相邻槽位按**未重排**的布局读取——整个拖拽期间布局本来就不变。
     */
    fun updateTarget(layoutInfo: LazyListLayoutInfo) {
        val list = items ?: return
        if (!isDragging || settling) return
        val visualCenter = slotPx + translationPx + dragItemSizePx / 2f
        while (true) {
            val next = list.getOrNull(targetIndex + 1)?.let { neighbor ->
                layoutInfo.visibleItemsInfo.firstOrNull { it.key == keyOf(neighbor) }
            }
            if (next != null && visualCenter > next.offset + next.size / 2f) {
                targetIndex++
                continue
            }
            val prev = list.getOrNull(targetIndex - 1)?.let { neighbor ->
                layoutInfo.visibleItemsInfo.firstOrNull { it.key == keyOf(neighbor) }
            }
            if (prev != null && visualCenter < prev.offset + prev.size / 2f) {
                targetIndex--
                continue
            }
            break
        }
    }

    /**
     * 松手：卡片从指尖滑进目标槽位，落位动画结束时才提交新顺序。
     *
     * 动画期间列表顺序**不变**，因此每一帧都只有一份该卡片；相邻项保持让位，
     * 目标槽位是空的，卡片正好滑进去。动画结束的同一帧提交顺序并撤掉让位，
     * 两者互相抵消，画面不跳。
     *
     * @param layoutInfoProvider 读取当前布局，用来计算跨过的各格真实高度
     * @param listState 提交换序前要钉住滚动锚点的列表；null = 不处理（非 Lazy 列表）
     */
    @OptIn(ExperimentalFoundationApi::class)
    fun settle(
        scope: CoroutineScope,
        layoutInfoProvider: () -> LazyListLayoutInfo?,
        listState: LazyListState? = null,
        onCommit: (List<T>?) -> Unit,
    ) {
        val list = items ?: return
        if (settling) return
        settling = true
        isDragging = false

        val newOrder = list.toMutableList().apply {
            add(targetIndex, removeAt(dragIndex))
        }
        pendingOrder = newOrder
        // 目标位移 = 跨过的每一格「邻居高度 + 行距」累加（向下为正、向上为负）。
        // 用高度而不是槽位差：卡片高度不等时两者并不相等。
        val info = layoutInfoProvider()
        val sign = if (targetIndex > dragIndex) 1 else -1
        var targetTranslation = 0f
        for (step in 1..abs(targetIndex - dragIndex)) {
            val neighbor = list.getOrNull(dragIndex + sign * step)
            val neighborSize = neighbor?.let { item ->
                info?.visibleItemsInfo?.firstOrNull { it.key == keyOf(item) }?.size
            }?.toFloat() ?: dragItemSizePx
            targetTranslation += sign * (neighborSize + itemSpacingPx)
        }
        val startTranslation = translationPx

        scope.launch {
            animate(
                initialValue = startTranslation,
                targetValue = targetTranslation,
                animationSpec = AppMotion.standard(),
            ) { value, _ -> translationPx = value }
            // 同一帧完成三件事：换序、让位归零、位移清零。
            // 三者互相抵消，画面上只有「卡片落到新槽位」这一个结果。
            //
            // 换序前先记下数值锚点，换序后原样写回：Lazy 默认按「原首个可见项的 key」
            // 重锚，被拖项跨过视口顶缘时它的下标变了，Lazy 会把整列平移同等距离——
            // 用户看到的就是松手后页面自动下滑、最上面一张被顶出屏幕。
            // 换序发生在视口内部，视口上方的条目数并未变化，数值下标/偏移才是应保持的锚点。
            val anchorIndex = listState?.firstVisibleItemIndex
            val anchorOffset = listState?.firstVisibleItemScrollOffset
            committed = true
            dragIndex = targetIndex
            items = newOrder
            if (anchorIndex != null && anchorOffset != null) {
                listState.requestScrollToItem(anchorIndex, anchorOffset)
            }
            translationPx = 0f
            onCommit(newOrder)
            // 等一帧再清状态：此时列表已按新顺序测量，撤掉拖拽态不会留下重影
            withFrameNanos { }
            clear()
        }
    }

    /** 手势被系统打断：让位收回、卡片弹回原位，不提交顺序。 */
    fun cancel(scope: CoroutineScope) {
        if (dragKey == null || settling) return
        settling = true
        isDragging = false
        // 先把目标拉回原位：相邻卡片的让位跟着弹簧收回，与拖拽卡片回位同步，
        // 否则它们会一直保持让位到动画结束、再瞬间归零。
        targetIndex = dragIndex
        val startTranslation = translationPx
        scope.launch {
            animate(
                initialValue = startTranslation,
                targetValue = 0f,
                animationSpec = AppMotion.standard(),
            ) { value, _ -> translationPx = value }
            clear()
        }
    }

    private fun clear() {
        items = null
        dragKey = null
        dragIndex = -1
        targetIndex = -1
        pendingOrder = null
        committed = false
        translationPx = 0f
        grabOffsetPx = 0f
        dragItemSizePx = 0f
        itemSpacingPx = 0f
        slotPx = 0f
        isDragging = false
        settling = false
    }
}

/**
 * 拖拽期间贴近列表上下边缘时匀速滚动；每帧顺便更新一次目标槽位。
 * 手指停在边缘不动、内容滚过时也能连续移位。
 */
@Composable
internal fun DragAutoScrollEffect(
    state: ReorderDragState<*>,
    listState: LazyListState,
) {
    val density = LocalDensity.current
    LaunchedEffect(state) {
        snapshotFlow { state.isDragging }.collect { active ->
            if (!active) return@collect
            val edgePx = with(density) { 56.dp.toPx() }
            val stepPx = with(density) { 9.dp.toPx() }
            while (state.isDragging && isActive) {
                withFrameNanos { }
                val info = listState.layoutInfo
                val pointer = state.pointerPx
                val canScrollUp = listState.firstVisibleItemIndex > 0 ||
                    listState.firstVisibleItemScrollOffset > 0
                val last = info.visibleItemsInfo.lastOrNull()
                val canScrollDown = last != null &&
                    (last.index < info.totalItemsCount - 1 ||
                        last.offset + last.size > info.viewportEndOffset)
                when {
                    pointer < info.viewportStartOffset + edgePx && canScrollUp ->
                        scrollBy(listState, state, -stepPx)
                    pointer > info.viewportEndOffset - edgePx && canScrollDown ->
                        scrollBy(listState, state, stepPx)
                }
            }
        }
    }
}

private suspend fun scrollBy(
    listState: LazyListState,
    state: ReorderDragState<*>,
    deltaPx: Float,
) {
    val key = state.dragKey ?: return
    val before = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset
        ?: return
    listState.dispatchRawDelta(deltaPx)
    val after = listState.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.offset
        ?: return
    // 滚动改变拖拽项的槽位，位移反补同量，卡片继续停在指尖
    state.onSlotScrolled((after - before).toFloat())
    state.updateTarget(listState.layoutInfo)
}
