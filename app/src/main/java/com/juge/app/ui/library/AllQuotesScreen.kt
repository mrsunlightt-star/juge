package com.juge.app.ui.library

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.juge.app.R
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppMenuItem
import com.juge.app.ui.AppText
import com.juge.app.ui.DialogSystemBarsFollowTheme
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.categoryChipSelected
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.darkBg
import com.juge.app.ui.theme.fieldBg
import com.juge.app.ui.theme.paperTexture
import com.juge.app.ui.theme.selectBlue
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textPrimary
import com.juge.app.ui.theme.textSecondary
import com.juge.app.ui.theme.textTertiary
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * 全部金句库页（2026-12 跟进鸿蒙版 ad747b0）。
 *
 * 条目正文继续承担「应用金句」，右侧更多菜单承担复制、编辑、收藏与删除。
 * 搜索、收藏/分类筛选、排序与多选只影响本页阅读与整理，不改动桌面组件的绑定：
 * - 收藏：条目菜单 + 「★ 收藏」筛选；
 * - 排序：当前顺序 / 按添加时间 / 按目录；
 * - 多选：批量移到目录或删除；
 * - 空态给「清除搜索 / 查看全部金句」两条退路；
 * - 右下角「+」录入新句，保存或取消后回到本页。
 *
 * 分类的重命名 / 删除仍收在这一页：长按顶部分类标签弹出菜单——「跃然纸上」的分类条
 * 把长按留给拖动排序，不再同时承担弹菜单的职责，两个手势各归一处。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun AllQuotesScreen(
    reminders: List<Reminder>,
    categories: List<Category>,
    /** 金句库是否已完成首次加载：未加载时不要拿首帧空列表对账选中集 */
    isLoaded: Boolean = true,
    /** 金句 id → 正在使用它的组件编号（1 起） */
    widgetUsageByReminderId: Map<Long, List<Int>> = emptyMap(),
    onPick: (Reminder) -> Unit,
    onEditReminder: (Reminder) -> Unit = {},
    onAddReminder: () -> Unit = {},
    onToggleFavorite: (Reminder) -> Unit = {},
    onDeleteReminder: (Long) -> Unit = {},
    onDeleteReminders: suspend (List<Long>) -> Unit = {},
    onMoveRemindersToCategory: suspend (List<Long>, Long) -> Unit = { _, _ -> },
    onRenameCategory: (Category) -> Unit,
    onDeleteCategory: (Category) -> Unit,
    onDismiss: () -> Unit,
) {
    // 与「全部风格」页相同：全屏 Dialog 的窗口独立于 Activity，状态栏图标明暗需自己跟随主题
    DialogSystemBarsFollowTheme()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val toast: (String) -> Unit = { message ->
        Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    }

    var query by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var favoriteOnly by rememberSaveable { mutableStateOf(false) }
    /** 0 = 当前手动顺序，1 = 按添加时间，2 = 按目录 */
    var sortMode by rememberSaveable { mutableStateOf(0) }

    var selectionActive by rememberSaveable { mutableStateOf(false) }
    var selectedIds by rememberSaveable { mutableStateOf(emptyList<Long>()) }

    // 分类长按菜单：重命名 / 删除（本页内浮层，锚点用 dialog 根坐标）
    var menuCategory by remember { mutableStateOf<Category?>(null) }
    var menuCategoryAnchor by remember { mutableStateOf(Offset.Zero) }
    // 条目「⋯」菜单
    var quoteMenuFor by remember { mutableStateOf<Reminder?>(null) }
    var quoteMenuAnchor by remember { mutableStateOf(Offset.Zero) }
    // 排序菜单
    var showSortMenu by remember { mutableStateOf(false) }
    var sortMenuAnchor by remember { mutableStateOf(Offset.Zero) }

    // 删除确认与批量整理
    var deletingQuote by remember { mutableStateOf<Reminder?>(null) }
    var showDeleteSelected by rememberSaveable { mutableStateOf(false) }
    var showMoveSelected by rememberSaveable { mutableStateOf(false) }
    var moveTargetCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var batchSaving by remember { mutableStateOf(false) }
    val moveTargetCategory = moveTargetCategoryId?.let { id -> categories.find { it.id == id } }

    val categoryNames = remember(categories) { categories.associate { it.id to it.name } }
    val categoryRanks = remember(categories) {
        categories.mapIndexed { index, category -> category.id to index }.toMap()
    }
    val favoriteCount = remember(reminders) { reminders.count { it.isFavorite } }

    // 正在筛选的分类被删掉后回到「全部」，避免落在空结果上
    LaunchedEffect(categories) {
        if (selectedCategoryId != null && categories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = null
        }
    }
    // 列表更新（删除/移动/收藏）后把已经不存在的 id 从选中集里摘掉。
    // 必须等 isLoaded 之后再对账：旋转/改字号重建后首帧 reminders 为空列表，
    // rememberSaveable 刚恢复出来的选中集会被立刻清空（与 LibraryTabContent 同一真机问题）。
    LaunchedEffect(reminders, isLoaded) {
        if (!isLoaded) return@LaunchedEffect
        if (selectedIds.isNotEmpty()) {
            val existing = reminders.mapTo(HashSet()) { it.id }
            selectedIds = selectedIds.filter { it in existing }
        }
        // 选中集已空时，批量删除/移动弹窗没有可操作对象，自动收起避免出现「删除这 0 条」
        if (selectedIds.isEmpty()) {
            showDeleteSelected = false
            showMoveSelected = false
        }
    }

    val visible = remember(reminders, query, selectedCategoryId, favoriteOnly, sortMode, categories) {
        val keyword = query.trim()
        val filtered = reminders.filter { reminder ->
            (!favoriteOnly || reminder.isFavorite) &&
                (selectedCategoryId == null || reminder.categoryId == selectedCategoryId) &&
                (keyword.isBlank() || reminder.content.contains(keyword, ignoreCase = true))
        }
        when (sortMode) {
            1 -> filtered.sortedWith(
                compareByDescending<Reminder> { it.createdAt }.thenByDescending { it.id }
            )
            2 -> filtered.sortedWith(
                compareBy<Reminder> { categoryRanks[it.categoryId] ?: Int.MAX_VALUE }
                    .thenByDescending { it.createdAt }
                    .thenByDescending { it.id }
            )
            else -> filtered
        }
    }

    fun sortLabel(): String = when (sortMode) {
        1 -> "按添加时间"
        2 -> "按目录"
        else -> "当前顺序"
    }

    @Composable
    fun sortMenuItem(label: String, mode: Int): AppMenuItem = AppMenuItem(
        iconRes = AppIcons.check,
        label = if (sortMode == mode) "✓ $label" else label,
        iconTint = accentBlue,
        showIcon = false,
        onClick = {
            sortMode = mode
            showSortMenu = false
        },
    )

    fun isSelected(id: Long): Boolean = id in selectedIds

    fun enterSelection(initial: Long) {
        selectionActive = true
        selectedIds = if (initial > 0) listOf(initial) else emptyList()
        quoteMenuFor = null
    }

    fun exitSelection() {
        selectionActive = false
        selectedIds = emptyList()
        showDeleteSelected = false
        showMoveSelected = false
        moveTargetCategoryId = null
    }

    fun toggleSelection(id: Long) {
        selectedIds = if (id in selectedIds) selectedIds - id else selectedIds + id
    }

    fun allVisibleSelected(): Boolean =
        visible.isNotEmpty() && visible.all { it.id in selectedIds }

    fun toggleSelectAll() {
        if (visible.isEmpty()) return
        val visibleIds = visible.map { it.id }
        selectedIds = if (allVisibleSelected()) {
            selectedIds.filterNot { it in visibleIds }
        } else {
            (selectedIds + visibleIds).distinct()
        }
    }

    fun copyQuote(reminder: Reminder) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText("句阁金句", reminder.content))
        toast("已复制金句")
    }

    BackHandler(enabled = menuCategory != null) { menuCategory = null }
    BackHandler(enabled = quoteMenuFor != null) { quoteMenuFor = null }
    BackHandler(enabled = showSortMenu) { showSortMenu = false }
    BackHandler(enabled = selectionActive) { exitSelection() }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(darkBg)
                .paperTexture()
                .statusBarsPadding()
                // 全屏 Dialog 没有系统栏自动让位，底部内容要避开手势条
                .navigationBarsPadding()
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Row(
                    modifier = Modifier
                        .height(48.dp)
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (selectionActive) "退出多选" else "返回跃然纸上",
                        ) {
                            if (selectionActive) exitSelection() else onDismiss()
                        }
                        .padding(horizontal = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AppIcon(
                        res = AppIcons.arrowBack,
                        contentDescription = null,
                        tint = textPrimary,
                        size = 20.dp,
                    )
                    AppText(
                        text = if (selectionActive) "取消" else "返回",
                        role = AppTextRole.body,
                    )
                }
                AppText(
                    text = if (selectionActive) {
                        "已选择 ${selectedIds.size} 条"
                    } else {
                        "全部金句 · ${reminders.size}"
                    },
                    role = AppTextRole.title,
                    modifier = Modifier.weight(1f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (selectionActive) {
                    Text(
                        text = "完成",
                        style = AppType.link,
                        color = accentBlue,
                        modifier = Modifier
                            .clickable(onClickLabel = "完成多选") { exitSelection() }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                    )
                }
            }

            if (selectionActive) {
                AllQuotesSelectionBar(
                    count = selectedIds.size,
                    allSelected = allVisibleSelected(),
                    canSelect = visible.isNotEmpty(),
                    canAct = selectedIds.isNotEmpty() && !batchSaving,
                    onToggleAll = { toggleSelectAll() },
                    onMove = {
                        moveTargetCategoryId = null
                        showMoveSelected = true
                    },
                    onDelete = { showDeleteSelected = true },
                )
            } else {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.screen)
                        .height(40.dp)
                        // 页面底色与 surfaceSubtle 太接近；搜索框用字段底色并补描边，
                        // 否则浅色主题下输入区域会与页面背景融在一起。
                        .clip(AppShape.button)
                        .background(fieldBg)
                        .border(1.dp, borderBlue, AppShape.button)
                        .padding(start = 12.dp, end = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    BasicTextField(
                        value = query,
                        onValueChange = { query = it },
                        singleLine = true,
                        textStyle = AppType.body.copy(color = textPrimary),
                        cursorBrush = SolidColor(accentBlue),
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                        modifier = Modifier.weight(1f),
                    ) { inner ->
                        if (query.isEmpty()) {
                            AppText(
                                text = "搜索金句内容",
                                role = AppTextRole.caption,
                                color = textTertiary,
                                maxLines = 1,
                            )
                        } else {
                            inner()
                        }
                    }
                    if (query.isNotEmpty()) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .clickable(role = Role.Button, onClickLabel = "清除搜索") {
                                    query = ""
                                },
                            contentAlignment = Alignment.Center,
                        ) {
                            AppIcon(
                                res = AppIcons.close,
                                contentDescription = "清除搜索",
                                tint = textSecondary,
                                size = 14.dp,
                            )
                        }
                    }
                }

                FlowRow(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.screen, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    AppFilterChip(
                        selected = selectedCategoryId == null && !favoriteOnly && query.isBlank(),
                        label = "全部 ${reminders.size}",
                        textStyle = AppType.badge,
                        containerColor = surfaceSubtle,
                        selectedContainerColor = categoryChipSelected,
                        onClick = {
                            selectedCategoryId = null
                            favoriteOnly = false
                            query = ""
                        },
                    )
                    AppFilterChip(
                        selected = favoriteOnly,
                        label = "★ 收藏 $favoriteCount",
                        textStyle = AppType.badge,
                        containerColor = surfaceSubtle,
                        selectedContainerColor = categoryChipSelected,
                        onClick = { favoriteOnly = !favoriteOnly },
                    )
                    categories.forEach { category ->
                        val count = reminders.count { it.categoryId == category.id }
                        // 长按分类标签 → 重命名 / 删除；单击仍是筛选。
                        // 与「跃然纸上」分类条共用长按检测器，但那边长按只用于拖动排序。
                        var chipRootPos by remember { mutableStateOf(Offset.Zero) }
                        Box(
                            modifier = Modifier
                                .onGloballyPositioned {
                                    val pos = it.positionInRoot()
                                    if (pos != chipRootPos) chipRootPos = pos
                                }
                                .longPressMenuDragGestures(
                                    key = category.id,
                                    // 单击交给 chip 自己的 onClick
                                    onTap = null,
                                    onLongPress = { local ->
                                        quoteMenuFor = null
                                        showSortMenu = false
                                        menuCategory = category
                                        menuCategoryAnchor = chipRootPos + local
                                    },
                                    // 本页不排序：长按后按住不动菜单保持，移动也只吞掉事件
                                    onDragStart = {},
                                    onDrag = {},
                                    onDragEnd = {},
                                    onDragCancel = {},
                                )
                        ) {
                            AppFilterChip(
                                selected = selectedCategoryId == category.id,
                                label = "${category.name} $count",
                                textStyle = AppType.badge,
                                containerColor = surfaceSubtle,
                                selectedContainerColor = categoryChipSelected,
                                onClick = { selectedCategoryId = category.id },
                            )
                        }
                    }
                }

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = AppSpacing.screen)
                        .height(36.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    AppText(
                        text = "共 ${visible.size} 条",
                        role = AppTextRole.captionSecondary,
                    )
                    Spacer(modifier = Modifier.weight(1f))
                    Row(
                        modifier = Modifier
                            .height(36.dp)
                            .clip(AppShape.button)
                            .clickable(role = Role.Button, onClickLabel = "选择排序方式") {
                                quoteMenuFor = null
                                menuCategory = null
                                showSortMenu = true
                            }
                            .onGloballyPositioned { coordinates ->
                                val pos = coordinates.positionInRoot()
                                sortMenuAnchor = pos + Offset(
                                    coordinates.size.width / 2f,
                                    coordinates.size.height.toFloat(),
                                )
                            }
                            .padding(horizontal = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        AppText(
                            text = "排序：${sortLabel()}",
                            role = AppTextRole.captionSecondary,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        AppIcon(
                            res = AppIcons.chevronDown,
                            contentDescription = null,
                            tint = textSecondary,
                            size = 12.dp,
                        )
                    }
                }
            }

            // 列表始终渲染：多选模式下顶部换成选择工具条，下方仍要能看到并勾选金句。
            // 旧实现把 LazyColumn 放进了 else（非多选）分支，进入多选后整块列表消失。
            LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f),
                    contentPadding = PaddingValues(
                        start = AppSpacing.screen,
                        end = AppSpacing.screen,
                        top = 4.dp,
                        bottom = 88.dp,
                    ),
                ) {
                    items(visible, key = { it.id }) { reminder ->
                        QuoteRow(
                            reminder = reminder,
                            categoryName = categoryNames[reminder.categoryId] ?: "普通",
                            usedBy = widgetUsageByReminderId[reminder.id].orEmpty(),
                            selectionActive = selectionActive,
                            selected = isSelected(reminder.id),
                            menuOpen = quoteMenuFor?.id == reminder.id,
                            onTap = {
                                if (selectionActive) toggleSelection(reminder.id) else onPick(reminder)
                            },
                            onToggleSelection = { toggleSelection(reminder.id) },
                            onMenu = { anchor ->
                                menuCategory = null
                                showSortMenu = false
                                quoteMenuFor = reminder
                                quoteMenuAnchor = anchor
                            },
                        )
                    }
                    if (visible.isEmpty()) {
                        item {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 40.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                AppText(
                                    text = "没有匹配的金句",
                                    role = AppTextRole.bodySecondary,
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    if (query.isNotBlank()) {
                                        EmptyAction(text = "清除搜索") { query = "" }
                                    }
                                    if (selectedCategoryId != null || favoriteOnly) {
                                        EmptyAction(text = "查看全部金句") {
                                            selectedCategoryId = null
                                            favoriteOnly = false
                                            query = ""
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
        }

        val confirmOpen = deletingQuote != null || showDeleteSelected || showMoveSelected
        if (!selectionActive && !confirmOpen && quoteMenuFor == null && !showSortMenu) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    // 全屏 Dialog 没有系统栏自动让位：FAB 必须避开底部导航栏/手势条
                    .navigationBarsPadding()
                    .padding(24.dp)
                    .size(56.dp)
                    .shadow(elevation = 6.dp, shape = CircleShape, clip = false)
                    .clip(CircleShape)
                    .background(selectBlue)
                    .clickable(role = Role.Button, onClickLabel = "录入新句") { onAddReminder() },
                contentAlignment = Alignment.Center,
            ) {
                AppIcon(
                    res = AppIcons.add,
                    contentDescription = "录入新句",
                    tint = Color.White,
                    size = 24.dp,
                )
            }
        }

        // 条目「⋯」菜单：复制 / 编辑 / 多选 / 收藏 / 删除
        // 分享暂不提供：现有隐私政策明确承诺「不提供内容分享功能」，保持文案与行为一致。
        val quoteMenuTarget = quoteMenuFor
        if (quoteMenuTarget != null) {
            ContextMenuOverlay(
                anchorInRoot = quoteMenuAnchor,
                items = listOf(
                    AppMenuItem(AppIcons.edit, "复制", accentBlue, showIcon = false) {
                        copyQuote(quoteMenuTarget)
                    },
                    AppMenuItem(AppIcons.edit, "编辑金句", accentBlue, showIcon = false) {
                        onEditReminder(quoteMenuTarget)
                    },
                    AppMenuItem(AppIcons.list, "多选", accentBlue, showIcon = false) {
                        enterSelection(quoteMenuTarget.id)
                    },
                    AppMenuItem(
                        AppIcons.check,
                        if (quoteMenuTarget.isFavorite) "取消收藏" else "收藏",
                        accentBlue,
                        showIcon = false,
                    ) {
                        onToggleFavorite(quoteMenuTarget)
                    },
                    AppMenuItem(
                        AppIcons.delete,
                        "删除金句",
                        dangerRed,
                        dangerRed,
                        showIcon = false,
                    ) {
                        deletingQuote = quoteMenuTarget
                    },
                ),
                onDismiss = { quoteMenuFor = null },
            )
        }

        // 排序菜单
        if (showSortMenu) {
            ContextMenuOverlay(
                anchorInRoot = sortMenuAnchor,
                items = listOf(
                    sortMenuItem("当前顺序", 0),
                    sortMenuItem("按添加时间", 1),
                    sortMenuItem("按目录", 2),
                ),
                onDismiss = { showSortMenu = false },
            )
        }

        // 分类长按菜单：重命名 / 删除
        val menuCategoryTarget = menuCategory
        if (menuCategoryTarget != null) {
            ContextMenuOverlay(
                anchorInRoot = menuCategoryAnchor,
                items = listOf(
                    AppMenuItem(R.drawable.ic_symbol_edit_square, "重命名", accentBlue, showIcon = false) {
                        menuCategory = null
                        onRenameCategory(menuCategoryTarget)
                    },
                    AppMenuItem(R.drawable.ic_symbol_delete, "删除", dangerRed, dangerRed, showIcon = false) {
                        menuCategory = null
                        onDeleteCategory(menuCategoryTarget)
                    },
                ),
                onDismiss = { menuCategory = null },
            )
        }

        // 单条删除确认：与文库页同一套二次确认，避免菜单里一次误触直接删库
        DeleteReminderDialog(
            show = deletingQuote != null,
            reminder = deletingQuote,
            onConfirm = {
                val target = deletingQuote
                deletingQuote = null
                if (target != null) onDeleteReminder(target.id)
            },
            onDismiss = { deletingQuote = null },
        )

        // 批量删除
        DeleteSelectedRemindersDialog(
            show = showDeleteSelected,
            reminders = reminders.filter { it.id in selectedIds },
            isDeleting = batchSaving,
            onConfirm = {
                if (!batchSaving) {
                    val ids = selectedIds.toList()
                    if (ids.isNotEmpty()) {
                        batchSaving = true
                        scope.launch {
                            try {
                                onDeleteReminders(ids)
                                showDeleteSelected = false
                                exitSelection()
                                toast("已删除 ${ids.size} 条金句")
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                toast("删除失败，请重试")
                            } finally {
                                batchSaving = false
                            }
                        }
                    }
                }
            },
            onDismiss = { if (!batchSaving) showDeleteSelected = false },
        )

        // 批量移到目录
        MoveRemindersToCategoryDialog(
            show = showMoveSelected,
            count = selectedIds.size,
            categories = categories,
            selectedCategory = moveTargetCategory,
            onSelectCategory = { moveTargetCategoryId = it.id },
            isSaving = batchSaving,
            onConfirm = {
                val target = moveTargetCategory
                if (!batchSaving && target != null) {
                    val ids = selectedIds.toList()
                    if (ids.isNotEmpty()) {
                        batchSaving = true
                        scope.launch {
                            try {
                                onMoveRemindersToCategory(ids, target.id)
                                showMoveSelected = false
                                exitSelection()
                                toast("已移动 ${ids.size} 条金句")
                            } catch (cancelled: CancellationException) {
                                throw cancelled
                            } catch (error: Exception) {
                                toast("移动失败，请重试")
                            } finally {
                                batchSaving = false
                            }
                        }
                    }
                }
            },
            onDismiss = { if (!batchSaving) showMoveSelected = false },
        )
    }
}

/** 选择模式工具条：计数 / 全选，以及批量归类与删除两颗并列动作。 */
@Composable
private fun AllQuotesSelectionBar(
    count: Int,
    allSelected: Boolean,
    canSelect: Boolean,
    canAct: Boolean,
    onToggleAll: () -> Unit,
    onMove: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen, vertical = 6.dp)
            .clip(AppShape.card)
            .background(surfaceSubtle)
            .padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            AppText(
                text = if (count > 0) "已选择 $count 条" else "选择金句",
                role = AppTextRole.bodyStrong,
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = if (allSelected) "取消全选" else "全选",
                style = AppType.link,
                color = if (canSelect) accentBlue else textTertiary,
                modifier = Modifier
                    .clickable(enabled = canSelect, onClickLabel = if (allSelected) "取消全选" else "全选") {
                        onToggleAll()
                    }
                    .padding(horizontal = 8.dp, vertical = 10.dp),
            )
        }
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            SelectionPill(
                iconRes = AppIcons.list,
                label = "移到目录",
                tint = accentBlue,
                enabled = canAct,
                modifier = Modifier.weight(1f),
                onClick = onMove,
            )
            SelectionPill(
                iconRes = AppIcons.delete,
                label = "删除",
                tint = dangerRed,
                enabled = canAct,
                modifier = Modifier.weight(1f),
                onClick = onDelete,
            )
        }
    }
}

