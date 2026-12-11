package com.juge.lklpay.web

import com.juge.lklpay.config.AlipayConfigStatus
import com.juge.lklpay.service.DatabaseBackupService
import com.juge.lklpay.service.PayOrderService
import com.juge.lklpay.service.RedeemCodeService
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.PostMapping
import org.springframework.web.bind.annotation.RequestBody
import org.springframework.web.bind.annotation.RequestHeader
import org.springframework.web.bind.annotation.RequestMapping
import org.springframework.web.bind.annotation.RestController
import java.nio.file.Path
import java.security.MessageDigest

/**
 * 运维端点：健康检查、手动备份、退款落库。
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
    private val payOrderService: PayOrderService,
    private val redeemCodeService: RedeemCodeService,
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

    /** 退款落库请求。退款动作先在支付宝商户后台完成，这里只做本地终态与作废码。 */
    data class RefundRequest(
        val outTradeNo: String = "",
        /** 客服备注（订单号、支付宝退款单号等），只进日志，不落库 */
        val note: String = "",
    )

    /**
     * 退款落库：订单 PAID → REFUNDED，并作废该订单尚未使用的兑换码。
     *
     * ## 为什么需要它
     *
     * 兑换码在付款确认时就已经签发。如果退款只发生在支付宝后台、本地订单仍是 PAID，
     * 用户完全可以“先申请未激活退款、到账后再用码激活”。本端点把退款变成一个
     * 本地终态：`isProEntitling` 从此拒绝这笔订单，兑换码立即过期。
     *
     * ## 操作顺序
     *
     * 1. 在支付宝商户后台发起退款（资金动作）；
     * 2. 调用本端点（`X-Admin-Token`，只允许本机/回环）；
     * 3. 失败重试无副作用：已是 REFUNDED 时返回 success=true。
     *
     * 已激活用户的本地凭证是离线验签的，无法远程撤回；协议也规定激活后不退。
     * 若确需对已激活订单退款，必须同时接受“用户可能继续使用到清除数据为止”。
     */
    @PostMapping("/refund")
    fun refund(
        @RequestHeader(value = "X-Admin-Token", required = false) token: String?,
        @RequestBody req: RefundRequest,
    ): ResponseEntity<*> {
        if (adminToken.isBlank()) {
            log.error("拒绝退款标记：juge.admin.token 未配置，管理端点不可用")
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE)
                .body(mapOf("success" to false, "message" to "管理令牌未配置，端点不可用"))
        }
        if (!constantTimeEquals(token ?: "", adminToken)) {
            log.warn("拒绝退款标记：管理令牌不匹配")
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .body(mapOf("success" to false, "message" to "forbidden"))
        }
        if (req.outTradeNo.isBlank()) {
            return ResponseEntity.badRequest()
                .body(mapOf("success" to false, "message" to "outTradeNo 不能为空"))
        }

        val order = payOrderService.find(req.outTradeNo)
            ?: return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(mapOf("success" to false, "message" to "订单不存在"))

        val marked = payOrderService.markRefunded(req.outTradeNo)
        if (!marked) {
            return ResponseEntity.status(HttpStatus.CONFLICT).body(
                mapOf(
                    "success" to false,
                    "message" to "订单当前状态不可退款：${order.status}",
                ),
            )
        }
        val expiredCodes = redeemCodeService.expireForRefund(req.outTradeNo)
        log.warn(
            "退款标记完成 outTradeNo={} 作废兑换码={} 备注={}",
            com.juge.lklpay.service.Sensitive.safeLog(req.outTradeNo),
            expiredCodes,
            com.juge.lklpay.service.Sensitive.safeLog(req.note),
        )
        return ResponseEntity.ok(
            mapOf(
                "success" to true,
                "data" to mapOf(
                    "outTradeNo" to req.outTradeNo,
                    "status" to com.juge.lklpay.domain.PayOrder.STATUS_REFUNDED,
                    "expiredRedeemCodes" to expiredCodes,
                ),
            ),
        )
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
