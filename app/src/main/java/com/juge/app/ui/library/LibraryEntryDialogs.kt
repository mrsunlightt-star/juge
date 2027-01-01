package com.juge.app.ui.library

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.AppDangerButton
import com.juge.app.ui.AppDialog
import com.juge.app.ui.AppDialogSurface
import com.juge.app.ui.AppDialogTitle
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.AppPrimaryButton
import com.juge.app.ui.AppSectionLabel
import com.juge.app.ui.AppText
import com.juge.app.ui.AppTextButton
import com.juge.app.ui.AppTextField
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.categoryChipSelected
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.fieldBg
import com.juge.app.ui.theme.textTertiary

internal fun categoryNameError(name: String): String? =
    if (name.length > 100) "分类名称最多100个字符" else null

/**
 * 归类目录的独立标签区：每个目录是各自独立的 chip，靠 FlowRow 横向排列、
 * 一行放不下自动换到下一行。
 *
 * 为什么不再用竖向分组列表：目录数量只增不减，竖排会让弹窗随目录数一直长高，
 * 键盘弹起后「确认」会被挤出可视区。换行 chip 只在需要时多占一行，目录多了
 * 仍由弹窗自身的滚动兜底；同时每个 chip 独立成块，不与主界面轨道里的标签混同。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun CategoryChipPicker(
    categories: List<Category>,
    selectedCategory: Category?,
    enabled: Boolean,
    onSelectCategory: (Category) -> Unit,
    modifier: Modifier = Modifier,
) {
    if (categories.isEmpty()) {
        AppText(
            text = "还没有归类目录，点右上角「+ 新建目录」",
            role = AppTextRole.caption,
            color = textTertiary,
            modifier = modifier.fillMaxWidth(),
        )
        return
    }
    FlowRow(
        modifier = modifier.fillMaxWidth(),
        // chip 自带 48dp 触控热区，行与行之间不再额外加缝，避免视觉上拉得太开
        horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
    ) {
        categories.forEach { cat ->
            AppFilterChip(
                selected = selectedCategory?.id == cat.id,
                onClick = { if (enabled) onSelectCategory(cat) },
                label = cat.name,
                // 独立标签落在弹窗卡片底上：用比卡片深一档的浅色面，选中用与主界面分类条同款的跨主题靛蓝
                containerColor = fieldBg,
                selectedContainerColor = categoryChipSelected,
            )
        }
    }
}

internal fun reminderContentError(content: String): String? =
    if (content.length > 500) "金句内容最多500个字符" else null

@Composable
private fun LibraryInputError(message: String?) {
    if (message != null) {
        AppText(message, role = AppTextRole.bodySecondary, color = dangerRed)
    }
}

/** 新建分类目录弹窗。分类名由调用方持有，避免弹窗自己再持有一份状态。 */
@Composable
internal fun AddCategoryDialog(
    show: Boolean,
    name: String,
    onNameChange: (String) -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isSaving: Boolean = false,
    errorMessage: String? = null,
    title: String = "新建分类目录",
    confirmText: String = "确认"
) {
    val validationError = categoryNameError(name)
    val canSubmit = name.isNotBlank() && validationError == null && !isSaving
    AppDialog(
        visible = show,
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface {
            AppDialogTitle(title)
            // 全 App 统一输入框：框体不画 1dp 描边，靠明度台阶与卡片区分
            AppTextField(
                value = name,
                onValueChange = onNameChange,
                placeholder = "输入分类名称，如“电影”",
                modifier = Modifier.fillMaxWidth(),
                textStyle = AppType.body,
                singleLine = true,
                enabled = !isSaving,
                isError = validationError != null
            )
            LibraryInputError(validationError ?: errorMessage)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss, enabled = !isSaving)
                Spacer(modifier = Modifier.width(8.dp))
                AppPrimaryButton(
                    text = if (isSaving) "保存中" else confirmText,
                    onClick = { if (canSubmit) onConfirm() },
                    enabled = canSubmit
                )
            }
        }
    }
}

