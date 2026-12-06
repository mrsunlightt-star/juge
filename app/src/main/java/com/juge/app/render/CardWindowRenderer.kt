package com.juge.app.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.juge.app.data.WidgetShape
import com.juge.app.render.WidgetRenderKernel.getPresetImage

/**
 * 「卡面里嵌一块图片容器」这条路线（`ShapeFamily.CARD_WINDOW`）的共用绘制。
 *
 * 三款风格走同一条路：**画中世界**（图 + 图下文本板）、**卡片分享**（图 + 正文 + 底部数据栏）与
 * **双栏杂志**（两扇并排窗口 + 下方正文区）。
 * 它们的差别只有几何与有没有额外的装饰条；窗口本身的画法完全一致——底色打底、图片铺满、
 * 容器内描边、自定义图随本次渲染回收。抽在这里，各款的容器画法只有一份，
 * 不会出现「改了一款、另一款细节不一致」。
 *
 * 几何仍由各自的渲染器声明（[PictureWorldRenderer] / [ShareCardRenderer] /
 * [MagazineSplitRenderer]），
 * 绘制与排版共用同一份矩形，这一点是当年 `picture_world` 正文区与容器对不上的根因。
 */
internal object CardWindowRenderer {

    /** 卡面里有图片容器的形状 → 容器宽高比；没有容器的形状返回 null（裁图按组件整体比例走） */
    fun imageAspectRatio(shape: WidgetShape): Float? = when (shape) {
        WidgetShape.PICTURE_WORLD -> PictureWorldRenderer.imageAspectRatio()
        WidgetShape.SHARE_CARD -> ShareCardRenderer.imageAspectRatio()
        WidgetShape.CARD_NO3 -> CardNo3Renderer.imageAspectRatio()
        WidgetShape.CARD_NO2 -> CardNo2Renderer.imageAspectRatio()
        WidgetShape.CARD_NO1 -> CardNo1Renderer.imageAspectRatio()
        WidgetShape.TEAR_PHOTO -> TearPhotoRenderer.imageAspectRatio()
        WidgetShape.MAGAZINE_SPLIT -> MagazineSplitRenderer.imageAspectRatio()
        WidgetShape.FLOATING_PHOTO -> FloatingPhotoRenderer.imageAspectRatio()
        WidgetShape.POST -> PostRenderer.imageAspectRatio()
        else -> null
    }

    /**
     * 家族装饰入口：按形状分派到各自的绘制。
     *
     * 只做分派——矩形、圆角、描边都在各自的渲染器里声明，这里多写一个比例，
     * 就会出现「绘制改了、排版没改」的错位。
     */
    fun drawCardWindowChrome(scene: RenderScene) {
        when (scene.style.shape) {
            WidgetShape.PICTURE_WORLD -> PictureWorldRenderer.drawImageWindow(scene)
            WidgetShape.SHARE_CARD -> {
                ShareCardRenderer.drawImageWindow(scene)
                // 数据栏在卡片底部、正文区下方，两者几何上不重叠；先画栏再画正文，
                // 长文本万一越过安全区也不会盖住图标
                ShareCardRenderer.drawStatsBar(scene)
            }
            WidgetShape.CARD_NO3 -> CardNo3Renderer.drawImageWindow(scene)
            WidgetShape.CARD_NO2 -> {
                CardNo2Renderer.drawImageWindow(scene)
                // 星标压在卡面右下角、与正文区几何上不重叠；先画星标再画正文，
                // 长文本万一越过安全区也不会盖住它
                CardNo2Renderer.drawBadge(scene)
            }
            WidgetShape.CARD_NO1 -> CardNo1Renderer.drawImageWindow(scene)
            // 撕边照片卡：照片容器就是「撕纸线以上的整块」，裁剪路径是撕边折线
            WidgetShape.TEAR_PHOTO -> TearPhotoRenderer.drawChrome(scene)
            WidgetShape.MAGAZINE_SPLIT -> MagazineSplitRenderer.drawChrome(scene)
            else -> Unit
        }
    }

