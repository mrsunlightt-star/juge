package com.juge.app.render

import android.graphics.BlurMaskFilter
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import java.util.Random

/**
 * 撕边照片卡：上半是可替换的照片，照片的**下边缘本身就是撕纸线**，下半是同一张纸的正文区。
 *
 * 几何来自设计稿 `句阁 · 撕纸图片卡 4×4`（1000×1000 画布，与 4×4 卡面同比例）：
 * - 卡面圆角 64/1000（250dp 卡面上约 16dp）；
 * - 撕边基线 y 404/1000，上漂最多约 26、下探最多约 30，带纸纤维的细碎锯齿；
 * - 正文安全区 x 72~928 / y 490~890（设计稿原稿上沿 452，扣掉「今日摘句」标签行）；
 * - 撕边下沿压一层 1~3px 的浅色纤维线——这是「撕」而不是「波浪剪」的关键，只画下沿、不封边。
 *
 * 与「画中世界」「3 号卡片」的关系：同走 `ShapeFamily.CARD_WINDOW`，
 * 图片容器由 [CardWindowRenderer.drawImageWindow] 铺图，只是把容器的裁剪路径换成整条撕边折线。
 *
 * **图片可替换**：`backgroundImagePath`（用户自选）→ 内置 `tear_photo`；
 * 裁切按 [imageAspectRatio]（照片区宽高比）出图，裁切框里看到什么、照片里就显示什么。
 *
 * 撕边用固定种子生成，避免每次重绘形状漂移（与 `TornPaperRenderer` 同一套做法）。
 */
internal object TearPhotoRenderer {

    /** 设计稿画布边长（1000×1000），所有几何常量都以它为分母 */
    private const val CANVAS = 1000f

    /** 撕纸线基线：设计稿 y 404 / 1000 */
    private const val TEAR_BASE = 0.404f

    /** 正文安全区：设计稿 x 72~928 / y 490~890（设计稿 452 起是「今日摘句」标签行，应用内不画） */
    private const val TEXT_LEFT = 0.072f
    private const val TEXT_TOP = 0.490f
    private const val TEXT_RIGHT = 0.928f
    private const val TEXT_BOTTOM = 0.890f

    /**
     * 正文区底部余量（dp）。
     *
     * 正文区下沿之外就是纸面本身、再往外是卡片边，没有装饰要避；默认的 8dp
     * 会在 4×4 的三行预算里白扣掉小半行（与画中世界 / 3 号卡片同一处结论）。
     */
    const val TEXT_BOTTOM_PADDING_DP = 4f

    /** 默认素材：一张与照片区同比例的风景照（用户换图时只替换它） */
    const val DEFAULT_ASSET = "tear_photo"

    /**
     * 撕边的固定种子。
     *
     * 设计稿里有两档（Fine = 20261205、Rough = 7701）；应用内先上细腻档，
     * 粗粝档的形状参数留在文档里，后续要做成第二款预设时换这个种子与下面的幅度即可。
     */
    private const val TEAR_SEED = 20261205L

    /** 采样步长（px @1000 画布）：2.5 足够表现纸纤维的细碎锯齿，又不会生成上千个点 */
    private const val SAMPLE_STEP = 2.5f

