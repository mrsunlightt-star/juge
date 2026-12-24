package com.juge.app.ui.glass

import android.os.Build
import androidx.annotation.DrawableRes
import androidx.annotation.RequiresApi
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.RenderEffect
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInspectionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.juge.app.ui.AppIcon
import com.juge.app.ui.bouncyPress
import com.juge.app.ui.theme.AppMotion
import com.juge.app.ui.theme.AppShadows
import com.juge.app.ui.theme.accentBlue
import com.juge.app.ui.theme.cardBg
import com.juge.app.ui.theme.textPrimary

/**
 * 主视觉液态玻璃的底座引用。
 *
 * 只负责保存一颗已录制的背景图层，以及它在窗口里的位置。玻璃组件在绘制时
 * 通过 [LayoutCoordinates.localPositionOf] 找到自己覆盖的那一小块背景，再把
 * 图层挪到本地坐标里做折射；不要把整屏内容都录进来，只录有图可折的 hero。
 */
@Stable
class LiquidGlassBackdrop internal constructor(
    internal val layer: GraphicsLayer,
) {
    internal var coordinates: LayoutCoordinates? by mutableStateOf(null)
}

@Composable
fun rememberLiquidGlassBackdrop(): LiquidGlassBackdrop {
    val layer = rememberGraphicsLayer()
    return remember(layer) { LiquidGlassBackdrop(layer) }
}

/**
 * 把 [content] 录进 [backdrop] 并原样绘制。
 *
 * 包在 hero 插画外即可；调用方随后把同一个 [LiquidGlassBackdrop] 交给
 * [LiquidGlassIconButton]。录制只发生在 hero 自己的尺寸内（约一屏宽 × hero 高），
 * 不包含抽屉和列表，避免每帧多一张全屏离屏层。
 */
@Composable
fun LiquidGlassBackdropHost(
    backdrop: LiquidGlassBackdrop,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    Box(
        modifier = modifier
            .onGloballyPositioned { coordinates ->
                if (coordinates.isAttached) backdrop.coordinates = coordinates
            }
            .drawWithContent {
                backdrop.layer.record {
                    this@drawWithContent.drawContent()
                }
                drawLayer(backdrop.layer)
            },
        content = content,
    )
}

/**
 * 句阁的液态玻璃图标按钮：主视觉同步钮与左右切换箭头共用。
 *
 * 视觉尺寸 36dp、热区 48dp、图标 18dp，与原来的 [com.juge.app.ui.main.SheetGlyphButton]
 * 完全一致，不改变主界面布局。Android 13（API 33）及以上时：
 *  - 采样 hero 插画中被圆片盖住的那一块；
 *  - 用圆角矩形 SDF + 折射着色器在玻璃边缘弯折背景，并带一层很轻的色散；
 *  - 叠一层由 [cardBg] 调出来的乳白玻璃 tint、顶部斜向高光和细亮边；
 *  - 图标仍用 [accentBlue]，夜间跟随主题，不新增第二套交互色。
 *
 * API 24–32、预览模式与 Robolectric 截图测试上自动回退为原来的实底圆钮，
 * 不影响可读性、点击语义与现有像素基线。backdrop 为 null（例如单组件预览测试）
 * 时也走同一条回退，不要求调用方先判断设备能力。
 */
@Composable
fun LiquidGlassIconButton(
    backdrop: LiquidGlassBackdrop?,
    @DrawableRes icon: Int,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    tint: Color = accentBlue,
    containerColor: Color = cardBg,
    /** 玻璃底透明度；由 [cardBg] 注入，保证图标在明暗插画上都过 3:1 非文字对比度 */
    glassTintAlpha: Float = 0.68f,
    overlay: (@Composable () -> Unit)? = null,
) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier = modifier
            .size(48.dp)
            .clip(CircleShape)
            .clickable(
                interactionSource = interaction,
                indication = null,
                enabled = enabled,
                onClickLabel = contentDescription,
                role = Role.Button,
                onClick = onClick,
            )
            // 转圈会替换图标显示，但无障碍标签必须始终留在按钮本身上
            .semantics { this.contentDescription = contentDescription },
        contentAlignment = Alignment.Center,
    ) {
        LiquidGlassSurface(
            backdrop = backdrop,
            modifier = Modifier
                .size(36.dp)
                .bouncyPress(interaction, enabled = enabled),
            glassContainerColor = containerColor,
            fallbackColor = containerColor,
            glassTintAlpha = glassTintAlpha,
            enabled = enabled,
            surfaceShape = CircleShape,
        ) { _ ->
            if (overlay != null) {
                overlay()
            } else {
                AppIcon(
                    res = icon,
                    contentDescription = null,
                    tint = if (enabled) tint else tint.copy(alpha = 0.38f),
                    size = 18.dp,
                )
            }
        }
    }
}

