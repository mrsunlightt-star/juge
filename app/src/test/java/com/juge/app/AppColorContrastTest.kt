package com.juge.app

import androidx.compose.ui.graphics.Color
import com.juge.app.ui.theme.AppPalette
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

/**
 * 颜色令牌的对比度回归。
 *
 * 界面里所有文字最终都落在这几组前景/背景上；颜色一改，用 WCAG 相对亮度公式
 * 直接卡住：正文 4.5:1、图标/状态描边 3:1。比肉眼和截图基线更早失败。
 * 日/夜两套 [AppPalette] 都是纯数据，这里直接断言实例，不经过组合。
 *
 * 2026-12 方案 B（纸/墨/靛）：主色是唯一交互色，白字必须过 AA；
 * 分组标题走墨色，蓝色不再兼任标题色。
 */
class AppColorContrastTest {

    private val palettes = listOf("日间" to AppPalette.Light, "夜间" to AppPalette.Dark)

    private fun channel(value: Float): Double {
        val v = value.toDouble()
        return if (v <= 0.04045) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
    }

    private fun luminance(color: Color): Double =
        0.2126 * channel(color.red) +
            0.7152 * channel(color.green) +
            0.0722 * channel(color.blue)

    private fun contrast(fg: Color, bg: Color): Double {
        val a = luminance(fg)
        val b = luminance(bg)
        return (maxOf(a, b) + 0.05) / (minOf(a, b) + 0.05)
    }


    private fun assertContrast(name: String, fg: Color, bg: Color, min: Double) {
        val actual = contrast(fg, bg)
        assertTrue(
            "$name 对比度 ${String.format("%.2f", actual)}:1 低于 $min:1",
            actual >= min
        )
    }

    @Test
    fun `正文与链接满足 WCAG AA 4点5比1`() {
        palettes.forEach { (label, p) ->
            assertContrast("$label textPrimary on cardBg", p.textPrimary, p.cardBg, 4.5)
            assertContrast("$label textSecondary on cardBg", p.textSecondary, p.cardBg, 4.5)
            assertContrast("$label textSecondary on darkBg", p.textSecondary, p.darkBg, 4.5)
            assertContrast("$label textSecondary on surfaceSubtle", p.textSecondary, p.surfaceSubtle, 4.5)
            assertContrast("$label textTertiary on cardBg", p.textTertiary, p.cardBg, 4.5)
            assertContrast("$label accentBlue on cardBg", p.accentBlue, p.cardBg, 4.5)
            assertContrast("$label accentBlue on darkBg", p.accentBlue, p.darkBg, 4.5)
            assertContrast("$label premiumGoldInk on premiumGold", p.premiumGoldInk, p.premiumGold, 4.5)
            assertContrast("$label dangerRed on cardBg", p.dangerRed, p.cardBg, 4.5)
            assertContrast("$label successGreen on cardBg", p.successGreen, p.cardBg, 4.5)
            assertContrast("$label warningInk on warningBg", p.warningInk, p.warningBg, 4.5)
        }
        // 危险按钮的字色随模式换：日间红底白字，夜间红提亮为 red-400 后配深墨字
        // （见 AppDangerButton，与 Material 夜间 onPrimary=darkBg 同一约定）
        assertContrast("日间 白字 on dangerRed", Color.White, AppPalette.Light.dangerRed, 4.5)
        assertContrast("夜间 深墨字 on dangerRed", AppPalette.Dark.darkBg, AppPalette.Dark.dangerRed, 4.5)
    }

