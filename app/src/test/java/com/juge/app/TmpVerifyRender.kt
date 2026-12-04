package com.juge.app

import android.graphics.Bitmap
import com.juge.app.data.WidgetStyle
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class TmpVerifyRender {
  @Test fun dump() {
    val ctx = RuntimeEnvironment.getApplication()
    for (id in listOf("p_modern_city","p_romantic")) {
      val base = WidgetStyle.PRESETS.single { it.presetId == id }
      for ((w,h) in listOf(250 to 250, 250 to 110)) {
        val b = WidgetCanvasRenderer.render(ctx,w,h,"晚安，做个好梦。",base)
        val dir=File("build/verify-render").apply{mkdirs()}
        File(dir,"${id}_${w}x${h}.png").outputStream().use{b.compress(Bitmap.CompressFormat.PNG,100,it)}
        b.recycle()
      }
    }
  }
}
