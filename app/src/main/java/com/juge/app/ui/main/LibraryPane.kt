package com.juge.app.ui.main

import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.Category
import com.juge.app.data.DbHelper
import com.juge.app.data.QuoteText
import com.juge.app.data.Reminder
import com.juge.app.data.WidgetConfig
import com.juge.app.data.WidgetStyle
import com.juge.app.ui.SaveOutcome
import com.juge.app.ui.library.LibraryTabContent
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * 「跃然纸上」页签内容：把书库的增删改查回调接到 [DbHelper]，再交给 [LibraryTabContent]。
 *
 * 从 MainAppScreen 原样搬出（第 3/3 步拆 MainActivity）。状态仍归 MainAppScreen 所有，
 * 这里只做「写库 → 回读 → 把新列表交回调用方」，不持有任何 state。
 */
@Composable
fun LibraryPane(
    dbHelper: DbHelper,
    scope: CoroutineScope,
    categories: List<Category>,
    reminders: List<Reminder>,
    /** 全部配置行：书库条目要标注「哪个组件在用」（补丁 6）；调用方未提供时只显示分类 */
    widgetConfigs: List<WidgetConfig> = emptyList(),
    isLoaded: Boolean,
    selectedCategory: Category?,
    editingReminder: Reminder?,
    onEditReminderRequest: (Reminder?) -> Unit,
    onCategorySelect: (Category?) -> Unit,
    onCategoriesChanged: (List<Category>) -> Unit,
    onRemindersChanged: (List<Reminder>) -> Unit,
    onWidgetConfigsChanged: (List<WidgetConfig>) -> Unit,
    selectedWidgetId: Int,
    selectedConfigId: Long,
    currentStyle: WidgetStyle,
    onContentChanged: (QuoteText) -> Unit,
    onStyleChange: (Int, Long, QuoteText, WidgetStyle) -> SaveOutcome,
    onOpenDoc: (String) -> Unit,
    onPullToSync: (() -> Unit)? = null,
    isSyncing: Boolean = false,
) {
    val context = LocalContext.current
    fun launchLibraryChange(block: suspend () -> Unit) {
        scope.launch(Dispatchers.Main) {
            try {
                withContext(Dispatchers.IO) { block() }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "Library change failed")
                Toast.makeText(context, "操作失败，请重试", Toast.LENGTH_SHORT).show()
            }
        }
    }
    LibraryTabContent(
        categories = categories,
        reminders = reminders,
        widgetConfigs = widgetConfigs,
        isLoaded = isLoaded,
        selectedCategory = selectedCategory,
        editingReminder = editingReminder,
        onEditReminderRequest = onEditReminderRequest,
        onCategorySelect = onCategorySelect,
        onAddCategory = { name ->
            // 分类名统一去首尾空白：手输时多按一个空格不算新名字，
            // 也避免「电影」与「电影 」在筛选条上看起来一模一样却互不相干。
            val cleanName = name.trim()
            val (category, cats) = withContext(Dispatchers.IO) {
                val id = dbHelper.insertCategory(cleanName)
                check(id != -1L) { "Category insert failed" }
                val updated = dbHelper.getAllCategories()
                updated.first { it.id == id } to updated
            }
            onCategoriesChanged(cats)
            category
        },
        onDeleteCategory = { id ->
            launchLibraryChange {
                dbHelper.deleteCategory(id)
                val cats = dbHelper.getAllCategories()
                val rems = dbHelper.getAllReminders()
                withContext(Dispatchers.Main) {
                    onCategoriesChanged(cats)
                    onRemindersChanged(rems)
                }
            }
        },
        onRenameCategory = { id, name ->
            val cleanName = name.trim()
            val cats = withContext(Dispatchers.IO) {
                check(dbHelper.getAllCategories().any { it.id == id }) { "Category no longer exists" }
                dbHelper.renameCategory(id, cleanName)
                dbHelper.getAllCategories()
            }
            onCategoriesChanged(cats)
        },
        onReorderReminders = { orderedIds ->
            launchLibraryChange {
                dbHelper.updateReminderSortOrders(orderedIds)
                val rems = dbHelper.getAllReminders()
                withContext(Dispatchers.Main) {
                    onRemindersChanged(rems)
                }
            }
        },
        onPinReminder = { id ->
            launchLibraryChange {
                dbHelper.pinReminderToTop(id)
                val rems = dbHelper.getAllReminders()
                withContext(Dispatchers.Main) {
                    onRemindersChanged(rems)
                }
            }
        },
        onReorderCategories = { orderedIds ->
            launchLibraryChange {
                dbHelper.updateCategorySortOrders(orderedIds)
                val cats = dbHelper.getAllCategories()
                withContext(Dispatchers.Main) {
                    onCategoriesChanged(cats)
                }
            }
        },
        onAddReminder = { content, catId ->
            val rems = withContext(Dispatchers.IO) {
                check(dbHelper.insertReminder(content, catId) != -1L) { "Reminder insert failed" }
                dbHelper.getAllReminders()
            }
            onRemindersChanged(rems)
        },
        onEditReminderSave = { id, content, catId ->
            val rems = withContext(Dispatchers.IO) {
                val rem = checkNotNull(dbHelper.getReminderById(id)) { "Reminder no longer exists" }
                dbHelper.updateReminder(id, content, catId, rem.isFavorite, rem.styleJson)
                dbHelper.getAllReminders()
            }
            onRemindersChanged(rems)
        },
        onToggleFavorite = { reminder ->
            launchLibraryChange {
                dbHelper.setReminderFavorite(reminder.id, !reminder.isFavorite)
                val rems = dbHelper.getAllReminders()
                withContext(Dispatchers.Main) {
                    onRemindersChanged(rems)
                    Toast.makeText(
                        context,
                        if (reminder.isFavorite) "已取消收藏" else "已收藏",
                        Toast.LENGTH_SHORT,
                    ).show()
                }
            }
        },
        onDeleteReminder = { id ->
            launchLibraryChange {
                dbHelper.deleteReminder(id)
                val rems = dbHelper.getAllReminders()
                withContext(Dispatchers.Main) {
                    onRemindersChanged(rems)
                }
            }
        },
        onMoveRemindersToCategory = { ids, categoryId ->
            val rems = withContext(Dispatchers.IO) {
                dbHelper.moveRemindersToCategory(ids, categoryId)
                dbHelper.getAllReminders()
            }
            onRemindersChanged(rems)
        },
        onDeleteReminders = { ids ->
            val rems = withContext(Dispatchers.IO) {
                dbHelper.deleteReminders(ids)
                dbHelper.getAllReminders()
            }
            onRemindersChanged(rems)
        },
        onReminderClick = { reminder ->
            onContentChanged(QuoteText(reminder.content, reminder.source))
            if (selectedWidgetId != -1) {
                // 绑定可能新建 widget_config 并写入新绑定关系，
                // 必须在绑定完成后重新读取配置 ID，否则下方保存会命中旧的 -1 配置
                val widgetId = selectedWidgetId
                launchLibraryChange {
                    ReminderWidgetProvider.bindReminderToWidget(context, widgetId, reminder.id)
                    val newConfigId = ReminderWidgetProvider.getBoundConfigId(context, widgetId)
                    val configs = dbHelper.getAllWidgetConfigs()
                    withContext(Dispatchers.Main) {
                        // 先把最新配置列表同步给宿主，再走统一落库入口：
                        // onStyleChange 里按 configId 找目标行，读的是宿主手里的 widgetConfigs，
                        // 顺序颠倒会让刚建的配置行查不到，保存变成空转
                        onWidgetConfigsChanged(configs)
                        onContentChanged(QuoteText(reminder.content, reminder.source))
                        // 样式与内容走 MainAppScreen 的 onStyleChange 落库——
                        // 那里是付费拦截与背景图提交的唯一入口。此前这里直接把内存里的
                        // currentStyle 原样写库，免费用户预览完全员风格后点金句，
                        // 付费 styleJson（连同未提交的 bg_tmp 路径）会直接落库并被推上桌面
                        onStyleChange(widgetId, newConfigId, QuoteText(reminder.content, reminder.source), currentStyle)
                    }
                }
            } else {
                onStyleChange(selectedWidgetId, selectedConfigId, QuoteText(reminder.content, reminder.source), currentStyle)
            }
        },
        onOpenDoc = onOpenDoc,
        onPullToSync = onPullToSync,
        isSyncing = isSyncing,
    )
}
