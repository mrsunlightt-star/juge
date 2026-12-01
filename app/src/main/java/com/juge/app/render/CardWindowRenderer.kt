package com.juge.app.render

import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.juge.app.data.WidgetShape
import com.juge.app.render.WidgetRenderKernel.getPresetImage

/**
 * 「卡面里嵌一块图片容器」这条路线（`ShapeFamily.CARD_WINDOW`）的共用绘制。
 *
 * 两款风格走同一条路：**画中世界**（图 + 图下文本板）与**卡片分享**（图 + 正文 + 底部数据栏）。
 * 它们的差别只有几何与有没有数据栏；窗口本身的画法完全一致——底色打底、图片铺满、
 * 容器内描边、自定义图随本次渲染回收。抽在这里，两款的容器画法只有一份，
 * 不会出现「改了一款、另一款细节不一致」。
 *
 * 几何仍由各自的渲染器声明（[PictureWorldRenderer] / [ShareCardRenderer]），
 * 绘制与排版共用同一份矩形，这一点是当年 `picture_world` 正文区与容器对不上的根因。
 */
internal object CardWindowRenderer {

    /** 卡面里有图片容器的形状 → 容器宽高比；没有容器的形状返回 null（裁图按组件整体比例走） */
    fun imageAspectRatio(shape: WidgetShape): Float? = when (shape) {
        WidgetShape.PICTURE_WORLD -> PictureWorldRenderer.imageAspectRatio()
        WidgetShape.SHARE_CARD -> ShareCardRenderer.imageAspectRatio()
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
     */
    fun drawImageWindow(
        scene: RenderScene,
        rect: RectF,
        radiusDp: Float,
        borderDp: Float,
        borderColor: Int,
        fallbackAsset: String,
    ) {
        val canvas = scene.canvas
        val radius = radiusDp * scene.densityScale
        val windowPath = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }

        // 管线的背景图阶段已把自定义图/内置素材解好放进 scene.bgBitmap；
        // 只有在它为空时才自己补一份兜底素材（资源名缺失、解码失败等）
        val bitmap = scene.bgBitmap
            ?: getPresetImage(scene.context, fallbackAsset, scene.targetWidth, scene.targetHeight)
                ?.also { scene.bgFromCache = true }

        canvas.save()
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

        // 自定义图片随本次渲染回收；内置素材由缓存统一管理
        if (bitmap != null && !scene.bgFromCache && !bitmap.isRecycled) {
            bitmap.recycle()
        }
    }
}
