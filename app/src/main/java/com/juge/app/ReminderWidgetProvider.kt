package com.juge.app

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import android.widget.RemoteViews
import com.juge.app.data.DbHelper
import com.juge.app.data.TrialManager
import com.juge.app.data.WidgetStyle
import com.juge.app.data.WidgetConfig
import com.juge.app.data.WidgetConfigBinding
import com.juge.app.ui.styleForDesktop
import timber.log.Timber
import java.util.concurrent.ExecutorService

open class ReminderWidgetProvider : AppWidgetProvider() {

    /**
     * 广播入口的唯一闸门。
     *
     * receiver 必须 exported=true 才能收到系统的 APPWIDGET_UPDATE（见 AndroidManifest），
     * 一旦导出，任何第三方应用都能往这个组件发广播。**必须先分清哪些 action 是
     * 受保护广播、哪些不是**，而不是笼统地「信任系统 action」：
     *
     * | action | AOSP protected-broadcast | 第三方可伪造 |
     * | --- | --- | --- |
     * | APPWIDGET_UPDATE | 否（12/13/14/15 逐版本确认） | **能** |
     * | APPWIDGET_RESTORED | 是 | 不能 |
     * | miui.appwidget.action.APPWIDGET_UPDATE | 否（自定义） | 能 |
     * | APPWIDGET_DELETED / ENABLED / DISABLED | 是 | 不能 |
     *
     * 早先的实现只对 MIUI 那条分支做了归属过滤，把系统 action 直接交给 super ——
     * 但 APPWIDGET_UPDATE 同样可伪造，伪造者能塞任意多个组件 ID 进 onUpdate，
     * 每个 ID 都会排一个完整位图渲染任务进单线程队列，并把 ID 记进只增不删的
     * latestRenderRequest。几百个随机 ID 就足以打出 OOM 或让桌面组件长时间白屏。
     *
     * 所以这里对所有会触发渲染的 action 统一做三件事：截断数量、求归属交集、再交下去。
     */
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action

        // 会触发渲染路径的 action：系统 APPWIDGET_UPDATE 与 MIUI 自定义刷新。
        // 两者都不可信，都要过同一道过滤。
        val isRenderTrigger = action == ACTION_APPWIDGET_UPDATE ||
            action == ACTION_MIUI_UPDATE

        if (!isRenderTrigger) {
            // 其余 action（RESTORED / DELETED / ENABLED / DISABLED 等）在 AOSP 里都是
            // protected-broadcast，只有系统能发，交给 super 处理即可。
            super.onReceive(context, intent)
            return
        }

