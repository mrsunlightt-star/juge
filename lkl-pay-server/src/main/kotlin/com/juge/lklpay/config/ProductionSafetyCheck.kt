package com.juge.lklpay.config

import jakarta.annotation.PostConstruct
import org.slf4j.LoggerFactory
import org.springframework.beans.factory.annotation.Value
import org.springframework.stereotype.Component

/**
 * 生产环境的安全底线自检。
 *
 * ## 为什么需要这个类
 *
 * 有些「配置没做对」不会让程序报错，只会让防线悄悄消失：
 *
 * - **H2 库没有口令**：库里是全部买家的支付宝用户号与订单，是本服务唯一有价值的资产。
 *   `application.yml` 的 `password: ${PAY_DB_PASSWORD:}` 默认空串——留空**完全能跑**，
 *   于是「上线时忘了设」这件事没有任何信号。实测用空口令可以直连文件库导出全部订单。
 * - 库口令为空 + 默认 `sa` 账户 + `UMask` 未收紧 = 本机任意账户读一下 `.mv.db` 就全有了。
 *
 * ## 做法
 *
 * 只在 **prod profile** 下强制要求。本地开发、CI、单测都用内存库且不需要口令，
 * 那边保持宽松；生产缺口令则拒绝启动，把「静默降级」变成「起不来」。
 *
 * 这与 [AlipayConfigStatus] 对 `pid` 的处理是同一套思路：
 * 关键配置缺失时，**宁可起不来，也不要带着一个看不见的缺口上线**。
 */
@Component
class ProductionSafetyCheck(
    @Value("\${spring.datasource.password:}") private val dbPassword: String,
    @Value("\${spring.datasource.url:}") private val datasourceUrl: String,
    @Value("\${spring.profiles.active:}") private val activeProfiles: String,
    @Value("\${spring.datasource.username:sa}") private val dbUsername: String,
    /**
     * 网页收银台是否开闸。
     *
     * 加这一项是因为仓库里的 `application.yml` 默认写的是 `webpay.enabled: false`
     * （签约前该关），而生产环境靠 `WEBPAY_ENABLED=true` 覆盖。
     * 结果是**仓库里的应用状态和线上不一致**：任何人拿这份代码部署，
     * 得到的是一个「支付全部 503」的服务，而启动日志里不会有任何提示。
     */
    @Value("\${webpay.enabled:false}") private val webpayEnabled: Boolean,
) {

    private val log = LoggerFactory.getLogger(ProductionSafetyCheck::class.java)

    private val isProd: Boolean
        get() = activeProfiles.split(',').map { it.trim() }.any { it == "prod" }

    @PostConstruct
    fun validate() {
        if (!isProd) return

        // 内存库（单测 / 本地沙箱）不参与这条检查
        val isMemory = datasourceUrl.contains("jdbc:h2:mem", ignoreCase = true)

        if (!isMemory && dbPassword.isBlank()) {
            log.error(
                """
                ┌─────────────────────────────────────────────────────────────────────
                │ 生产自检失败：spring.datasource.password 为空
                │   这个库里有全部买家的支付宝用户号与订单，是本服务唯一有价值的资产。
                │   空口令 + sa 账户意味着：任何能读到 .mv.db 的人都能完整导出这些数据。
                │
                │ 修法：在 /opt/juge/lkl-pay-server/setenv 里设
                │       PAY_DB_PASSWORD=<强随机口令>   （文件权限 600，属主 juge）
                │   已存在的库需要同步改口令：
                │       ALTER USER sa SET PASSWORD '<强随机口令>';
                │ 详见 deploy/setenv.example 与 README「部署安全基线」第 5 条
                └─────────────────────────────────────────────────────────────────────
                """.trimIndent(),
            )
            throw IllegalStateException(
                "生产环境必须设置 PAY_DB_PASSWORD（库口令），当前为空",
            )
        }

        if (!isMemory && dbUsername.equals("sa", ignoreCase = true)) {
            // 不阻断：H2 的 sa 是超级用户，改用户名需要同步改库。
            // 但口令已强制，所以这里只留一条提示。
            log.warn("生产环境仍在使用默认库账户 sa；已强制口令，建议后续改为专用账户")
        }

        // 收款通道关着，多半是漏了 WEBPAY_ENABLED=true —— 而不是有意关闭。
        // 不阻断启动（有人确实会在签约前先部署），但必须是 ERROR 级别：
        // 这条在 prod 下出现，就意味着「服务起来了、但用户付不了钱」。
        if (!webpayEnabled) {
            log.error(
                """
                ┌─────────────────────────────────────────────────────────────────────
                │ 生产自检提醒：webpay.enabled=false —— 网页收银台处于关闭状态
                │   /api/webpay/create 会返回 503 CHANNEL_DISABLED，用户无法下单。
                │   仓库里的 application.yml 默认是 false（签约前如此），
                │   线上需要显式覆盖：
                │       setenv 里加   WEBPAY_ENABLED=true
                │   确认流程：签约通过 → 改 setenv → systemctl restart juge-pay
                │              → curl -X POST https://<域名>/api/webpay/create
                │                -H 'Content-Type: application/json'
                │                -d '{"productId":"pro_permanent"}'
                │              期望 200（含 form_html），不是 503
                └─────────────────────────────────────────────────────────────────────
                """.trimIndent(),
            )
        }

        if (datasourceUrl.contains("jdbc:h2:file:./") || datasourceUrl.contains("jdbc:h2:file:~")) {
            // 相对路径会随进程工作目录漂移，systemd 重启后可能连到另一个空库
            log.error(
                "生产自检警告：数据库 URL 使用相对路径 {}，" +
                    "systemd 下工作目录不确定，重启后可能连到另一个空库。" +
                    "请把 PAY_DB_PATH 设为绝对路径（如 /opt/juge/data/paydb）",
                datasourceUrl,
            )
        }
    }
}