/** 录入新句弹窗：输入内容 + 单选归类，「+ 新建目录」把用户引到新建分类弹窗。 */
@Composable
internal fun AddReminderDialog(
    show: Boolean,
    content: String,
    onContentChange: (String) -> Unit,
    categories: List<Category>,
    selectedCategory: Category?,
    onSelectCategory: (Category) -> Unit,
    onRequestNewCategory: () -> Unit,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
    isSaving: Boolean = false,
    errorMessage: String? = null
) {
    val validationError = reminderContentError(content)
    val canSubmit = content.isNotBlank() && validationError == null && selectedCategory != null && !isSaving
    // 打开弹窗即聚焦输入框、拉起键盘，省掉用户再点一下输入框的步骤。
    // 弹窗是独立窗口：窗口与输入框要等一两帧才完成挂载/布局，未 attach 时
    // requestFocus 会抛异常，因此按帧重试几次，成功一次就停。
    val inputFocusRequester = remember { FocusRequester() }
    LaunchedEffect(show) {
        if (!show) return@LaunchedEffect
        repeat(5) {
            withFrameNanos { }
            if (runCatching { inputFocusRequester.requestFocus() }.isSuccess) {
                return@LaunchedEffect
            }
        }
    }
    AppDialog(
        visible = show,
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface(scrollable = true) {
            AppDialogTitle("录入新句", modifier = Modifier.testTag("add_reminder_dialog_title"))

            // 多行输入框：不再固定 height(130dp) / maxLines=6，改成 minLines=4、
            // maxLines 不设上限——输入越多框越高，绝不在框内滚动藏文本，
            // 与个性定制页的金句框行为保持一致
            AppTextField(
                value = content,
                onValueChange = onContentChange,
                placeholder = "输入金句或提醒文字",
                modifier = Modifier.fillMaxWidth(),
                textStyle = AppType.body,
                singleLine = false,
                minLines = 4,
                maxLines = Int.MAX_VALUE,
                enabled = !isSaving,
                isError = validationError != null,
                focusRequester = inputFocusRequester,
            )
            LibraryInputError(validationError ?: errorMessage)

            // 分类标题行并排集成“+ 新建目录”按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppSectionLabel("归类目录")
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = !isSaving,
                        ) {
                            onRequestNewCategory()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    AppText(text = "+ 新建目录", role = AppTextRole.link)
                }
            }

            // 独立标签横向排列、自动换行，选中态与主界面分类标签同源
            CategoryChipPicker(
                categories = categories,
                selectedCategory = selectedCategory,
                enabled = !isSaving,
                onSelectCategory = onSelectCategory,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss, enabled = !isSaving)
                Spacer(modifier = Modifier.width(8.dp))
                AppPrimaryButton(
                    text = if (isSaving) "保存中" else "确认",
                    onClick = { if (canSubmit) onConfirm() },
                    enabled = canSubmit,
                    // 与弹窗内选中的金句分类标签同色（#3D7BA8），不是更深的 selectBlue
                    containerColor = categoryChipSelected,
                )
            }
        }
    }
}

/** 编辑金句弹窗：改内容 + 改归类，保存后由页面决定是否关闭。 */
@Composable
internal fun EditReminderDialog(
    show: Boolean,
    content: String,
    onContentChange: (String) -> Unit,
    categories: List<Category>,
    selectedCategory: Category?,
    onSelectCategory: (Category) -> Unit,
    onRequestNewCategory: () -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit,
    isSaving: Boolean = false,
    errorMessage: String? = null
) {
    val validationError = reminderContentError(content)
    val canSubmit = content.isNotBlank() && validationError == null && selectedCategory != null && !isSaving
    AppDialog(
        visible = show,
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface(scrollable = true) {
            AppDialogTitle("编辑金句内容")

            // 多行输入框：与新增金句一致，高度随内容增长（minLines=4，maxLines 不限）
            AppTextField(
                value = content,
                onValueChange = onContentChange,
                label = "金句内容",
                modifier = Modifier.fillMaxWidth(),
                textStyle = AppType.body,
                singleLine = false,
                minLines = 4,
                maxLines = Int.MAX_VALUE,
                enabled = !isSaving,
                isError = validationError != null
            )
            LibraryInputError(validationError ?: errorMessage)

            // 归类并排集成“+ 新建目录”按钮
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppSectionLabel("归类目录")
                Box(
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            enabled = !isSaving,
                        ) {
                            onRequestNewCategory()
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text(text = "+ 新建目录", style = AppType.link, color = accentBlue)
                }
            }

            // 独立标签横向排列、自动换行，选中态与主界面分类标签同源
            CategoryChipPicker(
                categories = categories,
                selectedCategory = selectedCategory,
                enabled = !isSaving,
                onSelectCategory = onSelectCategory,
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss, enabled = !isSaving)
                Spacer(modifier = Modifier.width(8.dp))
                AppPrimaryButton(
                    text = if (isSaving) "保存中" else "保存并更新",
                    onClick = { if (canSubmit) onSave() },
                    enabled = canSubmit
                )
            }
        }
    }
}

