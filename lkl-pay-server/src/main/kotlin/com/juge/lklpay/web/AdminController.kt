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
     * 健康检查。
     *
     * 只回布尔位，**不回** appId / pid / 密钥指纹——`AlipayConfigStatus` 的自检日志里有
     * entitlementKeyFp，那个不该出现在任何可能被外部看到的地方。
     *
     * 存在的理由：P0-1（生产环境整组 /api 前缀全 404）那类事故，如果有这个端点，
     * 部署脚本跑一条 curl 就能发现「反代没配」而不是等用户投诉。
     */
    @GetMapping("/health")
    fun health(): Map<String, Any?> {
        val recovery = recoveryMetrics.snapshot()
        return mapOf(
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
        )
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
        if (token != adminToken) {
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
}
