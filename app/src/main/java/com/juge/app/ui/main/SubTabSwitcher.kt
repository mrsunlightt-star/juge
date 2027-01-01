package com.juge.app.ui.main

import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding

import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.lerp
import androidx.annotation.DrawableRes
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.shape.RoundedCornerShape
import com.juge.app.ui.AppText
import com.juge.app.ui.AppIcon
import com.juge.app.ui.AppIcons
import com.juge.app.ui.theme.AppTextRole
import com.juge.app.ui.theme.AppShape
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.panelTrack
import com.juge.app.ui.theme.subTabSlider
import com.juge.app.ui.theme.textPrimary
import com.juge.app.ui.theme.textGray
import androidx.compose.ui.text.style.TextOverflow

/**
 * 苹果风分段控制器：「跃然纸上 / 个性定制 / 我的」。
 *
 * 视觉底板仍是 42dp 高，但外层留 48dp：整块页签的上下 3dp 也属于点击热区，
 * 满足移动端最小触控目标。指示器跟手 Pager 的实时位移；点击翻页由 [onSelectTab] 交回调用方。
 *
 * 2026-12（B 方案）：顶栏整行让给预览后，页签行一度被塞进「PRO 徽章 + 刷新 + 日夜」
 * 三种临时控件，右侧只剩 140dp。最终定案把这些功能各自归位：激活与日夜进「我的」页，
 * 同步进预览区右下角，页签行恢复为纯导航——**三段等宽**，不再有右侧槽位。
 */
@Composable
fun SubTabSwitcher(
    pagerState: PagerState,
    onSelectTab: (Int) -> Unit,
    /**
     * 页签内容。默认是「跃然纸上 / 个性定制」两段；主界面会传入带「我的」的三段版本。
     * 顺序即 pager 页序，最后一段的 index 决定指示器右端位置。
     */
    tabs: List<SubTab> = DefaultSubTabs,
) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 24.dp)
            .height(48.dp)
    ) {
        val width = maxWidth
        val lastIndex = (tabs.size - 1).coerceAtLeast(1)
        val indicatorWidth = (width - 6.dp) / tabs.size

        // 指示器与文字颜色都直接读 pager 的实时位移：
        // 左滑到一半时两颗页签各占 50% 的选中色，不会出现“块已经滑过去、字还全灰”的割裂感。
        val position = (pagerState.currentPage + pagerState.currentPageOffsetFraction)
            .coerceIn(0f, lastIndex.toFloat())
        val selectedOffset = 3.dp + indicatorWidth * position

        // 视觉底板：42dp 高，居中；上下各 3dp 留给触控热区。
        //
        // 方案 B：选中块改为**纯白底 + 墨字 + 轻阴影**，主色只留给真正的操作按钮——
        // 导航不再用实心靛蓝把注意力从内容上抢走。轨道随之退成暖纸色减淡 20%（panelTrack），
        // 否则白滑块落在浅轨道上看不出选中位置。
        //
        // 轨道圆角 12dp、滑块 9dp（滑块四周内缩 3dp 后同心）：
        // 这是设计稿 new-seg 的比例，也是「保存并应用」按钮的 12dp 圆角语言，
        // 不再用全胶囊，避免与页面里的主按钮各用一套圆角。
        val trackShape = AppShape.track
        val sliderShape = AppShape.slider
        Box(
            modifier = Modifier
                .width(width)
                .height(48.dp)
                .padding(vertical = 3.dp)
                .background(panelTrack, trackShape)
        )

        // 背景滑块：36dp 高，落在轨道内侧。白底 + 3dp 软影，在纸色轨道上「浮」起来；
        // 文字走墨色，蓝色只表示可点时才是真正可点的入口。
        Box(
            modifier = Modifier
                .offset(x = selectedOffset, y = 6.dp)
                .width(indicatorWidth)
                .height(36.dp)
                .shadow(
                    elevation = AppShadows.control,
                    shape = sliderShape,
                    clip = false,
                    ambientColor = AppShadows.ambientShadow,
                    spotColor = AppShadows.spotShadow,
                )
                .background(subTabSlider, sliderShape)
        )

        // Tab 按钮：扁平线性图标 + 文字，整高 48dp 都是热区
        Row(
            modifier = Modifier
                .width(width)
                .height(48.dp)
                .padding(horizontal = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, tab ->
                val selectedFraction =
                    (1f - kotlin.math.abs(position - index)).coerceIn(0f, 1f)
                val isSelected = selectedFraction >= 0.5f
                // 文字/图标颜色直接跟滑块位移插值：白滑块配墨字
                val tabTint = lerp(textGray, textPrimary, selectedFraction)
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = pagerState.currentPage == index,
                            // 不画 Material 波纹：全宽 selectable 的矩形波纹与胶囊滑块割裂。
                            // 按下反馈由滑块弹簧位移承担——全 App 只有数值步进器震，
                            // 页签翻页不震（见 AppHaptics 的取舍说明）。
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClick = {
                                onSelectTab(index)
                            },
                            role = Role.Tab,
                        ),
                    contentAlignment = Alignment.Center
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppIcon(
                            res = tab.icon,
                            contentDescription = null,
                            tint = tabTint,
                            size = 16.dp,
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        AppText(
                            text = tab.label,
                            role = if (isSelected) AppTextRole.chipSelected else AppTextRole.chip,
                            color = tabTint,
                            maxLines = 1,
                            // 只写 maxLines 会让 2.0x 字体缩放下超出的一段被硬裁掉；
                            // 补省略号至少让「被截断」这件事读得出来。
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }
        }
    }
}

/**
 * 分段页签的一项：文案 + 线性图标 + 对应 pager 页序（由列表下标决定）。
 *
 * [icon] 是 IconPark 转换后的 drawable 资源 id（见 [com.juge.app.ui.AppIcons]）：
 * 页签需要跟着滑块位移插值染色，`Icon` 的 tint 对 VectorDrawable 同样生效。
 */
data class SubTab(val label: String, @DrawableRes val icon: Int)

/** 两段默认值：测试与其他调用方不传 [SubTabSwitcher.tabs] 时保持原样 */
internal val DefaultSubTabs = listOf(
    SubTab("跃然纸上", AppIcons.book),
    SubTab("个性定制", AppIcons.tune),
)