/** 二次确认删除单条金句：删除不可恢复，且卡片上还有编辑按钮，必须防误触。 */
@Composable
internal fun DeleteReminderDialog(
    show: Boolean,
    reminder: Reminder?,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    // 调用方 dismiss 即置 null；退出动画还在播，留住最后一次非空的值继续渲染
    var lastReminder by remember { mutableStateOf(reminder) }
    if (reminder != null) lastReminder = reminder
    val bound = lastReminder ?: return

    AppDialog(
        visible = show,
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface {
            AppDialogTitle("删除这条金句？")
            AppText(
                text = "「${bound.content}」删除后无法恢复。",
                role = AppTextRole.bodySecondary,
                maxLines = 4,
                overflow = TextOverflow.Ellipsis
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss)
                Spacer(modifier = Modifier.width(8.dp))
                AppDangerButton(text = "删除", onClick = onConfirm)
            }
        }
    }
}

/**
 * 多选批量删除：把「删哪些」逐条列出来，而不是只报一个数字。
 *
 * 批量删除最怕「以为自己选了三句、其实连另一句也带上了」。列表最多展示
 * [MAX_PREVIEW] 条并给出总数，看不到的用「等 N 条」概括——既有可核对的信息，
 * 又不会把弹窗撑成第二个列表页。
 */
@Composable
internal fun DeleteSelectedRemindersDialog(
    show: Boolean,
    reminders: List<Reminder>,
    isDeleting: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    // 同单条删除：退出动画期间调用方可能已清空列表，留住最后一次快照
    var lastReminders by remember { mutableStateOf(reminders) }
    if (reminders.isNotEmpty()) lastReminders = reminders
    if (!show && lastReminders.isEmpty()) return

    val preview = lastReminders.take(MAX_PREVIEW)
    val previewText = preview.joinToString("、") {
        "「${it.content.take(14)}${if (it.content.length > 14) "…" else ""}」"
    }
    val more = lastReminders.size - preview.size

    AppDialog(
        visible = show,
        onDismissRequest = { if (!isDeleting) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface {
            AppDialogTitle("删除这 ${lastReminders.size} 条金句？")
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                AppText(
                    text = previewText + if (more > 0) " 等 $more 条" else "",
                    role = AppTextRole.bodySecondary,
                )
                AppText(
                    text = "删除后无法恢复。",
                    role = AppTextRole.bodySecondary,
                    color = dangerRed,
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss, enabled = !isDeleting)
                Spacer(modifier = Modifier.width(8.dp))
                AppDangerButton(
                    text = if (isDeleting) "删除中" else "删除",
                    onClick = { if (!isDeleting) onConfirm() },
                    enabled = !isDeleting,
                )
            }
        }
    }
}

/** 批量删除弹窗里最多逐条展示的条数：再多就把弹窗读成第二份列表 */
private const val MAX_PREVIEW = 3

/**
 * 多选批量归类：复用「编辑金句」的单选分类列表（iOS 分组行 + 勾号）。
 *
 * 目标分类只能选一个——一次只进一个目录，这是「归类」与「复制」的区别。
 * 不预选当前筛选目录：预选会诱导用户直接点确认，把条目「移回原处」却以为已整理。
 */
@Composable
internal fun MoveRemindersToCategoryDialog(
    show: Boolean,
    count: Int,
    categories: List<Category>,
    selectedCategory: Category?,
    onSelectCategory: (Category) -> Unit,
    isSaving: Boolean,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val canSubmit = count > 0 && selectedCategory != null && !isSaving
    AppDialog(
        visible = show,
        onDismissRequest = { if (!isSaving) onDismiss() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        AppDialogSurface(scrollable = true) {
            AppDialogTitle("将这 $count 条移到…")
            AppSectionLabel("目标目录")
            CategoryChipPicker(
                categories = categories,
                selectedCategory = selectedCategory,
                enabled = !isSaving,
                onSelectCategory = onSelectCategory,
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                AppTextButton(text = "取消", onClick = onDismiss, enabled = !isSaving)
                Spacer(modifier = Modifier.width(8.dp))
                AppPrimaryButton(
                    text = if (isSaving) "移动中" else "移动",
                    onClick = { if (canSubmit) onConfirm() },
                    enabled = canSubmit,
                )
            }
        }
    }
}
