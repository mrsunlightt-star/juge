package com.juge.lklpay.web

import com.juge.lklpay.config.AlipayConfigStatus
import com.juge.lklpay.service.DatabaseBackupService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.nio.file.Path
import java.security.MessageDigest

/**
 * 运维端点：健康检查与手动备份。
 *
 * ## 暴露面
 *
 * 这一组端点与支付宝那组共用 `api` 前缀，但**不在** nginx 片段专门优化的范围内。
 * 实际上它们**只应从回环访问**。服务本身已只监听 `127.0.0.1`（application.yml 的
 * `server.address`），所以外部默认不可达；但为了不把「靠监听地址保护」当成唯一防线，
 * 这里仍要求一个共享令牌（`juge.admin.token`），且令牌为空时**整个端点组拒绝服务**。
 *
 * 为什么需要令牌而不是只靠回环：`deploy/nginx-juge-api.conf` 里的 `/api/` location
 * 是前缀匹配，一旦运维为了排查把它放宽（例如临时加 `location /`），
 * 没有令牌的备份端点就会连同管理能力一起暴露。
 */
@RestController
@RequestMapping("/api/admin")
class AdminController(
    private val configStatus: AlipayConfigStatus,
    private val backupService: DatabaseBackupService,
    private val recoveryMetrics: com.juge.lklpay.service.RecoveryMetrics,
    @Value("\${juge.admin.token:}") private val adminToken: String,
    @Value("\${juge.backup.dir:./data/backups}") private val backupDir: String,
) {

    private val log = LoggerFactory.getLogger(AdminController::class.java)

    /**
     * **公开**健康检查：只回「服务活着吗」。
     *
     * 2026-11-28 拆分。原先 `/health` 无鉴权地返回 recovery 计数
     * （attempts / hits / failures / lastHitAt）与三个 ready 布尔位，
     * 而 nginx 的 `/api/` 是前缀匹配、直接透传——这个端点从公网就能打到。
     *
     * 泄露的不是密码，而是**运营情报**：找回失败了几次、有没有人在用找回、
     * 服务端密钥是否就绪。配合时间维度，足够推断「这个站有没有真实交易」。
     * 对一个卖 ￥2.99 买断的小产品，这类信息没有公开的必要。
     *
     * 现在这里只回 `{"ok": true|false}` —— 够部署脚本判断「反代通不通」，
     * 而这正是当初加它的唯一理由（P0-1：整组 /api 404，脚本跑一条 curl 就能发现）。
     * 详细指标挪到 [detailedHealth]，需要 X-Admin-Token。
     */
    @GetMapping("/health")
    fun health(): Map<String, Any?> = mapOf("ok" to configStatus.keyReady)

    /**
     * **内部**健康检查：带鉴权的详细运行指标。
     *
     * 与 `/backup` 用同一个共享令牌，令牌未配置时整个端点不可用（503），
     * 而不是「没配令牌就默认放行」—— 那等于把鉴权做成可选项。
     */
    @GetMapping("/health/detail")
    fun detailedHealth(
        @RequestHeader(value = "X-Admin-Token", required = false) token: String?,
    ): ResponseEntity<*> {
        if (adminToken.isBlank()) {
            log.error("拒绝详细健康检查：juge.admin.token 未配置，管理端点不可用")
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(mapOf("success" to false, "message" to "管理令牌未配置，端点不可用"))
        }
        if (!constantTimeEquals(token ?: "", adminToken)) {
            log.warn("拒绝详细健康检查：管理令牌不匹配")
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(mapOf("success" to false, "message" to "forbidden"))
        }

        val recovery = recoveryMetrics.snapshot()
        return ResponseEntity.ok(mapOf(
            "ok" to configStatus.keyReady,
            "keyReady" to configStatus.keyReady,
            // recoveryReady 只表示「配置齐了」（pid 非空、密钥可读）。
            // 它**不能**证明找回真的能查回订单 —— 2026-11-26 的故障
            // （支付宝停发 buyer_user_id）期间它一直是 true。
            // 真正的可用性看下面 recovery 里的运行时计数。
            "recoveryReady" to configStatus.recoveryReady,
            "entitlementReady" to configStatus.entitlementReady,
            "recovery" to buildMap<String, Any?> {
                put("attempts", recovery.attempts)
                put("hits", recovery.hits)
                put("failures", recovery.failures)
                put("lastHitAt", recovery.lastHitAt)
                put("lastAttemptAt", recovery.lastAttemptAt)
                // 「配了但不通」时给出可执行的结论，而不是让人自己对着数字猜
                recovery.warning?.let { put("warning", it) }
            },
        ))
    }

    /**
     * 手动触发一次数据库备份（供 scripts/backup-db.sh 调用）。
     *
     * 备份在应用进程内执行（SCRIPT TO），因为外部进程拿不到 H2 文件库的独占锁。
     * 返回产物路径与大小，脚本据此判断「真的出文件了」而不是只看 exit code。
     */
    @PostMapping("/backup")
    fun backup(@RequestHeader(value = "X-Admin-Token", required = false) token: String?): ResponseEntity<*> {
        if (adminToken.isBlank()) {
            log.error("拒绝备份请求：juge.admin.token 未配置，管理端点不可用")
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(mapOf("success" to false, "message" to "管理令牌未配置，端点不可用"))
        }
        if (!constantTimeEquals(token ?: "", adminToken)) {
            log.warn("拒绝备份请求：管理令牌不匹配")
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(mapOf("success" to false, "message" to "forbidden"))
        }

        return runCatching {
            val target = Path.of(backupDir).resolve(backupService.backupFileName())
            val produced = backupService.backupTo(target)
            backupService.pruneOldBackups(Path.of(backupDir))
            ResponseEntity.ok(
                mapOf(
                    "success" to true,
                    "file" to produced.toString(),
                    "bytes" to java.nio.file.Files.size(produced),
                ),
            )
        }.getOrElse {
            log.error("手动备份失败", it)
            ResponseEntity.internalServerError()
                .body(mapOf("success" to false, "message" to "备份失败，详见服务端日志"))
        }
    }

    /**
     * 定长比较管理令牌。
     *
     * `token != adminToken` 会在第一个不同的字符处短路返回，响应时间的细微差别
     * 理论上可以被逐字节试出来（对 32 位以上随机令牌实际不可行，但这种比较本来
     * 就不该出现在鉴权分支里）。先各自 SHA-256 再用常量时间比较，顺带解决长度不等。
     */
    private fun constantTimeEquals(candidate: String, expected: String): Boolean =
        MessageDigest.isEqual(
            MessageDigest.getInstance("SHA-256").digest(candidate.toByteArray()),
            MessageDigest.getInstance("SHA-256").digest(expected.toByteArray()),
        )
}