/**
 * 预览区的液态玻璃信息胶囊：多组件时的「组件 N」提示。
 *
 * 和图标按钮共用同一套采样、折射、tint 与亮边，只把形状由圆改成胶囊。
 * 有运行时着色器时是主题墨字的乳白玻璃；旧系统、预览与像素基线走原来的
 * 半透明黑胶囊 + 白字，保证多组件提示的历史截图不因系统版本而漂移。
 */
@Composable
fun LiquidGlassLabel(
    text: String,
    backdrop: LiquidGlassBackdrop?,
    modifier: Modifier = Modifier,
    contentDescription: String? = null,
) {
    val semanticsModifier = if (contentDescription != null) {
        Modifier.semantics { this.contentDescription = contentDescription }
    } else {
        Modifier
    }
    LiquidGlassSurface(
        backdrop = backdrop,
        modifier = modifier.then(semanticsModifier),
        glassContainerColor = cardBg,
        fallbackColor = Color.Black.copy(alpha = 0.45f),
        glassTintAlpha = 0.68f,
        enabled = true,
        surfaceShape = RoundedCornerShape(50),
    ) { glassActive ->
        Text(
            text = text,
            color = if (glassActive) textPrimary else Color.White,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
        )
    }
}

/**
 * 液态玻璃的公共绘制壳：采样背景、折射层、tint、高光/亮边、投影与回退。
 *
 * 只接受胶囊类形状（圆片或胶囊）：折射/高光都把圆角半径取为高的一半，
 * 这样按钮与信息胶囊可以共用一条 AGSL 路径。内容通过 [content] 叠在最上层，
 * 接受一个 `glassActive` 布尔值，用来让标签在玻璃/黑胶囊两种底上切换字色。
 */
@Composable
private fun LiquidGlassSurface(
    backdrop: LiquidGlassBackdrop?,
    modifier: Modifier = Modifier,
    glassContainerColor: Color = cardBg,
    fallbackColor: Color = glassContainerColor,
    glassTintAlpha: Float = 0.68f,
    enabled: Boolean = true,
    surfaceShape: Shape = RoundedCornerShape(50),
    content: @Composable BoxScope.(glassActive: Boolean) -> Unit,
) {
    val density = LocalDensity.current
    val inspectionMode = LocalInspectionMode.current
    val refractionHeightPx = with(density) { 7.dp.toPx() }
    val refractionAmountPx = with(density) { 7.dp.toPx() }

    val glassEffect = remember(backdrop, inspectionMode, refractionHeightPx, refractionAmountPx) {
        if (inspectionMode || backdrop == null) null
        else LiquidGlassEffect.createOrNull(
            refractionHeightPx = refractionHeightPx,
            refractionAmountPx = refractionAmountPx,
        )
    }

    // 目标玻璃片在根布局里的位置。用 State 而非普通 var：拿到坐标后要触发一次
    // 重组，让 tint 从首帧实底过渡到半透明玻璃，避免先闪一帧透明再补采样。
    var targetCoordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val glassReady = glassEffect != null &&
            targetCoordinates?.isAttached == true &&
            backdrop?.coordinates?.isAttached == true

    val targetSurface = when {
        glassEffect == null -> fallbackColor
        glassReady && enabled -> glassContainerColor.copy(alpha = glassTintAlpha)
        !glassReady && enabled -> glassContainerColor
        else -> glassContainerColor.copy(alpha = 0.6f)
    }
    val surfaceColor by animateColorAsState(
        targetValue = targetSurface,
        animationSpec = AppMotion.color,
        label = "liquidGlassSurface",
    )

    Box(
        modifier = modifier.then(
            // 回退路径保持旧实底样式：不额外加影，预览/截图基线与旧包像素一致；
            // 只有真正采样/折射时才浮起。
            if (glassEffect != null) {
                Modifier.shadow(
                    elevation = AppShadows.control,
                    shape = surfaceShape,
                    clip = false,
                    ambientColor = AppShadows.ambientShadow,
                    spotColor = AppShadows.spotShadow,
                )
            } else {
                Modifier
            }
        ),
        contentAlignment = Alignment.Center,
    ) {
        if (glassEffect != null) {
            // 折射层：内容只有「玻璃片盖住的那一块 hero」，RenderEffect 对这份内容
            // 做坐标弯折。文字/图标与 tint 都在它上面另画，避免把内容一起折射。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .onGloballyPositioned { coordinates ->
                        if (coordinates.isAttached) targetCoordinates = coordinates
                    }
                    .graphicsLayer {
                        renderEffect = glassEffect.renderEffect
                        compositingStrategy = CompositingStrategy.Offscreen
                        shape = surfaceShape
                        clip = true
                    }
                    .drawBehind {
                        val target = targetCoordinates ?: return@drawBehind
                        val source = backdrop?.coordinates ?: return@drawBehind
                        if (!target.isAttached || !source.isAttached) return@drawBehind

                        glassEffect.update(width = size.width, height = size.height)
                        val offset = source.localPositionOf(target)
                        translate(left = -offset.x, top = -offset.y) {
                            drawLayer(backdrop.layer)
                        }
                    },
            )

            // 乳白玻璃 tint：挡在折射层上方，既保留边缘的弯曲，又把文字/图标
            // 后面的背景压到可读范围。颜色从主题令牌派生，不新增色板。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(surfaceShape)
                    .background(surfaceColor),
            )

            GlassRim(
                modifier = Modifier.matchParentSize(),
                enabled = enabled,
            )
        } else {
            // 不支持运行时着色器时保持旧观感（白底圆钮 / 半透明黑胶囊）。
            Box(
                modifier = Modifier
                    .matchParentSize()
                    .clip(surfaceShape)
                    .background(surfaceColor),
            )
        }

        content(glassEffect != null)
    }
}

