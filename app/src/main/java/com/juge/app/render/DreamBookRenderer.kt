package com.juge.app.render

import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader

/**
 * 梦想之书：一层橙色封套包住奶油内衬与白色书页，书页正中有一条装订线。
 *
 * 设计稿 `梦想之书.svg`（259×234 画布）实测：
 * - 封套：`rect x=2 y=1 w=255 h=229 rx=5 fill=#F7B12E`，外圈 1px #948E8E 描边；
 *   外沿带 `dy=2 / σ=0.5 / 25% 黑` 投影，画布左右各留 2px、底部留 4px 给投影；
 * - 内衬：`rect x=6 y=7 w=247 h=218 rx=5 fill=#F3CEA8`，0.2px #CAC4D0 描边；
 * - 书页：`rect x=9.75 y=9.75 w=239.5 h=211.5 rx=5.25 fill=#FAF9F6`，0.5px #CAC4D0 描边；
 * - 书脊：x=129.1 的 0.2px #EFEDED 竖线，带 `dx=1 / dy=1 / σ=1` 的柔和黑影。
 *
 * 卡框与投影全部由代码绘制（路线 A），外封底色跟「小组件背景颜色」走；
 * 内衬、书页与书脊保持设计稿配色。用户选的自定义背景图只铺进白色书页，
 * 不会盖掉橙色封套与两层内框。正文落在书页中央的留白区，可以跨过书脊。
 */
internal object DreamBookRenderer {

    /** 设计稿画布：259×234 */
    private const val CANVAS_W = 259f
    private const val CANVAS_H = 234f

    // 三层卡框（设计稿像素 → 画布比例）
    private const val COVER_LEFT = 2f / CANVAS_W
    private const val COVER_TOP = 1f / CANVAS_H
    private const val COVER_RIGHT = 257f / CANVAS_W
    private const val COVER_BOTTOM = 230f / CANVAS_H

    private const val LINING_LEFT = 6f / CANVAS_W
    private const val LINING_TOP = 7f / CANVAS_H
    private const val LINING_RIGHT = 253f / CANVAS_W
    private const val LINING_BOTTOM = 225f / CANVAS_H

    private const val PAGE_LEFT = 9.75f / CANVAS_W
    private const val PAGE_TOP = 9.75f / CANVAS_H
    private const val PAGE_RIGHT = 249.25f / CANVAS_W
    private const val PAGE_BOTTOM = 221.25f / CANVAS_H

    // 书脊线（设计稿坐标）
    private const val SEAM_X = 129.1f / CANVAS_W
    private const val SEAM_TOP = 10f / CANVAS_H
    private const val SEAM_BOTTOM = 221f / CANVAS_H

    // 设计稿配色
    private const val COVER_STROKE_COLOR = 0xFF948E8E.toInt()
    private const val LINING_COLOR = 0xFFF3CEA8.toInt()
    private const val LINING_STROKE_COLOR = 0x33CAC4D0
    private const val PAGE_COLOR = 0xFFFAF9F6.toInt()
    private const val PAGE_STROKE_COLOR = 0x80CAC4D0.toInt()
    private const val SEAM_COLOR = 0xFFEFEDED.toInt()

    // 线宽（设计稿口径，按宽度比例映射）
    private const val COVER_STROKE_PX = 1f
    private const val LINING_STROKE_PX = 0.2f
    private const val PAGE_STROKE_PX = 0.5f
    private const val SEAM_STROKE_PX = 0.2f

    /**
     * 封套投影：`feOffset dy=2` + `feGaussianBlur stdDeviation=0.5` + 25% 黑。
     *
     * 投影画在封套外沿、先于封套本身；设计稿滤镜用 `feComposite operator="out"`
     * 把被封套盖住的那部分挖掉了，所以这里先裁到「封套之外」再画。
     */
    private const val SHADOW_DY_DP = 2f
    private const val SHADOW_SIGMA_DP = 0.5f
    private const val SHADOW_COLOR = 0x40000000