    /**
     * 画一块图片容器：先按「背景不透明度」铺一层底色（图片缺省时也不至于透出壁纸），
     * 再把图片按 [com.juge.app.data.ImageScaleMode] 铺进容器并裁圆角，最后补描边。
     *
     * @param rect          容器矩形（含描边那一圈）
     * @param radiusDp      容器圆角（设计稿口径，dp）
     * @param borderDp      容器描边的**可见宽度**（dp）；0 表示不画
     * @param borderColor   描边颜色
     * @param fallbackAsset 没有自定义图、管线的整卡铺图也没加载到素材时的兜底素材名
     * @param clipPath      自定义裁剪路径（设计稿是异形窗口时用）；
     *                      null 表示按 [rect] + [radiusDp] 的圆角矩形裁剪
     * @param outlineDp     窗口外沿的描边宽度（dp）；0 表示不画。
     *                      与 [borderDp] 的区别：border 是**容器内圈**（如卡片分享的 1px 灰框），
     *                      outline 是**设计稿画在路径上的那根线**
     * @param outlineColor  outline 的颜色
     * @param clipToCard    先把窗口裁到卡面路径内（窗口出血到卡片边的款用：
     *                      用户把外框圆角调大时，方角窗口不会从圆角外沿探出来）
     * @param shadow        设计稿只给**画框**（不是整卡）挂的投影，如 3 号卡片：
     *                      `<g filter>` 包住图片容器矩形。null 表示画框不带投影。
     *                      投影画在容器外沿、先于图片，因此不会把照片压灰。
     */
    fun drawImageWindow(
        scene: RenderScene,
        rect: RectF,
        radiusDp: Float,
        borderDp: Float,
        borderColor: Int,
        fallbackAsset: String,
        clipPath: Path? = null,
        outlineDp: Float = 0f,
        outlineColor: Int = Color.TRANSPARENT,
        clipToCard: Boolean = false,
        shadow: CardShadow? = null,
    ) {
        val canvas = scene.canvas
        val radius = radiusDp * scene.densityScale
        val windowPath = clipPath ?: Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        // 画框投影：与整卡投影同一套换算（σ → Skia 半径、dp → px），
        // 只是**落在容器外沿**而不是卡片外沿——设计稿的滤镜只包住图片矩形。
        // 投影是「按绘制内容的 alpha 生成」的，所以先用卡面底色把同一块路径再画一遍当投影片，
        // 下面的承托层与照片随后原样盖回去，观感与不带投影时完全一致。
        if (shadow != null && scene.alpha > 0) {
            val shadowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = scene.effectiveBgColor
                if (Color.alpha(scene.effectiveBgColor) < 255) {
                    color = scene.effectiveBgColor or 0xFF000000.toInt()
                }
                alpha = scene.alpha
                setShadowLayer(
                    shadow.blurRadiusDp() * scene.densityScale,
                    shadow.dxDp * scene.densityScale,
                    shadow.dyDp * scene.densityScale,
                    shadow.color,
                )
            }
            canvas.save()
            // 裁到卡面：画框离卡片边很近（3 号卡片的 y 3.6%），不裁会让投影探到卡外那圈透明区
            canvas.clipPath(scene.outerPath)
            canvas.drawPath(windowPath, shadowPaint)
            canvas.restore()
        }

        // 管线的背景图阶段已把自定义图/内置素材解好放进 scene.bgBitmap；
        // 只有在它为空时才自己补一份兜底素材（资源名缺失、解码失败等）
        val bitmap = scene.bgBitmap
            ?: getPresetImage(scene.context, fallbackAsset, scene.targetWidth, scene.targetHeight)
                ?.also { scene.bgFromCache = true }

        canvas.save()
        // 窗口出血到卡片边的款先把窗口裁到卡面路径内：预设是 0 圆角，
        // 但圆角步进器对它们开着，用户调大圆角时方角窗口会从圆角外沿探出来。
        // 只对它们加这一层——给窗口本来就在卡面内部的款（画中世界 / 卡片分享）也叠一层
        // 圆角裁剪，会在窗口边界多出一圈抗锯齿，逐像素基线会整体偏移。
        if (clipToCard) canvas.clipPath(scene.outerPath)
        canvas.clipPath(windowPath)
        // 容器底色：跟卡片同色，只画在容器内部；图片比例多出的部分透出的是卡面而不是壁纸
        val backing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = scene.style.backgroundColor
            alpha = scene.alpha
        }
        canvas.drawRect(rect, backing)
        bitmap?.let { BgImageRenderer.drawBgImage(canvas, it, rect, scene.style) }
        canvas.restore()

        if (borderDp > 0f) {
            // 描边画在容器**内部**：STROKE 是居中描边，不裁的话外侧一半会压到卡片留白上
            // （与卡片描边 `drawBorderInsideCard` 同一口径，线宽给两倍才得到 1dp 可见宽度）
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderDp * 2f * scene.densityScale
                color = borderColor
                alpha = scene.alpha
            }
            canvas.save()
            canvas.clipPath(windowPath)
            canvas.drawPath(windowPath, borderPaint)
            canvas.restore()
        }

        if (outlineDp > 0f) {
            // 外沿线整条都画：它本来就在图片区的边界上，
            // 不裁掉外侧一半，否则线会变成"半个像素"的灰线
            val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = outlineDp * scene.densityScale
                color = outlineColor
                alpha = scene.alpha
            }
            canvas.save()
            canvas.clipPath(scene.outerPath)
            canvas.drawPath(windowPath, outlinePaint)
            canvas.restore()
        }

        // 自定义图片随本次渲染回收；内置素材由缓存统一管理
        if (bitmap != null && !scene.bgFromCache && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }

    /**
     * 画一块**指定图片**的图片容器。
     *
     * 双栏杂志的右窗用它：用户给这张窗选了自己的照片就用那张（`bitmap`），
     * 没选时回退到设计稿那条线稿素材（`assetName`）。
     * 两条来源的归属不同——自定义图由调用方传进来、绘制后随本次渲染回收；
     * 内置素材来自 [WidgetRenderKernel.presetImageCache]，不能回收。
     */
    fun drawImageWindowWithAsset(
        scene: RenderScene,
        rect: RectF,
        radiusDp: Float,
        borderDp: Float,
        borderColor: Int,
        assetName: String,
        bitmap: Bitmap? = null,
    ) {
        val canvas = scene.canvas
        val radius = radiusDp * scene.densityScale
        val windowPath = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }
        val painted = bitmap
            ?: getPresetImage(scene.context, assetName, scene.targetWidth, scene.targetHeight)

        canvas.save()
        canvas.clipPath(windowPath)
        val backing = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = scene.style.backgroundColor
            alpha = scene.alpha
        }
        canvas.drawRect(rect, backing)
        painted?.let { BgImageRenderer.drawBgImage(canvas, it, rect, scene.style) }
        canvas.restore()

        if (borderDp > 0f) {
            val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = borderDp * 2f * scene.densityScale
                color = borderColor
                alpha = scene.alpha
            }
            canvas.save()
            canvas.clipPath(windowPath)
            canvas.drawPath(windowPath, borderPaint)
            canvas.restore()
        }
    }
}
