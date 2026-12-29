package com.juge.app.ui.adjust

import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import com.juge.app.CropImageHelper
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.ImageScaleMode
import com.juge.app.data.WidgetShape
import com.juge.app.render.CardWindowRenderer
import com.juge.app.ui.ColorPickerDialog

/**
 * 「添加一个颜色预设」弹窗：重复颜色只提示、不写入，是两处颜色预设共用的入口。
 *
 * 预设列表状态由调用方持有（不改变状态归属），[onNewColor] 只在确认了一个新颜色时回调。
 */
@Composable
internal fun AddColorPresetDialog(
    show: Boolean,
    title: String,
    initialColor: Int,
    existingPresets: List<Int>,
    onDismiss: () -> Unit,
    onNewColor: (Int) -> Unit
) {
    val context = LocalContext.current
    ColorPickerDialog(
        show = show,
        title = title,
        initialColor = initialColor,
        onDismiss = onDismiss,
        onConfirm = { color ->
            onDismiss()
            if (existingPresets.contains(color)) {
                Toast.makeText(context, "该颜色已在预设中", Toast.LENGTH_SHORT).show()
            } else {
                onNewColor(color)
            }
        }
    )
}

/** 图片只铺在卡面某块区域里的形状 → 那块区域的宽高比；整卡铺图的形状返回 null */
internal fun widgetImageAspectRatio(shape: WidgetShape): Float? =
    CardWindowRenderer.imageAspectRatio(shape)

/**
 * 背景图裁剪弹窗：把「按组件真实尺寸取裁剪比例」的规则收在这里，
 * 裁剪成功后由调用方决定怎么写样式。
 */
@Composable
internal fun BackgroundCropDialog(
    cropUri: Uri?,
    selectedWidgetId: Int,
    /**
     * 当前风格形状：图片只铺在卡面某块容器里时（画中世界、3 号卡片等），
     * 裁剪按那块区域的宽高比出图。
     */
    imageAspectShape: WidgetShape,
    onDismiss: () -> Unit,
    /** 确认选图：返回图片路径与选中的显示方式（裁切/适应/平铺/拉伸） */
    onConfirmed: (String, ImageScaleMode) -> Unit
) {
    run {
        val context = LocalContext.current
        val (widgetWidthDp, widgetHeightDp) = ReminderWidgetProvider.getWidgetSizeDp(context, selectedWidgetId)
        val cropTarget = CropImageHelper.cropTargetForWidget(
            widgetWidthDp,
            widgetHeightDp,
            // 图片只铺在卡面某块容器里的形状：按容器宽高比裁，
            // 否则裁切框里看到的是整卡比例的图，铺进容器时被拉伸。
            // 两个入口都由同一处解析（如画中世界与 3 号卡片的图片容器）
            aspectOverride = widgetImageAspectRatio(imageAspectShape)
        )
        CropImageHelper.ImageCropDialog(
            show = cropUri != null,
            uri = cropUri,
            onDismiss = onDismiss,
            onConfirm = onConfirmed,
            targetWidth = cropTarget.first,
            targetHeight = cropTarget.second
        )
    }
}
