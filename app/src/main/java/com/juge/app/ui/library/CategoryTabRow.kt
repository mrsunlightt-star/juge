package com.juge.app.ui.library

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.dp
import com.juge.app.data.Category
import com.juge.app.ui.AppFilterChip
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.horizontalControlUsage
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppSpacing
import com.juge.app.ui.theme.LocalAppDarkThemeProgress
import com.juge.app.ui.theme.borderBlue
import com.juge.app.ui.theme.categoryChipSelected
import com.juge.app.ui.theme.panelTrack
import com.juge.app.ui.theme.selectBlue

/**
 * 文库顶部分类筛选条：一个胶囊轨道，收进「全部 + 各分类 + 全部金句」。
 *
 * 交互口径：
 * - 单击分类 chip = 选中筛选；
 * - 长按分类 chip = 弹出编辑菜单（重命名 / 向前移动 / 向后移动 / 删除），
 *   菜单与锚点由页面持有并渲染（[onCategoryMenuRequest]）；
 * - 新建目录仍走录入/编辑弹窗里的「+ 新建目录」。
 *
 * 收进一个轨道：分类成为「一个控件里的选项」，与顶部分段器同一套视觉语言。
 *
 * 轨道底色与「我的」页主题切换轨道保持一致：日间纯白底 + 1dp 暖灰描边，夜间用
 * [panelTrack] 凹槽、不描边。选中态是浮在轨道里的 [categoryChipSelected] 蓝底块，
 * 未选中 chip 直接透明，层次只靠底色与描边表达。
 *
 * 右侧只留「→」一颗固定按钮；分类 chip 用剩余的整条宽度滚动展示。
 */
@Composable
internal fun CategoryTabRow(
    categories: List<Category>,
    selectedCategory: Category?,
    onCategorySelect: (Category?) -> Unit,
    onCategoryMenuRequest: (Category, Offset) -> Unit,
    /** 「→」：打开全部金句库页 */
    onOpenAllQuotes: () -> Unit,
) {
    val listState = rememberLazyListState()
    val isDark = LocalAppDarkThemeProgress.current >= 0.5f
    val trackColor = if (isDark) panelTrack else Color.White

    // 轨道 / 选项圆角统一走令牌：与顶部分段器、主题三档永远同心
    val trackShape = AppShape.track
    val sliderShape = AppShape.slider

    // horizontalControlUsage 必须挂在横向滚动容器上：它负责在 Initial 阶段
    // 记录「这次右滑用掉了横向位移」，SwipeBackGesture 据此决定是让位还是翻页。
    // 漏挂的表现是这一行右滑永远不返回上一页——行把事件吃掉了，页面手势层收不到。
    // 正确范式见 PresetRow / PostcardPresetsRow / TextStyleCard。
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = AppSpacing.screen)
            .height(48.dp)
            // 与「我的」页主题切换轨道一致：日间纯白底 + 1dp 暖灰描边，夜间 panelTrack 凹槽。
            .background(trackColor, trackShape)
            .then(if (!isDark) Modifier.border(1.dp, borderBlue, trackShape) else Modifier),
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
                // 末位 chip 滚到最右时会贴住「→」按钮，两个热区相接（0dp）。
                // 规范 §4.0 要求相邻热区至少留 8dp，用内容内边距补出来。
                contentPadding = PaddingValues(end = AppSpacing.iconGap),
                horizontalArrangement = Arrangement.spacedBy(AppSpacing.itemGap),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item {
                    AppFilterChip(
                        selected = selectedCategory == null,
                        onClick = { onCategorySelect(null) },
                        label = "全部",
                        containerColor = Color.Transparent,
                        selectedContainerColor = categoryChipSelected,
                        shape = sliderShape,
                    )
                }
                items(categories, key = { it.id }) { cat ->
                    // 长按回调给的是 chip 内坐标，加 chip root 坐标得到菜单锚点
                    var chipRootPos by remember { mutableStateOf(Offset.Zero) }
                    Box(
                        modifier = Modifier
                            .onGloballyPositioned {
                                val pos = it.positionInRoot()
                                if (pos != chipRootPos) chipRootPos = pos
                            }
                            .longPressMenuDragGestures(
                                key = cat.id,
                                // 单击交给 AppFilterChip 自己的 onClick
                                onTap = null,
                                onLongPress = { local ->
                                    onCategoryMenuRequest(cat, chipRootPos + local)
                                },
                                // 本行不拖拽排序：长按只负责弹菜单，后续移动不再接管
                                onDragStart = {},
                                onDrag = {},
                                onDragEnd = {},
                                onDragCancel = {},
                            )
                    ) {
                        AppFilterChip(
                            selected = selectedCategory?.id == cat.id,
                            onClick = { onCategorySelect(cat) },
                            label = cat.name,
                            containerColor = Color.Transparent,
                            selectedContainerColor = categoryChipSelected,
                            shape = sliderShape,
                        )
                    }
                }
            }
            // 右侧只留「→」：分类管理不再单设入口（新建走录入/编辑弹窗，
            // 重命名 / 移动 / 删除都在 chip 长按菜单里），腾出的宽度全部给分类 chip。
            IconButton(onClick = onOpenAllQuotes) {
                AppIcon(
                    res = AppIcons.arrowForward,
                    contentDescription = "全部金句",
                    tint = selectBlue,
                )
            }
        }
    }
}
