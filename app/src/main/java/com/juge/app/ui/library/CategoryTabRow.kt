package com.juge.app.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import androidx.compose.foundation.shape.RoundedCornerShape
import com.juge.app.R
import com.juge.app.data.Category
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.horizontalControlUsage
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.categoryChipSelected
import com.juge.app.ui.theme.disabledGray
import com.juge.app.ui.theme.panelTrack
import com.juge.app.ui.theme.selectBlue

/**
 * 文库顶部分类筛选条：一个胶囊轨道，收进「全部 + 各分类 + 全部金句」。
 *
 * 分类 chip 与金句卡片同一套手势（见 [longPressMenuDragGestures]）：
 * 长按后拖动 = 排序（[onReorder] 提交新顺序）；单击仍是选中筛选。
 * 长按本身不再弹菜单——重命名 / 删除已收进「全部金句」页，这里只留一个用途：
 * 按住拖到新位置，避免「长按弹菜单」和「长按拖动排序」互相打断。
 *
 * 为什么收进一个轨道：分类 chip 原先直接铺在抽屉面上，chip 两侧与动作图标各说各话；
 * 收进一个胶囊轨道后，分类成为「一个控件里的选项」，与顶部分段器同一套视觉语言。
 *
 * 轨道底色用 [panelTrack]（比白卡深一档的凹槽），不用卡片色：选中 chip 与亮白卡片
 * 同色，白轨道上会糊成一片；夜间模式下白卡与 chip 也几乎同明度。凹槽托底后，
 * 选中态是「凹槽里浮起一块浅蓝」，未选中 chip 直接透明，层次仍只靠明度表达、不画描边。
 *
 * 右侧只留「→」一颗固定按钮；分类 chip 用剩余的整条宽度滚动展示。
 * 分类管理（新建/重命名/删除/排序）不再单设入口：新建走录入/编辑弹窗里的
 * 「+ 新建目录」，重命名/删除与拖拽排序都在 chip 长按手势上——这里不再留「+」按钮。
 */
