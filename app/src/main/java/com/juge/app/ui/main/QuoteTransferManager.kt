package com.juge.app.ui.main

import android.content.Context
import android.net.Uri
import android.widget.Toast
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.juge.app.data.DbHelper
import com.juge.app.data.QuoteImportEncodingException
import com.juge.app.data.QuoteImportFile
import com.juge.app.data.QuoteImportFileTooLargeException
import com.juge.app.data.QuoteLimits
import com.juge.app.data.QuoteMarkdownExporter
import com.juge.app.data.QuoteMarkdownImporter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

/**
 * 金句导入 / 导出的进程级任务状态。
 *
 * Activity 没有 configChanges，旋转 / 折叠屏展开 / 改字号都会重建 Activity 与组合。
 * 原先忙碌标记放在 `rememberSaveable`、任务跑在组合级 `rememberCoroutineScope` 里：
 * 旋转时旧协程被取消、标记却以 `true` 恢复到新 Activity，入口永久卡在“正在导入/导出…”。
 *
 * 现在任务跑在进程级 Main scope 上，忙碌标记也只存在于进程内存：
 * - 旋转后任务继续跑，界面通过 Compose 状态看到真实忙碌状态；
 * - 进程被回收时标记自然复位，不会把不存在的任务恢复成进行中；
 * - 导入完成后 `libraryVersion` 自增，新旧组合（若 Activity 已重建）都能据此重读数据库。
 */
internal object QuoteTransferManager {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    var isExporting by mutableStateOf(false)
        private set
    var isImporting by mutableStateOf(false)
        private set

    /** 导入完成后自增：界面据此重读分类 / 金句 / 组件配置 */
    var libraryVersion by mutableIntStateOf(0)
        private set

    fun beginExport(): Boolean {
        if (isExporting || isImporting) return false
        isExporting = true
        return true
    }

    fun cancelExport() {
        isExporting = false
    }

    fun beginImport(): Boolean {
        if (isExporting || isImporting) return false
        isImporting = true
        return true
    }

    fun cancelImport() {
        isImporting = false
    }

    fun exportTo(uri: Uri, context: Context, dbHelper: DbHelper) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                val markdown = withContext(Dispatchers.IO) {
                    QuoteMarkdownExporter.buildMarkdown(
                        categories = dbHelper.getAllCategories(),
                        reminders = dbHelper.getAllReminders(),
                    )
                }
                withContext(Dispatchers.IO) {
                    QuoteMarkdownExporter.write(appContext, uri, markdown)
                }
                Toast.makeText(appContext, "金句已导出为 Markdown 文件", Toast.LENGTH_SHORT).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "export quotes markdown failed")
                Toast.makeText(appContext, "导出失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                isExporting = false
            }
        }
    }

    fun importFrom(uri: Uri, context: Context, dbHelper: DbHelper) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                val outcome = withContext(Dispatchers.IO) {
                    val text = QuoteImportFile.read(appContext, uri)
                    val parsed = QuoteMarkdownImporter.parse(text)
                    if (parsed.quotes.isEmpty()) {
                        val message = when {
                            parsed.invalid > 0 ->
                                "没有可导入的金句：${parsed.invalid} 条超出限制（正文最多 " +
                                    "${QuoteLimits.MAX_CONTENT_LENGTH} 字、出处最多 " +
                                    "${QuoteLimits.MAX_SOURCE_LENGTH} 字）"
                            parsed.truncated ->
                                "没有可导入的金句（文件条目超过单次导入上限 " +
                                    "${QuoteLimits.MAX_IMPORT_ITEMS} 条）"
                            else -> "没有找到可导入的金句"
                        }
                        return@withContext ImportOutcome(message, inserted = false)
                    }

                    val stats = dbHelper.importQuotes(parsed.quotes)
                    val skipped = parsed.duplicates + stats.duplicates
                    val invalid = parsed.invalid + stats.invalid
                    if (stats.inserted == 0) {
                        val message = when {
                            skipped > 0 -> "这些金句都已在文库里"
                            invalid > 0 ->
                                "没有可导入的金句：$invalid 条超出限制（正文最多 " +
                                    "${QuoteLimits.MAX_CONTENT_LENGTH} 字、出处最多 " +
                                    "${QuoteLimits.MAX_SOURCE_LENGTH} 字）"
                            parsed.truncated ->
                                "没有可导入的金句（文件条目超过单次导入上限 " +
                                    "${QuoteLimits.MAX_IMPORT_ITEMS} 条）"
                            else -> "没有找到可导入的金句"
                        }
                        return@withContext ImportOutcome(message, inserted = false)
                    }

                    var message = "已导入 ${stats.inserted} 条金句"
                    if (stats.categories > 0) {
                        message += "、新建 ${stats.categories} 个分类"
                    }
                    if (skipped > 0) {
                        message += "，跳过 $skipped 条重复"
                    }
                    if (invalid > 0) {
                        message += "，跳过 $invalid 条超出限制（正文最多 " +
                            "${QuoteLimits.MAX_CONTENT_LENGTH} 字、出处最多 " +
                            "${QuoteLimits.MAX_SOURCE_LENGTH} 字）"
                    }
                    if (parsed.truncated) {
                        message += "；文件条目超过单次上限 ${QuoteLimits.MAX_IMPORT_ITEMS} 条，超出部分未处理"
                    }
                    ImportOutcome(message, inserted = true)
                }
                if (outcome.inserted) libraryVersion++
                Toast.makeText(appContext, outcome.message, Toast.LENGTH_LONG).show()
            } catch (error: QuoteImportFileTooLargeException) {
                Toast.makeText(appContext, "文件超过 8MB，请拆分后再导入", Toast.LENGTH_SHORT).show()
            } catch (error: QuoteImportEncodingException) {
                Toast.makeText(
                    appContext,
                    error.message ?: "文件编码不支持，请另存为 UTF-8 后重试",
                    Toast.LENGTH_LONG,
                ).show()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.e(error, "import quotes failed")
                Toast.makeText(appContext, "导入失败，请重试", Toast.LENGTH_SHORT).show()
            } finally {
                isImporting = false
            }
        }
    }

    private data class ImportOutcome(val message: String, val inserted: Boolean)
}
