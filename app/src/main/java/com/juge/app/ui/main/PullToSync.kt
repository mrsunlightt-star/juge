package com.juge.app.ui.main

import android.widget.Toast
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.Category
import com.juge.app.data.DbHelper
import com.juge.app.data.Reminder
import com.juge.app.data.WidgetConfig
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * 同步：重读数据库 + 触发桌面重绘。
 *
 * 「跃然纸上 / 个性定制」两页顶部都能下拉触发（[com.juge.app.ui.library.LibraryTabContent]
 * 与 AdjustTabContent 的 PullToRefreshBox），预览区右下角的圆钮走同一个 [reloadAll]。
 * 三条路径共用这一份实现，避免「按钮同步了、下拉没同步」这类分叉。
 *
 * 失败时用 Toast 明确说明，不再静默——用户点的是「同步」，没有反馈等于坏了。
 */
internal fun CoroutineScope.installPullToSync(
    context: android.content.Context,
    dbHelper: DbHelper,
    onReloaded: (List<Reminder>, List<Category>, List<WidgetConfig>) -> Unit,
    onSettled: () -> Unit,
) {
    launch {
        try {
            val (rems, cats, configs) = withContext(Dispatchers.IO) {
                Triple(
                    dbHelper.getAllReminders(),
                    dbHelper.getAllCategories(),
                    dbHelper.getAllWidgetConfigs(),
                )
            }
            onReloaded(rems, cats, configs)
            ReminderWidgetProvider.triggerUpdateAllWidgets(context)
        } catch (error: Throwable) {
            Timber.e(error, "pull to sync failed")
            Toast.makeText(context, "同步失败，请重试", Toast.LENGTH_SHORT).show()
        } finally {
            onSettled()
        }
    }
}
