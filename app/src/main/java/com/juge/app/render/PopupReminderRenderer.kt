package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * 弹窗提醒：白色圆角窗口卡 + 顶部绿色标题栏 + 三颗「红绿灯」圆点。
 *
 * 设计稿 `弹窗提醒.svg`（250×120，与 4×2 卡面同比例）实测：
 * - 卡面：`<rect width=250 height=120 rx=5 fill=white>`，满幅圆角卡，**底色可换**；
 * - 标题栏：`<rect width=250 height=14 rx=2 fill=#0FA463>`，压在卡面上沿，
 *   栏内有一条 `0.5~1` 的白色 10% 描边（`stroke-opacity=0.1`）；
 * - 圆点：三颗 r=3.5 的圆，圆心分别在 x=8.5 / 19.5 / 30.5、y=7.5，
 *   颜色依次 `#FC5151`（红）/ `#F7B12E`（黄）/ `white`（白）；
 * - 正文区：标题栏以下整片白面，设计稿这里什么都没有。
 *
 * 走**路线 A（无素材）**：卡面、标题栏与圆点全部由本渲染器按设计稿比例现画，
 * 组件被拖成任何比例时，标题栏高度、圆点大小与栏内位置都跟着卡面等比缩放。
 */
internal object PopupReminderRenderer {

    /** 设计稿画布（250×120）。x 以宽度、y 以高度为分母。 */
    private const val CANVAS_WIDTH = 250f
    private const val CANVAS_HEIGHT = 120f

    // 标题栏：设计稿 rect height=14，圆角 2（上沿与卡面同圆角，下沿是直角）
    private const val TITLE_BAR_BOTTOM = 14f / CANVAS_HEIGHT
    private const val TITLE_BAR_RADIUS_DP = 2f

    private val TITLE_BAR_COLOR = Color.parseColor("#0FA463")

    /** 栏内那条白色 10% 描边（设计稿 `rect x=0.5 y=0.5 w=249 h=13 rx=1.5 stroke=white stroke-opacity=0.1`） */
    private val TITLE_BAR_STROKE_COLOR = Color.argb(26, 255, 255, 255)

    // 三颗圆点：r=3.5，圆心 y=7.5，x=8.5 / 19.5 / 30.5
    private const val DOT_RADIUS = 3.5f
    private const val DOT_CENTER_Y = 7.5f
    private val DOT_CENTER_XS = floatArrayOf(8.5f, 19.5f, 30.5f)
    private val DOT_COLORS = intArrayOf(
        Color.parseColor("#FC5151"),
        Color.parseColor("#F7B12E"),
        Color.WHITE,
    )

    /**
     * 正文安全区：标题栏以下整片白面。
     *
     * 上沿从栏底（14/120）再让 4px 呼吸位，左右各收 8%、下沿收到 92% 不贴卡边；
     * 栏下之外没有任何装饰，行数预算的底部余量放宽到 4dp。
     */
    private const val TEXT_TOP = 18f / CANVAS_HEIGHT
    private const val TEXT_BOTTOM = 0.92f
    private const val TEXT_SIDE = 0.08f

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 标题栏矩形（卡面上沿那一条） */
    fun titleBarRect(outerRect: RectF): RectF = RectF(
        outerRect.left,
        outerRect.top,
        outerRect.right,
        outerRect.top + outerRect.height() * TITLE_BAR_BOTTOM,
    )

    /** 第 [index] 颗圆点的圆心与半径；半径按「较窄边」缩放，方形卡上也不会变成巨点 */
    fun dotCenter(index: Int, outerRect: RectF): Pair<Float, Float> {
        val sx = outerRect.width() / CANVAS_WIDTH
        val sy = outerRect.height() / CANVAS_HEIGHT
        return Pair(
            outerRect.left + DOT_CENTER_XS[index] * sx,
            outerRect.top + DOT_CENTER_Y * sy,
        )
    }

    /** 圆点直径（px）：按卡面宽 / 高里较小的那个换算，保证是正圆且不随卡面被拉扁 */
    fun dotDiameter(outerRect: RectF): Float {
        val s = minOf(outerRect.width() / CANVAS_WIDTH, outerRect.height() / CANVAS_HEIGHT)
        return DOT_RADIUS * 2f * s
    }

    /** 正文安全区（标题栏以下） */
    fun textRect(outerRect: RectF): RectF {
        val side = outerRect.width() * TEXT_SIDE
        return RectF(
            outerRect.left + side,
            outerRect.top + outerRect.height() * TEXT_TOP,
            outerRect.right - side,
            outerRect.top + outerRect.height() * TEXT_BOTTOM,
        )
    }

    /**
     * 画标题栏（含内圈白描边）与三颗圆点。
     *
     * 卡面本身由管线按 `backgroundColor` / 背景图铺好（满幅圆角卡、可换色），
     * 这里只叠标题栏与圆点；**标题栏颜色固定为设计稿的 #0FA463**——
     * 它是这款风格的窗口语义（"这是系统弹窗"），不与卡面底色联动。
     */
    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        if (alpha <= 0) return

        val canvas = scene.canvas
        val densityScale = scene.densityScale
        val outer = scene.outerRect
        val bar = titleBarRect(outer)
        val barRadius = TITLE_BAR_RADIUS_DP * densityScale

        // 标题栏：设计稿是四角半径 2 的矩形（上沿被卡面圆角裁住，下沿自己带 2 的圆角），
        // 所以直接按 barRect + 2dp 画，再裁到卡面路径里。
        val barPath = Path().apply {
            addRoundRect(
                bar,
                barRadius,
                barRadius,
                Path.Direction.CW,
            )
        }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = TITLE_BAR_COLOR
            this.alpha = alpha
        }
        canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.drawPath(barPath, barPaint)

        // 栏内那圈白色 10% 描边（设计稿里贴着栏边的一根极浅线）
        val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1f * densityScale
            color = TITLE_BAR_STROKE_COLOR
            this.alpha = (26 * alpha / 255f).toInt().coerceIn(0, 255)
        }
        val inset = 0.5f * densityScale
        canvas.drawRoundRect(
            RectF(bar.left + inset, bar.top + inset, bar.right - inset, bar.bottom - inset),
            (barRadius - inset).coerceAtLeast(0f),
            (barRadius - inset).coerceAtLeast(0f),
            strokePaint,
        )

        // 三颗「红绿灯」圆点
        val diameter = dotDiameter(outer)
        DOT_CENTER_XS.indices.forEach { index ->
            val (cx, cy) = dotCenter(index, outer)
            val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = DOT_COLORS[index]
                this.alpha = alpha
            }
            canvas.drawCircle(cx, cy, diameter / 2f, dotPaint)
        }
        canvas.restore()
    }
}
