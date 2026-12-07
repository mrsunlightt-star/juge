package com.juge.app

import android.content.Context
import android.content.ContextWrapper
import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.UUID

/**
 * 缩略图磁盘二级缓存的回归测试。
 *
 * 背景：内存缩略图缓存随进程死亡清空，而「桌面组件 → 快捷面板」几乎总是
 * 冷进程进入。没有磁盘缓存时，30 张缩略图冷渲染合计约 12s CPU，表现为面板
 * 打开后缩略图空白 1~2 秒才逐个补齐（真机实测）。这里锁定四层行为：
 * 渲染后落盘、冷缓存从磁盘取回且不重渲染、磁盘缺失时重渲染并重新落盘、
 * 预热把磁盘图加载回内存。
 *
 * 注意：WidgetCanvasRenderer 是单例，内存缓存在同一 JVM 的多个测试方法间
 * 残留；每个方法开头必须 clearThumbnailRamCacheForTest()，否则上一个方法
 * 渲染过的 key 会命中内存、根本不走磁盘路径（setUp 换了新的 cacheDir，
 * 磁盘上并没有那张图）。
 *
 * ## 为什么每个方法都用独立的 cacheDir
 *
 * [JugeApplication.onCreate] 会在 IO 线程上预热缩略图（扫 `cacheDir/widget_thumbs`），
 * 与测试方法并发。慢机器上那次扫描会撞进方法执行期间：把测试刚写出的图回填进内存
 * （「这里应该重渲染」的断言就不成立了）。所以这里给测试一个应用级预热扫不到的目录
 * （`cacheDir/thumb-cache-test-<uuid>/`）；方法里显式调用 prewarmThumbnailCache 时传的
 * 也是这个 context，预热的对象就只有测试自己摆进去的文件。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "xxhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class WidgetThumbnailDiskCacheTest {

    private val preset = WidgetStyle.PRESETS.first { it.presetId != null }

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = IsolatedCacheContext(RuntimeEnvironment.getApplication())
        WidgetCanvasRenderer.clearThumbnailRamCacheForTest()
        WidgetCanvasRenderer.lastThumbnailDiskSaveErrorForTest = null
    }

    /** 测试专用的 context：applicationContext 指回自己，cacheDir 指向一个新目录 */
    private class IsolatedCacheContext(base: Context) : ContextWrapper(base) {
        private val isolatedCache = File(base.cacheDir, "thumb-cache-test-${UUID.randomUUID()}")

        // WidgetCanvasRenderer 取的是 context.applicationContext.cacheDir，所以必须一起改
        override fun getApplicationContext(): Context = this

        override fun getCacheDir(): File = isolatedCache
    }

    /** 缩略图按 dp 传入、渲染时按密度放大，实际像素尺寸以首次渲染结果为准。 */
    private fun diskFile(key: String): File {
        val dir = File(context.cacheDir, "widget_thumbs")
        val files = dir.listFiles() ?: error("缩略图目录不存在：${dir.absolutePath}")
        return files.firstOrNull { it.name.endsWith("$key.png") }
            ?: error(
                "缩略图未落盘：$key，实际文件：${files.map { it.name }}，" +
                    "最近一次落盘失败：${WidgetCanvasRenderer.lastThumbnailDiskSaveErrorForTest ?: "无记录"}"
            )
    }

    @Test
    fun renderWritesDiskCache() {
        val key = "${preset.presetId}_150x80"
        val rendersBefore = WidgetCanvasRenderer.thumbnailRenderCountForTest

        val bitmap = WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", preset)

        assertNotNull(bitmap)
        assertEquals(rendersBefore + 1, WidgetCanvasRenderer.thumbnailRenderCountForTest)
        assertTrue("落盘文件不应为空", diskFile(key).length() > 0)
    }

    @Test
    fun coldRamCacheServesThumbnailFromDiskWithoutRendering() {
        val key = "${preset.presetId}_150x80"
        val rendersBefore = WidgetCanvasRenderer.thumbnailRenderCountForTest

        val first = assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", preset))
        assertEquals(rendersBefore + 1, WidgetCanvasRenderer.thumbnailRenderCountForTest)
        val bytesOnDisk = diskFile(key).readBytes()

        // 模拟进程重启：内存缓存清空、仅剩磁盘
        WidgetCanvasRenderer.clearThumbnailRamCacheForTest()
        val served = assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", preset))

        // 关键断言：没有再次真实渲染——冷启动空白 1~2 秒的回退就发生在这里
        assertEquals(rendersBefore + 1, WidgetCanvasRenderer.thumbnailRenderCountForTest)
        assertEquals("磁盘取回的图与首次渲染尺寸一致", first.width, served.width)
        assertEquals(first.height, served.height)
        assertTrue("磁盘文件应保持原样", diskFile(key).readBytes().contentEquals(bytesOnDisk))
        // 磁盘取回后应回填内存缓存：进程内的后续请求直接走内存
        assertNotNull(WidgetCanvasRenderer.cachedThumbnail(150, 80, preset))
    }

    @Test
    fun missingDiskFileTriggersRerenderAndRewrite() {
        val key = "${preset.presetId}_150x80"
        val rendersBefore = WidgetCanvasRenderer.thumbnailRenderCountForTest

        assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", preset))
        diskFile(key).delete()
        WidgetCanvasRenderer.clearThumbnailRamCacheForTest()

        val served = assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", preset))

        assertEquals(rendersBefore + 2, WidgetCanvasRenderer.thumbnailRenderCountForTest)
        assertTrue("重渲染后应重新落盘", diskFile(key).length() > 0)
    }

    @Test
    fun prewarmLoadsAllDiskThumbnailsIntoRam() {
        val rendersBefore = WidgetCanvasRenderer.thumbnailRenderCountForTest

        val first = assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", preset))
        assertEquals(rendersBefore + 1, WidgetCanvasRenderer.thumbnailRenderCountForTest)
        WidgetCanvasRenderer.clearThumbnailRamCacheForTest()

        WidgetCanvasRenderer.prewarmThumbnailCache(context)

        val warmed = assertNotNull(WidgetCanvasRenderer.cachedThumbnail(150, 80, preset))
        assertEquals("预热加载的图与首次渲染尺寸一致", first.width, warmed.width)
        assertEquals(first.height, warmed.height)
        assertEquals("预热只解码、不重渲染", rendersBefore + 1, WidgetCanvasRenderer.thumbnailRenderCountForTest)
    }

    @Test
    fun prewarmPurgesV20SpringDogThumbnailSoOldAssetCannotLoad() {
        val springDog = WidgetStyle.PRESETS.single { it.presetId == "p_spring_dog" }
        val key = "${springDog.presetId}_150x80"

        assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", springDog))
        val currentFile = diskFile(key)
        val currentBytes = currentFile.readBytes()
        val cacheDir = currentFile.parentFile!!
        currentFile.delete()

        // v20 是春天与小狗换新素材前的缩略图缓存版本。即使文件本身能正常解码，
        // v21 也不能把它预热回内存，否则升级后分类列表仍会显示旧素材。
        val legacyFile = File(cacheDir, "v20$key.png")
        legacyFile.writeBytes(currentBytes)
        WidgetCanvasRenderer.clearThumbnailRamCacheForTest()

        WidgetCanvasRenderer.prewarmThumbnailCache(context)

        assertNull(WidgetCanvasRenderer.cachedThumbnail(150, 80, springDog))
        assertTrue("旧素材缩略图应被清理", !legacyFile.exists())

        val rendersBefore = WidgetCanvasRenderer.thumbnailRenderCountForTest
        assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", springDog))
        assertEquals(
            "旧缓存失效后必须按新版素材重新渲染",
            rendersBefore + 1,
            WidgetCanvasRenderer.thumbnailRenderCountForTest,
        )
        assertTrue("新版缩略图应写入当前缓存版本", !diskFile(key).name.startsWith("v20"))
    }

    /**
     * 预热与「首屏缩略图正在落盘」是并发的（都在进程启动后的那一瞬间）。
     * 落盘走的是「写 .png.tmp → rename」，预热若把刚创建的 tmp 当残留删掉，
     * 写的一方 rename 就失败了——那张图这次白渲染，CI 上表现为「缩略图未落盘」偶发红。
     */
    @Test
    fun prewarmKeepsInFlightTmpAndOnlyPurgesStaleOnes() {
        assertNotNull(WidgetCanvasRenderer.renderThumbnail(context, 150, 80, "", preset))
        val key = "${preset.presetId}_150x80"
        val current = diskFile(key)
        val dir = current.parentFile!!
        // 当前缓存版本的前缀（如 "v35"）：从真实产物里取，版本号递增后用例不用跟着改
        val versionPrefix = current.name.removeSuffix("$key.png")
        val inFlight = File(dir, "${versionPrefix}${preset.presetId}_180x96.png.tmp")
            .apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val stale = File(dir, "${versionPrefix}${preset.presetId}_99x99.png.tmp")
            .apply { writeBytes(byteArrayOf(1)) }
        assertTrue(
            "测试前置：改不动 mtime 就构造不出「旧残留」",
            stale.setLastModified(System.currentTimeMillis() - 31 * 60 * 1000L),
        )
        val legacy = File(dir, "v20${preset.presetId}_180x96.png.tmp").apply { writeBytes(byteArrayOf(1)) }

        WidgetCanvasRenderer.prewarmThumbnailCache(context)

        assertTrue("正在落盘的 tmp 不能被预热删掉", inFlight.exists())
        assertTrue("放了 30 分钟以上的 tmp 是写盘中断的残留，应清理", !stale.exists())
        assertTrue("旧版本的 tmp 应清理", !legacy.exists())
    }

    private fun <T> assertNotNull(value: T?): T {
        org.junit.Assert.assertNotNull(value)
        return value!!
    }
}
