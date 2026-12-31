package com.juge.app.ui.library

import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.juge.app.R
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.Category
import com.juge.app.data.QuoteAttribution
import com.juge.app.data.Reminder
import com.juge.app.data.WidgetConfig
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppMenuItem
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.categoryChipSelected
import com.juge.app.ui.theme.dangerRed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

private enum class CategoryDialogOrigin { AddReminder, EditReminder, None }

private suspend fun saveLibraryEntry(block: suspend () -> Unit): String? = try {
    block()
    null
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Timber.e(error, "Library save failed")
    // 分类重名这类「用户能自己改」的失败，直接把原因说出来；
    // 其余（磁盘满、数据库坏了、SQLite 原始报错）一律走通用文案 ——
    // 把 "write failed" 这类内部信息显示给用户既看不懂，也没有下一步。
    error.message
        ?.takeIf { msg ->
            msg.isNotBlank() && msg.length <= 40 &&
                listOf("同名", "不能为空", "过长", "最多").any { msg.contains(it) }
        }
        ?: "保存失败，请重试，输入内容已保留"
}

// --- 子Tab：我的文库内容 ---
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryTabContent(
    categories: List<Category>,
    reminders: List<Reminder>,
    /** 全部配置行：用于把「组件 → 配置」对上「金句」并标注谁在用（补丁 6） */
    widgetConfigs: List<WidgetConfig> = emptyList(),
    isLoaded: Boolean,
    selectedCategory: Category?,
    editingReminder: Reminder?,
    onEditReminderRequest: (Reminder?) -> Unit,
    onCategorySelect: (Category?) -> Unit,
    onAddCategory: suspend (String) -> Category,
    onDeleteCategory: (Long) -> Unit,
    onRenameCategory: suspend (Long, String) -> Unit,
    /** 金句拖拽排序落库：参数为全局新顺序的 id 序列 */
    onReorderReminders: (List<Long>) -> Unit,
    /** 分类拖拽排序落库：参数为新顺序的 id 序列 */
    onReorderCategories: (List<Long>) -> Unit,
    onAddReminder: suspend (String, Long) -> Unit,
    onEditReminderSave: suspend (Long, String, Long) -> Unit,
    /** 收藏/取消收藏：入口在「全部金句」页的条目菜单与收藏筛选 */
    onToggleFavorite: (Reminder) -> Unit = {},
    onDeleteReminder: (Long) -> Unit,
    /** 置顶：把这条金句排到列表最前（与拖拽排序同一列） */
    onPinReminder: (Long) -> Unit = {},
    /** 多选批量归类：参数为金句 id 与目标分类 id */
    onMoveRemindersToCategory: suspend (List<Long>, Long) -> Unit,
    /** 多选批量删除 */
    onDeleteReminders: suspend (List<Long>) -> Unit,
    onReminderClick: (Reminder) -> Unit,
    onOpenDoc: (String) -> Unit,
    /** 下拉同步（B 方案：顶栏刷新搬进抽屉后，列表顶部保留一个同链路入口） */
    onPullToSync: (() -> Unit)? = null,
    isSyncing: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var categoryOrigin by remember { mutableStateOf(CategoryDialogOrigin.None) }
    var categorySaving by remember { mutableStateOf(false) }
    var categorySaveError by remember { mutableStateOf<String?>(null) }
    var reminderSaving by remember { mutableStateOf(false) }
    var reminderSaveError by remember { mutableStateOf<String?>(null) }
    var editSaving by remember { mutableStateOf(false) }
    var editSaveError by remember { mutableStateOf<String?>(null) }

    // 补丁 6：「哪个组件在用它」。绑定表里只有组件 id → 配置 id，金句 id 只在
    // 配置行的正文里，所以按「配置正文 == 金句正文」对上——这也是现状真正决定
    // 桌面上显示什么的那份数据。随配置/金句变化刷新，不额外做持久化索引。
    var widgetUsageByReminderId by remember { mutableStateOf<Map<Long, List<Int>>>(emptyMap()) }
    LaunchedEffect(reminders, widgetConfigs) {
        widgetUsageByReminderId = withContext(Dispatchers.IO) {
            val widgetsByConfig = ReminderWidgetProvider.widgetNumbersByConfigId(context)
            reminders.associate { reminder ->
                val usedBy = widgetsByConfig
                    .filterKeys { configId ->
                        widgetConfigs.firstOrNull { it.id == configId }?.content == reminder.content
                    }
                    .values
                    .flatten()
                    .sorted()
                reminder.id to usedBy
            }.filterValues { it.isNotEmpty() }
        }
    }
    var renameSaving by remember { mutableStateOf(false) }
    var renameSaveError by remember { mutableStateOf<String?>(null) }
    // 弹窗的开关同样要跨重建：旋转后弹窗凭空消失，用户会以为操作被取消了。
    var showAddCategoryDialog by rememberSaveable { mutableStateOf(false) }
    var showAddReminderDialog by rememberSaveable { mutableStateOf(false) }
    // 输入草稿用 rememberSaveable：旋转/折叠屏/改字号会重建 Activity，
    // 用 remember 的话用户打到一半的分类名、金句、重命名会当场清空。
    var newCategoryName by rememberSaveable { mutableStateOf("") }
    var newReminderContent by rememberSaveable { mutableStateOf("") }
    // 候选分类只存 id：重建后 categories 是重新读库的新实例，存对象会丢选中。
    // 首次进入默认选第一个分类，与改造前一致。
    var selectedCatForReminderId by rememberSaveable { mutableStateOf<Long?>(null) }
    val selectedCatForReminder: Category? = selectedCatForReminderId
        ?.let { id -> categories.find { it.id == id } }
        ?: if (selectedCatForReminderId == null) categories.firstOrNull() else null

    // 纯文本及分类修改对话框的控制状态
    var editContentField by rememberSaveable { mutableStateOf("") }
    var deletingCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val deletingCategory = deletingCategoryId?.let { id -> categories.find { it.id == id } }
    var deletingReminderId by rememberSaveable { mutableStateOf<Long?>(null) }
    val deletingReminder = deletingReminderId?.let { id -> reminders.find { it.id == id } }
    var editCategorySelectionId by rememberSaveable { mutableStateOf<Long?>(null) }
    val editCategorySelection = editCategorySelectionId?.let { id -> categories.find { it.id == id } }

    // 全部金句库页（「→」）：全屏覆盖层，与个性定制页「全部风格」入口同一形态
    var showAllQuotes by rememberSaveable { mutableStateOf(false) }
    /** 从「全部金句」进入录入/编辑后，表单关闭时要回到这一页 */
    var reopenAllQuotesAfterForm by rememberSaveable { mutableStateOf(false) }
    var renamingCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val renamingCategory = renamingCategoryId?.let { id -> categories.find { it.id == id } }
    var renameCategoryNewName by rememberSaveable { mutableStateOf("") }

    // 金句卡片的长按上下文菜单（编辑/置顶/多选/删除）。
    var quoteMenuFor by remember { mutableStateOf<Reminder?>(null) }
    var menuAnchor by remember { mutableStateOf(Offset.Zero) }
    // 分类标签的长按编辑菜单（重命名 / 向前移动 / 向后移动 / 删除）
    var categoryMenuFor by remember { mutableStateOf<Category?>(null) }
    var categoryMenuAnchor by remember { mutableStateOf(Offset.Zero) }
    // 多选：分类条右侧的清单按钮进入（长按菜单里的「选择」是同一入口的快捷路径），
    // 工具条顶替分类筛选条。
    //
    // 用 rememberSaveable 而不是 remember：旋转/改字号会重建 Activity，
    // 已勾选的条目不能跟着一起消失——用户往往刚勾完十几条准备归类。
    val selection = rememberSaveable(
        saver = Saver<SelectionState, String>(
            save = { it.saveSnapshot() },
            restore = { snapshot -> SelectionState().apply { restore(snapshot) } },
        )
    ) { SelectionState() }
    var showMoveToCategoryDialog by rememberSaveable { mutableStateOf(false) }
    // 批量归类的目标目录与「新增金句」的候选目录分开存：共用一个 id 时，
    // 归类弹窗的「不预选」会把新增弹窗的默认分类一起清掉。
    var moveTargetCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    val moveTargetCategory = moveTargetCategoryId?.let { id -> categories.find { it.id == id } }
    var showDeleteSelectedDialog by rememberSaveable { mutableStateOf(false) }
    var batchSaving by remember { mutableStateOf(false) }
    val closeMenu = {
        quoteMenuFor = null
        categoryMenuFor = null
    }

    /** 分类向前/向后挪一格：重排后把新 id 顺序交给页面落库。 */
    fun moveCategory(target: Category, delta: Int) {
        val from = categories.indexOfFirst { it.id == target.id }
        val to = from + delta
        if (from < 0 || to !in categories.indices) return
        val reordered = categories.toMutableList()
        val moved = reordered.removeAt(from)
        reordered.add(to, moved)
        onReorderCategories(reordered.map { it.id })
    }

    // 选择模式下返回键先退出选择，而不是直接翻页/退出 App
    // 返回键逐层收：先关长按菜单，再退多选，最后才交给系统
    BackHandler(enabled = quoteMenuFor != null || categoryMenuFor != null) { closeMenu() }
    BackHandler(enabled = selection.active) { selection.exit() }

    // 从「全部金句」进入录入/编辑时先收起全屏页：两层 Dialog 同时开着时，
    // 后组合的全句页会盖住表单。表单保存或取消后回到原页（与鸿蒙版同一路径）。
    // 必须等 isLoaded：旋转/重建后首帧 editingReminder 还没从库里解析出来是 null，
    // 若此时就判定「表单已关闭」会把全部金句页提前重开并盖住编辑弹窗。
    LaunchedEffect(isLoaded, editingReminder, showAddReminderDialog) {
        if (!isLoaded) return@LaunchedEffect
        if (reopenAllQuotesAfterForm && editingReminder == null && !showAddReminderDialog) {
            showAllQuotes = true
            reopenAllQuotesAfterForm = false
        }
    }

    LaunchedEffect(editingReminder?.id) {
        editSaveError = null
        if (editingReminder != null) {
            // 编辑框仍是「一个框」：把正文与出处拼回用户熟悉的「正文 —— 出处」形态，
            // 保存时 DbHelper 再拆回两列，往返无损。只预填正文会让出处被静默清空。
            editContentField = QuoteAttribution.join(editingReminder.content, editingReminder.source)
            editCategorySelectionId = editingReminder.categoryId
        }
    }

    // 选中的分类被删掉/换库之后，候选分类会查成 null：回到「第一个」，
    // 否则新增金句弹窗里的分类显示为空，点保存直接被 `category != null` 拦下。
    LaunchedEffect(categories) {
        if (categories.isNotEmpty() &&
            categories.none { it.id == selectedCatForReminderId }
        ) {
            selectedCatForReminderId = categories.first().id
        }
    }

    // 列表更新（删除/移动/外部刷新）后把已经不存在的 id 从选中集里摘掉，
    // 否则「已选择 N 条」会与实际能操作的内容对不上。
    //
    // 必须等 isLoaded 之后再对账：旋转/改字号会重建 Activity，rememberSaveable
    // 先把选择集恢复出来，而 reminders 要等异步读库完成才非空。首帧就拿空列表
    // 去 retainExisting，会把刚恢复的勾选全部清掉（2026-12-07 真机复现：
    // 勾一条→横屏→勾选丢失）。空库时确实没有可保留项，跳过也对。
    LaunchedEffect(reminders, isLoaded) {
        if (!isLoaded) return@LaunchedEffect
        selection.retainExisting(reminders.map { it.id })
    }

    fun saveCategory() {
        if (categorySaving || newCategoryName.isBlank() || categoryNameError(newCategoryName) != null) return
        categorySaving = true
        categorySaveError = null
        scope.launch {
            try {
                categorySaveError = saveLibraryEntry {
                    val category = onAddCategory(newCategoryName)
                    when (categoryOrigin) {
                        CategoryDialogOrigin.AddReminder -> selectedCatForReminderId = category.id
                        CategoryDialogOrigin.EditReminder -> editCategorySelectionId = category.id
                        CategoryDialogOrigin.None -> Unit
                    }
                    newCategoryName = ""
                    showAddCategoryDialog = false
                }
            } finally {
                categorySaving = false
            }
        }
    }

    val filteredReminders = if (selectedCategory == null) {
        reminders
    } else {
        reminders.filter { it.categoryId == selectedCategory.id }
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                // 列表视口让出底部系统导航栏：FAB 自己带了 navigationBarsPadding，
                // 三键导航下若不把列表末端也抬到导航栏之上，最后一条仍会被 FAB 压住。
                .navigationBarsPadding()
        ) {
            if (selection.active) {
                SelectionToolbar(
                    count = selection.selectedIds.size,
                    allSelected = filteredReminders.isNotEmpty() &&
                        filteredReminders.all { it.id in selection.selectedIds },
                    canMove = filteredReminders.isNotEmpty() && !batchSaving,
                    onExit = { selection.exit() },
                    onToggleAll = { selection.toggleAll(filteredReminders.map { it.id }) },
                    onMove = {
                        // 不预选任何目录：预选会让人一路点确认，却把条目移回原处
                        moveTargetCategoryId = null
                        showMoveToCategoryDialog = true
                    },
                    onDelete = { showDeleteSelectedDialog = true },
                )
            } else {
                CategoryTabRow(
                    categories = categories,
                    selectedCategory = selectedCategory,
                    onCategorySelect = onCategorySelect,
                    onCategoryMenuRequest = { category, anchor ->
                        quoteMenuFor = null
                        categoryMenuFor = category
                        categoryMenuAnchor = anchor
                    },
                    onOpenAllQuotes = { showAllQuotes = true },
                )
            }

            Spacer(modifier = Modifier.height(AppSpacing.itemGap))

            // 下拉同步（B 方案）：顶栏刷新收进抽屉后，这里保留「下拉一下就同步」。
            // 只在目录内下拉生效；分类条是横向滚动，不受影响。
            androidx.compose.material3.pulltorefresh.PullToRefreshBox(
                isRefreshing = isSyncing,
                onRefresh = { onPullToSync?.invoke() },
                modifier = Modifier.weight(1f),
            ) {
                ReminderList(
                    reminders = filteredReminders,
                    categories = categories,
                    isLoaded = isLoaded,
                    selectedCategoryId = selectedCategory?.id,
                    widgetUsageByReminderId = widgetUsageByReminderId,
                    onReminderClick = onReminderClick,
                    onEditRequest = onEditReminderRequest,
                    onDeleteRequest = { deletingReminderId = it?.id },
                    onMenuRequest = { reminder, anchor ->
                        categoryMenuFor = null
                        quoteMenuFor = reminder
                        menuAnchor = anchor
                    },
                    onReorder = { reordered ->
                        // 目录内排序只换该目录成员在全局序列里的相对位置，其他分类原位不动
                        val reorderedIds = reordered.map { it.id }.toSet()
                        val merged = reminders.toMutableList()
                        var next = 0
                        for (i in merged.indices) {
                            if (merged[i].id in reorderedIds) merged[i] = reordered[next++]
                        }
                        onReorderReminders(merged.map { it.id })
                    },
                    onDragStart = { closeMenu() },
                    selectionMode = selection.active,
                    selectedIds = selection.selectedIds,
                    onToggleSelection = { selection.toggle(it.id) },
                    onOpenDoc = onOpenDoc,
                )
            }
        }

        // 选择模式下收起「录入新句」：此时页面的动作是批量处理已选内容，
        // 会弹新弹窗的主按钮既抢焦点，也容易误触。
        // （多选入口已经上移到分类条右侧，与分类管理齿轮并排，不再占底部。）
        if (!selection.active) {
            // 与全 App 主按钮同一颗 AppPrimaryButton（12dp 圆角、48dp 高、同一内边距、按压回弹），
            // 不再单独画胶囊 FAB；位置仍保持在右下角、让出底部系统栏。
            AppPrimaryButton(
                text = "录入新句",
                leadingIconRes = AppIcons.add,
                // 与金句分类标签选中态同色（#3D7BA8），日/夜一致
                containerColor = categoryChipSelected,
                onClick = {
                    // 目录为空也照常打开弹窗：其中的「+ 新建目录」是现在唯一的新建入口，
                    // 拦在门外会让「分类全删光」的用户没有路可走。
                    selectedCatForReminderId = categories.firstOrNull()?.id
                    showAddReminderDialog = true
                },
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    // MainActivity 在所有版本 enableEdgeToEdge() 后：抽屉延伸到导航栏后面，
                    // 浮动按钮必须自己让出底部系统栏，否则三键导航下会被吃掉一半热区。
                    .navigationBarsPadding()
                    .padding(LibraryFabMetrics.margin),
            )
        }

        // 长按上下文菜单浮层：盖住整页（含 FAB），指尖弹出。菜单项的跳转全部
        // 复用既有弹窗链路：编辑走 EditReminderDialog，删除走各自的二次确认弹窗。
        val contextMenuItems = when {
            quoteMenuFor != null -> listOf(
                // 主界面长按菜单：统一用 IconPark 线性图标（带图标展示，tint 跟随日/夜主题）
                AppMenuItem(AppIcons.edit, "编辑", accentBlue) {
                    val target = quoteMenuFor
                    closeMenu()
                    if (target != null) onEditReminderRequest(target)
                },
                AppMenuItem(AppIcons.toTop, "置顶", accentBlue) {
                    val target = quoteMenuFor
                    closeMenu()
                    if (target != null) onPinReminder(target.id)
                },
                AppMenuItem(AppIcons.list, "多选", accentBlue) {
                    val target = quoteMenuFor
                    closeMenu()
                    if (target != null) selection.enter(target.id)
                },
                AppMenuItem(AppIcons.delete, "删除", dangerRed, dangerRed) {
                    val target = quoteMenuFor
                    closeMenu()
                    if (target != null) deletingReminderId = target.id
                },
            )
            else -> null
        }
        if (contextMenuItems != null) {
            ContextMenuOverlay(
                anchorInRoot = menuAnchor,
                items = contextMenuItems,
                onDismiss = { closeMenu() }
            )
        }

        // 分类标签长按编辑菜单：重命名 / 向前移动 / 向后移动 / 删除
        val categoryMenuTarget = categoryMenuFor
        if (categoryMenuTarget != null) {
            val index = categories.indexOfFirst { it.id == categoryMenuTarget.id }
            ContextMenuOverlay(
                anchorInRoot = categoryMenuAnchor,
                items = listOf(
                    AppMenuItem(AppIcons.edit, "重命名", accentBlue) {
                        closeMenu()
                        renamingCategoryId = categoryMenuTarget.id
                        renameCategoryNewName = categoryMenuTarget.name
                        renameSaveError = null
                    },
                    AppMenuItem(
                        AppIcons.arrowBack,
                        "向前移动",
                        accentBlue,
                        enabled = index > 0,
                    ) {
                        closeMenu()
                        moveCategory(categoryMenuTarget, -1)
                    },
                    AppMenuItem(
                        AppIcons.arrowForward,
                        "向后移动",
                        accentBlue,
                        enabled = index in 0 until categories.lastIndex,
                    ) {
                        closeMenu()
                        moveCategory(categoryMenuTarget, 1)
                    },
                    AppMenuItem(AppIcons.delete, "删除", dangerRed, dangerRed) {
                        closeMenu()
                        deletingCategoryId = categoryMenuTarget.id
                    },
                ),
                onDismiss = { closeMenu() }
            )
        }
    }

    // --- 全部弹窗：状态留在这里，弹窗实现见 LibraryEntryDialogs / CategoryManagerDialogs ---

    // 1. 新建分类弹窗
    AddCategoryDialog(
        show = showAddCategoryDialog,
        name = newCategoryName,
        onNameChange = {
            newCategoryName = it
            categorySaveError = null
        },
        onConfirm = { saveCategory() },
        onDismiss = { showAddCategoryDialog = false },
        isSaving = categorySaving,
        errorMessage = categorySaveError
    )

    // 2. 新增句阁记录弹窗
    AddReminderDialog(
        show = showAddReminderDialog && !showAddCategoryDialog,
        content = newReminderContent,
        onContentChange = {
            newReminderContent = it
            reminderSaveError = null
        },
        categories = categories,
        selectedCategory = selectedCatForReminder,
        onSelectCategory = { selectedCatForReminderId = it?.id },
        onRequestNewCategory = {
            categoryOrigin = CategoryDialogOrigin.AddReminder
            categorySaveError = null
            showAddCategoryDialog = true
        },
        onConfirm = {
            val category = selectedCatForReminder
            if (!reminderSaving && category != null) {
                reminderSaving = true
                reminderSaveError = null
                scope.launch {
                    try {
                        reminderSaveError = saveLibraryEntry {
                            onAddReminder(newReminderContent, category.id)
                            newReminderContent = ""
                            showAddReminderDialog = false
                        }
                    } finally {
                        reminderSaving = false
                    }
                }
            }
        },
        onDismiss = { showAddReminderDialog = false },
        isSaving = reminderSaving,
        errorMessage = reminderSaveError
    )

    // 3. 点击金句卡片后：弹出的纯粹文字与分类编辑弹窗
    EditReminderDialog(
        show = editingReminder != null && !showAddCategoryDialog,
        content = editContentField,
        onContentChange = {
            editContentField = it
            editSaveError = null
        },
        categories = categories,
        selectedCategory = editCategorySelection,
        onSelectCategory = { editCategorySelectionId = it?.id },
        onRequestNewCategory = {
            categoryOrigin = CategoryDialogOrigin.EditReminder
            categorySaveError = null
            showAddCategoryDialog = true
        },
        onSave = {
            val reminder = editingReminder
            val category = editCategorySelection
            if (!editSaving && reminder != null && category != null) {
                editSaving = true
                editSaveError = null
                scope.launch {
                    try {
                        editSaveError = saveLibraryEntry {
                            onEditReminderSave(reminder.id, editContentField, category.id)
                            onEditReminderRequest(null)
                        }
                    } finally {
                        editSaving = false
                    }
                }
            }
        },
        onDismiss = { onEditReminderRequest(null) },
        isSaving = editSaving,
        errorMessage = editSaveError
    )

    // 5. 重命名分类子 Dialog
    AddCategoryDialog(
        show = renamingCategory != null,
        name = renameCategoryNewName,
        onNameChange = {
            renameCategoryNewName = it
            renameSaveError = null
        },
        onConfirm = {
            val category = renamingCategory
            if (!renameSaving && category != null) {
                renameSaving = true
                renameSaveError = null
                scope.launch {
                    try {
                        renameSaveError = saveLibraryEntry {
                            onRenameCategory(category.id, renameCategoryNewName)
                            renamingCategoryId = null
                        }
                    } finally {
                        renameSaving = false
                    }
                }
            }
        },
        onDismiss = {
            renamingCategoryId = null
            renameSaveError = null
        },
        isSaving = renameSaving,
        errorMessage = renameSaveError,
        title = "修改分类目录名称",
        confirmText = "保存"
    )

    // 4. 二次确认删除分类目录弹窗 (防误触高级 Dialog)；退出动画期间对象已被置
    // null，组件内部用末次快照继续渲染（见 DeleteCategoryDialog）
    val delCat = deletingCategory
    DeleteCategoryDialog(
        show = delCat != null,
        category = delCat,
        quoteCount = delCat?.let { cat -> reminders.count { it.categoryId == cat.id } },
        onConfirm = {
            if (delCat != null) onDeleteCategory(delCat.id)
            deletingCategoryId = null
        },
        onDismiss = { deletingCategoryId = null }
    )

    // 7. 二次确认删除金句：与分类删除保持一致，避免小热区误触直接删库
    val delReminder = deletingReminder
    DeleteReminderDialog(
        show = delReminder != null,
        reminder = delReminder,
        onConfirm = {
            if (delReminder != null) onDeleteReminder(delReminder.id)
            deletingReminderId = null
        },
        onDismiss = { deletingReminderId = null }
    )

    // 8. 多选批量删除
    val selectedForDelete = reminders.filter { it.id in selection.selectedIds }
    DeleteSelectedRemindersDialog(
        show = showDeleteSelectedDialog,
        reminders = selectedForDelete,
        isDeleting = batchSaving,
        onConfirm = {
            if (!batchSaving) {
                val ids = selection.selectedIds.toList()
                batchSaving = true
                scope.launch {
                    try {
                        onDeleteReminders(ids)
                        showDeleteSelectedDialog = false
                        selection.exit()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.e(error, "Batch delete failed")
                        Toast.makeText(context, "删除失败，请重试", Toast.LENGTH_SHORT).show()
                    } finally {
                        batchSaving = false
                    }
                }
            }
        },
        onDismiss = { if (!batchSaving) showDeleteSelectedDialog = false }
    )

    // 9. 多选批量归类
    MoveRemindersToCategoryDialog(
        show = showMoveToCategoryDialog,
        count = selection.selectedIds.size,
        categories = categories,
        selectedCategory = moveTargetCategory,
        onSelectCategory = { moveTargetCategoryId = it.id },
        isSaving = batchSaving,
        onConfirm = {
            val target = moveTargetCategory
            if (!batchSaving && target != null) {
                val ids = selection.selectedIds.toList()
                batchSaving = true
                scope.launch {
                    try {
                        onMoveRemindersToCategory(ids, target.id)
                        showMoveToCategoryDialog = false
                        selection.exit()
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.e(error, "Batch move failed")
                        Toast.makeText(context, "移动失败，请重试", Toast.LENGTH_SHORT).show()
                    } finally {
                        batchSaving = false
                    }
                }
            }
        },
        onDismiss = { if (!batchSaving) showMoveToCategoryDialog = false }
    )

    // 7. 全部金句库页（「→」）：同窗口全屏覆盖，返回键先关它
    if (showAllQuotes) {
        androidx.compose.ui.window.Dialog(
            onDismissRequest = { showAllQuotes = false },
            properties = androidx.compose.ui.window.DialogProperties(
                usePlatformDefaultWidth = false,
                decorFitsSystemWindows = false,
            ),
        ) {
            AllQuotesScreen(
                reminders = reminders,
                categories = categories,
                isLoaded = isLoaded,
                widgetUsageByReminderId = widgetUsageByReminderId,
                onPick = { reminder ->
                    onReminderClick(reminder)
                    showAllQuotes = false
                },
                // 编辑/新增：先收起全屏页，表单关闭后由上面的 effect 回到原页
                onEditReminder = { reminder ->
                    showAllQuotes = false
                    reopenAllQuotesAfterForm = true
                    onEditReminderRequest(reminder)
                },
                onAddReminder = {
                    showAllQuotes = false
                    reopenAllQuotesAfterForm = true
                    selectedCatForReminderId = categories.firstOrNull()?.id
                    reminderSaveError = null
                    showAddReminderDialog = true
                },
                onToggleFavorite = onToggleFavorite,
                onDeleteReminder = onDeleteReminder,
                onDeleteReminders = onDeleteReminders,
                onMoveRemindersToCategory = onMoveRemindersToCategory,
                // 分类重命名 / 删除的入口收在这一页：复用页面已有的弹窗链路
                onRenameCategory = { cat ->
                    renamingCategoryId = cat.id
                    renameCategoryNewName = cat.name
                    renameSaveError = null
                },
                onDeleteCategory = { deletingCategoryId = it.id },
                onDismiss = { showAllQuotes = false },
            )
        }
        BackHandler { showAllQuotes = false }
    }
}