/**
 * 玻璃的表面高光：左上柔和反光 + 一圈随光向变化的细亮边。
 * 用高度的一半作为圆角半径，因此同时覆盖圆钮与胶囊标签；只在折射路径绘制，
 * 回退路径保持旧实底观感。
 */
@Composable
private fun GlassRim(
    modifier: Modifier = Modifier,
    enabled: Boolean,
) {
    val alpha = if (enabled) 1f else 0.55f
    Canvas(modifier = modifier) {
        if (size.minDimension <= 0f) return@Canvas
        val width = size.width
        val height = size.height
        val capsuleRadius = CornerRadius(height / 2f, height / 2f)

        // 斜向反光：只亮左上，右下保持透明，避免整颗变成「白点」。
        drawRoundRect(
            brush = Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.30f * alpha),
                0.45f to Color.White.copy(alpha = 0.05f * alpha),
                1f to Color.Transparent,
                start = Offset(width * 0.10f, 0f),
                end = Offset(width * 0.86f, height),
            ),
            cornerRadius = capsuleRadius,
        )

        val strokePx = 1.dp.toPx()
        val halfStroke = strokePx / 2f
        val innerWidth = (width - strokePx).coerceAtLeast(0f)
        val innerHeight = (height - strokePx).coerceAtLeast(0f)
        drawRoundRect(
            brush = Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.92f * alpha),
                0.32f to Color.White.copy(alpha = 0.18f * alpha),
                0.66f to Color.White.copy(alpha = 0.08f * alpha),
                1f to Color.White.copy(alpha = 0.56f * alpha),
                start = Offset.Zero,
                end = Offset(width, height),
            ),
            topLeft = Offset(halfStroke, halfStroke),
            size = Size(innerWidth, innerHeight),
            cornerRadius = CornerRadius(innerHeight / 2f, innerHeight / 2f),
            style = Stroke(width = strokePx),
        )
    }
}

/**
 * 圆角矩形折射 + 色散的 Android RuntimeShader 封装。
 *
 * 仅 API 33+ 可实例化；创建或编译失败时返回 null，组件自动走实底回退。
 * AGSL 主体移植自 AndroidLiquidGlass 的
 * [RoundedRectRefractionWithDispersionShaderString]（Apache-2.0），做了三点收口：
 * 只用于圆钮/胶囊小控件；折射高度/强度由组件按 dp 传入；色散强度压低到轻微彩边。
 */
@RequiresApi(Build.VERSION_CODES.TIRAMISU)
private class LiquidGlassEffect(
    private val refractionHeightPx: Float,
    private val refractionAmountPx: Float,
) {
    private val shader = android.graphics.RuntimeShader(LIQUID_GLASS_REFRACTION_AGSL)
    val renderEffect: RenderEffect = android.graphics.RenderEffect.createRuntimeShaderEffect(
        shader,
        "content",
    ).asComposeRenderEffect()

    private var lastWidth = -1f
    private var lastHeight = -1f

    fun update(width: Float, height: Float) {
        if (width <= 0f || height <= 0f) return
        if (width == lastWidth && height == lastHeight) return
        lastWidth = width
        lastHeight = height

        val radius = minOf(width, height) / 2f
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("cornerRadii", radius, radius, radius, radius)
        shader.setFloatUniform("offset", 0f, 0f)
        shader.setFloatUniform("refractionHeight", refractionHeightPx)
        shader.setFloatUniform("refractionAmount", -refractionAmountPx)
        shader.setFloatUniform("depthEffect", 0.28f)
        shader.setFloatUniform("chromaticAberration", 0.8f)
    }

    companion object {
        fun createOrNull(
            refractionHeightPx: Float,
            refractionAmountPx: Float,
        ): LiquidGlassEffect? {
            // Robolectric 的 NATIVE 图形栈可以画普通 Compose，但不提供真实的
            // 硬件 RuntimeShader；同景默认为 null，UI 基线与真机图片对照都走回退。
            if (Build.FINGERPRINT.contains("robolectric", ignoreCase = true)) return null
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return null

            return runCatching {
                LiquidGlassEffect(refractionHeightPx, refractionAmountPx)
            }.getOrNull()
        }
    }
}

