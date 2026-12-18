package com.juge.app

import android.net.Uri
import com.juge.app.data.QuoteImportFile
import com.juge.app.data.QuoteImportFileTooLargeException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class QuoteImportFileTest {

    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun `按 UTF-8 读取用户选择的文件`() {
        val file = temporaryFolder.newFile("金句.txt")
        file.writeText("海内存知己，天涯若比邻。", Charsets.UTF_8)

        val text = QuoteImportFile.read(
            context = RuntimeEnvironment.getApplication(),
            uri = Uri.fromFile(file),
        )

        assertEquals("海内存知己，天涯若比邻。", text)
    }

    @Test
    fun `超过字节上限时停止读取`() {
        val file = temporaryFolder.newFile("过大.txt")
        file.writeBytes(ByteArray(9) { 'a'.code.toByte() })

        assertThrows(QuoteImportFileTooLargeException::class.java) {
            QuoteImportFile.read(
                context = RuntimeEnvironment.getApplication(),
                uri = Uri.fromFile(file),
                maxBytes = 8,
            )
        }
    }
}
