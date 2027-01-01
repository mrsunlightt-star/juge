package com.juge.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/**
 * 全局主题色统一收在这里，避免各界面各抄一份；改色只需改这一处。
 *
 * 2026-12 方案 B（纸/墨/靛）：核心原则是**把「深」留给文字，把「色」只留给可点击的东西**。
 * - 纸 [Light.sheetBg] / 灰纸 [Light.surfaceSubtle]：暖白底色，不再用冷蓝灰；
 * - 墨 [Light.textWhite]：正文与分组标题，蓝色不再兼任标题色；
 * - 靛 [Light.selectBlue]：**唯一交互主色**（按钮、选中态、FAB、链接、开关）；
 * - 琥珀 [Light.premiumGoldDeep]：只表示付费；朱 [Light.dangerRed]：只表示错误/删除。
 *
 * 背景插画是蓝天草地，主色必须比它深才站得住：靛 #2B5B84 与天空 #3D9AE8
 * 拉开了明度差，白字 7.2:1。承载文字/图标的前景色按 WCAG AA 校验（正文 4.5:1、非文字 3:1）。
 *
 * 夜色模式：全部令牌收进 [AppPalette]（纯数据，日/夜两套实例，普通 JUnit 可直接测对比度），
 * 运行期经 [LocalAppPalette] 下发。文件底部的同名顶层 getter 是**唯一的取色入口**：
 * 令牌名字与迁移前完全一致，消费端 import 与调用点无感知；派生令牌
 * （textPrimary/textSecondary/dividerColor）在 AppPalette 内按基础令牌计算。
 *
 * 分层约定（2026-10 改版）：**App 内部页面不再画 1dp 边框**，页面/卡片/控件的层次全部由
 * 明度台阶表达——日间：页面 [Light.darkBg] → 卡片 [Light.cardBg] → 控件 [Light.surfaceSubtle]；
 * 夜间：页面 [Dark.darkBg] → 卡片 [Dark.cardBg] → 控件 [Dark.surfaceSubtle]。
 * [borderBlue] 只留给「必须勾边才成立」的功能性场景（选中态、图片上的白色控件等）。
 */
