package com.juge.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ImageShader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.res.imageResource
import com.juge.app.R

/**
 * 暖纸背景上的细微纸纹：纤维 + 细砂颗粒 + 极轻的纸浆云雾。
 *
 * - 用在背景绘制之后、内容之前（`background(...).paperTexture()`，或直接挂在承载内容的容器上）；
 * - [R.drawable.paper_grain_tile] 是 256×256 无缝透明贴片，靠 ImageShader 平铺，
 *   不逐帧生成随机数，也不新增整屏 Bitmap / 每帧重绘路径；
 * - 夜间纸色是中性深灰，纹理随日夜过渡自动淡出；
 * - [strength] 留给按页面调节纹理轻重，默认 0.55f（暖纸优化后降低纸纹强度，
 *   保留纸感但不显旧）；调用方需要整张铺满时再显式传入更高值。
 */
@Composable
fun Modifier.paperTexture(strength: Float = 0.55f): Modifier {
    val tile = ImageBitmap.imageResource(R.drawable.paper_grain_tile)
    val brush = remember(tile) {
        ShaderBrush(ImageShader(tile, TileMode.Repeated, TileMode.Repeated))
    }
    val dayFade = 1f - LocalAppDarkThemeProgress.current.coerceIn(0f, 1f)
    val alpha = (strength * dayFade).coerceIn(0f, 1f)
    if (alpha <= 0f) return this
    return drawBehind {
        drawRect(brush = brush, alpha = alpha)
    }
}
