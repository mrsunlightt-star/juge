package com.juge.app

import android.net.Uri
import com.juge.app.data.QuoteImportEncodingException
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

    @Test
    fun `GB18030 编码的中文文本回退解码不乱码`() {
        val file = temporaryFolder.newFile("gbk.txt")
        file.writeBytes("海内存知己，天涯若比邻。".toByteArray(charset("GB18030")))

        val text = QuoteImportFile.read(
            context = RuntimeEnvironment.getApplication(),
            uri = Uri.fromFile(file),
        )

        assertEquals("海内存知己，天涯若比邻。", text)
    }

    @Test
    fun `带 BOM 的 UTF16 文件按 BOM 解码`() {
        val content = "海内存知己，天涯若比邻。"
        val cases = listOf(
            "utf16le" to (byteArrayOf(0xFF.toByte(), 0xFE.toByte()) to Charsets.UTF_16LE),
            "utf16be" to (byteArrayOf(0xFE.toByte(), 0xFF.toByte()) to Charsets.UTF_16BE),
        )
        for ((name, spec) in cases) {
            val file = temporaryFolder.newFile("$name.txt")
            file.writeBytes(spec.first + content.toByteArray(spec.second))

            val text = QuoteImportFile.read(
                context = RuntimeEnvironment.getApplication(),
                uri = Uri.fromFile(file),
            )

            assertEquals(name, content, text)
        }
    }

    @Test
    fun `无法识别的编码抛明确异常而不是静默替换乱码`() {
        val file = temporaryFolder.newFile("bad.txt")
        file.writeBytes(byteArrayOf(0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte()))

        assertThrows(QuoteImportEncodingException::class.java) {
            QuoteImportFile.read(
                context = RuntimeEnvironment.getApplication(),
                uri = Uri.fromFile(file),
            )
        }
    }
}
