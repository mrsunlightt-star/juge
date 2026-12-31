package com.juge.app.ui

import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.juge.app.R

/**
 * 全 App 图标的**唯一出口**。
 *
 * 图标素材统一来自 IconPark 的 **线性（outline）** 主题，已由
 * `tools/iconpark_to_drawable.py` 转成 VectorDrawable（`res/drawable/ic_ip_*.xml`）。
 * 这里只做语义命名映射：界面代码写 [AppIcons.book] 而不是记住 `R.drawable.ic_ip_xxx`，
 * 将来整体换图标库时只改这一个文件。
 *
 * 为什么不用 `Material Icons`：那套按 weight/fill 分档，混进线性图标里会一眼看出
 * 描边粗细不一致；IconPark 全系同一条 4px（48 画布）描边，缩到 24dp 后与 Material
 * 的常规粗细接近。图标内部颜色一律写成黑色，实际着色交给 [Icon] 的 tint，
 * 这样日夜主题切换不用另出一套图。
 */
object AppIcons {
    // —— 导航 ——
    /** 跃然纸上：翻开的书 */
    val book = R.drawable.ic_ip_book_open
    /** 个性定制：齿轮（线性） */
    val tune = R.drawable.ic_ip_setting
    /** 我的：人像轮廓 */
    val person = R.drawable.ic_ip_user

    // —— 通用操作 ——
    val close = R.drawable.ic_ip_close
    val check = R.drawable.ic_ip_check
    val checkSmall = R.drawable.ic_ip_check_small
    val more = R.drawable.ic_ip_more
    /** 竖排三点（列表项的溢出菜单）：与横排 [more] 区分开 */
    val moreVertical = R.drawable.ic_ip_more_one
    /**
     * 新增：用**裸加号**而不是 IconPark 的 `Add`。
     * `Add` 是「方框里一个加号」，放在已经有底色的按钮/胶囊里会读成「按钮套按钮」。
     */
    val add = R.drawable.ic_ip_plus
    val minus = R.drawable.ic_ip_minus
    val search = R.drawable.ic_ip_search
    val refresh = R.drawable.ic_ip_refresh
    val sync = R.drawable.ic_ip_sync
    val delete = R.drawable.ic_ip_delete
    val edit = R.drawable.ic_ip_edit
    val write = R.drawable.ic_ip_write
    val copy = R.drawable.ic_ip_copy
    val star = R.drawable.ic_ip_star
    val list = R.drawable.ic_ip_list
    /** 置顶：顶线 + 上箭头（IconPark ToTop） */
    val toTop = R.drawable.ic_ip_to_top
    /** 代码/许可：开源许可页的图标 */
    val code = R.drawable.ic_ip_code

    // —— 方向 ——
    val arrowBack = R.drawable.ic_ip_arrow_left
    val arrowForward = R.drawable.ic_ip_arrow_right
    val chevronLeft = R.drawable.ic_ip_left
    val chevronRight = R.drawable.ic_ip_right
    val chevronDown = R.drawable.ic_ip_down

    // —— 会员 / 状态 ——
    /** 会员徽标：皇冠（线性），替代原来实心的 WorkspacePremium */
    val crown = R.drawable.ic_ip_crown
    val shield = R.drawable.ic_ip_shield
    val ticket = R.drawable.ic_ip_ticket

    // —— 提示 ——
    val warning = R.drawable.ic_ip_caution
    val info = R.drawable.ic_ip_attention
    /** 教程里的「小提示」：灯泡，替代 Material Lightbulb */
    val tips = R.drawable.ic_ip_tips

    // —— 外观 ——
    val sun = R.drawable.ic_ip_sun
    val moon = R.drawable.ic_ip_moon
    val adjust = R.drawable.ic_ip_level_adjustment
}

/**
 * 语义图标的便捷入口：省掉每个调用点重复写 `painterResource` 与尺寸。
 *
 * @param tint 图标颜色，默认取父级 ContentColor；一般由调用方传主题令牌
 * @param size 图标视觉尺寸，默认 24dp（与 Material 图标一致，热区由外层决定）
 */
@Composable
fun AppIcon(
    res: Int,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color = androidx.compose.material3.LocalContentColor.current,
    size: Dp = 24.dp,
) {
    Icon(
        painter = painterResource(res),
        contentDescription = contentDescription,
        tint = tint,
        modifier = modifier.size(size),
    )
}
