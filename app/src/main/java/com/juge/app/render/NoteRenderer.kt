package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import androidx.core.content.ContextCompat
import com.juge.app.R
import kotlin.math.roundToInt

/**
 * 便签：浅黄圆角卡 + 上下两排灰蓝图标（返回 / 更多 / 清单 / 相机 / 调色板 / 编辑）。
 *
 * 设计稿 `便签.svg`（254×129 画布）实测：
 * - 卡面：`<rect x=2 y=1 width=250 height=125 rx=5 fill=#FFF1AB>`，左右各留 2px、
 *   上留 1px、下留 3px 放投影；
 * - 投影：`feMorphology radius=1 dilate` + `feOffset dy=1` + `feGaussianBlur stdDeviation=0.5`
 *   + 25% 黑，`feComposite operator=out` 只落在卡面外沿；
 * - 顶部图标：左上返回箭头 x 11.6~21.341 / y 4.052~11.948，
 *   右上圆形更多钮 x 233.92~244.08 / y 5.111~14.597；
 * - 底部图标：清单 x 20~33.006 / y 111.5~122.5、相机 x 83.938~97.062 / y 112~123.5、
 *   调色板 x 158.824~170.179 / y 111.913~123.83、编辑 x 220.607~232.393 / y 112.5~123.5；
 *   六枚图标均为 #948E8E，由 `tools/svg_to_vectordrawable.py` 从设计稿导出为 `note_*` 矢量。
 *
 * 走路线 A：卡面与投影由本渲染器按设计稿比例现画，没有整卡素材。
 * 卡面底色跟「小组件背景颜色」与「背景不透明度」走（默认 #FFF1AB）；
 * 自定义背景图只铺进卡面，不盖住卡外投影透明边与图标。
 * 图标按卡面宽度等比缩放、分别贴住卡面上/下沿，4×4 下也不会被纵向拉扁。
 */
internal object NoteRenderer {

    private const val CANVAS_WIDTH = 254f
    private const val CANVAS_HEIGHT = 129f

    // 卡面（设计稿 rect x=2 y=1 w=250 h=125 rx=5）：四周留投影边
    private val CARD_RECT = floatArrayOf(2f, 1f, 252f, 126f)
    private const val CARD_WIDTH_PX = 250f

    /** 投影：`dilate 1 / dy=1 / σ=0.5 / 25% 黑`，只落在卡面外沿 */
    private const val SHADOW_SPREAD = 1f / CANVAS_HEIGHT
    private const val SHADOW_DY = 1f / CANVAS_HEIGHT
    private const val SHADOW_SIGMA = 0.5f / CANVAS_HEIGHT
    private const val SHADOW_COLOR = 0x40000000

    /**
     * 六枚图标：资源名 + 相对卡面边缘的偏移 / 尺寸（设计稿 px） + 贴靠的角。
     *
     * 顶部两枚贴卡面上沿（左上 / 右上），底部四枚贴卡面下沿；
     * 横向偏移按卡面宽度等比缩放，保持图标在 4×2 与 4×4 下都不变形、不飘出卡面。
     */
    private data class Icon(
        val resId: Int,
        val edge: Float,
        val top: Float,
        val width: Float,
        val height: Float,
        val anchorRight: Boolean,
        val anchorBottom: Boolean,
    )

    private val ICONS = listOf(
        // 返回箭头：卡面左上（x 11.6 - 2 = 9.6，y 4.052 - 1 = 3.052）
        Icon(R.drawable.note_back, edge = 9.6f, top = 3.052f, width = 9.741f, height = 7.896f,
            anchorRight = false, anchorBottom = false),
        // 更多：卡面右上（252 - 244.08 = 7.92，y 5.111 - 1 = 4.111）
        Icon(R.drawable.note_more, edge = 7.92f, top = 4.111f, width = 10.16f, height = 9.486f,
            anchorRight = true, anchorBottom = false),
        // 清单：卡面左下（x 20 - 2 = 18，126 - 122.5 = 3.5）
        Icon(R.drawable.note_checklist, edge = 18f, top = 3.5f, width = 13.006f, height = 11f,
            anchorRight = false, anchorBottom = true),
        // 相机：卡面底部（x 83.938 - 2 = 81.938，126 - 123.5 = 2.5）
        Icon(R.drawable.note_camera, edge = 81.938f, top = 2.5f, width = 13.124f, height = 11.5f,
            anchorRight = false, anchorBottom = true),
        // 调色板：卡面底部（x 158.824 - 2 = 156.824，126 - 123.83 = 2.17）
        Icon(R.drawable.note_palette, edge = 156.824f, top = 2.17f, width = 11.355f, height = 11.917f,
            anchorRight = false, anchorBottom = true),
        // 编辑：卡面右下（252 - 232.393 = 19.607，126 - 123.5 = 2.5）
        Icon(R.drawable.note_edit, edge = 19.607f, top = 2.5f, width = 11.786f, height = 11f,
            anchorRight = true, anchorBottom = true),
    )

