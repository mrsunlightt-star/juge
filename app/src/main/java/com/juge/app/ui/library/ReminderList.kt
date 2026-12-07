package com.juge.app.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.border
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.AppSectionCard
import com.juge.app.ui.AppText
import com.juge.app.ui.legal.LegalFooter
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.textTertiary

/**
 * 金句列表：逐条卡片 + 空态 + 页脚。
 *
 * 交互口径（iOS 备忘录同款）：
 * - 单击 = 应用金句到组件；
 * - 长按 = 指尖弹出「编辑 / 删除」菜单（浮层由页面持有，[onMenuRequest] 只上报请求与锚点）；
 * - 长按后继续拖动 = 菜单取消、卡片抬起进入排序，松手弹性归位并把新顺序交给 [onReorder] 落库。
 * - 选择模式（[selectionMode]）= 单击切换勾选；排序与长按菜单让位给批量操作。
 * 编辑/删除不再放在卡面上：两个 40dp 图标按钮挤占卡面高度，且 iOS 惯例就是收进长按菜单。
 */
@Composable
internal fun ReminderList(
    reminders: List<Reminder>,
    categories: List<Category>,
    isLoaded: Boolean,
    selectedCategoryId: Long?,
    onReminderClick: (Reminder) -> Unit,
    onEditRequest: (Reminder) -> Unit,
    onDeleteRequest: (Reminder) -> Unit,
    onMenuRequest: (reminder: Reminder, anchorInRoot: Offset) -> Unit,
    onReorder: (List<Reminder>) -> Unit,
    onDragStart: () -> Unit,
    selectionMode: Boolean,
    selectedIds: Set<Long>,
    onToggleSelection: (Reminder) -> Unit,
    onOpenDoc: (String) -> Unit
) {
    val scope = rememberCoroutineScope()
    val listState = rememberLazyListState()
    val dragState = remember { ReorderDragState<Reminder> { it.id } }

    // 分类切换后必须从新列表顶部开始看，否则 LazyColumn 会按旧 key 维持滚动位置，
    // 用户可能看到某一分类的条目“凭空消失”，实际只是被保留的偏移量推到了视口外。
    LaunchedEffect(selectedCategoryId) { listState.scrollToItem(0) }

    // 提交后的顺序先在本地顶住，等 onReorder 落库回读的新列表（顺序一致）到达后再放行，
    // 否则松手到状态回传之间列表会按旧顺序闪跳一下
    var pendingOrder by remember { mutableStateOf<List<Reminder>?>(null) }
    LaunchedEffect(reminders) {
        val pending = pendingOrder ?: return@LaunchedEffect
        if (reminders.map { it.id } == pending.map { it.id }) pendingOrder = null
    }
    val displayList = dragState.items ?: pendingOrder ?: reminders
    // 分类 id → 名称，供 item 内 O(1) 查表（原来每张卡片每帧一次 categories.find）
    val categoryNames = remember(categories) { categories.associate { it.id to it.name } }

    DragAutoScrollEffect(state = dragState, listState = listState)

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = AppSpacing.screen),
        verticalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
        flingBehavior = AppMotion.rememberAppFlingBehavior(),
    ) {
        if (isLoaded && displayList.isEmpty()) {
            item(key = "empty_state") {
                EmptyReminderState(hasCategories = categories.isNotEmpty())
            }
        } else {
            // contentType 固定成同一个值：金句卡片彼此同构，LazyColumn 可以跨列表位置
            // 复用已组合的 item 槽位。不声明的话 Lazy 只能按 key 逐项新建，滚动时
            // 组合/释放的次数随列表长度线性增长。
            itemsIndexed(
                items = displayList,
                key = { _, reminder -> reminder.id },
                contentType = { _, _ -> "reminder_card" }
            ) { index, reminder ->
                // 分类名查表原来是 `categories.find { ... }`，在 item 体内 = 每张可见卡片
                // 每帧 O(categories) 线性扫。预先建 id→name 索引，查表降为 O(1)。
                val catName = categoryNames[reminder.categoryId] ?: "普通"

                val isDragItem = dragState.dragKey == reminder.id
                // 抬起态只覆盖「手指还按着」；松手后的落位动画要回到正常大小
                val isLifted = isDragItem && dragState.isDragging
                // 被跨过的相邻卡片整体让开一格。
                // 拖拽期间走弹簧让位；提交那一帧必须瞬时归零——此时列表顺序也同时改变，
                // 两者抵消，卡片不会先跳一下再滑回来。
                val shiftTarget = if (isDragItem) 0f else dragState.shiftFor(index)
                val animatedShift by animateFloatAsState(
                    targetValue = shiftTarget,
                    animationSpec = if (dragState.committed) snap() else AppMotion.reorder(),
                    label = "reorderShift",
                )
                val isSelected = reminder.id in selectedIds
                // 手指位置：长按回调给的是卡片内坐标，加卡片 root 坐标得到菜单锚点
                // 只在真的变化时才写：onGloballyPositioned 会在滚动、让位动画、
                // 键盘弹出等每一帧回调一次，而 Offset 是值语义的**新实例**。
                // 无条件赋值等于每帧都把这张卡片标脏 → 每张可见卡片每帧重组一次。
                // 同类写法在 AppTextField 的光标定位那处也踩过。
                var cardRootPos by remember { mutableStateOf(Offset.Zero) }
                var pressOffset by remember { mutableStateOf(Offset.Zero) }
                AppSectionCard(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 卡片正文直接参与布局，绝不能藏在可跳过的入场可见性动画里。
                        // 分类快速切换时，旧的 AnimatedVisibility 状态会被打断并保留占位，
                        // 形成“中间金句空白、上下卡片还在”的稳定故障。
                        // 拖拽项上抬 zIndex；其余卡片也不加 animateItem：
                        // 让位已由 graphicsLayer 承担，落位结束后顺序与让位同帧切换，
                        // 再叠一层 placement 动画只会让卡片「先跳再滑」。
                        .then(if (isDragItem) Modifier.zIndex(1f) else Modifier)
                        .onGloballyPositioned {
                            val pos = it.positionInRoot()
                            if (pos != cardRootPos) cardRootPos = pos
                        }
                        // mergeDescendants：TalkBack 把整卡当单个元素朗读（旧 .clickable
                        // 自带合并，换成裸 pointerInput 后要补回来），自定义操作直达编辑/删除
                        .then(
                            if (selectionMode) {
                                // 选中回执只由右上角复选框承担。selectable 默认会画一圈
                                // 矩形水波纹，超出 16dp 圆角卡面后看起来像多了一层灰底；
                                // 关掉 indication，仅保留点击语义与复选框。
                                Modifier.selectable(
                                    selected = isSelected,
                                    interactionSource = remember { MutableInteractionSource() },
                                    indication = null,
                                    role = Role.Checkbox,
                                    onClick = { onToggleSelection(reminder) },
                                )
                            } else {
                                Modifier
                                    .semantics(mergeDescendants = true) {
                                        // 卡片的「单击应用」走裸 pointerInput（要同时分辨
                                        // 长按 / 拖拽），TalkBack 的点按会直接落到语义层，
                                        // 不补这个 onClick 就等于读屏用户完全用不了主操作。
                                        onClick(label = "应用这句金句") {
                                            onReminderClick(reminder)
                                            true
                                        }
                                        customActions = listOf(
                                            CustomAccessibilityAction("编辑金句") {
                                                onEditRequest(reminder)
                                                true
                                            },
                                            CustomAccessibilityAction("删除金句") {
                                                onDeleteRequest(reminder)
                                                true
                                            },
                                        )
                                    }
                                    .longPressMenuDragGestures(
                                        key = reminder.id,
                                        onTap = {
                                            onReminderClick(reminder)
                                        },
                                        onLongPress = { local ->
                                            pressOffset = local
                                            onMenuRequest(reminder, cardRootPos + local)
                                        },
                                        onDragStart = {
                                            onDragStart()
                                            // 记下真实槽位/高度/行距：拖拽期间顺序不变，
                                            // 让位与落位都只用这一份几何推导
                                            val item = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == reminder.id }
                                            if (item != null) {
                                                dragState.start(
                                                    items = displayList,
                                                    key = reminder.id,
                                                    index = index,
                                                    grabOffsetPx = pressOffset.y,
                                                    slotPx = item.offset.toFloat(),
                                                    itemSizePx = item.size.toFloat(),
                                                    itemSpacingPx = listState.layoutInfo
                                                        .mainAxisItemSpacing.toFloat(),
                                                )
                                            }
                                        },
                                        onDrag = { delta ->
                                            dragState.addTranslation(delta.y)
                                            // 只更新目标下标，不动列表顺序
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
                            }
                        )
                        .graphicsLayer {
                            translationY = if (dragState.committed) {
                                0f
                            } else if (isDragItem) {
                                val info = listState.layoutInfo
                                val item = info.visibleItemsInfo.firstOrNull { it.key == reminder.id }
                                val raw = dragState.translationPx
                                if (item == null) {
                                    raw
                                } else {
                                    // 记录本帧槽位：自动滚动据此判断指尖到边距离
                                    dragState.onSlotMeasured(item.offset.toFloat())
                                    // 钳在列表视口内：Lazy 会裁掉超出视口的子项，
                                    // 不钳制的话往上拖出上沿时整张卡片会瞬间消失。
                                    // 贴边后由 DragAutoScrollEffect 继续推进内容。
                                    val min = info.viewportStartOffset - item.offset
                                    val max = info.viewportEndOffset - item.offset - item.size
                                    raw.coerceIn(min.toFloat(), max.toFloat())
                                }
                            } else {
                                animatedShift
                            }
                            val lifted = isLifted
                            scaleX = if (lifted) 1.03f else 1f
                            scaleY = if (lifted) 1.03f else 1f
                            // 抬起加一层实影：graphicsLayer 的 shadowElevation 只在
                            // 有数值时画，落回 0 时与卡片自身的弥散阴影并存无冲突
                            shadowElevation = if (lifted) 16.dp.toPx() else 0f
                        },
                    contentPadding = PaddingValues(
                        horizontal = AppSpacing.cardPadding,
                        vertical = 12.dp
                    ),
                    animateSize = false,
                    // 选中不染整卡底色：浅蓝阴影条会盖住金句本身的墨色层次，
                    // 且与「只是一个勾」的语义不符。回执只放在右上角复选框上。
                    containerColor = cardBg,
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Surface(
                            shape = AppShape.badge,
                            color = selectBlue
                        ) {
                            AppText(
                                text = catName,
                                role = AppTextRole.badgeOnFill,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                        if (selectionMode) {
                            SelectionCheck(selected = isSelected)
                        }
                    }
                    AppText(
                        text = reminder.content,
                        role = AppTextRole.bodyLarge
                    )
                }
            }
        }
        item {
            // 页脚与最后一张卡片之间留出空间：首屏不露出页脚，滚到底时再完整出现
            Spacer(modifier = Modifier.height(80.dp))
        }
        item {
            // 页脚放在按钮上方：滚到底时《字体许可》不会被浮动按钮遮住
            LegalFooter(onOpenDoc)
        }
        item {
            // 底部留白让页脚滚到「录入新句」按钮（含 16dp 扩散阴影）上方。
            // 高度从按钮几何推导，改按钮尺寸/边距/阴影时不会漏改这里。
            Spacer(modifier = Modifier.height(LibraryFabMetrics.listBottomClearance))
        }
    }
}

/**
 * 选择态复选框：未选＝空心浅灰圆角方框，已选＝蓝底白勾。
 *
 * 用户 2026-12 明确要求「不要蓝色阴影条，直接选中的复选框呈现对勾」：
 * 选中回执只留在这一颗框上，整卡不再染浅蓝底。未选态不画勾：灰色勾在缩略尺寸下
 * 极易被读成「已选」，而这是批量删除场景，误读的代价很高。
 *
 * 不用 Material `Checkbox`：后者的方形圆角框与整卡 16dp 圆角的语言不同，
 * 而且自带 48dp 触控热区会撑高卡头一行。整张卡片本身就是热区，这里只需要一个视觉回执。
 */
@Composable
private fun SelectionCheck(selected: Boolean) {
    if (selected) {
        Surface(
            shape = AppShape.check,
            color = selectBlue,
            modifier = Modifier.size(20.dp),
        ) {
            Icon(
                imageVector = Icons.Filled.Check,
                contentDescription = "已选择",
                tint = Color.White,
                modifier = Modifier.padding(3.dp),
            )
        }
    } else {
        Box(
            modifier = Modifier
                .size(20.dp)
                .border(1.5.dp, textTertiary.copy(alpha = 0.45f), AppShape.check),
        )
    }
}

/** 空文库：给下一步动作，而不是留一片空白。 */
@Composable
private fun EmptyReminderState(hasCategories: Boolean) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 56.dp, bottom = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = textTertiary,
            modifier = Modifier.size(34.dp)
        )
        Spacer(modifier = Modifier.height(AppSpacing.itemGap))
        AppText(
            text = if (hasCategories) "这里还没有金句" else "还没有分类目录",
            role = AppTextRole.bodyStrong
        )
        Spacer(modifier = Modifier.height(AppSpacing.tight))
        AppText(
            text = if (hasCategories) {
                "点击右下角「录入新句」，把喜欢的句子收进来。"
            } else {
                "先到「分类管理」建一个目录，再录入第一句。"
            },
            role = AppTextRole.bodySecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
    }
}
