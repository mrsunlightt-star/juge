package com.juge.app.data

import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import java.util.Locale
import timber.log.Timber

// 分类数据结构
data class Category(
    val id: Long = 0,
    val name: String,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis()
)

// 提醒内容数据结构
data class Reminder(
    val id: Long = 0,
    val content: String,
    val categoryId: Long,
    val isFavorite: Boolean = false,
    val styleJson: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    /** 手动排序序号（小者在顶）；v8 引入，此前金句只有 created_at 倒序 */
    val sortOrder: Int = 0,
    /**
     * 出处（作者 + 书名），v9 引入。
     *
     * 历史数据把出处直接写在 [content] 后面（「正文 —— 作者《书名》」），
     * 于是列表折行、组件正文、导出全都被出处搅在一起。现在独立成列：
     * 列表里出处单独一行展示，组件只排 [content]，导出按引用结构输出。
     */
    val source: String = ""
)

class DbHelper private constructor(context: Context) : SQLiteOpenHelper(context, DATABASE_NAME, null, DATABASE_VERSION) {

    private val appContext: Context = context.applicationContext

    override fun onCreate(db: SQLiteDatabase) {
        // 创建分类表
        db.execSQL("""
            CREATE TABLE categories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())

        // 创建提醒表
        db.execSQL("""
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

        // 创建微件配置表
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS widget_config (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                content TEXT NOT NULL,
                source TEXT NOT NULL DEFAULT '',
                size_type TEXT NOT NULL DEFAULT '4x2',
                style_json TEXT,
                auto_created INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())

        createIndexes(db)

        // 插入初始默认分类
        val now = System.currentTimeMillis()
        db.execSQL("INSERT INTO categories (name, sort_order, created_at) VALUES ('文学', 1, $now)")
        db.execSQL("INSERT INTO categories (name, sort_order, created_at) VALUES ('诗歌', 2, $now)")
        db.execSQL("INSERT INTO categories (name, sort_order, created_at) VALUES ('激励', 3, $now)")

        // 插入初始默认提醒。三条种子是同一毫秒插入的：旧查询按 created_at 索引倒序扫描，
        // 并列时 rowid 降序出（后插入的在顶），sort_order 按这个真实顺序给定
        // 正文与出处分列存：列表里出处独立成行，组件只排正文（v9 起）
        db.execSQL("INSERT INTO reminders (content, source, category_id, is_favorite, sort_order, created_at) VALUES ('弱小和无知不是生存的障碍，傲慢才是。', '刘慈欣《三体》', 1, 1, 2, $now)")
        db.execSQL("INSERT INTO reminders (content, source, category_id, is_favorite, sort_order, created_at) VALUES ('\"你站在桥上看风景，看风景人在楼上看你。明月装饰了你的窗子，你装饰了别人的梦。\"', '卞之琳《断章》', 2, 0, 1, $now)")
        // 英文句用半角逗号：全角逗号占一整个汉字宽，会在英文中间凭空多出半字空隙
        db.execSQL("INSERT INTO reminders (content, source, category_id, is_favorite, sort_order, created_at) VALUES ('life is hard, always', '', 3, 0, 0, $now)")

        // v12 起的内置金句与三条老种子一起进库，排在最顶
        seedBuiltInQuotes(db)
    }

    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        Timber.i("onUpgrade: oldVersion=%d, newVersion=%d", oldVersion, newVersion)

        // 版本 5：新增 widget_config 表
        if (oldVersion < 5) {
            Timber.i("Migrating to version 5: creating widget_config table")
            db.execSQL("""
                CREATE TABLE IF NOT EXISTS widget_config (
                    id INTEGER PRIMARY KEY AUTOINCREMENT,
                    name TEXT NOT NULL,
                    content TEXT NOT NULL,
                    size_type TEXT NOT NULL DEFAULT '4x2',
                    style_json TEXT
                )
            """.trimIndent())
        }

        // 版本 6：为按分类查询、按 ID 查询补建索引
        if (oldVersion < 6) {
            Timber.i("Migrating to version 6: creating indexes")
            createIndexes(db)
        }

        // 版本 7：widget_config 增加 auto_created 列，显式区分「Provider 自动建」与「用户建」的行，
        // 存量行按旧的名称前缀推断回填（用户起了同前缀名字的存量行会被记成自动行，属历史数据的
        // 已发生状态，往前只有走名称推断这一条路可走；新建行二不再靠前缀）
        if (oldVersion < 7) {
            Timber.i("Migrating to version 7: adding widget_config.auto_created")
            addWidgetConfigAutoCreatedColumn(db)
        }

        // 版本 8：reminders 增加 sort_order 列，支持长按拖拽手动排序。
        // 存量行按旧的显示顺序（created_at 倒序、同毫秒按插入先后）回填序号，
        // 升级后看到的顺序与升级前完全一致；新录入的金句取 MIN(sort_order)-1，保持「新句在顶」。
        if (oldVersion < 8) {
            Timber.i("Migrating to version 8: adding reminders.sort_order")
            addReminderSortOrderColumn(db)
        }

        // 版本 9：reminders 增加 source 列，把「正文 —— 作者《书名》」拆成两列。
        // 顺带修掉历史种子里的全角逗号（只改那一条确定的字符串，不碰用户自己的内容）。
        if (oldVersion < 9) {
            Timber.i("Migrating to version 9: adding reminders.source")
            addReminderSourceColumn(db)
        }

        // 版本 10：清掉种子卡片正文里内嵌的出处。
        // 默认卡片是「全新安装时按种子金句建的」，正文里带着「————刘慈欣《三体》」；
        // 组件正文只该排引文本身（设计规范：不在组件里画作者签名）。
        if (oldVersion < 10) {
            Timber.i("Migrating to version 10: cleaning seeded widget content")
            cleanSeededWidgetConfigContent(db)
        }

        // 版本 11：widget_config 增加 source 列，出处与正文分开存，
        // 并渲染在卡片底部一行小字；存量行把正文尾部的署名拆出来回填。
        if (oldVersion < 11) {
            Timber.i("Migrating to version 11: adding widget_config.source")
            addWidgetConfigSourceColumn(db)
        }

        // 版本 12：补写内置金句（[BuiltInQuotes]），老用户升级后也能在文库看到。
        // 只在本次版本升级里执行一次：用户之后删掉的句子不会被复活。
        if (oldVersion < 12) {
            Timber.i("Migrating to version 12: seeding built-in quotes")
            seedBuiltInQuotes(db)
        }
    }

