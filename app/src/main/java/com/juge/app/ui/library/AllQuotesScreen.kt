package com.juge.app.ui.library

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import com.juge.app.R
import com.juge.app.data.Category
import com.juge.app.data.Reminder
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.AppMenuItem
import com.juge.app.ui.AppText
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppType
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.dangerRed
import com.juge.app.ui.theme.darkBg
import com.juge.app.ui.theme.surfaceSubtle
import com.juge.app.ui.theme.textPrimary
import com.juge.app.ui.theme.textTertiary

/**
 * 全部金句库页（2026-12「→」入口）。
 *
 * 形态与个性定制页的「全部 54 款」一致：全屏覆盖层 + 返回箭头 + 搜索 + 分类筛选。
 * 解决的是「列表被分类切开后，想通读所有金句要来回切分类」。
 *
 * 点一条就把它应用为当前组件正文（走既有 onPick 链路）。
 * 分类的重命名 / 删除收在这一页：长按顶部分类标签弹出菜单——「跃然纸上」的分类条
 * 把长按留给拖动排序，不再同时承担弹菜单的职责，两个手势各归一处。
 */
@Composable
internal fun AllQuotesScreen(
    reminders: List<Reminder>,
    categories: List<Category>,
    onPick: (Reminder) -> Unit,
    onRenameCategory: (Category) -> Unit,
    onDeleteCategory: (Category) -> Unit,
    onDismiss: () -> Unit,
) {
    var query by remember { mutableStateOf("") }
    var selectedCategoryId by remember { mutableStateOf<Long?>(null) }
    val categoryNames = remember(categories) { categories.associate { it.id to it.name } }

    // 分类长按菜单：重命名 / 删除（本页内浮层，锚点用 dialog 根坐标）
    var menuCategory by remember { mutableStateOf<Category?>(null) }
    var menuAnchor by remember { mutableStateOf(Offset.Zero) }
    // 正在筛选的分类被删掉后回到「全部」，避免落在空结果上
    LaunchedEffect(categories) {
        if (selectedCategoryId != null && categories.none { it.id == selectedCategoryId }) {
            selectedCategoryId = null
        }
    }
    BackHandler(enabled = menuCategory != null) { menuCategory = null }

    val visible = remember(reminders, query, selectedCategoryId) {
        reminders
            .filter { selectedCategoryId == null || it.categoryId == selectedCategoryId }
            .filter { query.isBlank() || it.content.contains(query.trim(), ignoreCase = true) }
    }

    Box(modifier = Modifier.fillMaxSize()) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(darkBg)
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
            Box(
                modifier = Modifier
                    .height(48.dp)
                    .clickable(onClickLabel = "返回跃然纸上") { onDismiss() }
                    .padding(horizontal = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                AppIcon(
                    res = AppIcons.arrowBack,
                    contentDescription = "返回跃然纸上",
                    tint = textPrimary,
                )
            }
            AppText(
                text = "全部金句 · ${reminders.size}",
                role = AppTextRole.title,
                modifier = Modifier.weight(1f),
            )
        }

        BasicTextField(
            value = query,
            onValueChange = { query = it },
            singleLine = true,
            textStyle = AppType.body.copy(color = textPrimary),
            cursorBrush = SolidColor(accentBlue),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = AppSpacing.screen)
                .padding(bottom = 10.dp)
        ) { inner ->
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(surfaceSubtle, AppShape.button)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (query.isEmpty()) {
                    Text(
                        text = "搜索金句内容",
                        style = AppType.caption,
                        color = textTertiary,
                    )
                } else {
                    inner()
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = AppSpacing.screen),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            AppFilterChip(
                selected = selectedCategoryId == null,
                label = "全部 ${reminders.size}",
                textStyle = AppType.badge,
                containerColor = surfaceSubtle,
                onClick = { selectedCategoryId = null },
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
                                menuCategory = category
                                menuAnchor = chipRootPos + local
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
                        onClick = { selectedCategoryId = category.id },
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f),
            contentPadding = PaddingValues(
                start = AppSpacing.screen,
                end = AppSpacing.screen,
                top = 12.dp,
                bottom = 32.dp,
            ),
        ) {
            items(visible, key = { it.id }) { reminder ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable(onClickLabel = "应用这句金句") { onPick(reminder) }
                        .padding(vertical = 14.dp),
                ) {
                    AppText(
                        text = categoryNames[reminder.categoryId] ?: "普通",
                        // 分类名是标签而非可点项，用次级灰；蓝色只表示「能点」
                        role = AppTextRole.listSectionLabel,
                    )
                    Box(modifier = Modifier.height(4.dp))
                    AppText(text = reminder.content, role = AppTextRole.quoteSerif)
                    Box(modifier = Modifier.height(12.dp))
                    HorizontalDivider(color = borderBlue, thickness = 1.dp)
                }
            }
            if (visible.isEmpty()) {
                item {
                    AppText(
                        text = "没有匹配的金句",
                        role = AppTextRole.bodySecondary,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                    )
                }
            }
        }
    }

    // 分类长按菜单：与金句长按菜单同一套白卡浮层
    val menuTarget = menuCategory
    if (menuTarget != null) {
        ContextMenuOverlay(
            anchorInRoot = menuAnchor,
            items = listOf(
                AppMenuItem(R.drawable.ic_symbol_edit_square, "重命名", accentBlue, showIcon = false) {
                    menuCategory = null
                    onRenameCategory(menuTarget)
                },
                AppMenuItem(R.drawable.ic_symbol_delete, "删除", dangerRed, dangerRed, showIcon = false) {
                    menuCategory = null
                    onDeleteCategory(menuTarget)
                },
            ),
            onDismiss = { menuCategory = null },
        )
    }
    }
}