        val requested = intent.getIntArrayExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS)
        if (requested == null) {
            super.onReceive(context, intent)
            return
        }

        // 1) 截断数量：伪造广播可以带任意长的数组，先砍到上限
        // 2) 求归属交集：只保留「系统当前确实登记在本应用名下」的 ID
        val owned = getAllAppWidgetIds(context).toSet()
        val ids = requested
            .take(MAX_BROADCAST_WIDGET_IDS)
            .filter { it in owned }
            .toIntArray()

        // 没有任何归属 ID：这必然是一条伪造广播（或系统发的空更新），不入队、不渲染。
        // 不调用 super：super 的 onUpdate 会拿原始数组再走一遍渲染。
        if (ids.isEmpty()) return

        val appWidgetManager = AppWidgetManager.getInstance(context)
        if (action == ACTION_MIUI_UPDATE) {
            onUpdate(context, appWidgetManager, ids)
        } else {
            // 系统 action：用过滤后的数组替换原始 extras 再交给 super，
            // 让 AppWidgetProvider 走它自己的分发（内部会调到本类的 onUpdate）
            super.onReceive(
                context,
                Intent(intent).putExtra(AppWidgetManager.EXTRA_APPWIDGET_IDS, ids),
            )
        }
    }

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        // 新组件登记会走 onUpdate：此刻「哪些组件在等恢复」的答案可能已经变了
        invalidateRestoreProbe()
        // 世代号在**入队前**取：真正执行时才知道自己有没有被后来的请求取代
        val generations = appWidgetIds.associateWith { nextRenderGeneration(it) }
        dispatchAsync(context) { ctx, manager ->
            for (appWidgetId in appWidgetIds) {
                val generation = generations[appWidgetId]
                if (generation != null && isSuperseded(appWidgetId, generation)) {
                    Timber.i("widget render id=%d 的请求已被更新的请求取代，跳过本次", appWidgetId)
                    continue
                }
                try {
                    updateAppWidget(ctx, manager, appWidgetId)
                } catch (t: Throwable) {
                    // 必须是 Throwable 而不是 Exception：渲染一张 4×4 位图就可能抛
                    // OutOfMemoryError，它是 Error 不是 Exception，用 Exception 兜不住。
                    // 这里跑在 widget-render daemon 线程上，该线程没有未捕获异常处理器，
                    // 漏掉一个 Error 就是整个进程被带走（用户桌面上的组件全白）。
                    Timber.e(t, "onUpdate failed for widget %d", appWidgetId)
                } finally {
                    // 渲染完成（无论成败）就摘掉世代号记录，避免 Map 长期累积
                    clearRenderGeneration(appWidgetId, generation)
                }
            }
        }
    }

    override fun onAppWidgetOptionsChanged(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int, newOptions: Bundle?) {
        super.onAppWidgetOptionsChanged(context, appWidgetManager, appWidgetId, newOptions)
        // 桌面缩放组件时会连续触发多次，统一走渲染队列避免主线程卡顿。
        // 世代号让「连续多次」只剩最后一次真正渲染（见 nextRenderGeneration 的说明）。
        val generation = nextRenderGeneration(appWidgetId)
        dispatchAsync(context) { ctx, manager ->
            try {
                if (isSuperseded(appWidgetId, generation)) {
                    Timber.i("widget render id=%d 的缩放请求已被取代，跳过本次", appWidgetId)
                    return@dispatchAsync
                }
                updateAppWidget(ctx, manager, appWidgetId)
            } catch (t: Throwable) {
                // 同 onUpdate：缩放时的重画是最容易撞上 OOM 的路径，必须兜 Throwable
                Timber.e(t, "onAppWidgetOptionsChanged failed for widget %d", appWidgetId)
            } finally {
                clearRenderGeneration(appWidgetId, generation)
            }
        }
    }

    // 同 pendingRestoreIds：OPTION_APPWIDGET_RESTORE_COMPLETED 是内联字符串常量，
    // 低版本写入的是个系统不认识的 key，等于「标记无效」，恢复流程自会重来一次。
    @Suppress("InlinedApi")
    override fun onRestored(context: Context, oldWidgetIds: IntArray, newWidgetIds: IntArray) {
        synchronized(bindingLock) {
            if (oldWidgetIds.size != newWidgetIds.size || oldWidgetIds.any { it <= 0 } ||
                newWidgetIds.any { it <= 0 } || oldWidgetIds.toSet().size != oldWidgetIds.size ||
                newWidgetIds.toSet().size != newWidgetIds.size || newWidgetIds.isEmpty()
            ) {
                Timber.w("Ignoring invalid widget restore mapping")
                return
            }
            val manager = AppWidgetManager.getInstance(context)
            if (newWidgetIds.all { manager.getAppWidgetOptions(it).getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED) }) return
            val prefs = context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
            val values = prefs.all
            val savedTargets = prefs.getStringSet(KEY_RESTORE_TARGETS, emptySet()).orEmpty()
            val continuing = newWidgetIds.any { it.toString() in savedTargets }
            val bindings = readBindings(values)
            val source = if (continuing) readBindings(values, RESTORE_SOURCE_PREFIX) else bindings
            val restored = if (continuing) {
                prefs.getStringSet(KEY_RESTORED_IDS, emptySet()).orEmpty().mapNotNull { it.toIntOrNull() }.toSet()
            } else emptySet()
            val completedBefore = prefs.getStringSet(KEY_RESTORED_IDS, emptySet()).orEmpty()
            val targets = if (continuing) savedTargets else {
                (pendingRestoreIds(context, savedTargets, completedBefore) + newWidgetIds.toSet())
                    .map { it.toString() }.toSet()
            }
            val remapped = WidgetConfigBinding.remap(bindings, oldWidgetIds, newWidgetIds, source, restored)
            val editor = prefs.edit()
            values.keys.filter { it.startsWith(KEY_WIDGET_CONFIG_ID) || it.startsWith(KEY_WIDGET_STYLE) }
                .forEach { editor.remove(it) }
            remapped.forEach { (id, binding) ->
                binding.configId?.let { editor.putLong(KEY_WIDGET_CONFIG_ID + id, it) }
                binding.styleJson?.let { editor.putString(KEY_WIDGET_STYLE + id, it) }
            }
            if (!continuing) {
                values.keys.filter { it.startsWith(RESTORE_SOURCE_PREFIX) }.forEach { editor.remove(it) }
                source.forEach { (id, binding) ->
                    binding.configId?.let { editor.putLong(RESTORE_SOURCE_PREFIX + KEY_WIDGET_CONFIG_ID + id, it) }
                    binding.styleJson?.let { editor.putString(RESTORE_SOURCE_PREFIX + KEY_WIDGET_STYLE + id, it) }
                }
            }
            val completed = (restored + newWidgetIds.toSet()).map { it.toString() }.toSet()
            editor.putStringSet(KEY_RESTORE_TARGETS, targets)
                .putStringSet(KEY_RESTORED_IDS, completed)
            // 不能用 check(commit())：这是系统回调 onRestored，抛出去没有任何上层 catch，
            // 会直接把进程打崩（IllegalStateException 走不到 AppWidgetProvider 的兜底）。
            // 提交失败时保留旧映射、不写 RESTORE_COMPLETED，等下一次恢复流程重来。
            if (!editor.commit()) {
                Timber.e("Unable to restore widget bindings, abort restore mapping")
                return
            }
            newWidgetIds.forEach { id ->
                manager.updateAppWidgetOptions(id, Bundle().apply {
                    putBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true)
                })
            }
            if (completed.containsAll(targets)) {
                val cleanup = prefs.edit().remove(KEY_RESTORE_TARGETS).remove(KEY_RESTORED_IDS)
                prefs.all.keys.filter { it.startsWith(RESTORE_SOURCE_PREFIX) }.forEach { cleanup.remove(it) }
                // 同上：收尾失败只记日志。残留的 restore_source_* 会被下一次恢复流程覆盖，
                // 而崩溃是用户不可恢复的损失
                if (!cleanup.commit()) {
                    Timber.e("Unable to finish widget restore, stale restore sources kept")
                }
                // 映射已重建完成：让 pendingRestoreIds 的记忆失效，下一次渲染立刻重新探测
                invalidateRestoreProbe()
                if (restored.isNotEmpty()) triggerUpdateAllWidgets(context)
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        // 组件增删会改变「哪些组件还在等恢复」的答案，先让记忆失效
        invalidateRestoreProbe()
        for (id in appWidgetIds) {
            clearWidgetData(context, id)
        }
        // 清绑定后回收留下的孤儿配置行（只回收本 Provider 自动创建的那种，见 pruneOrphanAutoConfigs）
        val appContext = context.applicationContext
        renderExecutor.execute {
            try {
                pruneOrphanAutoConfigs(appContext)
            } catch (t: Throwable) {
                // 同样跑在 widget-render daemon 线程上，收口口径与渲染路径一致
                Timber.w(t, "pruneOrphanAutoConfigs failed after onDeleted")
            }
        }
    }

    /**
     * 广播回调默认在主线程执行，渲染（数据库读取 + Canvas 绘制）放后台完成，
     * 通过 goAsync() 持住广播直到渲染结束。
     * 渲染队列排队或数据库变慢时，超时强制结束广播，避免超出系统广播时限引发 ANR/超时异常；
     * 超时后队列中的渲染仍会继续执行，只是不再持有广播。
     */
    private fun dispatchAsync(context: Context, block: (Context, AppWidgetManager) -> Unit) {
        val pendingResult = goAsync()
        val appContext = context.applicationContext
        val finished = java.util.concurrent.atomic.AtomicBoolean(false)
        val finishOnce = Runnable {
            if (finished.compareAndSet(false, true)) {
                try {
                    pendingResult.finish()
                } catch (_: Exception) {
                }
            }
        }
        val timeoutHandler = android.os.Handler(android.os.Looper.getMainLooper())
        timeoutHandler.postDelayed(finishOnce, BROADCAST_TIMEOUT_MS)
        renderExecutor.execute {
            try {
                val manager = AppWidgetManager.getInstance(appContext)
                block(appContext, manager)
            } catch (t: Throwable) {
                // 队列的最后一道闸：任何 Error（OOM / StackOverflow）都在这里收口，
                // 不能让它落到 daemon 线程的默认未捕获处理器上带走进程
                Timber.e(t, "widget dispatch failed")
            } finally {
                timeoutHandler.removeCallbacks(finishOnce)
                finishOnce.run()
            }
        }
    }

    companion object {
        private const val ACTION_MIUI_UPDATE = "miui.appwidget.action.APPWIDGET_UPDATE"
        /** 系统刷新 action。与 MIUI 自定义 action 一样可被第三方伪造，见 onReceive */
        private const val ACTION_APPWIDGET_UPDATE = "android.appwidget.action.APPWIDGET_UPDATE"
        /** 组件绑定与组件级样式缓存所在 prefs。CropImageHelper 清理背景图时也按它查引用 */
        internal const val PREFS_WIDGET_BINDINGS = "widget_bindings_prefs"
        // goAsync 持有广播的安全上限，需小于系统广播超时（约 10s），留出余量
        private const val BROADCAST_TIMEOUT_MS = 8_000L
        private const val KEY_WIDGET_CONFIG_ID = "widget_config_id_"
        private const val KEY_WIDGET_STYLE = "widget_style_"
        private const val KEY_RESTORE_TARGETS = "restore_targets"
        private const val KEY_RESTORED_IDS = "restored_ids"
        private const val RESTORE_SOURCE_PREFIX = "restore_source_"
        private val bindingLock = Any()
        // 公开广播可能被伪造，限制一次最多处理多少个组件 ID
        private const val MAX_BROADCAST_WIDGET_IDS = 64

        // 两个入口声明的默认尺寸（dp）：与 xml 里的 minWidth/minHeight 保持一致。
        // 4 列 = 4×70-30 = 250dp，2 行 = 110dp，4 行 = 250dp
        private val DECLARED_COMPACT_SIZE_DP = 250 to 110
        private val DECLARED_BIG_SIZE_DP = 250 to 250

        /**
         * 渲染队列容量。
         *
         * 原先是 newSingleThreadExecutor()，即**无界** LinkedBlockingQueue：
         * 一条伪造的 APPWIDGET_UPDATE 广播塞 500 个 ID，就会排 500 个完整位图渲染任务
         * （每个 5~12 MB 峰值），单线程慢慢消化，足够把进程打到 OOM。
         *
         * 组件渲染天然是「最后那一帧算数」，所以队列满了就丢最旧的请求：
         * 丢弃不会让界面停在错误状态——真正需要的那次要么还在队列里，要么已被新请求取代。
         */
        private const val RENDER_QUEUE_CAPACITY = 16

        // 单线程 + 有界队列：多个组件依次渲染，避免并发解码位图导致内存峰值过高，
        // 同时给「洪水式伪造广播」一个硬上界（见 RENDER_QUEUE_CAPACITY）
        private val renderExecutor: ExecutorService =
            java.util.concurrent.ThreadPoolExecutor(
                1,
                1,
                0L,
                java.util.concurrent.TimeUnit.MILLISECONDS,
                java.util.concurrent.ArrayBlockingQueue(RENDER_QUEUE_CAPACITY),
                { r -> Thread(r, "widget-render").apply { isDaemon = true } },
                java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy(),
            )

        // ===== 渲染请求去重（P1-24）=====
        //
        // 桌面缩放组件时 onAppWidgetOptionsChanged 会连续触发多次（本文件 onAppWidgetOptionsChanged
        // 的注释里就写着这句），每次都会往单线程队列里排一个**完整重画任务**
        // （解码素材 + 上千个纹理对象 + Canvas 绘制），而队列里前面那些的结果早就过时了：
        // 用户看到的是最后那一帧，中间的几次纯粹在烧 CPU 与内存。
        //
        // 机制：入队时给 (appWidgetId) 记一个单调递增的世代号；任务真正开始执行时，
        // 若该组件已经有更新的世代号，说明这次请求已被取代，直接跳过。
        // 队列里同时堆积 5 次缩放请求时，只有最后一次会真正渲染。
        private val renderGeneration = java.util.concurrent.atomic.AtomicLong(0L)
        private val latestRenderRequest = java.util.concurrent.ConcurrentHashMap<Int, Long>()

        private fun nextRenderGeneration(appWidgetId: Int): Long {
            val generation = renderGeneration.incrementAndGet()
            latestRenderRequest[appWidgetId] = generation
            return generation
        }

        private fun isSuperseded(appWidgetId: Int, generation: Long): Boolean =
            latestRenderRequest[appWidgetId]?.let { it != generation } ?: false

        /**
         * 渲染结束后摘掉自己的世代号。
         *
         * latestRenderRequest 原先是**只增不删**的：每个出现过的 appWidgetId 都会永久留下
         * 一条记录。正常使用下 ID 数量有限（桌面组件数），但伪造广播可以塞任意多 ID
         * （虽然现在已被 onReceive 截断并求了归属交集，这里仍作为第二道保险）。
         *
         * 只有在「自己的世代号仍是最新」时才移除：若期间已有新请求覆盖，那条新记录
         * 必须留着给后续任务做取代判定，不能被我删掉。
         */
        private fun clearRenderGeneration(appWidgetId: Int, generation: Long?) {
            if (generation == null) return
            latestRenderRequest.remove(appWidgetId, generation)
        }

        /**
         * 根据 appWidgetId 的 options 估算桌面的网格尺寸 (如 "4*2", "4*3", "4*4")
         */
        fun getWidgetSizeString(context: Context, appWidgetId: Int): String {
            if (appWidgetId == -1) return "4*2"
            return try {
                val appWidgetManager = AppWidgetManager.getInstance(context)
                val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
                val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                if (minWidth <= 0 || minHeight <= 0) {
                    "4*2"
                } else {
                    val spanX = ((minWidth + 30) / 70).coerceAtLeast(1)
                    val spanY = ((minHeight + 30) / 70).coerceAtLeast(1)
                    "${spanX}*${spanY}"
                }
            } catch (e: Exception) {
                "4*2"
            }
        }

        /**
         * 组件当前的实际尺寸（dp）。用于让裁剪框比例与组件真实宽高比一致，
         * 避免用户在固定比例框里裁图、桌面上却显示成另一种比例。
         */
        fun getWidgetSizeDp(context: Context, appWidgetId: Int): Pair<Int, Int> {
            if (appWidgetId == -1) return 250 to 110
            return try {
                val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
                val w = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                val h = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                if (w <= 0 || h <= 0) 250 to 110 else w to h
            } catch (e: Exception) {
                250 to 110
            }
        }

        /**
         * 组件**声明的默认尺寸**（dp）：主入口 4×4 → 250×250，紧凑入口 4×2 → 250×110，
         * 与 widget_info.xml / widget_info_compact.xml 里的 minWidth/minHeight 一致。
         *
         * ⚠️ **App 内预览已不再用它**（2026-10-08 起预览按风格自己的最佳显示尺寸出图，
         * 见 `WidgetStyle.bestDisplaySize`）：同一个风格从哪个入口添加、在桌面上拉成多大，
         * 预览都不再跟着变。这里保留两个入口的声明尺寸映射，目前只有回归测试
         * （WidgetDeclaredSizeTest）在调用，留作后续「按入口提示尺寸」类功能的落点。
         */
        fun getWidgetDeclaredSizeDp(context: Context, appWidgetId: Int): Pair<Int, Int> {
            if (appWidgetId == -1) return DECLARED_COMPACT_SIZE_DP
            // 问不到入口归属（系统查询失败、组件刚添加还没登记）时按实时行数猜：
            // 3 行及以上当作 4×4 入口
            val fromCompactEntry = isCompactEntryWidget(context, appWidgetId)
                ?: (liveSpanY(context, appWidgetId) < 3)
            return if (fromCompactEntry) DECLARED_COMPACT_SIZE_DP else DECLARED_BIG_SIZE_DP
        }

        /**
         * 组件来自哪个入口：两个入口的已放置组件列表由系统分别维护，
         * 按 ID 落在哪个列表里即可判定；两个列表都没有这个 ID 时返回 null。
         */
        private fun isCompactEntryWidget(context: Context, appWidgetId: Int): Boolean? = try {
            val manager = AppWidgetManager.getInstance(context)
            val compactIds = manager.getAppWidgetIds(
                android.content.ComponentName(context, ReminderWidgetProviderCompact::class.java)
            )
            when {
                compactIds.contains(appWidgetId) -> true
                manager.getAppWidgetIds(android.content.ComponentName(context, ReminderWidgetProvider::class.java))
                    .contains(appWidgetId) -> false
                else -> null
            }
        } catch (e: Exception) {
            null
        }

        /** 组件在桌面上的实时行数；问不到按 2 行（4×2 的声明落位） */
        private fun liveSpanY(context: Context, appWidgetId: Int): Int =
            getWidgetSizeString(context, appWidgetId).split("*").getOrNull(1)?.toIntOrNull() ?: 2

        /** 组件声明尺寸的网格写法（"4*2" / "4*4"），与 [getWidgetSizeString] 同一套换算 */
        fun getWidgetDeclaredSizeString(context: Context, appWidgetId: Int): String {
            val (w, h) = getWidgetDeclaredSizeDp(context, appWidgetId)
            return "${(w + 30) / 70}*${(h + 30) / 70}"
        }

        fun ensureIndependentConfig(
            context: Context,
            appWidgetId: Int,
            preferredConfigId: Long = -1L
        ): WidgetConfig? = synchronized(bindingLock) {
            if (appWidgetId <= 0 || hasPendingRestore(context)) return@synchronized null
            val db = DbHelper.getInstance(context)
            val prefs = context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
            val bindings = readBindings(prefs.all)
            val currentId = bindings[appWidgetId]?.configId
            val current = currentId?.let(db::getWidgetConfigById)
            // 只有"已绑定"或"显式指定"的配置才拿来用；从选择器新加的组件不认领任何存量配置。
            // 旧逻辑会在没有绑定时捡一条已有配置克隆（优先没人用的、再退到第一条），结果把用户
            // 之前调过的样式和内容一起带过去——新组件一加上就是绿卡，而不是默认的纯色圆角。
            // 现在返回 null，调用方按"还没配内容"处理：纯色圆角 + 引导文案，与首次添加一致；
            // 用户进 App 保存时才会经 [ensureIndependentConfig] 的 preferredConfigId 分支落绑定。
            val source = current ?: db.getWidgetConfigById(preferredConfigId) ?: return@synchronized null
            bindIndependentConfig(context, appWidgetId, source, bindings, current != null)
        }

        private fun bindIndependentConfig(
            context: Context,
            appWidgetId: Int,
            source: WidgetConfig,
            bindings: Map<Int, WidgetConfigBinding.Binding>,
            preserveStyle: Boolean
        ): WidgetConfig? {
            val db = DbHelper.getInstance(context)
            val styleJson = bindings[appWidgetId]?.styleJson.takeIf { preserveStyle }
            val shared = WidgetConfigBinding.isShared(source.id, appWidgetId, bindings)
            if (!shared && preserveStyle && bindings[appWidgetId]?.configId == source.id) return source
            val config = if (shared) {
                db.cloneWidgetConfigForBinding(source.id, appWidgetId, styleJson) ?: return null
            } else source
            val editor = context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE).edit()
                .putLong(KEY_WIDGET_CONFIG_ID + appWidgetId, config.id)
            if (!preserveStyle) editor.remove(KEY_WIDGET_STYLE + appWidgetId)
            // 原先这里是 check(editor.commit())：绑定没写进去就抛 IllegalStateException，
            // 会穿透到渲染线程/主线程的上层。现在保留同样的失败语义（写不进去就不返回
            // config），但改成记日志 + 返回 null——调用方全都写过 `?: return`，能正常降级。
            if (!editor.commit()) {
                Timber.e("Unable to persist widget binding for widget %d", appWidgetId)
                return null
            }
            return config
        }

        fun bindReminderToWidget(context: Context, appWidgetId: Int, reminderId: Long) {
            synchronized(bindingLock) {
                if (appWidgetId <= 0 || hasPendingRestore(context)) return
                val db = DbHelper.getInstance(context)
                val reminder = db.getReminderById(reminderId) ?: return
                val prefs = context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
                val bindings = readBindings(prefs.all)
                val existing = bindings[appWidgetId]?.configId?.let(db::getWidgetConfigById)
                val config = if (existing != null) {
                    ensureIndependentConfig(context, appWidgetId) ?: return
                } else {
                    val boundIds = bindings.values.mapNotNull { it.configId }.toSet()
                    val reusable = WidgetConfigBinding.findReusableAutoConfig(db.getAllWidgetConfigs(), boundIds)
                    val source = reusable ?: run {
                        val id = db.insertWidgetConfig(
                            WidgetConfig(
                                name = "${WidgetConfigBinding.AUTO_CONFIG_NAME_PREFIX}$appWidgetId",
                                content = reminder.content,
                                source = reminder.source,
                                sizeType = getWidgetSizeString(context, appWidgetId).replace("*", "x"),
                                styleJson = reminder.styleJson ?: WidgetStyle.DEFAULT.toJsonString(),
                                autoCreated = true
                            )
                        )
                        db.getWidgetConfigById(id) ?: return
                    }
                    bindIndependentConfig(context, appWidgetId, source, bindings, false) ?: return
                }
                val styleJson = reminder.styleJson ?: getWidgetStyle(context, appWidgetId, config.styleJson).toJsonString()
                db.updateWidgetConfig(
                    config.copy(content = reminder.content, source = reminder.source, styleJson = styleJson)
                )
                prefs.edit().putString(KEY_WIDGET_STYLE + appWidgetId, styleJson).apply()
            }
        }

        fun getBoundConfigId(context: Context, appWidgetId: Int): Long = synchronized(bindingLock) {
            context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
                .getLong(KEY_WIDGET_CONFIG_ID + appWidgetId, -1L)
        }

        /**
         * 当前所有组件的绑定快照：**配置 id → 使用它的组件编号列表**（编号 1 起，升序）。
         *
         * 编号必须与预览 Pager 的「组件 N」同一口径：都取
         * [getAllAppWidgetIds] 的列表顺序 + 1，而不是系统分配的 appWidgetId + 1。
         * 否则同一个组件会在预览里叫「组件 1」、在书库里叫「组件 18 在用」。
         *
         * 只读、无副作用。书库条目要标注「哪个组件在用它」时，拿这份映射与
         * 全部配置行（[com.juge.app.data.DbHelper.getAllWidgetConfigs]）按正文对上车即可；
         * 不需要额外做一份反向索引，也不会在渲染线程上反复拿锁。
         */
        fun widgetNumbersByConfigId(context: Context): Map<Long, List<Int>> {
            // 与 [getAllAppWidgetIds] 返回顺序一致（4×4 入口 + 4×2 入口），
            // 预览页也是按这个顺序取 page + 1。
            val displayNumbers = getAllAppWidgetIds(context)
                .mapIndexed { index, widgetId -> widgetId to index + 1 }
                .toMap()
            return synchronized(bindingLock) {
                context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
                    .all
                    .mapNotNull { (key, value) ->
                        if (!key.startsWith(KEY_WIDGET_CONFIG_ID)) return@mapNotNull null
                        val widgetId = key.removePrefix(KEY_WIDGET_CONFIG_ID).toIntOrNull()
                        val configId = value as? Long
                        val number = widgetId?.let(displayNumbers::get)
                        if (widgetId == null || configId == null || configId <= 0L || number == null) {
                            null
                        } else {
                            configId to number
                        }
                    }
                    .groupBy({ it.first }, { it.second })
                    .mapValues { (_, numbers) -> numbers.sorted() }
            }
        }

        fun saveWidgetStyle(context: Context, appWidgetId: Int, style: WidgetStyle) {
            synchronized(bindingLock) {
                if (appWidgetId <= 0 || hasPendingRestore(context)) return
                context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
                    .edit()
                    .putString(KEY_WIDGET_STYLE + appWidgetId, style.toJsonString())
                    .apply()
            }
        }

        fun getWidgetStyle(context: Context, appWidgetId: Int, fallbackConfigStyleJson: String?): WidgetStyle =
            synchronized(bindingLock) {
                val prefs = context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
                WidgetStyle.fromJsonString(prefs.getString(KEY_WIDGET_STYLE + appWidgetId, fallbackConfigStyleJson))
            }

        fun clearWidgetData(context: Context, appWidgetId: Int) {
            synchronized(bindingLock) {
                if (hasPendingRestore(context)) return
                context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
                    .edit()
                    .remove(KEY_WIDGET_CONFIG_ID + appWidgetId)
                    .remove(KEY_WIDGET_STYLE + appWidgetId)
                    .apply()
            }
        }

        private fun readBindings(values: Map<String, *>, prefix: String = ""): Map<Int, WidgetConfigBinding.Binding> {
            val ids = values.keys.mapNotNull { key ->
                when {
                    key.startsWith(prefix + KEY_WIDGET_CONFIG_ID) -> key.removePrefix(prefix + KEY_WIDGET_CONFIG_ID).toIntOrNull()
                    key.startsWith(prefix + KEY_WIDGET_STYLE) -> key.removePrefix(prefix + KEY_WIDGET_STYLE).toIntOrNull()
                    else -> null
                }
            }.toSet()
            return ids.associateWith { id ->
                WidgetConfigBinding.Binding(
                    (values[prefix + KEY_WIDGET_CONFIG_ID + id] as? Long)?.takeIf { it > 0L },
                    values[prefix + KEY_WIDGET_STYLE + id] as? String
                )
            }
        }

        // pendingRestoreIds 是「每个组件一次 Binder IPC」的形态，
        // 而 hasPendingRestore 会被 updateAppWidget（渲染线程，每个组件一次）、
        // saveWidgetStyle（主线程）、pruneOrphanAutoConfigs 反复调用——
        // 渲染 N 个组件就是 N 次 hasPendingRestore × N 次 getAppWidgetOptions = **N² 次跨进程调用**。
        //
        // 这里按「决定结果的输入」做记忆化：组件 ID 集合 + prefs 里的恢复快照。
        // 同样的输入必然得到同样的输出（唯一的例外是系统单方面改 OPTION_APPWIDGET_RESTORE_COMPLETED，
        // 而那一定伴随 onRestored 回调与 prefs 写入，两者都在下面的 key 里）。
        // **不用纯 TTL**：那样会在组件集合变化后返回上一个组件的答案——
        // 恢复进行中漏判一次，就会把组件错绑到别的配置上（WidgetProviderIsolationTest 里
        // 「普通更新和清理在恢复映射之前不能误绑定」正是守这条的）。
        private data class RestoreProbeKey(val ids: List<Int>, val targets: Set<String>, val completed: Set<String>)

        @Volatile private var restoreProbeKey: RestoreProbeKey? = null
        @Volatile private var restoreProbeResult: Set<Int> = emptySet()

        /** 恢复流程状态变动（onRestored / onDeleted / onUpdate）时让记忆失效 */
        private fun invalidateRestoreProbe() {
            restoreProbeKey = null
            restoreProbeResult = emptySet()
        }

        // Lint 的 InlinedApi 在这是误报：OPTION_APPWIDGET_RESTORE_COMPLETED 声明在 API 30，
        // 但它是 static final String，编译期内联成字符串字面量。低版本上它只是个
        // 永远不会出现在 Bundle 里的 key —— containsKey 返回 false，即
        // 「没有待恢复项」，正是期望的降级行为，不会崩。
        @Suppress("InlinedApi")
        private fun pendingRestoreIds(context: Context, targets: Set<String>, completed: Set<String>): Set<Int> {
            val ids = getAllAppWidgetIds(context).sorted()
            val key = RestoreProbeKey(ids, targets, completed)
            restoreProbeKey?.let { if (it == key) return restoreProbeResult }

            val manager = AppWidgetManager.getInstance(context)
            val pending = ids.filter { id ->
                val options = manager.getAppWidgetOptions(id)
                options.containsKey(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED) &&
                    !options.getBoolean(AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED)
            }.toSet()
            restoreProbeResult = pending
            restoreProbeKey = key
            return pending
        }

        private fun hasPendingRestore(context: Context): Boolean {
            val prefs = context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE)
            val targets = prefs.getStringSet(KEY_RESTORE_TARGETS, emptySet()).orEmpty()
            val completed = prefs.getStringSet(KEY_RESTORED_IDS, emptySet()).orEmpty()
            if (targets.any { it !in completed }) return true
            // 注意：这里**不能**用「targets 和 completed 都为空就返回 false」来省掉下面这次探测。
            // 系统在两个回调之间有一个窗口：组件已经带着 OPTION_APPWIDGET_RESTORE_COMPLETED=false
            // 登记好了，而 onRestored 还没来（我们的 restore_targets 还是空的）——
            // 此时若跳过探测，就会在恢复过程中照常渲染并把组件错绑到别的配置上。
            // 省 IPC 靠 pendingRestoreIds 的输入记忆化，不靠猜。
            return pendingRestoreIds(context, targets, completed).isNotEmpty()
        }

        /**
         * 回收孤儿配置行：名称是本 Provider 自动生成的、且当前没有任何组件绑定。
         *
         * 只碰自动生成的行，用户手动创建/旧数据迁移出来的配置一律不动，避免误删内容。
         * 组件被删除时调用一次，防止「加一个组件再删掉」反复累积无主配置。
         */
        internal fun pruneOrphanAutoConfigs(context: Context) {
            synchronized(bindingLock) {
                if (hasPendingRestore(context)) return
                val dbHelper = DbHelper.getInstance(context)
                val values = context.getSharedPreferences(PREFS_WIDGET_BINDINGS, Context.MODE_PRIVATE).all
                val boundIds = (readBindings(values).values + readBindings(values, RESTORE_SOURCE_PREFIX).values)
                    .mapNotNull { it.configId }.toSet()
                val orphans = WidgetConfigBinding.orphanIds(dbHelper.getAllWidgetConfigs(), boundIds)
                for (id in orphans) {
                    dbHelper.deleteWidgetConfig(id)
                    Timber.i("pruned orphan widget config id=%d", id)
                }
            }
        }

        /**
         * 组件点击意图：打开 App 主界面，并带上 config_id 让主界面定位到这个组件。
         *
         * 用 CLEAR_TASK 保证 MainActivity 一定重建：定位逻辑只在 onCreate 消费一次，
         * 复用已存在的实例不会重新定位，会停在用户上次停留的组件上。
         * configId 传 -1 表示这个组件还没有配置（兜底文案态），点开后由 App 负责绑定。
         * 三个渲染分支（隐私未同意 / 无配置 / 正常）都必须挂同一个入口。
         */
        private fun widgetClickPendingIntent(context: Context, appWidgetId: Int, configId: Long): PendingIntent =
            PendingIntent.getActivity(
                context,
                appWidgetId,
                Intent(context, MainActivity::class.java).apply {
                    putExtra("config_id", configId)
                    // 确保每次 PendingIntent 都是独立的以带入正确参数
                    data = Uri.parse("custom://$appWidgetId")
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )

        /**
         * 同步渲染并更新单个小组件。包含数据库与位图操作，必须在后台线程调用；
         * 主线程请使用 [updateAppWidgetAsync]。
         */
        fun updateAppWidget(context: Context, appWidgetManager: AppWidgetManager, appWidgetId: Int) {
            if (synchronized(bindingLock) { hasPendingRestore(context) }) return
            // 检查隐私政策是否已同意（consent_prefs，不参与系统备份）
            val isPrivacyAccepted = com.juge.app.data.AppPrefs.isPrivacyAccepted(context)

            val options = appWidgetManager.getAppWidgetOptions(appWidgetId)
            val minWidthDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 150)
            val minHeightDp = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 150)
            // 位图按 MIN 尺寸渲染。历史上布局里是 fitXY（比例不一致就非等比拉伸，深色卡片上的
            // 白边会沿拉伸方向变粗），现已改成 fitCenter：比例不一致时改为留透明边，不再变形。
            // 打点记下实际用的尺寸与比例，便于和桌面实测的组件尺寸对账。
            // OPTION_APPWIDGET_SIZES（API 31+）是 launcher 声明的候选尺寸列表——
            // 实测（PJF110 / ColorOS）它与 MIN/MAX 一致、却按更大尺寸布局，所以拿不到真实视图尺寸；
            // 留着这条日志是为了下次出现"画面被拉扁/拉长"时能一眼看出是哪个数在变。
            @Suppress("DEPRECATION")
            val declaredSizes = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
                options.getParcelableArrayList<android.util.SizeF>(AppWidgetManager.OPTION_APPWIDGET_SIZES)
                    ?.joinToString(",") { "${it.width.toInt()}x${it.height.toInt()}" }
            } else {
                null
            }
            Timber.i(
                "widget render id=%d  %ddp x %ddp  ratio=%.3f  max=%dx%d  sizes=[%s]",
                appWidgetId, minWidthDp, minHeightDp,
                minWidthDp.toFloat() / minHeightDp.coerceAtLeast(1),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH, 0),
                options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT, 0),
                declaredSizes ?: "-"
            )

            // 大多数风格用「整卡位图」布局；奶油闹钟在确定样式后会换成带原生 AnalogClock 的
            // widget_clock_layout（见下方 style 门控之后），由桌面进程按系统时间转动指针。
            var views = RemoteViews(context.packageName, R.layout.widget_layout)
            var currentConfigId = -1L
            // 桌面组件本体是一张位图，读屏只能读到布局里写死的 contentDescription
            // （此前固定为应用名）。把实际展示的金句一起报出来，读屏用户才听得到内容。
            var contentDescription = context.getString(R.string.app_name)

            val bitmap = if (!isPrivacyAccepted) {
                // 未同意隐私政策：渲染合规兜底文本，不读取本地数据库
                contentDescription = "句阁：请先打开应用同意隐私政策与用户协议"
                WidgetCanvasRenderer.renderForWidget(
                    context = context,
                    widthDp = minWidthDp,
                    heightDp = minHeightDp,
                    content = "请先打开应用同意《隐私政策》与《用户协议》",
                    style = WidgetStyle.DEFAULT // 默认样式：纯色圆角
                )
            } else {
                val dbHelper = DbHelper.getInstance(context)
                // 触发老数据升级检测迁移，确保数据已从 reminders 导入到 widget_config
                dbHelper.migrateLegacyDataIfNeeded()

                val config = ensureIndependentConfig(context, appWidgetId)
                if (config == null) {
                    if (synchronized(bindingLock) { hasPendingRestore(context) }) return
                    contentDescription = "句阁：打开应用添加你的第一条金句"
                    val fallback = WidgetCanvasRenderer.renderForWidget(
                        context = context,
                        widthDp = minWidthDp,
                        heightDp = minHeightDp,
                        content = "打开句阁，添加你的第一条金句",
                        style = WidgetStyle.DEFAULT
                    )
                    views.setImageViewBitmap(R.id.widget_image_view, fallback)
                    // 兜底卡也要能点开 App：这里以前直接 return，没挂点击事件，
                    // 结果是"还没配内容"的组件点了毫无反应（新加的组件都会走这条路径）。
                    views.setOnClickPendingIntent(
                        R.id.widget_image_view,
                        widgetClickPendingIntent(context, appWidgetId, currentConfigId),
                    )
                    appWidgetManager.updateAppWidget(appWidgetId, views)
                    fallback.recycle()
                    return
                }
                currentConfigId = config.id

                // 获取绑定的样式配置
                var style = getWidgetStyle(context, appWidgetId, config.styleJson)
                // 付费墙一致性：PRO 风格 / 自定义背景图可能随系统备份或旧配置进入本机，
                // 而本地激活状态恰恰是不参与备份的。只靠“保存时拦截”会让换机恢复后的
                // 第二台设备在未找回会员时继续渲染 PRO 桌面组件。
                // 这里在真正画到桌面之前复核一次；App 内预览不过这道闸（用户可以先看效果）。
                val gated = styleForDesktop(style) {
                    // 只有会员样式才需要验一次，免费样式不付这个成本
                    TrialManager.getInstance(context).isActivated()
                }
                if (gated !== style) {
                    Timber.i(
                        "widget render id=%d 使用会员样式但本机未激活，回落默认样式",
                        appWidgetId,
                    )
                    style = gated
                }
                contentDescription = config.content.ifBlank { context.getString(R.string.app_name) }

                // 奶油闹钟：桌面指针走原生 AnalogClock（不依赖本进程刷新），因此换用带时钟控件的布局。
                // 位图由 renderForWidget 渲染且会跳过烘焙指针（ClockRenderer 读 shape 自行判断）。
                if (style.shape == com.juge.app.data.WidgetShape.CREAM_CLOCK) {
                    views = RemoteViews(context.packageName, R.layout.widget_clock_layout)
                }

                // 使用 Canvas 渲染生成 Bitmap
                WidgetCanvasRenderer.renderForWidget(
                    context = context,
                    widthDp = minWidthDp,
                    heightDp = minHeightDp,
                    content = config.content,
                    source = config.source,
                    style = style
                )
            }

            views.setImageViewBitmap(R.id.widget_image_view, bitmap)
            views.setContentDescription(R.id.widget_image_view, contentDescription)

            views.setOnClickPendingIntent(
                R.id.widget_image_view,
                widgetClickPendingIntent(context, appWidgetId, currentConfigId),
            )

            // 更新 Widget
            appWidgetManager.updateAppWidget(appWidgetId, views)

            // 回收 Bitmap 释放内存（RemoteViews 内部已拷贝，原始 Bitmap 可安全回收）
            if (!bitmap.isRecycled) {
                bitmap.recycle()
            }
        }

        /**
         * 主线程安全的异步更新入口，渲染在后台队列完成。
         */
        fun updateAppWidgetAsync(context: Context, appWidgetId: Int) {
            val appContext = context.applicationContext
            val generation = nextRenderGeneration(appWidgetId)
            renderExecutor.execute {
                if (isSuperseded(appWidgetId, generation)) {
                    Timber.i("widget render id=%d 的异步刷新已被取代，跳过本次", appWidgetId)
                    return@execute
                }
                try {
                    val manager = AppWidgetManager.getInstance(appContext)
                    updateAppWidget(appContext, manager, appWidgetId)
                } catch (t: Throwable) {
                    Timber.e(t, "async update failed for widget %d", appWidgetId)
                }
            }
        }

        /**
         * 获取桌面上所有的小组件 ID（4×4 主入口 + 4×2 紧凑入口）
         */
        fun getAllAppWidgetIds(context: Context): IntArray {
            val appWidgetManager = AppWidgetManager.getInstance(context)
            val providerMain = android.content.ComponentName(context, ReminderWidgetProvider::class.java)
            val providerCompact = android.content.ComponentName(context, ReminderWidgetProviderCompact::class.java)
            val idsMain = appWidgetManager.getAppWidgetIds(providerMain)
            val idsCompact = appWidgetManager.getAppWidgetIds(providerCompact)
            return (idsMain + idsCompact).distinct().toIntArray()
        }

        /**
         * 全量刷新的合并令牌，与上面按 appWidgetId 的世代号**故意分开**。
         *
         * 全量刷新要遍历所有 ID；如果在这里也写 `latestRenderRequest`，会把
         * 「某个组件刚排进队的单次刷新」误判成过期并跳过，反而丢帧。
         * 所以只让连续多次全量刷新彼此合并：入队时取一个批次号，
         * 真正开始执行时若已有更新的批次，说明本次结果注定会被覆盖，直接跳过。
         */
        private val allWidgetsGeneration = java.util.concurrent.atomic.AtomicLong(0L)

        // 提供外部刷新方法（异步，渲染在后台队列完成）
        fun triggerUpdateAllWidgets(context: Context) {
            val appContext = context.applicationContext
            val generation = allWidgetsGeneration.incrementAndGet()
            renderExecutor.execute {
                // 连续两次调用（例如激活 PRO 后连续广播）只让最后一次真正重画
                if (allWidgetsGeneration.get() != generation) {
                    Timber.i("triggerUpdateAllWidgets 已被更新的全量刷新取代，跳过本次")
                    return@execute
                }
                try {
                    val appWidgetManager = AppWidgetManager.getInstance(appContext)
                    val ids = getAllAppWidgetIds(appContext)
                    for (id in ids) {
                        try {
                            updateAppWidget(appContext, appWidgetManager, id)
                        } catch (t: Throwable) {
                            // 与 dispatchAsync / updateAppWidgetAsync 保持同一水位：
                            // OOM 是 Error 不是 Exception，只兜 Exception 会穿透到
                            // widget-render daemon 线程的默认处理器，直接带走进程。
                            Timber.e(t, "update failed for widget %d", id)
                        }
                    }
                } catch (t: Throwable) {
                    Timber.e(t, "triggerUpdateAllWidgets failed")
                }
            }
        }
    }
}