@Composable
internal fun CategoryTabRow(
    categories: List<Category>,
    selectedCategory: Category?,
    onCategorySelect: (Category?) -> Unit,
    onReorder: (List<Category>) -> Unit,
    onDragStart: () -> Unit,
    /** 「→」：打开全部金句库页 */
    onOpenAllQuotes: () -> Unit,
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val dragState = remember { ReorderDragState<Category> { it.id } }

    var pendingOrder by remember { mutableStateOf<List<Category>?>(null) }
    LaunchedEffect(categories) {
        val pending = pendingOrder ?: return@LaunchedEffect
        if (categories.map { it.id } == pending.map { it.id }) pendingOrder = null
    }
    val displayList = dragState.items ?: pendingOrder ?: categories

    DragAutoScrollEffect(state = dragState, listState = listState)

    // 轨道 / 选项圆角统一走令牌：与顶部分段器、主题三档永远同心
    val trackShape = AppShape.track
    val sliderShape = AppShape.slider

    // horizontalControlUsage 必须挂在横向滚动容器上：它负责在 Initial 阶段
    // 记录「这次右滑用掉了横向位移」，SwipeBackGesture 据此决定是让位还是翻页。
    // 漏挂的表现是这一行右滑永远不返回上一页——行把事件吃掉了，页面手势层收不到。
    // 正确范式见 PresetRow / PostcardPresetsRow / TextStyleCard。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen)
            .height(48.dp)
            // 与顶部分段器同一套控件语言：凹槽轨道 + 12dp 圆角，不描边。
            // 用 panelTrack 而不是 cardBg：暗色下卡片底与抽屉纸面只差一档，
            // 轨道必须再下沉一层，选中 chip 与未选中 chip 才有可读的层次。
            .clip(trackShape)
            .background(panelTrack),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight()
                .padding(horizontal = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            LazyRow(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .horizontalControlUsage(listState),
                // 末位 chip 滚到最右时会贴住「→」按钮，两个热区相接（0dp）。
                // 规范 §4.0 要求相邻热区至少留 8dp，用内容内边距补出来。
                contentPadding = PaddingValues(end = AppSpacing.iconGap),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    AppFilterChip(
                        selected = selectedCategory == null,
                        onClick = { onCategorySelect(null) },
                        label = "全部",
                        containerColor = Color.Transparent,
                        selectedContainerColor = categoryChipSelected,
                        shape = sliderShape,
                    )
                }
                itemsIndexed(displayList, key = { _, cat -> cat.id }) { index, cat ->
                    val isDragItem = dragState.dragKey == cat.id
                    val isLifted = isDragItem && dragState.isDragging
                    val shiftTarget = if (isDragItem) 0f else dragState.shiftFor(index)
                    // 让位随目标变化平滑挪动；提交与顺序变化同帧，画面上互相抵消
                    val animatedShift by animateFloatAsState(
                        targetValue = shiftTarget,
                        animationSpec = if (dragState.committed) snap() else AppMotion.reorder(),
                        label = "categoryReorderShift",
                    )
                    var pressOffset by remember { mutableStateOf(Offset.Zero) }
                    Box(
                        modifier = if (isDragItem) Modifier.zIndex(1f) else Modifier
                    ) {
                        AppFilterChip(
                            selected = selectedCategory?.id == cat.id,
                            onClick = { onCategorySelect(cat) },
                            label = cat.name,
                            containerColor = Color.Transparent,
                            selectedContainerColor = categoryChipSelected,
                            shape = sliderShape,
                            modifier = Modifier
                                .graphicsLayer {
                                    translationX = if (dragState.committed) {
                                        0f
                                    } else if (isDragItem) {
                                        dragState.translationPx
                                    } else {
                                        animatedShift
                                    }
                                    if (isDragItem) {
                                        listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key == cat.id }
                                            ?.let { dragState.onSlotMeasured(it.offset.toFloat()) }
                                    }
                                    val lifted = isLifted
                                    scaleX = if (lifted) 1.05f else 1f
                                    scaleY = if (lifted) 1.05f else 1f
                                }
                                .longPressMenuDragGestures(
                                    key = cat.id,
                                    // 单击仍归 AppFilterChip 自己的 onClick，这里不接管
                                    onTap = {},
                                    // 长按只记下抓取点，随后按住拖动即排序；不再弹菜单
                                    onLongPress = { local -> pressOffset = local },
                                    onDragStart = {
                                        onDragStart()
                                        val item = listState.layoutInfo.visibleItemsInfo
                                            .firstOrNull { it.key == cat.id }
                                        if (item != null) {
                                            dragState.start(
                                                items = displayList,
                                                key = cat.id,
                                                index = index,
                                                grabOffsetPx = pressOffset.x,
                                                slotPx = item.offset.toFloat(),
                                                itemSizePx = item.size.toFloat(),
                                                itemSpacingPx = listState.layoutInfo
                                                    .mainAxisItemSpacing.toFloat(),
                                            )
                                        }
                                    },
                                    onDrag = { delta ->
                                        dragState.addTranslation(delta.x)
                                        dragState.updateTarget(listState.layoutInfo)
                                    },
                                    onDragEnd = {
                                        dragState.settle(
                                            scope = scope,
                                            layoutInfoProvider = { listState.layoutInfo },
                                            listState = listState,
                                        ) { newOrder ->
                                            if (newOrder != null) {
                                                pendingOrder = newOrder
                                                onReorder(newOrder)
                                            }
                                        }
                                    },
                                    onDragCancel = { dragState.cancel(scope) },
                                )
                        )
                    }
                }
            }
            // 右侧只留「→」：分类管理不再单设入口（新建走录入/编辑弹窗，
            // 重命名/删除/排序都在 chip 长按手势上），腾出的宽度全部给分类 chip。
            IconButton(onClick = onOpenAllQuotes) {
                AppIcon(
                    res = AppIcons.arrowForward,
                    contentDescription = "全部金句",
                    tint = selectBlue,
                )
            }
        }
    }
}
