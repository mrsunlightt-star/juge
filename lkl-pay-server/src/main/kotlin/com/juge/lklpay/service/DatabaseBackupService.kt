package com.juge.lklpay.service

import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.scheduling.annotation.Scheduled
import org.springframework.stereotype.Service
import java.nio.file.Files
import java.nio.file.Path
import java.sql.DriverManager
import java.util.concurrent.TimeUnit
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * H2 数据库的**在线**备份。
 *
 * ## 为什么不能沿用外部脚本的两种做法
 *
 * `scripts/backup-db.sh` 原先把 `org.h2.tools.Backup` 称作「在线工具，可热备」——
 * 这个说法不成立。H2 文件库在服务运行期间被进程独占，另一个 JVM 去开同一个
 * `.mv.db` 会直接失败：
 *
 * ```
 * Database may be already in use: ".../paydb.mv.db".
 * Possible solutions: close all other connection(s); use the server mode [90020-240]
 * ```
 *
 * 而 `cp` 一个正在被写入的 `.mv.db` 只能碰运气：MVStore 的 chunk 与元数据分多次落盘，
 * 拷到一半就是不一致快照（脚本自己的注释也承认这点，但它并没有停服）。
 *
 * ## 现在的做法
 *
 * 走**应用自己的连接池**执行 H2 的 `SCRIPT TO`：导出的是逻辑备份（SQL 文本），
 * 在服务正在运行时也能得到一致快照，因为它在同一个数据库会话里完成读取。
 * 恢复时用 `RUNSCRIPT FROM '<file>'`。
 *
 * 代价：SQL 文本比二进制 `.mv.db` 大一些、导入慢一些。对「单表几十万行、
 * 一天一次」的规模完全不构成问题，换来的是「备份真的能出、且能恢复」。
 *
 * ## 不在这里做的事
 *
 * 不做清理与保留策略——那是脚本的职责（`find -mtime` 比在这里写 Java 更直观）。
 * 本服务只负责「产出一个可信的快照文件」，路径由调用方给定。
 */
@Service
class DatabaseBackupService(
    @Value("\${spring.datasource.url}") private val datasourceUrl: String,
    @Value("\${spring.datasource.username:sa}") private val username: String,
    @Value("\${spring.datasource.password:}") private val password: String,
    @Value("\${juge.backup.dir:./data/backups}") private val backupDir: String,
    @Value("\${juge.backup.retention-days:90}") private val retentionDays: Long,
) {

    private val log = LoggerFactory.getLogger(DatabaseBackupService::class.java)

    private val zone: ZoneId = ZoneId.of("Asia/Shanghai")

    /**
     * 产出一份逻辑备份。
     *
     * @param targetFile 输出文件（建议 `.sql` 后缀）。父目录必须已存在且可写。
     * @return 备份文件路径
     */
    fun backupTo(targetFile: Path): Path {
        Files.createDirectories(targetFile.toAbsolutePath().parent)
        // H2 的 SCRIPT TO 要求路径用单引号包裹；路径里若含单引号会破坏语句，
        // 这里直接拒绝而不是转义——出现这种路径说明部署配置有问题，应当显式失败。
        val absolute = targetFile.toAbsolutePath().normalize()
        require(!absolute.toString().contains('\'')) {
            "备份路径不能包含单引号：$absolute"
        }

        // 用与业务相同的 JDBC URL 连进去。注意 URL 里带 DB_CLOSE_DELAY=-1，
        // 这会让库在最后一个连接关闭后仍然保持打开——正是我们要的（不能因为备份
        // 连接关掉就把业务库也关了）。
        DriverManager.getConnection(datasourceUrl, username, password).use { conn ->
            conn.createStatement().use { st ->
                st.execute("SCRIPT TO '$absolute'")
            }
        }

        val size = Files.size(absolute)
        check(size > 0) { "备份文件为空：$absolute" }
        log.info("数据库已备份 file={} bytes={}", absolute, size)
        return absolute
    }

    /**
     * 每日自动备份（北京时间 03:00）。
     *
     * 为什么放进应用而不是留给 systemd timer：
     * 外部进程拿不到 H2 文件库的独占锁（见类注释），所以「在应用外备份」这条路
     * 本身就不成立。放进同一个 JVM 里执行 SCRIPT TO 才拿得到一致快照。
     *
     * fixedDelay 而非 cron 的取舍：本服务是单实例常驻，用 cron 表达式更贴近
     * 「每天几点」的直觉，这里用 `@Scheduled(cron = ...)`。
     */
    @Scheduled(cron = "\${juge.backup.cron:0 0 3 * * *}", zone = "Asia/Shanghai")
    fun scheduledBackup() {
        runCatching {
            val dir = Path.of(backupDir)
            val target = dir.resolve(backupFileName())
            backupTo(target)
            pruneOldBackups(dir)
        }.onFailure {
            // 备份失败必须留 ERROR：这是「出事那天唯一有用的东西」，
            // 静默失败等于没有备份（原 systemd unit 就是无声失败的典型）
            log.error("每日数据库备份失败，请立即人工介入", it)
        }
    }

    /** 删除超过保留期的备份。保留期默认 90 天：PAID 订单是永久资产，备份不该只留两周。 */
    internal fun pruneOldBackups(dir: Path): Int {
        if (!Files.isDirectory(dir)) return 0
        val cutoff = System.currentTimeMillis() - TimeUnit.DAYS.toMillis(retentionDays)
        var removed = 0
        Files.list(dir).use { stream ->
            stream.filter { it.fileName.toString().startsWith("paydb-") && it.fileName.toString().endsWith(".sql") }
                .filter { runCatching { Files.getLastModifiedTime(it).toMillis() < cutoff }.getOrDefault(false) }
                .forEach {
                    if (runCatching { Files.deleteIfExists(it) }.getOrDefault(false)) removed++
                }
        }
        if (removed > 0) log.info("已清理 {} 份过期备份（保留 {} 天）", removed, retentionDays)
        return removed
    }

    /** 备份文件名（按北京时间戳，便于与日志、订单时间对齐） */
    fun backupFileName(prefix: String = "paydb"): String =
        "$prefix-${LocalDateTime.now(zone).format(STAMP)}.sql"

    companion object {
        private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss")
    }
}