    /**
     * 撕纸线的 y 采样（单位 px，画布坐标）。
     *
     * 横向振幅按**宽度**缩放、基线按**高度**缩放：4×2 卡面（250×110dp）上撕边落在 40% 高度，
     * 锯齿幅度与 4×4 一致，不会被拉成一条几乎平直的线。
     */
    private fun tearYs(width: Float, height: Float): FloatArray {
        val rand = Random(TEAR_SEED)
        val wave = noise(rand, 190f, smooth = true)
        val mid = noise(rand, 60f, smooth = true)
        val fine = noise(rand, 6f, smooth = false)
        val micro = noise(rand, 2.5f, smooth = false)

        // 细碎的小豁口：撕纸的标志是这些不对称的 V 形缺口。
        // 缺口宽度只有 2~5px，斜边够陡才会在屏幕上留下"毛刺"，宽了就成了波浪。
        val notches = List(14) {
            TearNotch(
                x = 0.02f + rand.nextFloat() * 0.96f,
                depth = (4f + rand.nextFloat() * 12f) / CANVAS,
                width = (1.6f + rand.nextFloat() * 3.2f) / CANVAS,
                up = rand.nextFloat() > 0.3f,
            )
        }
        // 稍大的撕裂尖角：向上挑的居多（照片一侧被撕掉一块）
        val spikes = List(6) {
            TearNotch(
                x = 0.04f + rand.nextFloat() * 0.92f,
                depth = (9f + rand.nextFloat() * 16f) / CANVAS,
                width = (4f + rand.nextFloat() * 7f) / CANVAS,
                up = rand.nextFloat() > 0.25f,
            )
        }

        val steps = (CANVAS / SAMPLE_STEP).toInt().coerceAtLeast(2)
        val ys = FloatArray(steps + 1)
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            var y = TEAR_BASE * height +
                0.015f * width * (0.5f - t) +
                0.0080f * width * wave(t) +
                0.0042f * width * mid(t) +
                0.0026f * width * fine(t) +
                0.0012f * width * micro(t)
            for (n in notches) {
                val d = (t - n.x) / n.width
                // 三角缺口：到顶点后**立刻**收回，不留圆弧肩部（肩部一圆就成波浪）
                if (kotlin.math.abs(d) < 1f) {
                    y += (if (n.up) -1f else 1f) * n.depth * width * (1f - kotlin.math.abs(d))
                }
            }
            for (s in spikes) {
                val d = (t - s.x) / s.width
                y += (if (s.up) -1f else 1f) * s.depth * width * kotlin.math.exp(-d * d)
            }
            ys[i] = y
        }
        return ys
    }

    private class TearNotch(val x: Float, val depth: Float, val width: Float, val up: Boolean)

    /** 平滑/锯齿噪声：按固定步长取值、线性插值（与设计稿的 mulberry32 + 值噪声同一套做法） */
    private fun noise(rand: Random, grid: Float, smooth: Boolean): (Float) -> Float {
        val count = (CANVAS / grid).toInt() + 3
        val values = FloatArray(count) { rand.nextFloat() * 2f - 1f }
        return { t ->
            val g = t * CANVAS / grid
            val i = g.toInt().coerceAtLeast(0)
            var f = g - i
            if (smooth) f = f * f * (3f - 2f * f)
            val a = values[i.coerceAtMost(values.lastIndex)]
            val b = values[(i + 1).coerceAtMost(values.lastIndex)]
            a * (1f - f) + b * f
        }
    }

    /**
     * 照片路径：上沿 + 左右两边一直到撕纸线，底边就是那条折线。
     *
     * 换成矩形会把撕边盖住——这正是「换图不影响撕边」的实现方式：
     * 用户只换图片内容，路径永远由这里的固定种子生成。
     */
    private fun photoPath(left: Float, top: Float, width: Float, ys: FloatArray): Path {
        val path = Path()
        path.moveTo(left, top)
        path.lineTo(left + width, top)
        val step = width / (ys.size - 1)
        for (i in ys.indices.reversed()) {
            path.lineTo(left + step * i, ys[i])
        }
        path.close()
        return path
    }

    /**
     * 照片区矩形：整卡宽 × 撕边最高点。
     *
     * 图片按这个矩形铺（而不是整卡），比例才和照片区的可见范围一致；
     * 撕边以外多出来的部分是纸面，不参与铺图。
     */
    private fun imageRect(outerRect: RectF): RectF {
        val ys = tearYs(outerRect.width(), outerRect.height())
        val bottom = ys.maxOrNull() ?: outerRect.height()
        return RectF(outerRect.left, outerRect.top, outerRect.right, outerRect.top + bottom)
    }

    /** 照片区宽高比（≈2.34），用户自选图片时按它裁切 */
    fun imageAspectRatio(): Float {
        val ys = tearYs(CANVAS, CANVAS)
        return CANVAS / (ys.maxOrNull() ?: CANVAS)
    }

    /** 正文安全区（撕边以下的纸面），与绘制共用一份几何 */
    fun textRect(outerRect: RectF): RectF = RectF(
        outerRect.left + outerRect.width() * TEXT_LEFT,
        outerRect.top + outerRect.height() * TEXT_TOP,
        outerRect.left + outerRect.width() * TEXT_RIGHT,
        outerRect.top + outerRect.height() * TEXT_BOTTOM,
    )

    /** 画照片（裁剪到撕边路径）→ 撕边投影 → 纸纤维亮边 */
    fun drawChrome(scene: RenderScene) {
        val canvas = scene.canvas
        val outer = scene.outerRect
        val ys = tearYs(outer.width(), outer.height()).also { ys ->
            for (i in ys.indices) ys[i] += outer.top
        }
        val path = photoPath(outer.left, outer.top, outer.width(), ys)

        canvas.save()
        canvas.clipPath(scene.outerPath)
        CardWindowRenderer.drawImageWindow(
            scene = scene,
            rect = imageRect(scene.outerRect),
            radiusDp = 0f,
            borderDp = 0f,
            borderColor = Color.TRANSPARENT,
            fallbackAsset = DEFAULT_ASSET,
            clipPath = path,
        )
        drawTearShadow(scene, outer, ys)
        drawTearLip(scene, outer, ys)
        canvas.restore()
    }

    /**
     * 撕边下方的接触投影：沿折线往下压 0.014 个卡宽、高斯模糊 0.006 个卡宽。
     *
     * 设计稿里是 `LAYER_BLUR σ=6`（1000 画布）；换算成 Skia 的 BlurMaskFilter 半径要除以 0.57735。
     */
    private fun drawTearShadow(scene: RenderScene, outer: RectF, ys: FloatArray) {
        val width = outer.width()
        val band = 0.006f * width
        val path = Path()
        val step = width / (ys.size - 1)
        path.moveTo(outer.left, ys[0])
        for (i in ys.indices) path.lineTo(outer.left + step * i, ys[i])
        for (i in ys.indices.reversed()) path.lineTo(outer.left + step * i, ys[i] + band)
        path.close()

        // 模糊半径只有 0.0022 个卡宽：σ 大了会把整条折线糊成一片灰带，
        // 撕纸的"薄"正是在于阴影紧贴着折线、几乎跟着每一道缺口起伏。
        val sigma = 0.0022f * width
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.BLACK
            alpha = (30f * scene.alpha / 255f).toInt().coerceIn(0, 255)
            maskFilter = BlurMaskFilter((sigma / 0.57735f).coerceAtLeast(0.5f), BlurMaskFilter.Blur.NORMAL)
        }
        scene.canvas.drawPath(path, paint)
    }

    /**
     * 撕边下沿的纸纤维亮边：折线往下 0.5~2.6px（1000 画布）。
     *
     * 只画下沿、不沿着整条边封一圈——封边会变成「波浪剪纸」，这是设计稿里最不能改的一笔。
     * 颜色由纸面底色向白混 50%，所以用户改「小组件背景颜色」时纤维线跟着走。
     */
    private fun drawTearLip(scene: RenderScene, outer: RectF, ys: FloatArray) {
        val width = outer.width()
        val step = width / (ys.size - 1)
        val topOffset = 0.0002f * width
        val bottomOffset = 0.0016f * width
        val path = Path()
        path.moveTo(outer.left, ys[0] + topOffset)
        for (i in ys.indices) path.lineTo(outer.left + step * i, ys[i] + topOffset)
        for (i in ys.indices.reversed()) path.lineTo(outer.left + step * i, ys[i] + bottomOffset)
        path.close()

        val paper = scene.style.backgroundColor
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.rgb(
                (Color.red(paper) + (255 - Color.red(paper)) * 0.72f).toInt(),
                (Color.green(paper) + (255 - Color.green(paper)) * 0.72f).toInt(),
                (Color.blue(paper) + (255 - Color.blue(paper)) * 0.72f).toInt(),
            )
            alpha = scene.alpha
        }
        scene.canvas.drawPath(path, paint)
    }
}
