package com.juge.app

import android.graphics.Bitmap
import android.net.Uri
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.juge.app.ui.theme.MyApplicationTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CropImageDialogLayoutTest {

    @get:Rule
    val compose = createComposeRule()

    @Test
    fun `裁切操作按钮位于取景区下方`() {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.cacheDir, "crop-layout.png")
        val bitmap = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()

        compose.setContent {
            MyApplicationTheme {
                CropImageHelper.ImageCropDialog(
                    show = true,
                    uri = Uri.fromFile(file),
                    onDismiss = {},
                    onConfirm = { _, _ -> },
                    targetWidth = 840,
                    targetHeight = 370,
                )
            }
        }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("crop_preview").fetchSemanticsNodes().isNotEmpty()
        }

        listOf("裁切", "适应", "平铺", "拉伸").forEach { mode ->
            compose.onNodeWithText(mode).assertExists()
        }

        val preview = compose.onNodeWithTag("crop_preview").fetchSemanticsNode().boundsInRoot
        val modeOption = compose.onNodeWithText("裁切").fetchSemanticsNode().boundsInRoot
        val cancel = compose.onNodeWithText("取消").fetchSemanticsNode().boundsInRoot
        val save = compose.onNodeWithText("保存并使用").fetchSemanticsNode().boundsInRoot

        assertTrue("显示方式应放在预览下方", modeOption.top >= preview.bottom)
        assertTrue("显示方式应在底部操作按钮上方", modeOption.bottom <= cancel.top)
        assertTrue("取消按钮不应压在取景区上", cancel.top >= preview.bottom)
        assertTrue("保存按钮不应压在取景区上", save.top >= preview.bottom)
    }

    @Test
    fun `选图弹窗里选平铺并确认_保存完整原图并回传平铺模式`() {
        val context = RuntimeEnvironment.getApplication()
        val file = File(context.cacheDir, "crop-mode.png")
        val bitmap = Bitmap.createBitmap(800, 400, Bitmap.Config.ARGB_8888)
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        bitmap.recycle()

        var confirmedPath: String? = null
        var confirmedMode: com.juge.app.data.ImageScaleMode? = null
        compose.setContent {
            MyApplicationTheme {
                CropImageHelper.ImageCropDialog(
                    show = true,
                    uri = Uri.fromFile(file),
                    onDismiss = {},
                    onConfirm = { path, mode ->
                        confirmedPath = path
                        confirmedMode = mode
                    },
                    targetWidth = 840,
                    targetHeight = 370,
                )
            }
        }

        compose.waitUntil(timeoutMillis = 5_000) {
            compose.onAllNodesWithTag("crop_preview").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("平铺").performClick()
        compose.onNodeWithText("保存并使用").performClick()
        compose.waitUntil(timeoutMillis = 5_000) { confirmedPath != null }

        assertEquals(com.juge.app.data.ImageScaleMode.TILE_REPEAT, confirmedMode)
        val saved = File(confirmedPath!!)
        assertTrue(saved.isFile)
        val decoded = android.graphics.BitmapFactory.decodeFile(saved.absolutePath)
        assertEquals("平铺应保留完整原图，而不是先裁成组件比例", 800, decoded.width)
        assertEquals(400, decoded.height)
        decoded.recycle()
        saved.delete()
    }
}