    /** 正文区底部余量（dp）：书页下沿之外只有内衬与封套，留 4dp 呼吸位即可 */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 封套矩形（可见范围，不含投影） */
    fun coverRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, COVER_LEFT, COVER_TOP, COVER_RIGHT, COVER_BOTTOM)

    /** 奶油内衬矩形 */
    fun liningRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, LINING_LEFT, LINING_TOP, LINING_RIGHT, LINING_BOTTOM)

    /** 白色书页矩形 */
    fun pageRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, PAGE_LEFT, PAGE_TOP, PAGE_RIGHT, PAGE_BOTTOM)

    /**
     * 正文安全区：白色书页内再收一圈。
     *
     * 书页本身只占画布 x 3.8%~96.2% / y 4.2%~94.6%，这里从 8% 起排、到 92%/90% 为止，
     * 既避开书页圆角与装订线两端的磨损，也不会把正文压到橙色封套上。
     */
    fun textRect(outerRect: RectF): RectF =
        proportionalRect(outerRect, 0.08f, 0.08f, 0.92f, 0.90f)

    /** 装订线横坐标（画布比例），绘制与排版共用 */
    fun seamX(outerRect: RectF): Float = outerRect.left + outerRect.width() * SEAM_X

    fun drawChrome(scene: RenderScene) {
        val alpha = scene.alpha
        if (alpha <= 0) return

        val canvas = scene.canvas
        val densityScale = scene.densityScale
        val widthScale = scene.outerRect.width() / CANVAS_W
        val radius = scene.effectiveCornerRadiusDp * densityScale

        val cover = coverRect(scene.outerRect)
        val lining = liningRect(scene.outerRect)
        val page = pageRect(scene.outerRect)
        val coverPath = roundedPath(cover, radius)
        val liningPath = roundedPath(lining, radius)
        val pagePath = roundedPath(page, radius)

        // 1. 封套投影：只落在封套外沿，避免阴影透进半透明封套把它压深。
        val outsideCover = Path().apply {
            addRect(scene.outerRect, Path.Direction.CW)
            op(coverPath, Path.Op.DIFFERENCE)
        }
        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = scene.style.backgroundColor
            if (Color.alpha(color) < 255) color = color or 0xFF000000.toInt()
            this.alpha = alpha
            setShadowLayer(
                SHADOW_SIGMA_DP / 0.57735f * densityScale,
                0f,
                SHADOW_DY_DP * densityScale,
                SHADOW_COLOR,
            )
        }
        val shadowSave = canvas.save()
        canvas.clipPath(scene.outerPath)
        canvas.clipPath(outsideCover)
        canvas.drawPath(coverPath, shadowPaint)
        canvas.restoreToCount(shadowSave)

        // 2. 橙色封套：底色跟「小组件背景颜色」走，默认设计稿 #F7B12E。
        val coverPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = scene.style.backgroundColor
            this.alpha = (Color.alpha(color) * alpha / 255f).toInt().coerceIn(0, 255)
        }
        canvas.drawPath(coverPath, coverPaint)
        drawStroke(canvas, coverPath, COVER_STROKE_COLOR, COVER_STROKE_PX * widthScale, alpha)

        // 3. 奶油内衬
        val liningPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = LINING_COLOR
            this.alpha = alpha
        }
        canvas.drawPath(liningPath, liningPaint)
        drawStroke(canvas, liningPath, LINING_STROKE_COLOR, LINING_STROKE_PX * widthScale, alpha)

        // 4. 白色书页：没有自定义图时就是纯 #FAF9F6；有图时只铺进书页。
        val pagePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = PAGE_COLOR
            this.alpha = alpha
        }
        val pageSave = canvas.save()
        canvas.clipPath(pagePath)
        canvas.drawRect(page, pagePaint)
        val bg = scene.bgBitmap
        if (bg != null && !bg.isRecycled) {
            BgImageRenderer.drawBgImage(canvas, bg, page, scene.style)
        }
        canvas.restoreToCount(pageSave)

        // 5. 书页描边与装订线。描边画在图片之上，换图后书页边界仍然清楚。
        drawStroke(canvas, pagePath, PAGE_STROKE_COLOR, PAGE_STROKE_PX * widthScale, alpha)
        drawSeam(scene, widthScale, alpha)

        // 自定义图片随本次渲染回收；预设图由缓存统一管理
        if (bg != null && !scene.bgFromCache && !bg.isRecycled) {
            bg.recycle()
        }
    }

    /**
     * 书脊：一条极细的浅灰竖线，两侧带一点柔和暗部。
     *
     * 设计稿的 `filter1_d` 是 `dx=1 / dy=1 / σ=1` 的纯黑阴影；Android 的
     * `setShadowLayer` 对 0.2px 的线几乎没有可见效果，因此用一条水平渐变带还原
     * 那圈 1~2px 的暗部（PNG 实测书脊两侧最暗约 5% 黑），再压上浅灰发丝线。
     */
    private fun drawSeam(scene: RenderScene, widthScale: Float, alpha: Int) {
        val canvas = scene.canvas
        val outerRect = scene.outerRect
        val seamX = seamX(outerRect)
        val top = outerRect.top + outerRect.height() * SEAM_TOP
        val bottom = outerRect.top + outerRect.height() * SEAM_BOTTOM
        val bandHalfWidth = (2.4f * widthScale).coerceAtLeast(0.75f)
        val band = RectF(seamX - bandHalfWidth, top, seamX + bandHalfWidth, bottom)

        val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                band.left,
                0f,
                band.right,
                0f,
                intArrayOf(
                    Color.TRANSPARENT,
                    0x05000000,
                    0x0A000000,
                    0x05000000,
                    Color.TRANSPARENT,
                ),
                floatArrayOf(0f, 0.42f, 0.58f, 0.78f, 1f),
                Shader.TileMode.CLAMP,
            )
            this.alpha = alpha
        }
        canvas.drawRect(band, shadowPaint)

        val seamPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = SEAM_COLOR
            this.alpha = alpha
            strokeWidth = (SEAM_STROKE_PX * widthScale).coerceAtLeast(0.5f)
            style = Paint.Style.STROKE
        }
        canvas.drawLine(seamX, top, seamX, bottom, seamPaint)
    }

    private fun drawStroke(
        canvas: Canvas,
        path: Path,
        color: Int,
        strokeWidth: Float,
        alpha: Int,
    ) {
        if (strokeWidth <= 0f) return
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            this.alpha = (Color.alpha(color) * alpha / 255f).toInt().coerceIn(0, 255)
            style = Paint.Style.STROKE
            this.strokeWidth = strokeWidth
        }
        canvas.drawPath(path, paint)
    }

    private fun roundedPath(rect: RectF, radius: Float): Path = Path().apply {
        if (radius <= 0f) addRect(rect, Path.Direction.CW)
        else addRoundRect(rect, radius, radius, Path.Direction.CW)
    }

    private fun proportionalRect(
        outerRect: RectF,
        left: Float,
        top: Float,
        right: Float,
        bottom: Float,
    ): RectF = RectF(
        outerRect.left + outerRect.width() * left,
        outerRect.top + outerRect.height() * top,
        outerRect.left + outerRect.width() * right,
        outerRect.top + outerRect.height() * bottom,
    )
}
