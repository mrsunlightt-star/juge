package com.juge.app.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Settings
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.juge.app.R
import com.juge.app.data.Category
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.horizontalControlUsage
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.disabledGray
import com.juge.app.ui.theme.panelTrack
import com.juge.app.ui.theme.selectBlue

/**
 * 文库顶部分类筛选条：一个胶囊轨道，收进「全部 + 各分类 + 多选 + 分类管理」。
 *
 * 分类 chip 与金句卡片同一套手势（见 [longPressMenuDragGestures]）：
 * 长按弹「重命名 / 删除」菜单（请求上报给页面浮层，二次确认弹窗由页面持有），
 * 长按后拖动 = 排序（[onReorder] 提交新顺序）；单击仍是选中筛选。
 * 分类页与管理弹窗都支持长按拖拽排序（同一个 ReorderDragState 状态机）。
 *
 * 为什么收进一个轨道：分类 chip 原先直接铺在抽屉面上，chip 两侧与动作图标各说各话；
 * 收进一个胶囊轨道后，分类成为「一个控件里的选项」，与顶部分段器同一套视觉语言。
 *
 * 轨道底色用 [panelTrack]（比白卡深一档的凹槽），不用 [cardBg]：选中 chip 与亮白卡片
 * 同色，白轨道上会糊成一片；夜间模式下白卡与 chip 也几乎同明度。凹槽托底后，
 * 选中态是「凹槽里浮起一块浅蓝」，未选中 chip 直接透明，层次仍只靠明度表达、不画描边。
 *
 * 轨道内分两段：左侧 [LazyRow] 只滚 chip（再多也只在自己那段里滚），
 * 右侧固定多选与分类管理两颗按钮——它们不参与滚动，也不会被分类数量挤掉。
 *
 * 多选**始终占位**：当前分类为空时置灰不可点，而不是消失。
 * 消失会让用户以为功能丢了（新增空目录后正是这种观感），置灰还能说明「这里本来有」。
 */
@Composable
internal fun CategoryTabRow(
    categories: List<Category>,
    selectedCategory: Category?,
    onCategorySelect: (Category?) -> Unit,
    onRenameRequest: (Category) -> Unit,
    onDeleteRequest: (Category) -> Unit,
    onMenuRequest: (category: Category, anchorInRoot: Offset) -> Unit,
    onReorder: (List<Category>) -> Unit,
    onDragStart: () -> Unit,
    onOpenManager: () -> Unit,
    /** 当前筛选下是否有可批处理的金句：无则多选入口置灰但保留位置 */
    canSelect: Boolean,
    onSelectionEntry: () -> Unit,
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

    // horizontalControlUsage 必须挂在横向滚动容器上：它负责在 Initial 阶段
    // 记录「这次右滑用掉了横向位移」，SwipeBackGesture 据此决定是让位还是翻页。
    // 漏挂的表现是这一行右滑永远不返回上一页——行把事件吃掉了，页面手势层收不到。
    // 正确范式见 PresetRow / PostcardPresetsRow / TextStyleCard。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen)
            .height(48.dp)
            .clip(AppShape.pill)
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
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    AppFilterChip(
                        selected = selectedCategory == null,
                        onClick = { onCategorySelect(null) },
                        label = "全部",
                        containerColor = Color.Transparent,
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
                    var chipRootPos by remember { mutableStateOf(Offset.Zero) }
                    var pressOffset by remember { mutableStateOf(Offset.Zero) }
                    Box(
                        modifier = if (isDragItem) Modifier.zIndex(1f) else Modifier
                    ) {
                        AppFilterChip(
                            selected = selectedCategory?.id == cat.id,
                            onClick = { onCategorySelect(cat) },
                            label = cat.name,
                            containerColor = Color.Transparent,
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
                                .onGloballyPositioned {
                                    // 同上：每一帧都会回调，Offset 每次都是新实例，
                                    // 无条件赋值会让整行 chip 每帧重组
                                    val pos = it.positionInRoot()
                                    if (pos != chipRootPos) chipRootPos = pos
                                }
                                .semantics {
                                    // 长按菜单是视觉手势，TalkBack 走自定义操作直达重命名/删除
                                    customActions = listOf(
                                        CustomAccessibilityAction("重命名分类") {
                                            onRenameRequest(cat)
                                            true
                                        },
                                        CustomAccessibilityAction("删除分类") {
                                            onDeleteRequest(cat)
                                            true
                                        },
                                    )
                                }
                                .longPressMenuDragGestures(
                                    key = cat.id,
                                    // 单击仍归 AppFilterChip 自己的 onClick，这里不接管
                                    onTap = {},
                                    onLongPress = { local ->
                                        pressOffset = local
                                        onMenuRequest(cat, chipRootPos + local)
                                    },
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
            // 多选放在「分类管理」齿轮前面：两者都是对整库的操作，同一排、同样的 48dp 热区。
            // 当前筛选没有金句时置灰而不是隐藏——按钮位置固定，空目录不会把它「吃掉」。
            IconButton(
                onClick = onSelectionEntry,
                enabled = canSelect,
            ) {
                Icon(
                    painter = painterResource(R.drawable.ic_symbol_checklist),
                    contentDescription = "多选",
                    tint = if (canSelect) selectBlue else disabledGray,
                    modifier = Modifier.size(22.dp),
                )
            }
            // 不覆写尺寸：IconButton 自带 48dp 触控热区
            IconButton(onClick = onOpenManager) {
                Icon(Icons.Default.Settings, contentDescription = "管理分类", tint = selectBlue)
            }
        }
    }
}
