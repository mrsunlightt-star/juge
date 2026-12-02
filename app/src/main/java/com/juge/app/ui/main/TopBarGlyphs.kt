package com.juge.app.ui.main

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 顶栏两颗圆钮的图标：**刷新** / **深浅色切换**。
 *
 * 2026-12 用户第七次反馈（当前口径）：用户直接给了两个 SVG（Material Symbols
 * `refresh` 与 `routine`，24dp / wght400 / FILL0 版），要求**用这两个图标替换**。
 *
 * 这一版的处理原则与上一版相反：**不再是「照参考图重画」，而是原样导入**。
 * - path 数据一字不改地用 [addPathNodes] 解析，而不是手抄成 `moveTo` / `arcTo`：
 *   这些路径里有相对指令（`q` / `t`）和隐式重复参数，手抄必然走样；
 *   `addPathNodes` 走的就是 Compose 自己解析 SVG path 的那条通路，零失真；
 * - `fill` 直接吃源文件的填充色，`Icon` 的 tint 会整体覆盖它，
 *   所以日夜两套墨色仍然是同一个矢量换颜色；
 * - **不再是描边**：这两枚是**实心（FILL0 的填充版）**图形，
 *   所以不再设 `stroke`。上一版为了「线性语言」把笔画宽度、圆头都调了一遍，
 *   现在这些常量不再用于这两枚图标。
 *
 * 源文件位置：`~/Downloads/refresh_24dp_1F1F1F_FILL0_wght400_GRAD0_opsz24.svg`
 * 与 `~/Downloads/routine_24dp_1F1F1F_FILL0_wght400_GRAD0_opsz24.svg`，
 * path 数据在下方逐个注明。
 *
 * ⚠️ `routine` 在 Material Symbols 里是「routine」这个名字，图形是**带光芒的
 * 半明半暗圆盘**——正好表达「明暗切换」，所以日夜两个方向共用同一枚图标，
 * 不再像上一版那样用月亮 ↔ 太阳互换。
 */
object TopBarGlyphs {

    /**
     * 刷新：一个带反向箭头的圆形箭头（Material Symbols `refresh`）。
     *
     * 源 SVG：
     * ```
     * M12,20q-3.35,0-5.68-2.32T4,12T6.33,6.32T12,4q1.73,0 3.3,0.71Q16.88,5.43 18,6.75V4h2v7H13V9h4.2
     * q-0.8-1.4-2.19-2.2T12,6Q9.5,6 7.75,7.75T6,12t1.75,4.25T12,18q1.93,0 3.48-1.1T17.65,14h2.1
     * q-0.7,2.65-2.85,4.32T12,20Z
     * ```
     */
    val Refresh: ImageVector by lazy {
        build("JugeRefresh", REFRESH_PATH)
    }

    /**
     * 深浅色切换：半明半暗的圆盘 + 一圈光芒（Material Symbols `routine`）。
     *
     * 源 SVG：
     * ```
     * M8.44,12.43q-0.66-0.88-1.21-1.85Q7.1,10.93 7.06,11.29T7.03,12q0,2.07 1.45,3.53Q9.93,16.98 12,16.98
     * q0.35,0 0.71-0.05t0.71-0.15q-0.97-0.55-1.85-1.21T9.9,14.1T8.44,12.43Zm5.74,2.46q1.57,0.91 3.38,1.41
     * q-1,1.27-2.45,1.99T12.03,19Q9.1,19 7.06,16.96Q5.03,14.93 5.03,12q0-1.63 0.71-3.08T7.73,6.47
     * q0.5,1.8 1.41,3.38t2.19,2.85t2.85,2.19Zm4.4-0.39q-0.5-0.13-0.99-0.28t-0.96-0.35q0.2-0.45 0.29-0.91
     * T17,12q0-2.08-1.46-3.54T12,7q-0.5,0-0.96,0.09q-0.46,0.09-0.91,0.29Q9.93,6.9 9.79,6.43T9.53,5.45
     * q0.6-0.23 1.22-0.34T12.03,5q2.93,0 4.96,2.04Q19.03,9.07 19.03,12q0,0.65-0.11,1.27T18.58,14.5ZM11,3V0h2V3H11Z
     * m0,21V21h2v3H11ZM19.08,6.35L17.65,4.93l2.13-2.1l1.43,1.4L19.08,6.35ZM4.23,21.18L2.8,19.77l2.13-2.13l1.42,1.43
     * l-2.13,2.1ZM21,13V11h3v2H21ZM0,13V11H3v2H0Zm19.78,8.2l-2.13-2.13l1.42-1.43l2.1,2.13l-1.4,1.43ZM4.93,6.35L2.83,4.22
     * L4.23,2.8L6.35,4.93L4.93,6.35ZM9.9,14.1Z
     * ```
     */
    val Theme: ImageVector by lazy {
        build("JugeTheme", THEME_PATH)
    }

