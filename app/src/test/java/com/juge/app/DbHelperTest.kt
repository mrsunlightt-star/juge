package com.juge.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import com.juge.app.data.BuiltInQuotes
import com.juge.app.data.DbHelper
import com.juge.app.data.ReminderImportItem
import com.juge.app.data.WidgetConfig
import com.juge.app.data.WidgetFont
import com.juge.app.data.WidgetStyle
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/**
 * SQLite 层的回归测试。
 *
 * 重点锁定三件事：
 *  1. 外键级联真的生效——UI 文案承诺「删除分类会同时清空该目录下的金句」，
 *     如果 PRAGMA foreign_keys 没开，金句会变成悬挂行继续出现在「全部」里；
 *  2. widget_config 的 size_type 默认值与当前双规格（4×2 / 4×4）一致；
 *  3. 旧数据迁移只跑一次，用户清空配置后不会被重新"恢复"出来。
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class DbHelperTest {

    private lateinit var context: Context
    private lateinit var db: DbHelper

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        resetDbSingleton()
        db = DbHelper.getInstance(context)
    }

    @Test
    fun `全新安装写入内置金句且不新增默认分类`() {
        val expected = BuiltInQuotes.quotes
        val all = db.getAllReminders()
        val categoryNames = db.getAllCategories().associate { it.id to it.name }

        // 内置金句排在最顶，顺序与定义一致
        assertEquals(expected.map { it.content }, all.take(expected.size).map { it.content })
        expected.forEach { quote ->
            val saved = all.single { it.content == quote.content }
            assertEquals(quote.source, saved.source)
            assertEquals(quote.category, categoryNames[saved.categoryId])
            assertFalse("内置金句不应替用户预设收藏", saved.isFavorite)
        }
        // 分类沿用内置三个目录：文学 / 诗歌 / 激励
        assertEquals(listOf("文学", "诗歌", "激励"), db.getAllCategories().map { it.name })
        // 三条老种子仍然在文库里
        val contents = all.map { it.content }
        assertTrue("弱小和无知不是生存的障碍，傲慢才是。" in contents)
        assertTrue("life is hard, always" in contents)
        assertTrue(contents.any { it.contains("你站在桥上看风景") })
    }

    @Test
    fun `内置金句定义满足落库约束`() {
        val quotes = BuiltInQuotes.quotes
        assertTrue(quotes.isNotEmpty())
        assertEquals("内置金句正文不应重复", quotes.size, quotes.map { it.content.trim() }.distinct().size)
        quotes.forEach { quote ->
            assertTrue("正文不能为空", quote.content.isNotBlank())
            assertTrue("正文最多 500 字", quote.content.length <= 500)
            assertTrue("正文不能带换行，卡片按单段排版", '\n' !in quote.content)
            assertTrue("出处不能为空", quote.source.isNotBlank())
            assertTrue("出处最多 120 字", quote.source.length <= 120)
            assertTrue("分类不能为空", quote.category.isNotBlank())
        }
    }

    @Test
    fun `v11升级补写内置金句 已存在同正文跳过 删掉后不复活`() {
        resetDbSingleton()
        val dbPath = context.getDatabasePath("reminders.db")
        dbPath.parentFile?.mkdirs()
        val now = 1_700_000_000_000L
        val duplicated = BuiltInQuotes.quotes.first { it.source == "阿尔贝·加缪《鼠疫》" }
        SQLiteDatabase.openOrCreateDatabase(dbPath, null).use { old ->
            old.version = 11
            old.execSQL(
                """
                CREATE TABLE categories (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    sort_order INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL
                )
                """.trimIndent()
            )
            old.execSQL(
                """
                CREATE TABLE reminders (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    content TEXT NOT NULL,
                    category_id INTEGER NOT NULL,
                    is_favorite INTEGER NOT NULL DEFAULT 0,
                    style_json TEXT,
                    sort_order INTEGER NOT NULL DEFAULT 0,
                    source TEXT NOT NULL DEFAULT '',
                    created_at INTEGER NOT NULL,
                    FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE CASCADE
                )
                """.trimIndent()
            )
            old.execSQL(
                """
                CREATE TABLE widget_config (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    content TEXT NOT NULL,
                    source TEXT NOT NULL DEFAULT '',
                    size_type TEXT NOT NULL DEFAULT '4x2',
                    style_json TEXT,
                    auto_created INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            // 只保留文学、激励：诗歌目录由本次迁移补建
            old.execSQL("INSERT INTO categories (id, name, sort_order, created_at) VALUES (1, '文学', 1, $now)")
            old.execSQL("INSERT INTO categories (id, name, sort_order, created_at) VALUES (2, '激励', 3, $now)")
            old.execSQL(
                "INSERT INTO reminders (content, category_id, is_favorite, sort_order, source, created_at) " +
                    "VALUES ('弱小和无知不是生存的障碍，傲慢才是。', 1, 1, 0, '刘慈欣《三体》', $now)"
            )
            old.execSQL(
                "INSERT INTO reminders (content, category_id, is_favorite, sort_order, source, created_at) " +
                    "VALUES ('life is hard, always', 2, 0, 1, '', $now)"
            )
            // 用户自己提前录过加缪这句（且归在文学目录）：迁移必须跳过，保留用户原来的分类与出处
            old.execSQL(
                "INSERT INTO reminders (content, category_id, is_favorite, sort_order, source, created_at) " +
                    "VALUES (?, 1, 0, 2, ?, $now)",
                arrayOf(duplicated.content, "我自己的出处"),
            )
        }

        val upgraded = DbHelper.getInstance(context)
        val all = upgraded.getAllReminders()
        val categories = upgraded.getAllCategories()

        // 每条内置金句在库里恰好一份；用户已有的加缪那句未被覆盖
        BuiltInQuotes.quotes.forEach { quote ->
            assertEquals(quote.content, 1, all.count { it.content == quote.content })
        }
        val existing = all.single { it.content == duplicated.content }
        assertEquals("我自己的出处", existing.source)
        assertEquals(1L, existing.categoryId)

        // 缺的「诗歌」目录补建在排序末尾
        assertEquals(listOf("文学", "激励", "诗歌"), categories.sortedBy { it.sortOrder }.map { it.name })
        // 新写入的 5 条排在原先全部金句之前，顺序保持定义顺序
        val fresh = BuiltInQuotes.quotes.filter { it.content != duplicated.content }
        assertEquals(fresh.map { it.content }, all.take(fresh.size).map { it.content })
        assertEquals(List(fresh.size) { -fresh.size + it }, all.take(fresh.size).map { it.sortOrder })

        // 用户清空文库后重启，不能把内置金句再补回来（迁移只跑一次）
        upgraded.deleteReminders(all.map { it.id })
        upgraded.close()
        resetDbSingleton()
        val reopened = DbHelper.getInstance(context)
        assertTrue(reopened.getAllReminders().isEmpty())
    }

    /**
     * 种子数据：正文与出处分列、英文句用半角标点。
     *
     * 这两条都是 2026-12 审查里抓到的真实缺陷：
     * - 出处原来被写进 content，导致列表折行后与正文粘成一句、组件正文白占字数；
     * - 'life is hard，always' 里的全角逗号在英文句中间占一整个汉字宽。
     */
    @Test
    fun `种子金句正文与出处分列且英文句用半角标点`() {
        val all = db.getAllReminders()

        val threeBody = all.first { it.content.startsWith("弱小和无知不是生存的障碍") }
        assertEquals("弱小和无知不是生存的障碍，傲慢才是。", threeBody.content)
        assertEquals("刘慈欣《三体》", threeBody.source)

        val english = all.first { it.content.contains("life is hard") }
        assertEquals("life is hard, always", english.content)
        assertEquals("", english.source)
        // 英文句里不允许出现全角标点（全角逗号 U+FF0C / 句号 U+3002）
        assertFalse(
            "英文种子句里出现了全角标点：" + english.content,
            english.content.any { it == '\uFF0C' || it == '\u3002' },
        )
    }

    @Test
    fun `写入时出处被拆成独立列`() {
        val categoryId = db.getAllCategories().first().id
        val id = db.insertReminder("生活不止眼前的苟且。 —— 高晓松《生活不止眼前的苟且》", categoryId)
        val saved = db.getReminderById(id)!!
        assertEquals("生活不止眼前的苟且。", saved.content)
        assertEquals("高晓松《生活不止眼前的苟且》", saved.source)
    }

    @Test
    fun `句子中间的破折号不会被拆成出处`() {
        val categoryId = db.getAllCategories().first().id
        val id = db.insertReminder("我想——不，我不想了", categoryId)
        val saved = db.getReminderById(id)!!
        assertEquals("我想——不，我不想了", saved.content)
        assertEquals("", saved.source)
    }

    @Test
    fun `正文里的普通双破折号句子写入时也不被拆成出处`() {
        val categoryId = db.getAllCategories().first().id
        val id = db.insertReminder("生活——就是一场旅行", categoryId)
        val saved = db.getReminderById(id)!!
        assertEquals("生活——就是一场旅行", saved.content)
        assertEquals("", saved.source)
    }

    @Test
    fun `分类与金句可以正常读写`() {
        val catId = db.insertCategory("测试分类")
        assertTrue(catId > 0)
        assertTrue(db.getAllCategories().any { it.id == catId && it.name == "测试分类" })

        val rid = db.insertReminder("测试金句", catId)
        assertTrue(rid > 0)
        val loaded = db.getReminderById(rid)
        assertNotNull(loaded)
        assertEquals("测试金句", loaded!!.content)
        assertEquals(catId, loaded.categoryId)
    }

    @Test
    fun `批量导入复用分类 跳过已有与文件内重复项`() {
        val literature = db.getAllCategories().first { it.name == "文学" }
        db.insertReminder("已经在文库里的句子", literature.id)

        val items = listOf(
            ReminderImportItem("已经在文库里的句子", "", "文学"),
            ReminderImportItem("新导入的句子甲", "作者甲", "文学"),
            ReminderImportItem("新导入的句子甲", "作者甲", "历史"),
            ReminderImportItem("新导入的句子乙", "", "历史"),
        )

        val first = db.importQuotes(items)

        assertEquals(2, first.inserted)
        assertEquals(1, first.categories)
        assertEquals(2, first.duplicates)
        val history = db.getAllCategories().filter { it.name == "历史" }
        assertEquals(1, history.size)
        val imported = db.getAllReminders().filter { it.content.startsWith("新导入的句子") }
        assertEquals(listOf("新导入的句子甲", "新导入的句子乙"), imported.map { it.content })
        assertEquals(listOf("作者甲", ""), imported.map { it.source })
        assertEquals(history.single().id, db.getAllReminders().first { it.content == "新导入的句子乙" }.categoryId)

        val second = db.importQuotes(items.take(1) + items.drop(1).take(1))
        assertEquals(0, second.inserted)
        assertEquals(0, second.categories)
        assertEquals(2, second.duplicates)
    }

    @Test
    fun `删除分类会级联删除该分类下的金句`() {
        val catId = db.insertCategory("待删分类")
        val keepCatId = db.insertCategory("保留分类")
        val victim1 = db.insertReminder("会被级联删除 A", catId)
        val victim2 = db.insertReminder("会被级联删除 B", catId)
        val survivor = db.insertReminder("必须留下", keepCatId)

        db.deleteCategory(catId)

        assertTrue(db.getAllReminders().none { it.categoryId == catId })
        // 关键断言：走「全部」列表也不能再看到它们，否则会变成 UI 上的幽灵金句
        val all = db.getAllReminders().map { it.id }
        assertFalse(all.contains(victim1))
        assertFalse(all.contains(victim2))
        assertTrue(all.contains(survivor))
    }

    @Test
    fun `widget_config 的 size_type 默认值是 4x2`() {
        // 不走实体默认值，直接裸插一行验证表结构默认值本身
        val values = ContentValues().apply {
            put("name", "schema-default")
            put("content", "内容")
            put("style_json", "{}")
        }
        val id = db.writableDatabase.insert("widget_config", null, values)
        assertTrue(id > 0)
        assertEquals("4x2", db.getWidgetConfigById(id)!!.sizeType)
    }

    @Test
    fun `widget_config 实体默认尺寸是 4x2`() {
        assertEquals("4x2", WidgetConfig(name = "n", content = "c", styleJson = "{}").sizeType)
    }

    @Test
    fun `旧数据迁移只执行一次`() {
        // 模拟升级用户：装机带着老版本的数据（老 app_settings 存在过键）
        markLegacyInstall()
        val catId = db.getAllCategories().first().id
        db.insertReminder("待迁移的唯一金句", catId)
        assertFalse(db.getAllWidgetConfigs().any { it.content == "待迁移的唯一金句" })

        db.migrateLegacyDataIfNeeded()
        val migrated = db.getAllWidgetConfigs()
        assertTrue(migrated.any { it.content == "待迁移的唯一金句" })

        // 用户清空全部配置后，迁移不应把金句再"恢复"成配置
        migrated.forEach { db.deleteWidgetConfig(it.id) }
        db.migrateLegacyDataIfNeeded()
        assertFalse(db.getAllWidgetConfigs().any { it.content == "待迁移的唯一金句" })
    }

    @Test
    fun `全新安装不导入种子金句，只放默认卡片与英文示例卡`() {
        // 全新安装没有老 app_settings 数据：库里的 3 条种子不应该被包装成「导入卡片」
        markLegacyInstall(legacy = false)
        db.migrateLegacyDataIfNeeded()

        val configs = db.getAllWidgetConfigs()
        assertEquals(2, configs.size)
        assertFalse(configs.any { it.name.startsWith("导入卡片") })

        val first = configs.first { it.name == "默认卡片1" }
        assertFalse(first.autoCreated)
        // 全新安装的第一张卡片就是「纯色圆角」：不能落成构造函数默认的 #F5F5F5 无描边样式
        assertEquals(WidgetStyle.DEFAULT, WidgetStyle.fromJsonString(first.styleJson))

        // 第二张是英文示例卡：用来试玩纯拉丁字体，所以默认就挂着 EB Garamond
        val sample = configs.first { it.name == "英文金句示例" }
        assertFalse(sample.autoCreated)
        assertTrue(sample.content.any { it in 'A'..'z' })
        assertEquals(WidgetFont.EB_GARAMOND, WidgetStyle.fromJsonString(sample.styleJson).font)
    }

    @Test
    fun `迁移在并发调用下只导入一份`() {
        // 现场并发：两个线程同时进 migrate（主界面启动 + 组件刷新都走这两个入口）
        markLegacyInstall()
        val catId = db.getAllCategories().first().id
        db.insertReminder("并发迁移的金句", catId)

        val barrier = java.util.concurrent.CyclicBarrier(2)
        val executors = List(2) { java.util.concurrent.Executors.newSingleThreadExecutor() }
        try {
            // 必须先提交两个任务再收结果：先 get() 后 submit() 会让第一个线程
            // 永远卡在屏障上等一个还没启动的伙伴，整个测试进程会静默挂死
            val futures = executors.map { exec ->
                exec.submit {
                    barrier.await()
                    db.migrateLegacyDataIfNeeded()
                    barrier.await()
                }
            }
            futures.forEach { it.get(30, java.util.concurrent.TimeUnit.SECONDS) }
        } finally {
            // 单线程池线程是非守护线程，不 shutdown 会让 Gradle test worker 的 JVM 永远退不出去
            executors.forEach { it.shutdownNow() }
        }
        val contents = db.getAllWidgetConfigs().filter { it.content == "并发迁移的金句" }
        assertEquals("并发进入迁移不得重复导入", 1, contents.size)
    }

    /** 给本测试进程制造「升级安装」或「全新安装」的现场（见 AppPrefs.isLegacyInstall） */
    private fun markLegacyInstall(legacy: Boolean = true) {
        val app = RuntimeEnvironment.getApplication()
        if (legacy) {
            app.getSharedPreferences("app_settings", Context.MODE_PRIVATE)
                .edit()
                .putBoolean("privacy_accepted", true)
                .apply()
        }
        // AppPrefs 的拆分迁移发生在第一次读取时，确保此刻还没被任何人触碰过
        assertFalse(
            app.getSharedPreferences("consent_prefs", Context.MODE_PRIVATE)
                .getBoolean("legacy_split_done", false)
        )
    }

    @Test
    fun `删除配置行后不再出现在列表里`() {
        val id = db.insertWidgetConfig(WidgetConfig(name = "微件 1", content = "x", styleJson = "{}"))
        assertTrue(db.getAllWidgetConfigs().any { it.id == id })

        db.deleteWidgetConfig(id)

        assertFalse(db.getAllWidgetConfigs().any { it.id == id })
    }

    @Test
    fun `配置内容允许为空——无文字纯风格组件也能落库`() {
        // 用户可以只挑风格/背景图、不放文字（纯装饰组件）。
        // 旧版 require(content.isNotBlank) 会让清空文字后的保存/同步一直报「保存失败」。
        val id = db.insertWidgetConfig(WidgetConfig(name = "纯风格", content = "", styleJson = "{}"))
        assertTrue(id > 0)
        val loaded = db.getAllWidgetConfigs().first { it.id == id }
        assertEquals("", loaded.content)

        // 清空已有一行内容同样合法（编辑期把文字删光再保存）
        val filled = db.insertWidgetConfig(WidgetConfig(name = "先有字", content = "金句", styleJson = "{}"))
        db.updateWidgetConfig(WidgetConfig(id = filled, name = "先有字", content = "", styleJson = "{}"))
        assertEquals("", db.getAllWidgetConfigs().first { it.id == filled }.content)
    }

    @Test
    fun `v9升级会清掉种子卡片正文里的出处`() {
        // 复刻升级现场：v9 库 + 一张按旧种子建出来的默认卡片（正文尾部带四连破折号）。
        // 组件正文只该排引文本身，出处是列表里的注脚——这里的替换是**精确匹配**，
        // 用户自己写的正文（哪怕也带破折号）不在替换范围内。
        resetDbSingleton()
        val dbPath = context.getDatabasePath("reminders.db")
        dbPath.parentFile?.mkdirs()
        val now = 1_700_000_000_000L
        SQLiteDatabase.openOrCreateDatabase(dbPath, null).use { old ->
            old.version = 9
            old.execSQL("""
                CREATE TABLE categories (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    sort_order INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL
                )
            """.trimIndent())
            old.execSQL("""
                CREATE TABLE reminders (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    content TEXT NOT NULL,
                    category_id INTEGER NOT NULL,
                    is_favorite INTEGER NOT NULL DEFAULT 0,
                    style_json TEXT,
                    sort_order INTEGER NOT NULL DEFAULT 0,
                    source TEXT NOT NULL DEFAULT '',
                    created_at INTEGER NOT NULL,
                    FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE CASCADE
                )
            """.trimIndent())
            old.execSQL("""
                CREATE TABLE widget_config (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    content TEXT NOT NULL,
                    size_type TEXT NOT NULL DEFAULT '4x2',
                    style_json TEXT,
                    auto_created INTEGER NOT NULL DEFAULT 0
                )
            """.trimIndent())
            old.execSQL("INSERT INTO categories (id, name, sort_order, created_at) VALUES (1, '文学', 1, $now)")
            old.execSQL(
                "INSERT INTO widget_config (name, content, size_type, style_json) VALUES " +
                    "('默认卡片1', '弱小和无知不是生存的障碍，傲慢才是。————刘慈欣《三体》', '4x2', '{}')"
            )
            old.execSQL(
                "INSERT INTO widget_config (name, content, size_type, style_json) VALUES " +
                    "('我自己的卡片', '我想——不，我不想了', '4x2', '{}')"
            )
        }

        val upgraded = DbHelper.getInstance(context)
        val configs = upgraded.getAllWidgetConfigs().associateBy { it.name }
        assertEquals("弱小和无知不是生存的障碍，傲慢才是。", configs.getValue("默认卡片1").content)
        // 用户自己的破折号正文必须原样保留（迁移只精确匹配种子字符串）
        assertEquals("我想——不，我不想了", configs.getValue("我自己的卡片").content)
    }

    @Test
    fun `v7升级后同毫秒金句顺序不变`() {
        // 复刻升级用户现场：v7 库、三条同毫秒种子（onCreate 就是同一毫秒插入的）。
        // 旧查询 `ORDER BY created_at DESC` 走索引倒序扫描，并列键按 rowid 降序出
        // （life → 断章 → 三体）；回填名次必须复刻它，升级后首屏才不会翻转。
        resetDbSingleton()
        val dbPath = context.getDatabasePath("reminders.db")
        dbPath.parentFile?.mkdirs()
        val now = 1_700_000_000_000L
        SQLiteDatabase.openOrCreateDatabase(dbPath, null).use { old ->
            old.version = 7
            old.execSQL("""
                CREATE TABLE categories (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    sort_order INTEGER NOT NULL DEFAULT 0,
                    created_at INTEGER NOT NULL
                )
            """.trimIndent())
            old.execSQL("""
                CREATE TABLE reminders (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    content TEXT NOT NULL,
                    category_id INTEGER NOT NULL,
                    is_favorite INTEGER NOT NULL DEFAULT 0,
                    style_json TEXT,
                    created_at INTEGER NOT NULL,
                    FOREIGN KEY (category_id) REFERENCES categories(id) ON DELETE CASCADE
                )
            """.trimIndent())
            old.execSQL("INSERT INTO categories (id, name, sort_order, created_at) VALUES (1, '文学', 1, $now)")
            old.execSQL("INSERT INTO categories (id, name, sort_order, created_at) VALUES (2, '诗歌', 2, $now)")
            old.execSQL("INSERT INTO categories (id, name, sort_order, created_at) VALUES (3, '激励', 3, $now)")
            old.execSQL("INSERT INTO reminders (content, category_id, is_favorite, created_at) VALUES ('三体', 1, 1, $now)")
            old.execSQL("INSERT INTO reminders (content, category_id, is_favorite, created_at) VALUES ('断章', 2, 0, $now)")
            old.execSQL("INSERT INTO reminders (content, category_id, is_favorite, created_at) VALUES ('life', 3, 0, $now)")
        }

        val upgraded = DbHelper.getInstance(context)
        val all = upgraded.getAllReminders()
        // v12 起升级会补写内置金句并排在最顶
        assertEquals(BuiltInQuotes.quotes.map { it.content }, all.take(BuiltInQuotes.quotes.size).map { it.content })
        // 老三条种子的相对顺序与序号不变（life → 断章 → 三体），后续拖拽排序可无缝衔接
        val legacy = all.filter { it.content in setOf("life", "断章", "三体") }
        assertEquals(listOf("life", "断章", "三体"), legacy.map { it.content })
        assertEquals(listOf(0, 1, 2), legacy.map { it.sortOrder })
    }

    @Test
    fun `批量归类保留顺序序号并整批换目录`() {
        val all = db.getAllReminders()
        assertTrue(all.size >= 2)
        val target = db.getAllCategories().first { it.id != all.first().categoryId }
        val moving = all.take(2)

        db.moveRemindersToCategory(moving.map { it.id }, target.id)

        val after = db.getAllReminders()
        moving.forEach { moved ->
            val row = after.single { it.id == moved.id }
            assertEquals("应换到目标目录", target.id, row.categoryId)
            assertEquals("排序序号不应被改动", moved.sortOrder, row.sortOrder)
        }
    }

    @Test
    fun `批量删除一个事务内删完`() {
        val all = db.getAllReminders()
        assertTrue(all.size >= 3)
        val removing = all.take(2).map { it.id }

        db.deleteReminders(removing)

        val left = db.getAllReminders().map { it.id }
        assertEquals(all.size - 2, left.size)
        assertTrue("被删的都不该还在", left.none { it in removing })
    }

    @Test
    fun `空集合不执行任何写入`() {
        val before = db.getAllReminders().map { it.id }
        db.deleteReminders(emptyList())
        db.moveRemindersToCategory(emptyList(), db.getAllCategories().first().id)
        assertEquals(before, db.getAllReminders().map { it.id })
    }

    @Test
    fun `拖拽排序落库后按新顺序读出`() {
        val all = db.getAllReminders().map { it.id }
        assertTrue(all.size >= 2)
        val reversed = all.asReversed()

        db.updateReminderSortOrders(reversed)

        assertEquals(reversed, db.getAllReminders().map { it.id })
        // 序号重排后从 0 连续编号
        assertEquals(List(reversed.size) { it }, db.getAllReminders().map { it.sortOrder })
    }

    /** DbHelper 是静态单例，Robolectric 每个测试方法换一个 Application，必须重置才能拿到干净库 */
    private fun resetDbSingleton() {
        runCatching {
            // Kotlin 把 companion 里的 @Volatile 属性提升为外层类的静态字段
            val field = Class.forName("com.juge.app.data.DbHelper")
                .getDeclaredField("instance")
                .apply { isAccessible = true }
            field.set(null, null)
        }
    }

    @Test
    fun `微件配置的出处独立存取`() {
        val id = db.insertWidgetConfig(
            WidgetConfig(name = "出处测试", content = "正文一句", source = "刘慈欣《三体》", styleJson = "")
        )
        assertEquals("刘慈欣《三体》", db.getWidgetConfigById(id)?.source)

        db.updateWidgetConfig(
            db.getWidgetConfigById(id)!!.copy(content = "改过的正文", source = "卞之琳《断章》")
        )
        val updated = db.getWidgetConfigById(id)!!
        assertEquals("改过的正文", updated.content)
        assertEquals("卞之琳《断章》", updated.source)
    }

    @Test
    fun `绑定金句到组件时出处一起带过去`() {
        val categoryId = db.getAllCategories().first().id
        val reminderId = db.insertReminder("正文一句。——苏轼", categoryId)
        val reminder = db.getReminderById(reminderId)!!
        assertEquals("苏轼", reminder.source)

        val id = db.insertWidgetConfig(
            WidgetConfig(name = "绑定测试", content = reminder.content, source = reminder.source, styleJson = "")
        )
        val config = db.getWidgetConfigById(id)!!
        assertEquals("正文一句。", config.content)
        assertEquals("苏轼", config.source)
    }

    @Test
    fun `v11迁移只拆分高置信度署名 不把正常句子永久改写`() {
        resetDbSingleton()
        val dbPath = context.getDatabasePath("reminders.db")
        dbPath.parentFile?.mkdirs()
        SQLiteDatabase.openOrCreateDatabase(dbPath, null).use { old ->
            old.version = 10
            old.execSQL(
                """
                CREATE TABLE widget_config (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    content TEXT NOT NULL,
                    size_type TEXT NOT NULL DEFAULT '4x2',
                    style_json TEXT,
                    auto_created INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent()
            )
            fun insert(name: String, content: String) {
                old.execSQL(
                    "INSERT INTO widget_config (name, content, size_type, style_json) VALUES (?, ?, '4x2', '{}')",
                    arrayOf(name, content),
                )
            }
            insert("双破折号正文", "生活——就是一场旅行")
            insert("句号后正文", "生活。——就是一场旅行")
            insert("空格单破折号", "正文 — 作者")
            insert("双连字符", "正文 -- 作者")
            insert("书名式", "正文。——刘慈欣《三体》")
            insert("单连字符", "正文 - 作者")
        }

        val upgraded = DbHelper.getInstance(context)
        val configs = upgraded.getAllWidgetConfigs().associateBy { it.name }

        assertEquals("生活——就是一场旅行", configs.getValue("双破折号正文").content)
        assertEquals("", configs.getValue("双破折号正文").source)
        assertEquals("生活。——就是一场旅行", configs.getValue("句号后正文").content)
        assertEquals("", configs.getValue("句号后正文").source)
        assertEquals("正文", configs.getValue("空格单破折号").content)
        assertEquals("作者", configs.getValue("空格单破折号").source)
        assertEquals("正文", configs.getValue("双连字符").content)
        assertEquals("作者", configs.getValue("双连字符").source)
        assertEquals("正文。", configs.getValue("书名式").content)
        assertEquals("刘慈欣《三体》", configs.getValue("书名式").source)
        assertEquals("正文 - 作者", configs.getValue("单连字符").content)
        assertEquals("", configs.getValue("单连字符").source)
    }

    @Test
    fun `批量导入跳过超长正文与出处并计数`() {
        val category = db.getAllCategories().first().name
        val stats = db.importQuotes(
            listOf(
                ReminderImportItem(content = "长".repeat(501), categoryName = category),
                ReminderImportItem(
                    content = "正常正文",
                    source = "作".repeat(121),
                    categoryName = category,
                ),
                ReminderImportItem(content = "可以导入的正文", source = "作者", categoryName = category),
            )
        )

        assertEquals(1, stats.inserted)
        assertEquals(2, stats.invalid)
        val imported = db.getAllReminders().filter { it.content == "可以导入的正文" }
        assertEquals(1, imported.size)
        assertEquals("作者", imported.single().source)
        assertTrue(db.getAllReminders().none { it.content == "正常正文" })
    }
}
