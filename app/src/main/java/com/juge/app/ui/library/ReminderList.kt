package com.juge.app.ui.library

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.border
import androidx.compose.foundation.background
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
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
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
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppSectionCard
import com.juge.app.ui.AppText
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.textTertiary
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.surfaceSubtle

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
    // 同一分类只在该分类第一条显示分类名
    val firstIndexByCategory = remember(displayList) {
        buildMap<Long, Int> {
            displayList.forEachIndexed { index, reminder ->
                if (!containsKey(reminder.categoryId)) put(reminder.categoryId, index)
            }
        }
    }

    DragAutoScrollEffect(state = dragState, listState = listState)

    // 数据异步到达后从列表头开始看，不停在中间位置。
    // 只在「数据第一次到位」时回到顶部。不能把 displayList.size 放进 key：
    // 删除中段一条金句也会触发，列表会从用户正看的位置跳回「句子 1」。
    // 换分类仍由上面的 selectedCategoryId effect 负责；增删后由 LazyColumn 的 key 锚定原位。
    LaunchedEffect(isLoaded) {
        if (isLoaded && displayList.isNotEmpty() &&
            (listState.firstVisibleItemIndex != 0 || listState.firstVisibleItemScrollOffset != 0)
        ) {
            listState.scrollToItem(0)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = AppSpacing.screen),
        // 补丁 6：条目之间改由条目自带的发丝线分隔，不再留 12dp 卡缝。
        verticalArrangement = Arrangement.spacedBy(0.dp),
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
                val showCategoryLabel = firstIndexByCategory[reminder.categoryId] == index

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
                // 按下回执：这张卡是裸 pointerInput（要同时分辨长按 / 拖拽 / 滚动），
                // 既没有水波纹也没有 bouncyPress 挂载点，此前按下这一帧毫无视觉反馈。
                // 这里补一个「按住内缩」的缩放，由下面的观察者驱动（不消费事件）。
                var isPressed by remember { mutableStateOf(false) }
                val pressScale by animateFloatAsState(
                    targetValue = if (isPressed) 0.985f else 1f,
                    animationSpec = AppMotion.press,
                    label = "quoteCardPress",
                )
                ReminderEntry(
                    modifier = Modifier
                        .fillMaxWidth()
                        // 卡片正文直接参与布局，绝不能藏在可跳过的入场可见性动画里。
                        // 分类快速切换时，旧的 AnimatedVisibility 状态会被打断并保留占位，
                        // 形成“中间金句空白、上下卡片还在”的稳定故障。
                        // 拖拽项上抬 zIndex；其余卡片也不加 animateItem：
                        // 让位已由 graphicsLayer 承担，落位结束后顺序与让位同帧切换，
                        // 再叠一层 placement 动画只会让卡片「先跳再滑」。
                        .then(if (isDragItem) Modifier.zIndex(1f) else Modifier)
                        // 只在 Initial 阶段「看」指针，不做任何 consume：
                        // 长按菜单、拖拽排序、单击应用三套判定完全不受影响。
                        // 超过 touch slop 立刻撤销按下态——滚动列表时卡片不该一直缩着。
                        .pointerInput(reminder.id) {
                            awaitEachGesture {
                                awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                                isPressed = true
                                var traveled = 0f
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull() ?: break
                                    traveled += change.positionChange().getDistance()
                                    if (traveled > viewConfiguration.touchSlop) break
                                    if (event.changes.none { it.pressed }) break
                                }
                                isPressed = false
                            }
                        }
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
                            // 拖拽/落位期间整项作为一张临时「浮卡」：去卡片化后的普通条目
                            // 是透明纸面，拖动时与下方条目重叠会透出两层正文（用户反馈）。
                            // 这里连同阴影轮廓一起切成圆角卡面，背景色由 ReminderEntry 铺底。
                            shape = if (isDragItem) AppShape.button else RectangleShape
                            clip = isDragItem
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
                            // 抬起（拖拽）优先于按下；两者都停用时回到 1
                            val s = if (lifted) 1.03f else pressScale
                            scaleX = s
                            scaleY = s
                            // 抬起加一层实影：graphicsLayer 的 shadowElevation 只在
                            // 有数值时画，落回 0 时与卡片自身的弥散阴影并存无冲突
                            shadowElevation = if (lifted) 16.dp.toPx() else 0f
                        },
                    // 补丁 6：去卡片化——条目不再是「白卡 + 圆角 + 阴影」的容器，
                    // 改为纸面条目（发丝线分隔）。选中仍不染底色，回执只放在右上角复选框上。
                    selected = isSelected,
                    dragging = isDragItem,
                ) {
                    if (showCategoryLabel || selectionMode) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (showCategoryLabel) {
                                AppText(
                                    text = catName,
                                    // 分类名不是可点元素，用次级灰——蓝色只表示「能点」
                                    role = AppTextRole.listSectionLabel,
                                )
                            } else {
                                Spacer(modifier = Modifier.weight(1f))
                            }
                            if (selectionMode) {
                                SelectionCheck(selected = isSelected)
                            }
                        }
                        Spacer(modifier = Modifier.height(4.dp))
                    }
                    AppText(
                        text = reminder.content,
                        role = AppTextRole.quoteSerif
                    )
                    // 出处独立成行：原先它被写在正文末尾，折行后与正文粘成一句，
                    // 读者分不清哪是引文、哪是作者（v9 起出处存在 source 列）。
                    // 用 caption 档（12sp 三级灰）而不是正文档——出处是注脚，不是内容。
                    // 位置固定在文本栏右端（用户 2026-12-26 定案）：不论正文长短、出处本身
                    // 多长，一律贴右，与桌面组件里出处的右对齐保持同一套读法。
                    if (reminder.source.isNotBlank()) {
                        Spacer(modifier = Modifier.height(2.dp))
                        AppText(
                            text = "—— " + reminder.source,
                            role = AppTextRole.caption,
                            modifier = Modifier.fillMaxWidth(),
                            textAlign = TextAlign.End,
                        )
                    }
                }
            }
        }
        // 协议、许可与备案入口已集中到「我的」页；这里只保留底部留白，
        // 让最后一条金句滚到底时不被「录入新句」悬浮按钮压住。
        // 高度从按钮几何推导，改按钮尺寸/边距时不会漏改这里。
        if (isLoaded) {
            item(key = "fab_clearance") {
                Spacer(modifier = Modifier.height(LibraryFabMetrics.listBottomClearance))
            }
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
/**
 * 金句条目（补丁 6 的去卡片化容器）。
 *
 * 与 [AppSectionCard] 的区别只在「壳」：不发阴影、不铺整块白底、不给 16dp 圆角，
 * 只在条目底部画一条发丝线。列表因此读起来是「纸面上的一组引文」，而不是
 * 「堆在页面上的组件卡」。内容排布、语义合并、拖拽手势全部由调用方传入的
 * modifier / content 承担，这一层不做任何逻辑。
 */
@Composable
private fun ReminderEntry(
    modifier: Modifier = Modifier,
    selected: Boolean,
    dragging: Boolean = false,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit,
) {
    // 拖动中的条目必须是不透明底：条目已去卡片化，透明纸面叠在其他条目上会透出
    // 下层正文（上下拖动时两段文字重影）。其它状态保持纸面条目，不染底色。
    val background = when {
        dragging -> cardBg
        selected -> surfaceSubtle.copy(alpha = 0.6f)
        else -> Color.Transparent
    }
    Column(
        modifier = modifier
            .background(background, if (dragging) AppShape.button else RectangleShape)
            // 分割线上下各有这一份内边距，分类标签到分割线的距离 = 2 × vertical。
            // 2026-12 用户反馈太大：14dp → 7dp，间距由 28dp 收到 14dp。
            .padding(horizontal = 2.dp, vertical = 7.dp),
    ) {
        content()
        Spacer(modifier = Modifier.height(12.dp))
        // 拖拽浮卡内不画条目发丝线，但保留占位以维持条目高度不变（避免拖拽中重排跳动）
        HorizontalDivider(
            color = if (dragging) Color.Transparent else borderBlue.copy(alpha = 0.6f),
            thickness = 1.dp,
        )
    }
}

@Composable
private fun SelectionCheck(selected: Boolean) {
    if (selected) {
        Surface(
            shape = AppShape.check,
            color = selectBlue,
            modifier = Modifier.size(20.dp),
        ) {
            // 20dp 方框内留 3dp 内边距后只剩 14dp：图标自身要按 14dp 画，
            // 否则默认 24dp 会被裁掉一圈笔画。
            AppIcon(
                res = AppIcons.checkSmall,
                contentDescription = "已选择",
                tint = Color.White,
                size = 14.dp,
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
        AppIcon(
            res = AppIcons.book,
            contentDescription = null,
            tint = textTertiary,
            size = 34.dp,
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
                "点右下角「录入新句」，在弹窗里先新建一个分类目录。"
            },
            role = AppTextRole.bodySecondary,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(horizontal = 24.dp)
        )
    }
}