internal data class AppPalette(
    /** 页面/抽屉面板底色 */
    val darkBg: Color,
    /** 抽屉面板底色（日间纯白 #FFFFFF、夜间 #1C1C1C） */
    val sheetBg: Color,
    /**
     * 面板上的凹槽底：比面板深一档才有"嵌进去"的层次。
     * 凹槽型控件（分类筛选条、顶部分段页签、主题三档、字体大小三档）的轨道底色都用它，
     * 日间按 2026-12-31 用户要求，统一为暖纸向纯白混合 20% 减淡后的 #F2EDE0；
     * 轨道上的滑块走 [cardBg] / [subTabSlider] 浮起——滑块与轨道必须靠明度差分出选中位置。
     */
    val panelTrack: Color,
    /**
     * 顶部分段页签（跃然纸上 / 个性定制 / 我的）选中滑块底色。
     * 日均按 2026-12-31 用户要求用纯白 #FFFFFF；夜间保持卡片同色 #252525。
     */
    val subTabSlider: Color,
    /** 卡片底（暖白，浮在暖纸面板上） */
    val cardBg: Color,
    /** 浮起控件面（分段滑块、悬浮小控件）：比卡片再亮一档；日间暖白 #FFFDF8、夜间 #313131 */
    val surfaceRaised: Color,
    /** 强调色（全局唯一 accent）的文字/描边档：**只给链接/可点图标**，分组标题走墨色 */
    val accentBlue: Color,
    /** 强调色填充档（Material secondary 等需要 3:1 对比的非文字填充） */
    val accentFillStrong: Color,
    /** 网站同款精细边框 */
    val borderBlue: Color,
    /** 抽屉拖拽把手 */
    val sheetHandle: Color,
    /** 主文字墨色 */
    val textWhite: Color,
    /** 副标题/描述文字 */
    val textGray: Color,
    /** 主色填充（靛）：按钮、页签滑块、分类选中、开关轨道都用它，白字 */
    val selectBlue: Color,
    /**
     * 选中态靛蓝底色：金句分类标签（文库分类条 / 全部金句筛选 / 录入弹窗分类选择）
     * 以及个性定制页的字体/加粗/对齐等胶囊选项、「录入新句」主按钮共用。
     * 浅色与深色统一为深色模式原有的 #3D7BA8：白字对比度 4.57:1 过 AA，
     * 日间纸底上也比 [selectBlue] 更轻快；不改变其它主按钮的默认 [selectBlue]。
     */
    val categoryChipSelected: Color,
    /** 12sp 说明与图标的最小可用灰 */
    val textTertiary: Color,
    /** 凹陷浅色面 */
    val surfaceSubtle: Color,
    /** 更浅的页面底 */
    val surfaceMuted: Color,
    /** 输入框底色（未聚焦）：靠明度台阶从卡片上分出来，不画 1dp 描边 */
    val fieldBg: Color,
    /** 输入框底色（聚焦）：比未聚焦再提一档明度，替代聚焦描边表达焦点 */
    val fieldBgFocused: Color,
    val dangerRed: Color,
    val disabledGray: Color,
    /** 警示横幅（底 / 字）：描边已于 2026-10 改版下线，警示感由底色填充 + 字色表达 */
    val warningInk: Color,
    val warningBg: Color,
    /** 琥珀：只表示付费（会员徽标、支付按钮），全页只出现一次 */
    val premiumGold: Color,
    /** 琥珀的深档：文字/图标/描边 */
    val premiumGoldDeep: Color,
    /** 琥珀底上的文字：白字（5.0:1） */
    val premiumGoldInk: Color,
    val successGreen: Color,
    /** 未选中胶囊文字 */
    val chipTextInk: Color,
    /** 深色遮罩上的浮层卡片（裁剪/加载；本就是深色场景专用，日夜同值） */
    val overlayCard: Color,
    /** 抽屉毛玻璃的模糊底色（HazeStyle.backgroundColor） */
    val drawerGlassBg: Color,
    /** 抽屉毛玻璃 tint（HazeStyle.tint）：玻璃质感由它提供 */
    val drawerGlassTint: Color,
) {
    // —— 派生令牌：永远跟着基础令牌走 ——
    val textPrimary: Color get() = textWhite
    val textSecondary: Color get() = textGray
    val dividerColor: Color get() = borderBlue

    companion object {
        /** 日间调色板：无描边分层——页面比卡片深一档，控件靠明度台阶下沉 */
        val Light = AppPalette(
            // 页面底比卡片深一档：暖纸色，暖白卡靠「比页面亮 + 软阴影」立起来。
            // 2026-12-30 暖纸优化：OKLCh 彩度回收至旧版约 1.25 倍档并向明度抬一档，
            // 保留暖纸品牌底，同时去掉上一版黄味偏浓、偏灰黄的「脏旧感」。
            darkBg = Color(0xFFF7F2E7),
            // 2027-01-01 用户要求主面板底色先试纯白，其它令牌暂不动。
            sheetBg = Color(0xFFFFFFFF), // 纸：抽屉面板底色（纯白）
            // 全部凹槽轨道统一：原暖纸 #EFE8D8 向纯白混合 20% 减淡后的 #F2EDE0
            panelTrack = Color(0xFFF2EDE0),
            subTabSlider = Color(0xFFFFFFFF), // 顶部页签选中滑块：用户指定纯白，区别于暖白卡片
            cardBg = Color(0xFFFFFDF8), // 暖白卡片：不用纯白，避免把暖纸底衬得更黄
            surfaceRaised = Color(0xFFFFFDF8), // 浮起滑块与卡片同为暖白，靠阴影立起来
            // 靛：全 App 唯一交互主色。白底 7.16:1、纸底 6.41:1。
            accentBlue = Color(0xFF2B5B84),
            accentFillStrong = Color(0xFF2B5B84),
            borderBlue = Color(0xFFE8E0CE), // 暖灰描边
            sheetHandle = Color(0xFFB8AE97), // 抽屉纸面上 2.11:1，安静但不消失
            textWhite = Color(0xFF1F2933), // 墨：正文与分组标题
            textGray = Color(0xFF625D52), // 次级文字：暖灰，页面底 5.87:1、轨道 5.36:1
            // 靛主色：白字 7.16:1。
            selectBlue = Color(0xFF2B5B84),
            // 分类标签选中态：与深色模式统一用 #3D7BA8（白字 4.57:1，过 AA）。
            categoryChipSelected = Color(0xFF3D7BA8),
            // 12sp 辅助灰同步暖化：暖白卡 5.51:1、页面底 5.01:1、抽屉纸面 5.36:1。
            // 说明文字（如「长按 −/+ 可连续调整」）正是直接压在页面底上的。
            // 在凹槽面 surfaceSubtle #EFE8D8 上为 4.59:1、panelTrack #F2EDE0 上为 4.79:1，均过 AA，
            // 但凹槽面里的文字仍一律用 textSecondary，保持层级约定。
            textTertiary = Color(0xFF6E675A),
            surfaceSubtle = Color(0xFFEFE8D8), // 暖纸凹槽：输入框/次级按钮/未选中 chip
            surfaceMuted = Color(0xFFF7F2E7),
            // 输入框：暖纸凹槽底，从卡片上明确「凹下去」一档；聚焦再深一档（替代 1dp 聚焦描边）
            fieldBg = Color(0xFFEFE8D8),
            fieldBgFocused = Color(0xFFE7DEC9),
            dangerRed = Color(0xFFC0392B), // 朱：只用于错误/删除（日间凹槽面上 4.46:1，已确认例外）
            disabledGray = Color(0xFFDBD2BE),
            warningInk = Color(0xFF8A4A08), // 琥珀深档：警示底上 5.0:1
            warningBg = Color(0xFFFDF4E3),
            premiumGold = Color(0xFFB45309), // 琥珀：付费填充（其上白字 5.02:1，**只作填充不作文字**）
            // 琥珀的文字/图标档比填充档深一点：#B45309 落在控件面 #EFE8D8 上只有 4.11:1，
            // 压到 #A34A08 后暖白卡 5.83:1、控件面 4.86:1，两种底都过 AA。色相不变。
            premiumGoldDeep = Color(0xFFA34A08),
            premiumGoldInk = Color(0xFFFFFFFF), // 琥珀底上的白字
            successGreen = Color(0xFF047857), // 暖白卡 5.39:1（日间凹槽面上 4.49:1，已确认例外）
            chipTextInk = Color(0xFF3A4149),
            overlayCard = Color(0xFF1E2436),
            // 抽屉底比白卡深一档，避免毛玻璃把卡片和背景洗成同一层。
            drawerGlassBg = Color(0xFFFAF5EB),
            // 暖白 35% tint
            drawerGlassTint = Color(0x59FCFAF4),
        )

        /**
         * 夜间调色板：**中性深灰**阶梯（用户明确要求「真正的暗黑背景」，不再用蓝紫夜空；
         * 2026-10 二次反馈：底色不要接近纯黑、整体上移一档，页面 #1A1A1A / 卡片 #252525）。
         * 页面 → 卡片 → 控件逐级提亮，层次只靠明度差表达；任何令牌都不带蓝/紫偏色。
         * 付费琥珀只保留小面积徽标；靛主色夜间提亮一档（#3D7BA8），保证白字 4.5:1 且
         * 在 #252525 卡片上仍有 3:1 的存在感。
         */
        val Dark = AppPalette(
            // 2026-10 二次调色（用户反馈「夜间还是黑了一些」+「别用纯黑做底色」）：
            // 中性色阶整体上移一档——页面底不再是接近纯黑的 #0A0A0A，而是 #1A1A1A。
            // 上移幅度受对比度硬门槛约束：卡片底再亮下去，辅助灰 textTertiary 在卡片上
            // 就掉出 4.5:1（#252525 时约 4.55:1，已是上限）。要更亮必须同时提亮文字灰阶。
            darkBg = Color(0xFF1A1A1A), // 页面底：中性深灰，不再是接近纯黑
            // 纸面比卡片深一档：卡片的 16dp 圆角与白面靠这道明度差立起来；
            // 若与 cardBg 同色，分类条轨道/分段页签滑块会在暗色里整块融进抽屉。
            sheetBg = Color(0xFF1C1C1C),
            // 凹槽轨道再下沉一档。它托着白滑块（cardBg）与分类 chip，
            // 必须比纸面和卡片都明显更深，否则 1.03:1 的明度差等于没画。
            panelTrack = Color(0xFF121212),
            subTabSlider = Color(0xFF252525),
            cardBg = Color(0xFF252525), // 卡片：比页面亮一档
            surfaceRaised = Color(0xFF313131), // 卡片上的浮起控件（夜间要比卡片再亮一档才看得见）
            accentBlue = Color(0xFFA7C6E0), // 靛的夜间文字档：卡片底 8.8:1
            accentFillStrong = Color(0xFF3D7BA8),
            borderBlue = Color(0xFF383838), // 中性描边（仅保留给必须勾边的功能性场景）
            sheetHandle = Color(0xFF6B6B6B),
            textWhite = Color(0xFFEDEDED), // 霜白主文字
            textGray = Color(0xFFA6A6A6), // 月灰：卡片底约 7.2:1
            // 夜间主色比日间浅一档（#2B5B84 在深灰上会糊），白字 4.57:1、卡片上 3.4:1。
            selectBlue = Color(0xFF3D7BA8),
            // 分类标签选中态：与浅色模式统一为同一个靛蓝 #3D7BA8。
            categoryChipSelected = Color(0xFF3D7BA8),
            // 12sp 辅助灰：卡片底 4.69:1、控件面（#303030）4.69:1、页面底 6.19:1。
            // 原来是 #8C8C8C，压在控件面（surfaceSubtle #303030）上只有 3.92:1，
            // 不满足 4.5:1；提亮到 #9A9A9A 后两处都过线，
            // 与 textGray #A6A6A6 仍保留约 18% 的明度差，层级不塌。
            textTertiary = Color(0xFF9A9A9A),
            surfaceSubtle = Color(0xFF303030), // 卡片上的控件面（比卡片亮）
            surfaceMuted = Color(0xFF202020), // 下沉面（比卡片暗）
            fieldBg = Color(0xFF202020),
            fieldBgFocused = Color(0xFF2F2F2F),
            dangerRed = Color(0xFFF87171),
            disabledGray = Color(0xFF4D4D4D),
            warningInk = Color(0xFFF0C27B), // 琥珀亮档：警示底约 8:1
            warningBg = Color(0xFF2B2312),
            // 夜间 premiumGold 只作**填充**（其上白字 5.0:1）；作文字/图标必须用深档
            // premiumGoldDeep（卡片底 6.8:1）。#B45309 直接当文字只有 3.05:1。
            premiumGold = Color(0xFFB45309),
            premiumGoldDeep = Color(0xFFD9A05B),
            premiumGoldInk = Color(0xFFFFFFFF),
            successGreen = Color(0xFF34D399),
            chipTextInk = Color(0xFFC9C9C9),
            overlayCard = Color(0xFF252525),
            drawerGlassBg = Color(0xFF1A1A1A),
            drawerGlassTint = Color(0x8C1A1A1A), // 深底 55%：与日间同等的透出度
        )
    }
}

