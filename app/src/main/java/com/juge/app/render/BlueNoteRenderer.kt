package com.juge.app.render

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetStyle
import com.juge.app.WidgetCanvasRenderer.render

/**
 * 自 WidgetCanvasRenderer 拆分而来。成员由调用点 import，调用写法不变。
 */
internal object BlueNoteRenderer {

    // 蓝色便签贴纸：在圆角蓝底上绘制顶部 NOTE 行、底部米色签条与手写签名
    fun drawBlueNoteChrome(
        canvas: Canvas,
        width: Float,
        height: Float,
        outerRect: RectF,
        outerPath: Path,
        densityScale: Float,
        style: WidgetStyle,
        context: Context
    ) {
        canvas.save()
        canvas.clipPath(outerPath)

        val svgW = 578f
        val svgH = 363f
        val headerH = 76f
        val footerH = 76f
        val sx = width / svgW
        val sy = height / svgH
        val scaleText = (sx + sy) * 0.5f

        // 顶部 NOTE：左上 NOTE 大写（2026-12-23 产品决定：删除右上角带问号的信息钮及其外围刻度）
        val noteSize = 22f * densityScale * (scaleText / (densityScale * 0.9f)).coerceIn(0.85f, 1.25f)
        val notePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.WHITE
            textSize = noteSize.coerceIn(12f * densityScale, 26f * densityScale)
            typeface = android.graphics.Typeface.create(android.graphics.Typeface.DEFAULT, android.graphics.Typeface.BOLD)
        }
        val notePadX = 18f * sx
        val notePadY = 18f * sy + notePaint.textSize
        canvas.drawText("NOTE", outerRect.left + notePadX, outerRect.top + notePadY, notePaint)

        // 底部米色签条：高度 76/363，颜色 #F7F4F0，内写 i + 句阁、手写签名（沿用 style.authorSignature）
        val footerTop = outerRect.bottom - footerH * sy
        val footerHpx = footerH * sy
        val footerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#F7F4F0")
            this.style = Paint.Style.FILL
        }
        // 只在底部条区域填充，保持顶部仍为 #43A8F0
        canvas.drawRect(RectF(outerRect.left, footerTop, outerRect.right, outerRect.bottom), footerPaint)

        // 底部条内：底部基线的分隔细线（微灰）
        val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#E8E2DC")
            strokeWidth = 1f * densityScale
        }
        canvas.drawLine(outerRect.left, footerTop, outerRect.right, footerTop, linePaint)

        // 底部手写英文（对齐参考图：居中 "focus yourself"，毛笔楷书手写体）
        val footerText = "focus yourself"
        val sigPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.parseColor("#1A1A1A")
            textSize = (20f * sy).coerceIn(14f * densityScale, 26f * densityScale)
            textAlign = Paint.Align.CENTER
            // 走 WidgetFont.MASHAN_ZHENG.getTypeface()：它内部有按路径的
            // ConcurrentHashMap 缓存。此前这里直接调 Typeface.createFromAsset，
            // 而这个 Paint 是**每次渲染都新建**的（组件每刷新一次、桌面每缩放一次都算一次），
            // 等于每次都重读 + 重新解析 5.7MB 的 TTF：低端机单次几十到上百毫秒，
            // 且每次产生的 Typeface 无法共享底层 native 资源。
            typeface = android.graphics.Typeface.create(
                com.juge.app.data.WidgetFont.MASHAN_ZHENG.getTypeface(context),
                android.graphics.Typeface.ITALIC
            )
        }
        val centerX = (outerRect.left + outerRect.right) / 2f
        val fm = sigPaint.fontMetrics
        val centerY = footerTop + footerHpx / 2f - (fm.ascent + fm.descent) / 2f
        canvas.drawText(footerText, centerX, centerY, sigPaint)

        canvas.restore()
    }

}
