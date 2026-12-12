package com.juge.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp

/**
 * 全 App 的形状与间距令牌。
 *
 * 历史界面里圆角有 8/9/10/12/14/16/20/25 多种、间距有 4~24 各种随手值；
 * 统一收口后：卡片 16、按钮 12、胶囊/缩略图 10、弹窗 20、底部抽屉 32。
 */
object AppShape {
    val card = RoundedCornerShape(16.dp)
    val button = RoundedCornerShape(12.dp)

    /** 胶囊选项（筛选 chip、勾选 chip）：统一全胶囊，与 AppShape.pill 同一圆角语言 */
    val chip = RoundedCornerShape(percent = 50)

    /**
     * 凹槽轨道（分类筛选条 / 顶部分段页签 / 主题三档）与其中的滑块。
     * 12dp 外槽 + 9dp 内滑块是同心圆角：外槽半径 − 内边距 3dp = 9dp。
     * 这三处曾各自写死同一组数字，收进令牌后永远同心。
     */
    val track = RoundedCornerShape(12.dp)
    val slider = RoundedCornerShape(9.dp)

    /** 方形缩略色块/小卡片的圆角（胶囊化后仍需直角变体的场景） */
    val swatch = RoundedCornerShape(10.dp)
    val thumbnail = RoundedCornerShape(10.dp)
    val badge = RoundedCornerShape(6.dp)
    val dialog = RoundedCornerShape(20.dp)
    /** 长按上下文菜单（iOS 式浮层）：比弹窗紧凑一档，对齐 iOS 菜单的连续小圆角观感 */
    val menu = RoundedCornerShape(14.dp)
    /** 抽屉顶部圆角半径。背景图要按它多画一段，圆角缺口才能露出图片而不是同色的页面底色 */
    val sheetCornerRadius = 32.dp
    val sheet = RoundedCornerShape(topStart = sheetCornerRadius, topEnd = sheetCornerRadius)
    val pill = RoundedCornerShape(percent = 50)
    val check = RoundedCornerShape(5.dp)
    val handle = RoundedCornerShape(2.dp)
}

object AppSpacing {
    /** 页面左右安全边距：与顶栏一致，对齐 iOS layoutMargins（20pt） */
    val screen = 20.dp

    /** 卡片内边距 */
    val cardPadding = 16.dp

    /** 页面内区块之间的间距 */
    val sectionGap = 16.dp

    /** 区块内控件之间的间距 */
    val itemGap = 12.dp

    /** 区块内需要呼吸感的行间距 */
    val controlGap = 12.dp

    /** 紧密关联元素（图标与文字、小标签） */
    val tight = 4.dp

    /** 图标与文字之间的标准间距 */
    val iconGap = 8.dp
}
