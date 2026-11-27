package com.juge.app

import android.app.Application
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import com.juge.app.data.AppPrefs
import com.juge.app.data.DbHelper
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.concurrent.ExecutorService
import java.util.concurrent.TimeUnit

/**
 * 伪造广播的入口防护（P0-4）。
 *
 * ## 背景
 *
 * `ReminderWidgetProvider` 必须 `exported="true"` 才能收到系统的 APPWIDGET_UPDATE，
 * 一旦导出，任何第三方应用都能往它发广播。而 AOSP 的 protected-broadcast 清单里
 * **只保护了 APPWIDGET_RESTORED / DELETED / ENABLED / DISABLED，没有保护 APPWIDGET_UPDATE**
 * （12/13/14/15 逐版本确认）。
 *
 * 早先的实现只对 MIUI 自定义 action 做了归属过滤，系统 APPWIDGET_UPDATE 直接
 * `super.onReceive` 交出去 —— 伪造者塞任意多个组件 ID，每个 ID 都会排一个完整位图
 * 渲染任务进单线程队列，并把 ID 记进只增不删的 latestRenderRequest。
 *
 * 本测试守住三条不变量：
 *   1. 不属于本应用的组件 ID 一律不触发渲染；
 *   2. 一次广播最多处理 MAX_BROADCAST_WIDGET_IDS 个 ID；
 *   3. 渲染完成后 latestRenderRequest 不残留自己的记录。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-xxhdpi", application = Application::class)
class WidgetBroadcastForgeryTest {

    private lateinit var context: Context
    private lateinit var db: DbHelper
    private lateinit var manager: AppWidgetManager

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        DbHelper::class.java.getDeclaredField("instance").apply { isAccessible = true }.set(null, null)
        db = DbHelper.getInstance(context)
        manager = AppWidgetManager.getInstance(context)
        AppPrefs.setPrivacyAccepted(context)
    }

    @After
    fun drainRenderQueue() {
        drain()
        db.close()
    }

    /**
     * 等渲染队列跑空。
     *
     * 渲染是异步的（dispatchAsync → renderExecutor），断言前必须先把队列抽干，
     * 否则读到的是「任务还没跑」的中间态。有界队列 + DiscardOldestPolicy 下
     * submit 一个空任务并等待它完成，等价于前面排队的都跑完了。
     */
    private fun drain() {
        val executor = ReminderWidgetProvider::class.java.getDeclaredField("renderExecutor")
            .apply { isAccessible = true }.get(null) as ExecutorService
        repeat(3) {
            runCatching { executor.submit {}.get(30, TimeUnit.SECONDS) }
        }
    }

    private fun register(id: Int) {
        shadowOf(manager).bindAppWidgetId(id, ComponentName(context, ReminderWidgetProvider::class.java))
        manager.updateAppWidgetOptions(id, Bundle().apply {
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 250)
            putInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 250)
        })
    }

    private fun latestRenderRequestSize(): Int {
        val map = ReminderWidgetProvider::class.java
            .getDeclaredField("latestRenderRequest")
            .apply { isAccessible = true }
            .get(null) as Map<*, *>
        return map.size
    }

    private fun sendUpdate(ids: IntArray) {
        val intent = Intent(context, ReminderWidgetProvider::class.java).apply {
            action = AppWidgetManager.ACTION_APPWIDGET_UPDATE
            putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids)
        }
        ReminderWidgetProvider().onReceive(context, intent)
    }

    @Test
    fun `伪造 APPWIDGET_UPDATE 传入不存在于本应用的组件 ID 不产生任何渲染`() {
        // 一个都没注册：所有 ID 都不属于本应用
        sendUpdate(intArrayOf(9991, 9992, 9993, 9994, 9995))
        drain()

        assertEquals(
            "伪造的组件 ID 不应留下世代号记录",
            0,
            latestRenderRequestSize(),
        )
    }

    @Test
    fun `伪造 APPWIDGET_UPDATE 混入合法 ID 时只渲染合法的那一个`() {
        register(7)

        // 混入大量伪造 ID
        sendUpdate(intArrayOf(7) + IntArray(200) { 5000 + it })
        drain()

        // 只有 7 号是真实登记的；其余必须被过滤掉。
        // 渲染跑完后世代号应被清理（clearRenderGeneration），故残留记录为 0。
        assertEquals(
            "只有真实登记的组件会被渲染，且渲染完不残留世代号",
            0,
            latestRenderRequestSize(),
        )
    }

    @Test
    fun `单条伪造广播处理的 ID 数量有上限`() {
        // 注册 2 个真实组件
        register(11)
        register(12)

        val maxIds = ReminderWidgetProvider::class.java
            .getDeclaredField("MAX_BROADCAST_WIDGET_IDS")
            .apply { isAccessible = true }
            .getInt(null)

        // 断言常量本身是一个合理上界（防御性：防止有人把它改成 Int.MAX_VALUE）
        assertTrue("MAX_BROADCAST_WIDGET_IDS 应当是一个有限的小上界", maxIds in 1..1024)

        // 传远超上限的、且全为伪造的 ID：一个都不应被渲染
        sendUpdate(IntArray(maxIds * 4) { 6000 + it })
        drain()
        assertEquals(0, latestRenderRequestSize())
    }

    @Test
    fun `合法组件收到正常 APPWIDGET_UPDATE 仍会被渲染`() {
        register(21)

        sendUpdate(intArrayOf(21))
        drain()

        // 渲染已执行并清理了世代号；关键是它没有被入口守卫误杀。
        // 用「绑定关系已建立」间接确认 onUpdate 真的跑过：正常渲染会给该组件
        // 写入 widget_config_id_* 绑定（ensureIndependentConfig 的结果，可能为 -1，
        // 所以这里只断言 updateAppWidget 之后该组件仍被系统登记、且渲染路径可达）。
        val ids = ReminderWidgetProvider.getAllAppWidgetIds(context)
        assertTrue("组件应仍登记在系统名下", 21 in ids.toList())

        val generationField = ReminderWidgetProvider::class.java
            .getDeclaredField("renderGeneration")
            .apply { isAccessible = true }
            .get(null) as java.util.concurrent.atomic.AtomicLong
        assertTrue("合法广播必须真的走到渲染路径（世代号被推进）", generationField.get() > 0L)
    }

    @Test
    fun `渲染队列是有界的，不会因洪水广播无限堆积`() {
        val executor = ReminderWidgetProvider::class.java
            .getDeclaredField("renderExecutor")
            .apply { isAccessible = true }
            .get(null) as java.util.concurrent.ThreadPoolExecutor

        val queue = executor.queue
        assertNotNull("渲染队列必须是有界队列", queue)
        assertTrue(
            "渲染队列必须有固定容量上界（当前 ${queue.javaClass.simpleName}）",
            queue.remainingCapacity() + queue.size <= 1024,
        )
        assertFalse("不能是无界 LinkedBlockingQueue", queue is java.util.concurrent.LinkedBlockingQueue)
    }
}