/** 当前生效的调色板；夜间模式由 Theme.kt 提供 Dark，默认 Light（含未包主题的组合预览场景） */
internal val LocalAppPalette = staticCompositionLocalOf { AppPalette.Light }

// —— 主题感知取色入口：名字与迁移前的顶层令牌完全一致 ——
// 消费端照旧 `import com.juge.app.ui.theme.xxx` 后直接引用；getter 在组合期解析。

internal val darkBg: Color @Composable get() = LocalAppPalette.current.darkBg

internal val sheetBg: Color @Composable get() = LocalAppPalette.current.sheetBg

internal val panelTrack: Color @Composable get() = LocalAppPalette.current.panelTrack

internal val subTabSlider: Color @Composable get() = LocalAppPalette.current.subTabSlider

internal val cardBg: Color @Composable get() = LocalAppPalette.current.cardBg

internal val surfaceRaised: Color @Composable get() = LocalAppPalette.current.surfaceRaised

internal val accentBlue: Color @Composable get() = LocalAppPalette.current.accentBlue

internal val accentFillStrong: Color @Composable get() = LocalAppPalette.current.accentFillStrong

internal val borderBlue: Color @Composable get() = LocalAppPalette.current.borderBlue

internal val sheetHandle: Color @Composable get() = LocalAppPalette.current.sheetHandle