@Composable
private fun SelectionPill(
    iconRes: Int,
    label: String,
    tint: Color,
    enabled: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(AppShape.pill)
            .background(cardBg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        AppIcon(res = iconRes, contentDescription = null, tint = tint, size = 16.dp)
        Spacer(modifier = Modifier.width(6.dp))
        AppText(text = label, role = AppTextRole.bodyStrong, color = tint)
    }
}

/** 金句条目：分类/收藏/在用组件一行，正文一行，右侧「⋯」菜单。 */
@Composable
private fun QuoteRow(
    reminder: Reminder,
    categoryName: String,
    usedBy: List<Int>,
    selectionActive: Boolean,
    selected: Boolean,
    menuOpen: Boolean,
    onTap: () -> Unit,
    onToggleSelection: () -> Unit,
    onMenu: (Offset) -> Unit,
) {
    var menuAnchor by remember { mutableStateOf(Offset.Zero) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(if (selectionActive && selected) surfaceSubtle else Color.Transparent),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .then(
                    if (selectionActive) {
                        // 整行就是一个复选开关：TalkBack 能读出已选/未选，热区覆盖整行
                        Modifier.toggleable(
                            value = selected,
                            role = Role.Checkbox,
                            onValueChange = { onToggleSelection() },
                        ).semantics(mergeDescendants = true) {}
                    } else {
                        Modifier
                    }
                )
                .padding(vertical = 14.dp),
            verticalAlignment = Alignment.Top,
        ) {
            if (selectionActive) {
                SelectionMarker(
                    selected = selected,
                    modifier = Modifier.padding(top = 2.dp),
                )
                Spacer(modifier = Modifier.width(10.dp))
            }
            Column(
                modifier = Modifier
                    .weight(1f)
                    .then(
                        if (selectionActive) {
                            Modifier
                        } else {
                            Modifier.clickable(
                                role = Role.Button,
                                onClickLabel = "应用这句金句",
                            ) { onTap() }
                        }
                    ),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    AppText(
                        text = categoryName,
                        role = AppTextRole.listSectionLabel,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (reminder.isFavorite) {
                        AppText(
                            text = "★",
                            role = AppTextRole.badgeOnFill,
                            color = accentBlue,
                            maxLines = 1,
                        )
                    }
                    if (usedBy.isNotEmpty()) {
                        AppText(
                            text = "· 组件 ${usedBy.joinToString("、")} 在用",
                            role = AppTextRole.micro,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
                AppText(text = reminder.content, role = AppTextRole.quoteSerif)
            }
            if (!selectionActive) {
                Box(
                    modifier = Modifier
                        .size(44.dp)
                        .clip(CircleShape)
                        .background(if (menuOpen) surfaceSubtle else Color.Transparent)
                        .onGloballyPositioned { coordinates ->
                            val pos = coordinates.positionInRoot()
                            menuAnchor = pos + Offset(
                                coordinates.size.width / 2f,
                                coordinates.size.height.toFloat(),
                            )
                        }
                        .clickable(role = Role.Button, onClickLabel = "更多金句操作") {
                            onMenu(menuAnchor)
                        },
                    contentAlignment = Alignment.Center,
                ) {
                    AppIcon(
                        res = AppIcons.moreVertical,
                        contentDescription = "更多金句操作",
                        tint = textSecondary,
                        size = 20.dp,
                    )
                }
            }
        }
        HorizontalDivider(color = borderBlue, thickness = 1.dp)
    }
}

/** 选择态复选框：未选＝空心圆，已选＝蓝底白勾。 */
@Composable
private fun SelectionMarker(
    selected: Boolean,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier = modifier
            .size(22.dp)
            .clip(CircleShape)
            .background(if (selected) selectBlue else Color.Transparent)
            .border(1.dp, if (selected) selectBlue else borderBlue, CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        if (selected) {
            AppIcon(
                res = AppIcons.checkSmall,
                contentDescription = null,
                tint = Color.White,
                size = 13.dp,
            )
        }
    }
}

@Composable
private fun EmptyAction(text: String, onClick: () -> Unit) {
    Text(
        text = text,
        style = AppType.link,
        color = accentBlue,
        modifier = Modifier
            .clip(AppShape.pill)
            .background(surfaceSubtle)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 9.dp),
    )
}