    /**
     * 把 [BuiltInQuotes] 里的句子写入文库（v12）。
     *
     * 建库（全新安装）与 v11 及更早版本升级共用这一条路径：
     * - 正文已存在的跳过（用户提前自己录过同一句，不重复插）；
     * - 分类按名称（忽略大小写与首尾空白）复用，缺目录才补建；
     * - 整批在一个事务里，中途失败不会留下半截金句或空分类；
     * - 排序沿用「新句在顶」：取当前 MIN(sort_order)，按 [BuiltInQuotes.quotes]
     *   的顺序排在它前面，第一条显示在最顶。
     *
     * 版本迁移只跑一次，所以用户之后删掉内置句不会被重新补回来。
     */
    private fun seedBuiltInQuotes(db: SQLiteDatabase) {
        // 极老结构或测试用的残缺库可能缺表：缺表时无事可做，不能把升级流程炸掉
        if (!tableExists(db, "categories") || !tableExists(db, "reminders")) return
        val quotes = BuiltInQuotes.quotes
        if (quotes.isEmpty()) return
        db.beginTransaction()
        try {
            val categoryIds = mutableMapOf<String, Long>()
            var maxCategoryOrder = 0
            db.rawQuery(
                "SELECT id, name, sort_order FROM categories ORDER BY sort_order ASC, created_at DESC",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val key = categoryKey(cursor.stringOr("name", ""))
                    if (key !in categoryIds) categoryIds[key] = cursor.longOr("id", 0L)
                    maxCategoryOrder = maxOf(maxCategoryOrder, cursor.intOr("sort_order", 0))
                }
            }

            val existingContents = mutableSetOf<String>()
            db.rawQuery("SELECT content FROM reminders", null).use { cursor ->
                while (cursor.moveToNext()) {
                    existingContents += cursor.stringOr("content", "").trim()
                }
            }

            val fresh = quotes
                .distinctBy { it.content.trim() }
                .filter { it.content.trim() !in existingContents }
            if (fresh.isEmpty()) {
                db.setTransactionSuccessful()
                return
            }

            val now = System.currentTimeMillis()
            fresh.forEach { quote ->
                val key = categoryKey(quote.category)
                if (key !in categoryIds) {
                    maxCategoryOrder++
                    val values = ContentValues().apply {
                        put("name", quote.category)
                        put("sort_order", maxCategoryOrder)
                        put("created_at", now)
                    }
                    categoryIds[key] = db.insertOrThrow("categories", null, values)
                }
            }

            var minOrder = 0
            db.rawQuery("SELECT MIN(sort_order) FROM reminders", null).use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    minOrder = cursor.getInt(0)
                }
            }
            fresh.forEachIndexed { index, quote ->
                val values = ContentValues().apply {
                    put("content", quote.content)
                    put("source", quote.source)
                    put("category_id", categoryIds.getValue(categoryKey(quote.category)))
                    put("is_favorite", 0)
                    put("style_json", null as String?)
                    put("sort_order", minOrder - fresh.size + index)
                    put("created_at", now)
                }
                db.insertOrThrow("reminders", null, values)
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 只改**那一条确定的种子字符串**，不动用户自己写的正文。
     *
     * 老的默认卡片是 `content = "…傲慢才是。————刘慈欣《三体》"` 建出来的；
     * 组件的正文区只有一两行，出处白占字数、还把作者和引文挤成一句。
     * 这里做精确匹配替换——用户在编辑框里自己写的内容（哪怕也带破折号）不在此列。
     */
    private fun cleanSeededWidgetConfigContent(db: SQLiteDatabase) {
        if (!tableExists(db, "widget_config")) return
        db.execSQL(
            "UPDATE widget_config SET content = ? WHERE content = ?",
            arrayOf(
                "弱小和无知不是生存的障碍，傲慢才是。",
                "弱小和无知不是生存的障碍，傲慢才是。————刘慈欣《三体》",
            ),
        )
    }

    override fun onDowngrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) {
        // 降级安装（旧版 APK 覆盖新版）时，SQLiteOpenHelper 默认实现会抛 SQLiteException 导致崩溃；
        // 这里按当前代码所需结构幂等补建缺失的表与索引，已有数据全部保留。
        Timber.w("onDowngrade: oldVersion=%d, newVersion=%d, keeping data and ensuring tables exist", oldVersion, newVersion)
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS categories (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                sort_order INTEGER NOT NULL DEFAULT 0,
                created_at INTEGER NOT NULL
            )
        """.trimIndent())
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS reminders (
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
        db.execSQL("""
            CREATE TABLE IF NOT EXISTS widget_config (
                id INTEGER PRIMARY KEY AUTOINCREMENT,
                name TEXT NOT NULL,
                content TEXT NOT NULL,
                source TEXT NOT NULL DEFAULT '',
                size_type TEXT NOT NULL DEFAULT '4x2',
                style_json TEXT,
                auto_created INTEGER NOT NULL DEFAULT 0
            )
        """.trimIndent())
        addWidgetConfigAutoCreatedColumn(db)
        addWidgetConfigSourceColumn(db)
        createIndexes(db)
    }

    /**
     * 幂等补上 widget_config.source 列（v11），并把正文尾部的署名拆出来回填。
     *
     * 回填用 [QuoteAttribution.splitForMigration]：只拆分高置信度署名（空白分隔的
     * `正文 —— 作者`、句末标点后的书名式出处、独立出处行），绝不把
     * `生活——就是一场旅行` 这类正常句子永久改写。已有 source 的行不覆盖，
     * 用户单独填过的出处优先。
     */
    private fun addWidgetConfigSourceColumn(db: SQLiteDatabase) {
        // 表还没建（极老结构）时无事可做：v5 的建表路径会把 source 一并建出来
        if (!tableExists(db, "widget_config")) return
        val hasColumn = runCatching {
            db.rawQuery("PRAGMA table_info(widget_config)", null).use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow("name")
                var found = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == "source") found = true
                }
                found
            }
        }.getOrDefault(false)
        if (!hasColumn) {
            db.execSQL("ALTER TABLE widget_config ADD COLUMN source TEXT NOT NULL DEFAULT ''")
        }
        // 回填：正文里还内嵌着署名的存量行拆成两列。
        // 不在 SQL 里按字符集预筛（会漏单破折号，也会把正常破折号句子筛进来）：
        // widget_config 行数很少，直接读所有 source 为空的行，用统一的高置信度规则判断。
        val pending = mutableListOf<Triple<Long, String, String>>()
        db.rawQuery(
            "SELECT id, content FROM widget_config " +
                "WHERE source IS NULL OR source = ''",
            null,
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val contentIdx = cursor.getColumnIndexOrThrow("content")
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val content = cursor.getString(contentIdx) ?: continue
                val (body, source) = QuoteAttribution.splitForMigration(content)
                if (source.isNotBlank() && body != content) pending += Triple(id, body, source)
            }
        }
        pending.forEach { (id, body, source) ->
            db.execSQL(
                "UPDATE widget_config SET content = ?, source = ? WHERE id = ?",
                arrayOf(body, source, id),
            )
        }
        // v10 已经把默认卡片正文里的「————刘慈欣《三体》」清掉，这里补齐它的出处；
        // 只认那一条确定的种子正文，不动用户自己写的内容。
        db.execSQL(
            "UPDATE widget_config SET source = ? " +
                "WHERE content = ? AND (source IS NULL OR source = '')",
            arrayOf(
                "刘慈欣《三体》",
                "弱小和无知不是生存的障碍，傲慢才是。",
            ),
        )
    }

    /**
     * 幂等补上 widget_config.auto_created 列（兼容旧库直接建表的 onDowngrade 路径），
     * 存量行按旧版规则（名称前缀「微件 」）回填。
     */
    private fun addWidgetConfigAutoCreatedColumn(db: SQLiteDatabase) {
        val hasColumn = runCatching {
            db.rawQuery("PRAGMA table_info(widget_config)", null).use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow("name")
                var found = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == "auto_created") found = true
                }
                found
            }
        }.getOrDefault(false)
        if (hasColumn) return
        db.execSQL("ALTER TABLE widget_config ADD COLUMN auto_created INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE widget_config SET auto_created = 1 WHERE name LIKE '微件 %'")
    }

    /**
     * 幂等补上 reminders.sort_order 列，并把存量行按旧显示顺序（created_at 倒序、
     * 同毫秒按插入先后，即旧行为 `ORDER BY created_at DESC` 的稳定次序）回填 0..n-1。
     * 回填后顺序与升级前逐条一致；已存在的列（onDowngrade 建表路径）不重复回填。
     */
    private fun addReminderSortOrderColumn(db: SQLiteDatabase) {
        val hasColumn = runCatching {
            db.rawQuery("PRAGMA table_info(reminders)", null).use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow("name")
                var found = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == "sort_order") found = true
                }
                found
            }
        }.getOrDefault(false)
        if (hasColumn) return
        db.execSQL("ALTER TABLE reminders ADD COLUMN sort_order INTEGER NOT NULL DEFAULT 0")
        // 并列键按 rowid 降序回填：旧查询 `ORDER BY created_at DESC` 走 created_at 索引
        // 倒序扫描，同毫秒的行（onCreate 种子数据是同一毫秒插入的）实际按 rowid 降序出。
        // 名次必须复刻这个真实顺序，升级后首屏才不会翻转。
        db.execSQL(
            """
            UPDATE reminders SET sort_order = (
                SELECT COUNT(*) FROM reminders r2
                WHERE r2.created_at > reminders.created_at
                   OR (r2.created_at = reminders.created_at AND r2.rowid > reminders.rowid)
            )
            """.trimIndent()
        )
    }

    /**
     * 幂等补上 reminders.source 列，并把存量行里内嵌的出处拆出来回填。
     *
     * 拆分用 [QuoteAttribution.split]——判定刻意保守：只有「最后一个破折号之后
     * 不超过 32 字且不含句读标点」才认作出处，因此「我想——不，我不想了」
     * 这类句子中间的破折号不会被误切。拆完正文里就不再含出处，
     * 列表/组件/导出三处同时受益。
     */
    private fun addReminderSourceColumn(db: SQLiteDatabase) {
        val hasColumn = runCatching {
            db.rawQuery("PRAGMA table_info(reminders)", null).use { cursor ->
                val nameIdx = cursor.getColumnIndexOrThrow("name")
                var found = false
                while (cursor.moveToNext()) {
                    if (cursor.getString(nameIdx) == "source") found = true
                }
                found
            }
        }.getOrDefault(false)
        if (!hasColumn) {
            db.execSQL("ALTER TABLE reminders ADD COLUMN source TEXT NOT NULL DEFAULT ''")
        }
        // 历史种子里的英文句用了全角逗号：只替换这一条确定的字符串
        db.execSQL("UPDATE reminders SET content = 'life is hard, always' WHERE content = 'life is hard，always'")
        // 回填：把内嵌出处拆成两列（已有 source 的行不再动）
        val pending = mutableListOf<Pair<Long, Pair<String, String>>>()
        db.rawQuery(
            "SELECT id, content FROM reminders WHERE (source IS NULL OR source = '') AND content LIKE '%——%'",
            null,
        ).use { cursor ->
            val idIdx = cursor.getColumnIndexOrThrow("id")
            val contentIdx = cursor.getColumnIndexOrThrow("content")
            while (cursor.moveToNext()) {
                val id = cursor.getLong(idIdx)
                val content = cursor.getString(contentIdx) ?: continue
                val (body, source) = QuoteAttribution.split(content)
                if (source.isNotBlank()) pending.add(id to (body to source))
            }
        }
        pending.forEach { (id, pair) ->
            db.execSQL(
                "UPDATE reminders SET content = ?, source = ? WHERE id = ?",
                arrayOf(pair.first, pair.second, id),
            )
        }
    }

    private fun createIndexes(db: SQLiteDatabase) {
        // onOpen 里也会跑一遍（给从旧版本升上来的库补索引），而历史库里不一定每张表都在：
        // v7 及更早的库在测试与部分升级路径里可能没有 widget_config。索引缺失只是慢，
        // 建索引时撞上 "no such table" 却会让 getReadableDatabase 直接抛异常、整个 App 起不来。
        fun indexIfTableExists(sql: String, table: String) {
            if (!tableExists(db, table)) return
            db.execSQL(sql)
        }

        indexIfTableExists(
            "CREATE INDEX IF NOT EXISTS idx_reminders_category_id ON reminders(category_id)",
            "reminders",
        )
        indexIfTableExists(
            "CREATE INDEX IF NOT EXISTS idx_reminders_created_at ON reminders(created_at)",
            "reminders",
        )
        // 列表主查询是 `ORDER BY sort_order ASC, created_at DESC`，两个排序键都要进索引，
        // 否则行数上去以后每次进列表都是一次全表扫描 + 内存排序。
        indexIfTableExists(
            "CREATE INDEX IF NOT EXISTS idx_reminders_sort ON reminders(sort_order, created_at)",
            "reminders",
        )
        // widget_config 从来没有任何索引：Provider 每次绑定/清理都要 getAllWidgetConfigs()，
        // 组件数一多就是高频全表扫。auto_created 是 pruneOrphanAutoConfigs 的过滤条件。
        indexIfTableExists(
            "CREATE INDEX IF NOT EXISTS idx_widget_config_auto_created ON widget_config(auto_created)",
            "widget_config",
        )
        indexIfTableExists(
            "CREATE INDEX IF NOT EXISTS idx_categories_sort ON categories(sort_order)",
            "categories",
        )
    }

    private fun tableExists(db: SQLiteDatabase, table: String): Boolean =
        db.rawQuery(
            "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = ?",
            arrayOf(table)
        ).use { it.moveToFirst() }

    override fun onConfigure(db: SQLiteDatabase) {
        super.onConfigure(db)
        db.setForeignKeyConstraintsEnabled(true)
    }

    override fun onOpen(db: SQLiteDatabase) {
        super.onOpen(db)
        // WAL：写不挡读。组件渲染线程会在后台反复读 widget_config / reminders，
        // 主线程同时在写样式（persistStyle 的 400ms 防抖落库），默认的 rollback journal
        // 下两者互斥，后台读会卡住主线程的写。
        // 注意：必须在 onOpen 而不是 onConfigure 里开，且需要 API 16+（本工程 minSdk 24）。
        if (!db.isReadOnly && !db.enableWriteAheadLogging()) {
            Timber.w("DbHelper: enableWriteAheadLogging 未生效，回落到默认 journal 模式")
        }
        // 旧库升级上来时没有新索引（createIndexes 只在 onCreate / 版本迁移里跑过一次）
        createIndexes(db)
    }

    // --- 分类 CRUD ---

    fun insertCategory(name: String): Long {
        require(name.isNotBlank()) { "分类名称不能为空" }
        // 重名会让筛选条出现两颗一模一样的胶囊，分不清点哪个。
        // 大小写不敏感比较：中文不受影响，英文名不会出现「Poem / poem」两条。
        val clash = getAllCategories().any { it.name.equals(name, ignoreCase = true) }
        require(!clash) { "已存在同名分类" }
        require(name.length <= 100) { "分类名称过长，最多100个字符" }

        val db = writableDatabase
        // 「读 MAX(sort_order) → 插一行」必须在同一个事务里：
        // 否则两个并发插入会读到同一个 MAX，写出两行相同序号，
        // 之后 ORDER BY sort_order 的顺序就成了随机结果。
        db.beginTransaction()
        try {
            var maxOrder = 0
            db.rawQuery("SELECT MAX(sort_order) FROM categories", null).use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    maxOrder = cursor.getInt(0)
                }
            }

            val values = ContentValues().apply {
                put("name", name)
                put("sort_order", maxOrder + 1)
                put("created_at", System.currentTimeMillis())
            }
            val id = db.insert("categories", null, values)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun getAllCategories(): List<Category> {
        val list = mutableListOf<Category>()
        val db = readableDatabase
        db.rawQuery("SELECT * FROM categories ORDER BY sort_order ASC, created_at DESC", null).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(parseCategory(cursor))
            }
        }
        return list
    }

    // ── 容错取值：列不存在时返回默认值，而不是抛异常 ──
    //
    // getColumnIndexOrThrow 在缺列时抛 IllegalArgumentException。对「库结构不完美」
    // 这种场景，崩溃循环（且用户无法自救）比少显示一个字段严重得多。

    private fun Cursor.intOr(column: String, fallback: Int): Int {
        val i = getColumnIndex(column)
        return if (i < 0 || isNull(i)) fallback else getInt(i)
    }

    private fun Cursor.longOr(column: String, fallback: Long): Long {
        val i = getColumnIndex(column)
        return if (i < 0 || isNull(i)) fallback else getLong(i)
    }

    /** 读非空字符串列（缺列/NULL 时返回 fallback） */
    private fun Cursor.stringOr(column: String, fallback: String): String {
        val i = getColumnIndex(column)
        return if (i < 0 || isNull(i)) fallback else getString(i) ?: fallback
    }

    /** 读可空字符串列（如 style_json：NULL 是有意义的「未设置样式」） */
    private fun Cursor.nullableString(column: String): String? {
        val i = getColumnIndex(column)
        return if (i < 0 || isNull(i)) null else getString(i)
    }

    private fun parseCategory(cursor: Cursor): Category {
        return Category(
            id = cursor.longOr("id", 0L),
            name = cursor.stringOr("name", ""),
            sortOrder = cursor.intOr("sort_order", 0),
            createdAt = cursor.longOr("created_at", 0L)
        )
    }

    /**
     * 按给定顺序整表重写分类 sort_order（0..n-1）。长按拖拽排序的落库入口：
     * 事务内逐行更新，中途失败整批回滚，不会留下交错序号。
     */
    fun updateCategorySortOrders(orderedIds: List<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues()
            orderedIds.forEachIndexed { index, id ->
                values.clear()
                values.put("sort_order", index)
                db.update("categories", values, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Timber.e(e, "updateCategorySortOrders failed")
        } finally {
            db.endTransaction()
        }
    }

    fun deleteCategory(id: Long) {
        val db = writableDatabase
        db.delete("categories", "id = ?", arrayOf(id.toString()))
    }

    fun renameCategory(id: Long, newName: String) {
        require(newName.isNotBlank()) { "分类名称不能为空" }
        val clash = getAllCategories().any { it.id != id && it.name.equals(newName, ignoreCase = true) }
        require(!clash) { "已存在同名分类" }
        require(newName.length <= 100) { "分类名称过长，最多100个字符" }

        val db = writableDatabase
        val values = ContentValues().apply {
            put("name", newName)
        }
        db.update("categories", values, "id = ?", arrayOf(id.toString()))
    }

    // --- 提醒内容 CRUD ---

    fun insertReminder(content: String, categoryId: Long, isFavorite: Boolean = false, styleJson: String? = null): Long {
        require(content.isNotBlank()) { "提醒内容不能为空" }
        require(content.length <= 500) { "提醒内容过长，最多500个字符" }
        // 用户在同一个框里写「正文 —— 作者《书名》」，落库时拆正文档与出处两份：
        // 拆分规则见 QuoteAttribution（判定保守，句子中间的破折号不会被误切）
        val (body, source) = QuoteAttribution.split(content)

        val db = writableDatabase
        // 同 insertCategory：先读 MIN(sort_order) 再减一插入，两步必须在同一事务里才算对。
        db.beginTransaction()
        try {
            // 新句排在最顶：取当前最小序号再减一。首次插入时 MIN 为空，取 0 即可（空库唯一一行）。
            var minOrder = 0
            db.rawQuery("SELECT MIN(sort_order) FROM reminders", null).use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    minOrder = cursor.getInt(0)
                }
            }
            val values = ContentValues().apply {
                put("content", body)
                put("source", source)
                put("category_id", categoryId)
                put("is_favorite", if (isFavorite) 1 else 0)
                put("style_json", styleJson)
                put("sort_order", minOrder - 1)
                put("created_at", System.currentTimeMillis())
            }
            val id = db.insert("reminders", null, values)
            db.setTransactionSuccessful()
            return id
        } finally {
            db.endTransaction()
        }
    }

    fun getAllReminders(): List<Reminder> {
        val list = mutableListOf<Reminder>()
        val db = readableDatabase
        // 手动排序优先（小者在顶），未排序的存量行以 created_at 倒序兜底
        db.rawQuery("SELECT * FROM reminders ORDER BY sort_order ASC, created_at DESC", null).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(parseReminder(cursor))
            }
        }
        return list
    }

    /**
     * 批量导入金句：在一个事务里补分类、写金句，并跳过库里已有的同正文 + 同出处。
     *
     * 导入不覆盖现有内容。同名分类复用、缺失分类补建；文件内先出现的条目排在文库里最顶，
     * 中途任何一步失败都会整批回滚，不会留下半截分类或半截金句。
     */
    internal fun importQuotes(items: List<ReminderImportItem>): QuoteImportStats {
        if (items.isEmpty()) return QuoteImportStats()
        val db = writableDatabase
        db.beginTransaction()
        try {
            val categoryIds = mutableMapOf<String, Long>()
            val existingCategoryNames = mutableSetOf<String>()
            var maxCategoryOrder = 0
            db.rawQuery(
                "SELECT id, name, sort_order FROM categories ORDER BY sort_order ASC, created_at DESC",
                null,
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val id = cursor.longOr("id", 0L)
                    val name = cursor.stringOr("name", "")
                    val key = categoryKey(name)
                    if (existingCategoryNames.add(key)) {
                        categoryIds[key] = id
                    }
                    maxCategoryOrder = maxOf(maxCategoryOrder, cursor.intOr("sort_order", 0))
                }
            }

            val seen = mutableSetOf<String>()
            db.rawQuery("SELECT content, source FROM reminders", null).use { cursor ->
                while (cursor.moveToNext()) {
                    val (body, source) = QuoteAttribution.resolve(
                        cursor.stringOr("content", ""),
                        cursor.stringOr("source", ""),
                    )
                    seen += QuoteMarkdownImporter.keyOf(body, source)
                }
            }

            var duplicates = 0
            var invalid = 0
            val fresh = mutableListOf<ReminderImportItem>()
            items.forEach { item ->
                val (body, extractedSource) = QuoteAttribution.resolve(item.content, item.source)
                val content = body.trim()
                if (content.isEmpty()) return@forEach
                val source = QuoteAttribution.normalize(extractedSource)
                // 与单条录入/编辑同一口径：正文最多 500 字、出处最多 120 字。
                // 超限条目跳过并计数，不能把导入变成绕过长度校验的后门。
                if (content.length > QuoteLimits.MAX_CONTENT_LENGTH ||
                    source.length > QuoteLimits.MAX_SOURCE_LENGTH
                ) {
                    invalid++
                    return@forEach
                }
                if (fresh.size >= QuoteLimits.MAX_IMPORT_ITEMS) {
                    invalid++
                    return@forEach
                }
                val key = QuoteMarkdownImporter.keyOf(content, source)
                if (!seen.add(key)) {
                    duplicates++
                    return@forEach
                }
                fresh += ReminderImportItem(
                    content = content,
                    source = source,
                    categoryName = importedCategoryName(item.categoryName),
                )
            }
            if (fresh.isEmpty()) {
                db.setTransactionSuccessful()
                return QuoteImportStats(duplicates = duplicates, invalid = invalid)
            }

            var newCategories = 0
            val now = System.currentTimeMillis()
            fresh.forEach { item ->
                val key = categoryKey(item.categoryName)
                if (key !in categoryIds) {
                    maxCategoryOrder++
                    val values = ContentValues().apply {
                        put("name", item.categoryName)
                        put("sort_order", maxCategoryOrder)
                        put("created_at", now)
                    }
                    categoryIds[key] = db.insertOrThrow("categories", null, values)
                    newCategories++
                }
            }

            var minOrder = 0
            db.rawQuery("SELECT MIN(sort_order) FROM reminders", null).use { cursor ->
                if (cursor.moveToFirst() && !cursor.isNull(0)) {
                    minOrder = cursor.getInt(0)
                }
            }
            fresh.forEachIndexed { index, item ->
                val categoryId = categoryIds.getValue(categoryKey(item.categoryName))
                val values = ContentValues().apply {
                    put("content", item.content)
                    put("source", item.source)
                    put("category_id", categoryId)
                    put("is_favorite", 0)
                    put("style_json", null as String?)
                    put("sort_order", minOrder - fresh.size + index)
                    put("created_at", now)
                }
                db.insertOrThrow("reminders", null, values)
            }
            db.setTransactionSuccessful()
            return QuoteImportStats(
                inserted = fresh.size,
                categories = newCategories,
                duplicates = duplicates,
                invalid = invalid,
            )
        } finally {
            db.endTransaction()
        }
    }

    private fun importedCategoryName(raw: String): String =
        raw.trim().ifEmpty { "未分类" }.take(100)

    private fun categoryKey(name: String): String = name.trim().lowercase(Locale.ROOT)

    fun getReminderById(id: Long): Reminder? {
        val db = readableDatabase
        db.rawQuery("SELECT * FROM reminders WHERE id = ?", arrayOf(id.toString())).use { cursor ->
            if (cursor.moveToFirst()) {
                return parseReminder(cursor)
            }
        }
        return null
    }

    fun updateReminder(id: Long, content: String, categoryId: Long, isFavorite: Boolean, styleJson: String?) {
        require(content.isNotBlank()) { "提醒内容不能为空" }
        require(content.length <= 500) { "提醒内容过长，最多500个字符" }
        // 与 insertReminder 同一套拆分：编辑框里预填的是「正文 —— 出处」，
        // 保存时再拆回两列，往返无损
        val (body, source) = QuoteAttribution.split(content)

        val db = writableDatabase
        val values = ContentValues().apply {
            put("content", body)
            put("source", source)
            put("category_id", categoryId)
            put("is_favorite", if (isFavorite) 1 else 0)
            put("style_json", styleJson)
        }
        db.update("reminders", values, "id = ?", arrayOf(id.toString()))
    }

    /**
     * 按给定顺序整表重写金句 sort_order（0..n-1）。长按拖拽排序的落库入口：
     * 事务内逐行更新，中途失败整批回滚。
     */
    fun updateReminderSortOrders(orderedIds: List<Long>) {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues()
            orderedIds.forEachIndexed { index, id ->
                values.clear()
                values.put("sort_order", index)
                db.update("reminders", values, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Timber.e(e, "updateReminderSortOrders failed")
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 置顶：把这一条挪到当前列表首位。
     *
     * 不引入新字段（不再造一套「置顶标记」）：列表本来就是按 sort_order 手动排序，
     * 置顶 = 把它排到最前面。写入时按「目标 + 其余保持原序」整体重排，
     * 与拖拽排序落到同一列，桌面组件用的也是这一份顺序。
     */
    fun pinReminderToTop(id: Long) {
        val current = getAllReminders().map { it.id }
        if (current.firstOrNull() == id || id !in current) return
        updateReminderSortOrders(listOf(id) + current.filter { it != id })
    }

    /**
     * 只切换收藏位：全部金句页的条目菜单与收藏筛选共用这一入口。
     * 正文/分类/排序都不动，避免为改一个布尔值读整行再写回。
     */
    fun setReminderFavorite(id: Long, isFavorite: Boolean): Int {
        val values = ContentValues().apply {
            put("is_favorite", if (isFavorite) 1 else 0)
        }
        return writableDatabase.update("reminders", values, "id = ?", arrayOf(id.toString()))
    }

    fun deleteReminder(id: Long) {
        val db = writableDatabase
        db.delete("reminders", "id = ?", arrayOf(id.toString()))
    }

    /**
     * 批量删除金句：一个事务里删完，中途失败整批回滚。
     *
     * 逐条调 [deleteReminder] 也能用，但多选一次删十几条时就是十几次独立事务，
     * 中途某次失败会留下「删了一半」的状态——用户看到已经删掉的又回来，很难解释。
     */
    fun deleteReminders(ids: Collection<Long>) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            ids.forEach { id ->
                db.delete("reminders", "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Timber.e(e, "deleteReminders failed")
            throw e
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 批量改归类：只是把 category_id 换掉，保留各自的排序序号。
     *
     * 不重排 sort_order：用户是在「某一目录的当前顺序」里挑的，换到目标目录后
     * 应当按原相对位置插进去，而不是被甩到最前面。
     */
    fun moveRemindersToCategory(ids: Collection<Long>, categoryId: Long) {
        if (ids.isEmpty()) return
        val db = writableDatabase
        db.beginTransaction()
        try {
            val values = ContentValues().apply { put("category_id", categoryId) }
            ids.forEach { id ->
                db.update("reminders", values, "id = ?", arrayOf(id.toString()))
            }
            db.setTransactionSuccessful()
        } catch (e: Exception) {
            Timber.e(e, "moveRemindersToCategory failed")
            throw e
        } finally {
            db.endTransaction()
        }
    }

    /**
     * 读一行 reminders。
     *
     * 列缺失时给默认值而不是抛异常。原先全部用 getColumnIndexOrThrow：
     * 库结构一旦不完美（磁盘损坏、外部渠道覆盖安装留下的旧结构、某个升级路径漏了列），
     * 它会抛 IllegalArgumentException 一路穿到 MainAppScreen 启动加载的
     * `LaunchedEffect { withContext(IO) { getAllReminders() } }`——那里没有 try，
     * 进程崩溃，**而且每次启动都崩**（库还是坏的）。用户除了清数据没有出路，
     * 而清数据会丢掉全部金句。
     *
     * 现在退化为「这一列按默认值读」，最坏结果是列表少显示某个字段，
     * 而不是 App 打不开。缺列本身另有 onUpgrade/onDowngrade 的幂等补列逻辑负责修复。
     */
    private fun parseReminder(cursor: Cursor): Reminder {
        return Reminder(
            id = cursor.longOr("id", 0L),
            content = cursor.stringOr("content", ""),
            categoryId = cursor.longOr("category_id", 0L),
            isFavorite = cursor.intOr("is_favorite", 0) == 1,
            styleJson = cursor.nullableString("style_json"),
            createdAt = cursor.longOr("created_at", 0L),
            sortOrder = cursor.intOr("sort_order", 0),
            // v9 之前的库没有这一列：缺列时按空出处读（见本函数上方注释的容错约定）
            source = cursor.stringOr("source", "")
        )
    }

    // --- 微件配置 CRUD ---

    fun insertWidgetConfig(config: WidgetConfig): Long {
        require(config.name.isNotBlank()) { "微件配置名称不能为空" }
        require(config.name.length <= 100) { "微件配置名称过长，最多100个字符" }
        // 内容允许为空：用户可以只挑风格/背景图、不放文字（纯装饰组件），渲染端对空文本安全
        require(config.content.length <= 500) { "微件配置内容过长，最多500个字符" }

        val db = writableDatabase
        val values = ContentValues().apply {
            put("name", config.name)
            put("content", config.content)
            put("source", config.source)
            put("size_type", config.sizeType)
            put("style_json", config.styleJson)
            put("auto_created", if (config.autoCreated) 1 else 0)
        }
        return db.insert("widget_config", null, values)
    }

    fun cloneWidgetConfigForBinding(sourceId: Long, widgetId: Int, styleJson: String?): WidgetConfig? {
        val db = writableDatabase
        db.beginTransaction()
        try {
            val id = db.compileStatement(
                """
                INSERT INTO widget_config (name, content, source, size_type, style_json, auto_created)
                SELECT ?, content, source, size_type, COALESCE(?, style_json), 1
                FROM widget_config WHERE id = ?
                """.trimIndent()
            ).use { statement ->
                statement.bindString(1, "${WidgetConfigBinding.AUTO_CONFIG_NAME_PREFIX}$widgetId")
                if (styleJson == null) statement.bindNull(2) else statement.bindString(2, styleJson)
                statement.bindLong(3, sourceId)
                statement.executeInsert()
            }
            val cloned = if (id > 0) getWidgetConfigById(id) else null
            db.setTransactionSuccessful()
            return cloned
        } finally {
            db.endTransaction()
        }
    }

    fun updateWidgetConfig(config: WidgetConfig) {
        require(config.name.isNotBlank()) { "微件配置名称不能为空" }
        require(config.name.length <= 100) { "微件配置名称过长，最多100个字符" }
        // 内容允许为空：清空文字保存不应报「保存失败」（同 insertWidgetConfig）
        require(config.content.length <= 500) { "微件配置内容过长，最多500个字符" }

        val db = writableDatabase
        val values = ContentValues().apply {
            put("name", config.name)
            put("content", config.content)
            put("source", config.source)
            put("size_type", config.sizeType)
            put("style_json", config.styleJson)
        }
        db.update("widget_config", values, "id = ?", arrayOf(config.id.toString()))
    }

    fun deleteWidgetConfig(id: Long) {
        val db = writableDatabase
        db.delete("widget_config", "id = ?", arrayOf(id.toString()))
    }

    fun getAllWidgetConfigs(): List<WidgetConfig> {
        val list = mutableListOf<WidgetConfig>()
        val db = readableDatabase
        db.rawQuery(
            "SELECT id, name, content, source, size_type, style_json, auto_created FROM widget_config ORDER BY id ASC",
            null
        ).use { cursor ->
            while (cursor.moveToNext()) {
                list.add(parseWidgetConfig(cursor))
            }
        }
        return list
    }

    fun getWidgetConfigById(id: Long): WidgetConfig? {
        val db = readableDatabase
        db.rawQuery(
            "SELECT id, name, content, source, size_type, style_json, auto_created FROM widget_config WHERE id = ?",
            arrayOf(id.toString())
        ).use { cursor ->
            if (cursor.moveToFirst()) {
                return parseWidgetConfig(cursor)
            }
        }
        return null
    }

    private fun parseWidgetConfig(cursor: Cursor): WidgetConfig {
        // onDowngrade 补建的是带列的新表，但极端场景（外部覆盖旧 APK 建的老结构）没有该列：
        // 列缺失时按旧版规则用名称前缀兜底（其余列由 intOr/longOr/stringOr 容错）
        val autoIdx = cursor.getColumnIndex("auto_created")
        val name = cursor.stringOr("name", "")
        return WidgetConfig(
            id = cursor.longOr("id", 0L),
            name = name,
            content = cursor.stringOr("content", ""),
            source = cursor.stringOr("source", ""),
            sizeType = cursor.stringOr("size_type", "4x2"),
            // WidgetConfig.styleJson 是非空类型：缺列时给空串，渲染端对空样式有默认处理
            styleJson = cursor.nullableString("style_json").orEmpty(),
            // 缺 auto_created 列时按旧版规则用名称前缀推断（与 addWidgetConfigAutoCreatedColumn 一致）
            autoCreated = if (autoIdx >= 0) {
                cursor.getInt(autoIdx) == 1
            } else {
                name.startsWith(WidgetConfigBinding.AUTO_CONFIG_NAME_PREFIX)
            }
        )
    }

    /**
     * 老版本数据（reminders 一把梭远早于 widget_config）导入配置行。只跑一次。
     *
     * 两个入口（主界面启动的 IO 协程、组件刷新的后台线程）会并发进入，
     * 因此整段用 synchronized 包住：否则两个线程都能看到「未迁移 + 配置为空」，
     * 把全部金句各导入一遍，产生成对的重复配置行。
     *
     * 配置为空时的三条分支：老用户（升级前装过老版本 → 有历史 app_settings 数据）导入 readings；
     * 全新安装没有老数据，放「默认卡片1」+「英文金句示例」两张当起点；
     * 迁移标记完成写入在最后，同样受锁保护。
     */
    @Synchronized
    fun migrateLegacyDataIfNeeded() {
        if (AppPrefs.isLegacyMigrationDone(appContext)) return

        val db = writableDatabase
        // 1. 查询 widget_config 记录数
        var configCount = 0
        try {
            db.rawQuery("SELECT COUNT(*) FROM widget_config", null).use { cursor ->
                if (cursor.moveToFirst()) {
                    configCount = cursor.getInt(0)
                }
            }
        } catch (e: Exception) {
            // 表未创建时兜底
            Timber.w(e, "migrateLegacyDataIfNeeded: widget_config table not available")
            return
        }

        // 2. 如果 widget_config 为空，则把 reminders 转换并写入配置库中
        if (configCount == 0) {
            if (AppPrefs.isLegacyInstall(appContext)) {
                val reminders = getAllReminders()
                if (reminders.isNotEmpty()) {
                    db.beginTransaction()
                    try {
                        for (reminder in reminders) {
                            val name = if (reminder.content.length > 5) {
                                "导入卡片 - " + reminder.content.take(5) + "..."
                            } else {
                                "导入卡片 - " + reminder.content
                            }
                            val values = ContentValues().apply {
                                put("name", name)
                                put("content", reminder.content)
                                put("source", reminder.source)
                                put("size_type", "4x2")
                                put("style_json", reminder.styleJson ?: WidgetStyle.DEFAULT.toJsonString())
                                put("auto_created", 0) // 导入行是用户内容，不参与孤儿回收
                            }
                            db.insert("widget_config", null, values)
                        }
                        db.setTransactionSuccessful()
                    } finally {
                        db.endTransaction()
                    }
                }
            } else {
                // 全新安装：库里只有种子金句，不值得包装成「导入卡片」；
                // 放两张默认卡片当起点，语义上也没了"从老版本带来"的误导。
                // 第二张是英文示例卡，顺带演示新增的纯拉丁字体（EB Garamond）——
                // 否则用户不输英文根本看不出选项里多出两款英文字体。
                insertWidgetConfig(
                    WidgetConfig(
                        name = "默认卡片1",
                        // 组件正文只排引文本身：出处不进组件（它在文库列表里单独成行）。
                        // 原先这里把「————刘慈欣《三体》」一起塞进 content，
                        // 组件上白占两行字数预算。
                        content = "弱小和无知不是生存的障碍，傲慢才是。",
                        source = "刘慈欣《三体》",
                        sizeType = "4x2",
                        styleJson = WidgetStyle.DEFAULT.toJsonString()
                    )
                )
                insertWidgetConfig(
                    WidgetConfig(
                        name = "英文金句示例",
                        // 狄金森 1886 年去世，诗句已进入公有领域，可安全内置
                        content = "Hope is the thing with feathers.",
                        source = "Emily Dickinson",
                        sizeType = "4x2",
                        styleJson = WidgetStyle.DEFAULT
                            .copy(font = WidgetFont.EB_GARAMOND)
                            .toJsonString()
                    )
                )
            }
        }

        // 迁移只执行一次：用户有意清空全部配置后，不应在下次组件刷新时被重新"恢复"出来
        AppPrefs.setLegacyMigrationDone(appContext)
    }

    companion object {
        private const val DATABASE_NAME = "reminders.db"
        private const val DATABASE_VERSION = 12

        @Volatile
        private var instance: DbHelper? = null

        fun getInstance(context: Context): DbHelper {
            return instance ?: synchronized(this) {
                instance ?: DbHelper(context.applicationContext).also { instance = it }
            }
        }
    }
}