    /**
     * 正文安全区：上下两排图标之间的卡面留白。
     *
     * 顶部图标（更多钮）下沿在 y=14.597、底部图标（清单）上沿在 y=111.5，正文从 y=21 起排、
     * 下沿停在 y=107（与底部图标留 4.5px），左右各留 14px 呼吸位（x 16~238）。
     */
    private const val TEXT_LEFT = 16f / CANVAS_WIDTH
    private const val TEXT_TOP = 21f / CANVAS_HEIGHT
    private const val TEXT_RIGHT = 238f / CANVAS_WIDTH
    private const val TEXT_BOTTOM = 107f / CANVAS_HEIGHT

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 卡面矩形（设计稿里卡面本身的可见范围，不含卡外投影） */
    fun cardRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * (CARD_RECT[0] / CANVAS_WIDTH),
        outerRect.top + outerRect.height() * (CARD_RECT[1] / CANVAS_HEIGHT),
        outerRect.left + outerRect.width() * (CARD_RECT[2] / CANVAS_WIDTH),
        outerRect.top + outerRect.height() * (CARD_RECT[3] / CANVAS_HEIGHT),
    )

    /** 六枚图标的矩形（与 [ICONS] 同序：返回、更多、清单、相机、调色板、编辑） */
    fun iconRects(outerRect: RectF): List<RectF> {
        val card = cardRect(outerRect)
        val scale = card.width() / CARD_WIDTH_PX
        return ICONS.map { icon ->
            val w = icon.width * scale
            val h = icon.height * scale
            val left = if (icon.anchorRight) {
                card.right - icon.edge * scale - w
            } else {
                card.left + icon.edge * scale
            }
            val top = if (icon.anchorBottom) {
                card.bottom - icon.top * scale - h
            } else {
                card.top + icon.top * scale
            }
            RectF(left, top, left + w, top + h)
        }
    }

    /** 正文安全区（上下图标行之间） */
    fun textRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * TEXT_LEFT,
        outerRect.top + outerRect.height() * TEXT_TOP,
        outerRect.left + outerRect.width() * TEXT_RIGHT,
        outerRect.top + outerRect.height() * TEXT_BOTTOM,
    )

    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val bg = scene.bgBitmap
        if (alpha <= 0) {
            // 背景不透明度为 0 时本函数不绘制，但自定义背景图由本次渲染持有，仍要释放
            if (bg != null && !scene.bgFromCache && !bg.isRecycled) bg.recycle()
            return
        }
        val canvas = scene.canvas
        val outer = scene.outerRect
        val card = cardRect(outer)
        val densityScale = scene.densityScale
        val radius = scene.effectiveCornerRadiusDp * densityScale
        val cardPath = roundedPath(card, radius)
        val outsideCard = Path().apply {
            addRect(outer, Path.Direction.CW)
            op(cardPath, Path.Op.DIFFERENCE)
        }

        val fillColor = scene.style.backgroundColor

        // 1. 设计稿投影：dilate 1 → dy=1 → σ=0.5 → 25% 黑，只落在卡面外沿
        val spread = SHADOW_SPREAD * scene.targetHeight
        val shadowPath = roundedPath(
            RectF(card.left - spread, card.top - spread, card.right + spread, card.bottom + spread),
            (radius + spread).coerceAtLeast(0f),
        )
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
        canvas.clipPath(outsideCard)
        canvas.drawPath(shadowPath, shadowPaint)
        canvas.restoreToCount(shadowSave)

        // 2. 卡面底色（跟「小组件背景颜色」与「背景不透明度」走）
        val cardPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = fillColor
            this.alpha = (Color.alpha(fillColor) * alpha / 255f).toInt().coerceIn(0, 255)
        }
        canvas.drawPath(cardPath, cardPaint)

        // 3. 自定义背景图只铺进卡面；预设图由缓存管理，自定义图随本次渲染释放
        if (bg != null && !bg.isRecycled) {
            val bgSave = canvas.save()
            canvas.clipPath(cardPath)
            BgImageRenderer.drawBgImage(canvas, bg, card, scene.style)
            canvas.restoreToCount(bgSave)
            if (!scene.bgFromCache) bg.recycle()
        }

        // 4. 六枚灰蓝图标：保留设计稿颜色，不随卡面底色染色
        val rects = iconRects(outer)
        ICONS.forEachIndexed { index, icon ->
            val drawable = ContextCompat.getDrawable(scene.context, icon.resId) ?: return@forEachIndexed
            val rect = rects[index]
            drawable.setBounds(
                rect.left.roundToInt(),
                rect.top.roundToInt(),
                rect.right.roundToInt(),
                rect.bottom.roundToInt(),
            )
            drawable.alpha = alpha
            drawable.draw(canvas)
        }
    }

    private fun roundedPath(rect: RectF, radius: Float): Path = Path().apply {
        if (radius <= 0f) addRect(rect, Path.Direction.CW)
        else addRoundRect(rect, radius, radius, Path.Direction.CW)
    }
}