/**
 * 移植自 AndroidLiquidGlass 的圆角矩形折射 AGSL（Apache-2.0，Copyright 2025 Kyant）。
 * 参考：https://github.com/Kyant0/AndroidLiquidGlass
 *
 * 对圆形小镜片来说四个 cornerRadii 都是 min(w,h)/2，所以这条通用路径在圆上就退化成
 * 圆形 SDF；保留圆角矩形求值可以避免为控件再维护第二份几何。
 */
private const val LIQUID_GLASS_REFRACTION_AGSL = """
uniform shader content;

uniform float2 size;
uniform float2 offset;
uniform float4 cornerRadii;
uniform float refractionHeight;
uniform float refractionAmount;
uniform float depthEffect;
uniform float chromaticAberration;

float radiusAt(float2 centeredCoord, float4 radii) {
    if (centeredCoord.x >= 0.0) {
        if (centeredCoord.y <= 0.0) return radii.y;
        else return radii.z;
    } else {
        if (centeredCoord.y <= 0.0) return radii.x;
        else return radii.w;
    }
}

float sdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    float outside = length(max(cornerCoord, 0.0)) - radius;
    float inside = min(max(cornerCoord.x, cornerCoord.y), 0.0);
    return outside + inside;
}

float2 gradSdRoundedRect(float2 coord, float2 halfSize, float radius) {
    float2 cornerCoord = abs(coord) - (halfSize - float2(radius));
    if (cornerCoord.x >= 0.0 || cornerCoord.y >= 0.0) {
        return sign(coord) * normalize(max(cornerCoord, 0.0));
    } else {
        float gradX = step(cornerCoord.y, cornerCoord.x);
        return sign(coord) * float2(gradX, 1.0 - gradX);
    }
}

float circleMap(float x) {
    return 1.0 - sqrt(1.0 - x * x);
}

half4 main(float2 coord) {
    float2 halfSize = size * 0.5;
    float2 centeredCoord = (coord + offset) - halfSize;
    float radius = radiusAt(centeredCoord, cornerRadii);

    float sd = sdRoundedRect(centeredCoord, halfSize, radius);
    if (-sd >= refractionHeight) {
        return content.eval(coord);
    }
    sd = min(sd, 0.0);

    float d = circleMap(1.0 - -sd / refractionHeight) * refractionAmount;
    float gradRadius = min(radius * 1.5, min(halfSize.x, halfSize.y));
    float2 grad = normalize(gradSdRoundedRect(centeredCoord, halfSize, gradRadius) + depthEffect * normalize(centeredCoord));

    float2 refractedCoord = coord + d * grad;
    float dispersionIntensity = chromaticAberration * ((centeredCoord.x * centeredCoord.y) / (halfSize.x * halfSize.y));
    float2 dispersedCoord = d * grad * dispersionIntensity;

    half4 color = half4(0.0);

    half4 red = content.eval(refractedCoord + dispersedCoord);
    color.r += red.r / 3.5;
    color.a += red.a / 7.0;

    half4 orange = content.eval(refractedCoord + dispersedCoord * (2.0 / 3.0));
    color.r += orange.r / 3.5;
    color.g += orange.g / 7.0;
    color.a += orange.a / 7.0;

    half4 yellow = content.eval(refractedCoord + dispersedCoord * (1.0 / 3.0));
    color.r += yellow.r / 3.5;
    color.g += yellow.g / 3.5;
    color.a += yellow.a / 7.0;

    half4 green = content.eval(refractedCoord);
    color.g += green.g / 3.5;
    color.a += green.a / 7.0;

    half4 cyan = content.eval(refractedCoord - dispersedCoord * (1.0 / 3.0));
    color.g += cyan.g / 3.5;
    color.b += cyan.b / 3.0;
    color.a += cyan.a / 7.0;

    half4 blue = content.eval(refractedCoord - dispersedCoord * (2.0 / 3.0));
    color.b += blue.b / 3.0;
    color.a += blue.a / 7.0;

    half4 purple = content.eval(refractedCoord - dispersedCoord);
    color.r += purple.r / 7.0;
    color.b += purple.b / 3.0;
    color.a += purple.a / 7.0;

    return color;
}
"""
