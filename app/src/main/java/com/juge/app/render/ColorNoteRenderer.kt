package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.R

/**
 * 彩色便签：蓝紫圆角便签 + 左上角白色「#1」角标。
 *
 * 设计稿 `彩色便签.svg`（258×133 画布）实测：
 * - 卡面：`rect x=4 y=0 width=250 height=125 rx=5 fill=#6F8BEF`，即卡面左右各留 4px、
 *   底部留 8px 给投影，卡面本身并不铺满整张画布；
 * - 投影：`feOffset dy=4` + `feGaussianBlur stdDeviation=2` + 25% 黑，只落在卡面外沿，
 *   设计稿的滤镜区域就是整张 133px 高画布，所以下沿会被画布切掉一点；
 * - 角标：左上角白色「#1」字形轮廓，包围盒 x 14.34~33.24 / y 9.45~24，
 *   由 `tools/svg_to_vectordrawable.py` 导出成矢量 `color_note_1`（不是系统字体）。
 *
 * 与「蓝色便签」（`BLUE_NOTE`，顶部 NOTE + 信息钮 + 底部签条）是两款不同的风格：
 * 这款整卡只有一块纯色卡面与一枚角标，正文落在角标下方的留白区。
 */
internal object ColorNoteRenderer {

    // 设计稿画布
    private const val CANVAS_W = 258f
    private const val CANVAS_H = 133f

    // 卡面（设计稿 rect x=4 y=0 w=250 h=125）：左右各留 4px、底部留 8px 给投影，
    // 按画布比例映射到组件上，保证任何尺寸下投影都有落点、不贴边。
    private const val CARD_LEFT = 4f / CANVAS_W
    private const val CARD_TOP = 0f / CANVAS_H
    private const val CARD_RIGHT = 254f / CANVAS_W
    private const val CARD_BOTTOM = 125f / CANVAS_H

    // 角标字形包围盒（设计稿画布坐标）
    private const val GLYPH_LEFT = 14.3409f
    private const val GLYPH_TOP = 9.45455f
    private const val GLYPH_RIGHT = 33.2365f
    private const val GLYPH_BOTTOM = 24f
    private const val GLYPH_ASPECT = (GLYPH_RIGHT - GLYPH_LEFT) / (GLYPH_BOTTOM - GLYPH_TOP)

    /** 投影：`feOffset dy=4` + `feGaussianBlur stdDeviation=2` + 25% 黑（设计稿 258×133 画布） */
    private const val SHADOW_DY = 4f / CANVAS_H
    private const val SHADOW_SIGMA = 2f / CANVAS_H
    private const val SHADOW_COLOR = 0x40000000

    /**
     * 正文安全区：角标下方的整片留白。
     *
     * 角标下沿在卡面高度的 `24/125`，正文从 `30/125` 起排、左右各收 8%，
     * 下沿留 8% 不贴卡边。行数预算的底部余量放宽到 4dp——安全区下沿之外只有纯色卡面。
     */
    private const val TEXT_TOP = 30f / 125f
    private const val TEXT_BOTTOM = 0.92f
    private const val TEXT_SIDE = 0.08f

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 卡面矩形（设计稿里卡面本身的可见范围，不含投影） */
    fun cardRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * CARD_LEFT,
        outerRect.top + outerRect.height() * CARD_TOP,
        outerRect.left + outerRect.width() * CARD_RIGHT,
        outerRect.top + outerRect.height() * CARD_BOTTOM,
    )

    /**
     * 左上角标矩形：按设计稿包围盒摆位、按卡面宽度等比缩放。
     *
     * 卡面按 258×133 设计稿等比映射到当前 outerRect，所以横向缩放足够；
     * 高度由字形自身宽高比推出，组件被拖成 4×4 时角标也不会被纵向拉长。
     */
    fun glyphRect(outerRect: RectF): RectF {
        val card = cardRect(outerRect)
        val scale = card.width() / 250f
        val height = (GLYPH_BOTTOM - GLYPH_TOP) * scale
        val width = height * GLYPH_ASPECT
        val left = card.left + (GLYPH_LEFT - 4f) * scale
        val top = card.top + GLYPH_TOP * scale
        return RectF(left, top, left + width, top + height)
    }

    /** 正文安全区（角标下方） */
    fun textRect(outerRect: RectF): RectF {
        val card = cardRect(outerRect)
        val side = card.width() * TEXT_SIDE
        return RectF(
            card.left + side,
            card.top + card.height() * TEXT_TOP,
            card.right - side,
            card.top + card.height() * TEXT_BOTTOM,
        )
    }

    /**
     * 画投影、卡面与角标。
     *
     * 卡面底色跟「小组件背景颜色」与「背景不透明度」走（默认 #6F8BEF）；
     * 自定义背景图只铺进卡面，不会盖到卡外那圈透明投影区。
     *
     * 卡面由本渲染器自己摆（形状登记在 `OWN_BACKGROUND_SHAPES`，管线不再整卡铺图），
     * 投影也只画在卡面**外沿**：设计稿滤镜用 `feComposite operator="out"` 挖掉了
     * 被卡面盖住的那部分阴影，否则会把半透明卡面压深。
     */
    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val canvas = scene.canvas
        val card = cardRect(scene.outerRect)
        val densityScale = scene.densityScale
        val radius = scene.effectiveCornerRadiusDp * densityScale
        val cardPath = Path().apply {
            if (radius <= 0f) addRect(card, Path.Direction.CW)
            else addRoundRect(card, radius, radius, Path.Direction.CW)
        }
        val circleClip = Path().apply {
            addRect(scene.outerRect, Path.Direction.CW)
            op(cardPath, Path.Op.DIFFERENCE)
        }

        val fillColor = scene.style.backgroundColor
        if (alpha > 0) {
            // 设计稿投影：dy=4 / σ=2 / 25% 黑。只画卡面外沿，投影被画布下沿裁掉一点，与稿子一致。
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                if (Color.alpha(color) < 255) color = color or 0xFF000000.toInt()
                setShadowLayer(
                    SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                    0f,
                    SHADOW_DY * scene.targetHeight,
                    SHADOW_COLOR,
                )
                this.alpha = alpha
            }
            val shadowSave = canvas.save()
            canvas.clipPath(circleClip)
            canvas.drawPath(cardPath, shadowPaint)
            canvas.restoreToCount(shadowSave)

            val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = fillColor
                this.alpha = (Color.alpha(fillColor) * alpha / 255f).toInt().coerceIn(0, 255)
            }
            canvas.drawPath(cardPath, cardPaint)

            // 自定义背景图只铺进卡面；预设图由缓存管理，自定义图随本次渲染释放
            val bg = scene.bgBitmap
            if (bg != null && !bg.isRecycled) {
                val bgSave = canvas.save()
                canvas.clipPath(cardPath)
                BgImageRenderer.drawBgImage(canvas, bg, card, scene.style)
                canvas.restoreToCount(bgSave)
                if (!scene.bgFromCache) bg.recycle()
            }
        }

        val drawable = ContextCompat.getDrawable(scene.context, R.drawable.color_note_1) ?: return
        val glyph = glyphRect(scene.outerRect)
        drawable.setBounds(
            glyph.left.toInt(),
            glyph.top.toInt(),
            glyph.right.toInt(),
            glyph.bottom.toInt(),
        )
        drawable.alpha = alpha
        drawable.setColorFilter(PorterDuffColorFilter(Color.WHITE, PorterDuff.Mode.SRC_IN))
        drawable.draw(canvas)
    }
}