    // ── 导入 ─────────────────────────────────────────────────────────────────

    /**
     * 把一条 SVG path 原样装进 `ImageVector`。
     *
     * viewport 固定 24：两个源文件的 `viewBox` 都是 `0 0 24 24`，
     * 传其它值会整体缩放错位。填充色写黑——`Icon` 的 tint 会覆盖它。
     */
    private fun build(name: String, svgPath: String): ImageVector =
        ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f,
        ).apply {
            addPath(
                pathData = addPathNodes(svgPath),
                fill = SolidColor(Color.Black),
            )
        }.build()

    /** Material Symbols `refresh`（FILL0 / wght400 / 24dp）的原始 path */
    private const val REFRESH_PATH =
        "M12,20q-3.35,0-5.68-2.32T4,12T6.33,6.32T12,4q1.73,0 3.3,0.71Q16.88,5.43 18,6.75V4h2v7H13V9h4.2" +
            "q-0.8-1.4-2.19-2.2T12,6Q9.5,6 7.75,7.75T6,12t1.75,4.25T12,18q1.93,0 3.48-1.1T17.65,14h2.1" +
            "q-0.7,2.65-2.85,4.32T12,20Z"

    /** Material Symbols `routine`（FILL0 / wght400 / 24dp）的原始 path */
    private const val THEME_PATH =
        "M8.44,12.43q-0.66-0.88-1.21-1.85Q7.1,10.93 7.06,11.29T7.03,12q0,2.07 1.45,3.53Q9.93,16.98 12,16.98" +
            "q0.35,0 0.71-0.05t0.71-0.15q-0.97-0.55-1.85-1.21T9.9,14.1T8.44,12.43Zm5.74,2.46q1.57,0.91 3.38,1.41" +
            "q-1,1.27-2.45,1.99T12.03,19Q9.1,19 7.06,16.96Q5.03,14.93 5.03,12q0-1.63 0.71-3.08T7.73,6.47" +
            "q0.5,1.8 1.41,3.38t2.19,2.85t2.85,2.19Zm4.4-0.39q-0.5-0.13-0.99-0.28t-0.96-0.35q0.2-0.45 0.29-0.91" +
            "T17,12q0-2.08-1.46-3.54T12,7q-0.5,0-0.96,0.09q-0.46,0.09-0.91,0.29Q9.93,6.9 9.79,6.43T9.53,5.45" +
            "q0.6-0.23 1.22-0.34T12.03,5q2.93,0 4.96,2.04Q19.03,9.07 19.03,12q0,0.65-0.11,1.27T18.58,14.5ZM11,3V0h2V3H11Z" +
            "m0,21V21h2v3H11ZM19.08,6.35L17.65,4.93l2.13-2.1l1.43,1.4L19.08,6.35ZM4.23,21.18L2.8,19.77l2.13-2.13l1.42,1.43" +
            "l-2.13,2.1ZM21,13V11h3v2H21ZM0,13V11H3v2H0Zm19.78,8.2l-2.13-2.13l1.42-1.43l2.1,2.13l-1.4,1.43ZM4.93,6.35L2.83,4.22" +
            "L4.23,2.8L6.35,4.93L4.93,6.35ZM9.9,14.1Z"
}