    /**
     * 语义色 × 底色的对比度矩阵（2026-12 审查补齐）。
     *
     * 之前的测试只锁了 14 组「恰好有人在用」的配对，于是 37 个语义色里有 6 个
     * 从没被任何断言碰过、多组实际组合也没锁定。这里改成按**底色类别**成组断言：
     *
     * - 卡片 / 页面 / 抽屉纸面 / 凹槽面 / 控件面 —— 辅助文字在这五种底上都必须达标；
     * - 凹槽面（panelTrack / surfaceSubtle）里的文字一律用 textSecondary：
     *   textTertiary 在日间暖纸凹槽 #EFE8D8 上为 4.59:1，虽已过 AA，但仍按
     *   「凹槽面只用二级灰」的层级约定，不把这组列为可用组合，
     *   这里正面断言 textSecondary 在凹槽面上达标。
     *   状态色 dangerRed / successGreen 在日间暖纸凹槽上为已确认的 AA 例外
     *   （2026-12-30 暖纸优化，见下一个测试）；夜间同组仍按 4.5 卡。
     */
    @Test
    fun `辅助文字在各类底色上满足 AA`() {
        palettes.forEach { (label, p) ->
            // 三级灰是 12sp 说明文字，必须能在页面底、卡片、抽屉纸面上直接读
            assertContrast("$label textTertiary on darkBg", p.textTertiary, p.darkBg, 4.5)
            assertContrast("$label textTertiary on cardBg", p.textTertiary, p.cardBg, 4.5)
            assertContrast("$label textTertiary on sheetBg", p.textTertiary, p.sheetBg, 4.5)
            // 凹槽面 / 控件面：规定只用二级灰
            assertContrast("$label textSecondary on panelTrack", p.textSecondary, p.panelTrack, 4.5)
            assertContrast("$label textSecondary on surfaceSubtle", p.textSecondary, p.surfaceSubtle, 4.5)
            // 状态色在控件面上也要读得出来（徽章、状态行常落在这些面上）
            // 琥珀：作文字/图标只用深档；premiumGold 本身只作填充（其上白字已在上一个测试锁住）
            assertContrast("$label premiumGoldDeep 作文字 on cardBg", p.premiumGoldDeep, p.cardBg, 4.5)
            assertContrast("$label premiumGoldDeep 作文字 on surfaceSubtle", p.premiumGoldDeep, p.surfaceSubtle, 4.5)
        }
        // 夜间状态色在控件面上仍须满足 AA；日间同组见独立的例外测试
        assertContrast(
            "夜间 dangerRed on surfaceSubtle",
            AppPalette.Dark.dangerRed,
            AppPalette.Dark.surfaceSubtle,
            4.5
        )
        assertContrast(
            "夜间 successGreen on surfaceSubtle",
            AppPalette.Dark.successGreen,
            AppPalette.Dark.surfaceSubtle,
            4.5
        )
    }

    /**
     * 暖纸优化的已确认例外（2026-12-30 用户拍板）。
     *
     * 日间暖纸凹槽 #EFE8D8 上真实使用了 dangerRed（选择工具条「删除」文字）与
     * successGreen 状态行：两者对比度分别为 4.46:1、4.49:1，略低于 AA 4.5:1。
     * 为保持语义色与凹槽色值不动，接受这 0.04/0.01 的差距；这里按 4.45/4.49
     * 下限单独锁定，防止无声漂移。不要把这条例外复制到新的前景/底色组合。
     */
    @Test
    fun `日间状态色在暖纸凹槽面上的已确认例外`() {
        val p = AppPalette.Light
        assertContrast("日间 dangerRed on surfaceSubtle", p.dangerRed, p.surfaceSubtle, 4.45)
        assertContrast("日间 successGreen on surfaceSubtle", p.successGreen, p.surfaceSubtle, 4.49)
    }

    /**
     * 开关滑块：夜间轨道被提亮成 successGreen #34D399，白滑块压上去只有 1.92:1。
     *
     * 现在按轨道分两档：选中轨道（绿/靛）用页面底色做滑块，
     * 未选中轨道（浅灰 disabledGray）用二级灰——页面底色压在浅灰轨道上只有 1.35:1。
     */
    @Test
    fun `开关滑块在其轨道上满足 3比1`() {
        palettes.forEach { (label, p) ->
            assertContrast("$label 选中滑块 on successGreen 轨道", p.darkBg, p.successGreen, 3.0)
            assertContrast("$label 选中滑块 on selectBlue 轨道", p.darkBg, p.selectBlue, 3.0)
            assertContrast("$label 未选中滑块 on disabledGray 轨道", p.textSecondary, p.disabledGray, 3.0)
        }
    }

    @Test
    fun `图标与状态描边满足 3比1`() {
        palettes.forEach { (label, p) ->
            assertContrast("$label accentBlue 状态描边 on cardBg", p.accentBlue, p.cardBg, 3.0)
            assertContrast("$label accentFillStrong 填充 on cardBg", p.accentFillStrong, p.cardBg, 3.0)
            assertContrast("$label premiumGoldDeep 图标 on cardBg", p.premiumGoldDeep, p.cardBg, 3.0)
            assertContrast("$label dangerRed 图标 on cardBg", p.dangerRed, p.cardBg, 3.0)
            assertContrast("$label textTertiary 图标 on cardBg", p.textTertiary, p.cardBg, 3.0)
        }
    }

