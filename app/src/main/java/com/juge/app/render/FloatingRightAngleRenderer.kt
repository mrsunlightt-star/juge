package com.juge.app.render

import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF

/**
 * 悬浮直角：棕色底面上浮着一张白色直角卡。
 *
 * 设计稿 `悬浮直角.svg`（249×124 画布）实测：
 * - 底面：`rect width=249 height=124 fill=#C3967B`，满幅铺满，四角直角；
 * - 悬浮卡：`rect x=4 y=4 width=240 height=115 fill=white`，四角直角；
 * - 投影：`dx=1 / dy=1 / stdDeviation=2 / 25% 黑`，只落在白卡外沿。
 *
 * 底色跟「小组件背景颜色」走（默认 #C3967B），由管线先铺满整卡；
 * 本渲染器只叠白色悬浮卡、卡外投影与进入白卡的自定义背景图。
 * 正文落在白卡内部，卡片四周不贴边。
 */
internal object FloatingRightAngleRenderer {

    /** 设计稿画布 249×124 */
    private const val CANVAS_WIDTH = 249f
    private const val CANVAS_HEIGHT = 124f

    // 白卡在棕色底面上的可见范围（设计稿坐标 x 4~244 / y 4~119）
    private const val PAPER_LEFT = 4f / CANVAS_WIDTH
    private const val PAPER_TOP = 4f / CANVAS_HEIGHT
    private const val PAPER_RIGHT = 244f / CANVAS_WIDTH
    private const val PAPER_BOTTOM = 119f / CANVAS_HEIGHT

    /** 白卡底色固定为设计稿的纯白，不跟随棕色底面换色。 */
    private val PAPER_COLOR = Color.WHITE

    /** 设计稿白卡投影：dx=1 / dy=1 / σ=2 / 25% 黑。 */
    private const val SHADOW_DX = 1f / CANVAS_WIDTH
    private const val SHADOW_DY = 1f / CANVAS_HEIGHT
    private const val SHADOW_SIGMA = 2f / CANVAS_HEIGHT
    private const val SHADOW_COLOR = 0x40000000

    /**
     * 正文安全区：白卡内再收一圈。
     *
     * 设计稿只给了空白卡面，没有文字；左右留 6%、上下各留 8%，
     * 既避开投影内沿，也在 4×2 下保留约 85% 的可用宽度与高度。
     */
    private const val TEXT_SIDE = 0.06f
    private const val TEXT_TOP = 0.08f
    private const val TEXT_BOTTOM = 0.92f

    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 白色悬浮卡矩形（设计稿 x 4~244 / y 4~119 的等比映射）。 */
    fun paperRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * PAPER_LEFT,
        outerRect.top + outerRect.height() * PAPER_TOP,
        outerRect.left + outerRect.width() * PAPER_RIGHT,
        outerRect.top + outerRect.height() * PAPER_BOTTOM,
    )

    /** 正文安全区：白色悬浮卡内部，左右各收 6%、上下各收 8%。 */
    fun textRect(outerRect: RectF): RectF {
        val paper = paperRect(outerRect)
        val side = paper.width() * TEXT_SIDE
        return RectF(
            paper.left + side,
            paper.top + paper.height() * TEXT_TOP,
            paper.right - side,
            paper.top + paper.height() * TEXT_BOTTOM,
        )
    }

    /**
     * 画悬浮卡与卡外投影。
     *
     * 棕色底面已经由管线按 `backgroundColor` 铺好；此处不重铺底面，
     * 避免渐变背景被一层纯色覆盖。自定义背景图只铺进白色悬浮卡。
     */
    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        val bg = scene.bgBitmap
        if (alpha <= 0) {
            // 背景不透明度为 0 时本函数不绘制，但自定义背景图由本次渲染持有，仍要释放
            if (bg != null && !scene.bgFromCache && !bg.isRecycled) bg.recycle()
            return
        }

        val canvas = scene.canvas
        val paper = paperRect(scene.outerRect)
        val radius = scene.effectiveCornerRadiusDp * scene.densityScale
        val paperPath = Path().apply {
            if (radius <= 0f) addRect(paper, Path.Direction.CW)
            else addRoundRect(paper, radius, radius, Path.Direction.CW)
        }
        val outsidePaper = Path().apply {
            addRect(scene.outerRect, Path.Direction.CW)
            op(paperPath, Path.Op.DIFFERENCE)
        }

        // 1. 卡外投影：设计稿用 feComposite operator="out" 挖掉被白卡盖住的部分，
        //    这里先裁到白卡之外再画，半透明白卡不会透出自己的阴影。
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            this.alpha = alpha
            setShadowLayer(
                SHADOW_SIGMA * scene.targetHeight / 0.57735f,
                SHADOW_DX * scene.targetWidth,
                SHADOW_DY * scene.targetHeight,
                SHADOW_COLOR,
            )
        }
        val shadowSave = canvas.save()
        canvas.clipPath(outsidePaper)
        canvas.drawPath(paperPath, shadowPaint)
        canvas.restoreToCount(shadowSave)

        // 2. 白色直角悬浮卡
        val paperPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PAPER_COLOR
            this.alpha = alpha
        }
        canvas.drawPath(paperPath, paperPaint)

        // 3. 自定义背景图只铺进白卡；预设图由缓存管理，自定义图随本次渲染释放
        if (bg != null && !bg.isRecycled) {
            val bgSave = canvas.save()
            canvas.clipPath(paperPath)
            BgImageRenderer.drawBgImage(canvas, bg, paper, scene.style)
            canvas.restoreToCount(bgSave)
            if (!scene.bgFromCache) bg.recycle()
        }
    }
}