internal val textWhite: Color @Composable get() = LocalAppPalette.current.textWhite

internal val textGray: Color @Composable get() = LocalAppPalette.current.textGray

internal val selectBlue: Color @Composable get() = LocalAppPalette.current.selectBlue

internal val categoryChipSelected: Color @Composable get() = LocalAppPalette.current.categoryChipSelected

internal val textTertiary: Color @Composable get() = LocalAppPalette.current.textTertiary

internal val surfaceSubtle: Color @Composable get() = LocalAppPalette.current.surfaceSubtle

internal val surfaceMuted: Color @Composable get() = LocalAppPalette.current.surfaceMuted

internal val fieldBg: Color @Composable get() = LocalAppPalette.current.fieldBg

internal val fieldBgFocused: Color @Composable get() = LocalAppPalette.current.fieldBgFocused

internal val dangerRed: Color @Composable get() = LocalAppPalette.current.dangerRed

internal val disabledGray: Color @Composable get() = LocalAppPalette.current.disabledGray

internal val warningInk: Color @Composable get() = LocalAppPalette.current.warningInk

internal val warningBg: Color @Composable get() = LocalAppPalette.current.warningBg

internal val premiumGold: Color @Composable get() = LocalAppPalette.current.premiumGold

internal val premiumGoldDeep: Color @Composable get() = LocalAppPalette.current.premiumGoldDeep

internal val premiumGoldInk: Color @Composable get() = LocalAppPalette.current.premiumGoldInk

internal val successGreen: Color @Composable get() = LocalAppPalette.current.successGreen

internal val chipTextInk: Color @Composable get() = LocalAppPalette.current.chipTextInk

internal val overlayCard: Color @Composable get() = LocalAppPalette.current.overlayCard

internal val drawerGlassBg: Color @Composable get() = LocalAppPalette.current.drawerGlassBg

internal val drawerGlassTint: Color @Composable get() = LocalAppPalette.current.drawerGlassTint

internal val textPrimary: Color @Composable get() = LocalAppPalette.current.textPrimary

internal val textSecondary: Color @Composable get() = LocalAppPalette.current.textSecondary

internal val dividerColor: Color @Composable get() = LocalAppPalette.current.dividerColor