    /** 方案 B：靛蓝是唯一交互色，按钮/页签/选中块全部白字，白字必须过 AA */
    @Test
    fun `主色靛蓝白字满足 AA`() {
        palettes.forEach { (label, p) ->
            assertContrast("$label 白字 on selectBlue", Color.White, p.selectBlue, 4.5)
            // selectBlue 也直接给图标上色（分类条 + / →），按非文字元素 3:1 卡
            assertContrast("$label selectBlue 图标 on cardBg", p.selectBlue, p.cardBg, 3.0)
        }
        // 日间强调色与主色同一支靛；夜间强调色提亮成文字档，故不在此比较
        assertEquals(AppPalette.Light.accentBlue, AppPalette.Light.selectBlue)
        assertEquals(Color(0xFF2B5B84), AppPalette.Light.selectBlue)
    }

    /** 方案 B 定稿：日间面板底色必须成对满足「正文/次级灰/强调蓝/朱红」四项 AA */
    @Test
    fun `日间纸面色板满足 AA`() {
        val p = AppPalette.Light
        assertContrast("textPrimary on sheetBg", p.textPrimary, p.sheetBg, 4.5)
        assertContrast("textSecondary on sheetBg", p.textSecondary, p.sheetBg, 4.5)
        assertContrast("accentBlue on sheetBg", p.accentBlue, p.sheetBg, 4.5)
        assertContrast("dangerRed on cardBg", p.dangerRed, p.cardBg, 4.5)
    }
    /** 夜间色板锁底色：页面底与卡片底的明度关系（卡片必须比页面亮一档）是深色分层的根基 */
    @Test
    fun `夜间页面底比卡片底更深`() {
        assertTrue(
            "夜间 darkBg 亮度应低于 cardBg",
            luminance(AppPalette.Dark.darkBg) < luminance(AppPalette.Dark.cardBg)
        )
    }

    /**
     * 暗色模式改版（2026-10）：用户明确要求「不再使用紫色背景，而是真的暗黑背景」。
     * 底色/卡片/控件面全部锁成中性色：三通道近似相等（通道差 ≤ 4%）。
     * 二次反馈后页面底从 #0A0A0A 上移到 #1A1A1A（不做接近纯黑的底），
     * 但仍必须够深（亮度 < 0.02），不能一路提亮成浅灰主题。
     * 一旦有人把蓝紫夜空色改回来，这里会先失败。
     */
    @Test
    fun `夜间底色为中性黑且无蓝紫偏色`() {
        val dark = AppPalette.Dark
        listOf(
            "darkBg" to dark.darkBg,
            "cardBg" to dark.cardBg,
            "panelTrack" to dark.panelTrack,
            "surfaceSubtle" to dark.surfaceSubtle,
            "surfaceMuted" to dark.surfaceMuted,
            "surfaceRaised" to dark.surfaceRaised,
            "drawerGlassBg" to dark.drawerGlassBg,
        ).forEach { (name, c) ->
            val max = maxOf(c.red, c.green, c.blue)
            val min = minOf(c.red, c.green, c.blue)
            assertTrue(
                "$name 应为中性色：当前通道差 ${max - min}（>0.04 会显蓝/紫）",
                max - min <= 0.04f
            )
        }
        assertTrue(
            "夜间页面底应保持深色（当前亮度 ${luminance(dark.darkBg)}，不得 ≥ 0.02）",
            luminance(dark.darkBg) < 0.02
        )
    }

    /** 夜间分层靠明度台阶：页面 < 卡片 < 控件面；输入框聚焦比未聚焦亮一档 */
    @Test
    fun `夜间明度台阶单调递增`() {
        val d = AppPalette.Dark
        assertTrue("页面底应低于卡片底", luminance(d.darkBg) < luminance(d.cardBg))
        assertTrue("卡片底应低于控件面", luminance(d.cardBg) < luminance(d.surfaceSubtle))
        assertTrue("浮起控件面应高于卡片底", luminance(d.cardBg) < luminance(d.surfaceRaised))
        assertTrue("输入框聚焦态应比未聚焦亮一档", luminance(d.fieldBg) < luminance(d.fieldBgFocused))
    }
}
