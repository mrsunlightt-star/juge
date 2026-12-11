package com.juge.app.ui.library

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.juge.app.data.Category
import com.juge.app.ui.AppDangerButton
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppDialogTitle
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.textGray

/** 二次确认删除分类目录（会连目录下的金句一起清空，故单独一个弹窗）。 */
@Composable
internal fun DeleteCategoryDialog(
    show: Boolean,
    category: Category?,
    /** 该目录下的金句条数：只说「清空所有」用户意识不到代价，给出具体数字才是有效告知 */
    quoteCount: Int? = null,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    // 同 DeleteReminderDialog：留住退出动画期间的最后一次非空值
    var lastCategory by remember { mutableStateOf(category) }
    if (category != null) lastCategory = category
    val bound = lastCategory ?: return

    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface {
            AppDialogTitle("确定要删除分类目录吗？")
            val countText = when {
                quoteCount == null -> "该目录下的所有金句"
                quoteCount == 0 -> "该目录当前没有金句"
                else -> "该目录下的 $quoteCount 条金句"
            }
            Text(
                text = "确定要删除“${bound.name}”吗？删除后将一并清除$countText，此操作不可恢复。",
                style = AppType.body,
                color = textGray
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss)
                Spacer(modifier = Modifier.width(8.dp))
                AppDangerButton(text = "删除并清空", onClick = onConfirm)
            }
        }
    }
}
