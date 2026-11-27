package com.juge.lklpay.service

import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component
import java.util.concurrent.atomic.AtomicReference

/**
 * 「换机找回」的**运行时**观测。
 *
 * ## 为什么需要它
 *
 * 原先 `/api/admin/health` 的 `recoveryReady` 只看一件事：`alipay.pid` 配了没有。
 *
 * 这个指标的致命之处在于它**永远无法发现真正的故障**。2026-11-26 真实首单就撞上了：
 * 找回代码当时按 `buyer_user_id` 反查订单，而支付宝自 2026-11 起已停发该字段
 * （只给 `buyer_open_id`），于是**所有新订单**的找回都 0 命中。
 * 可是健康检查照样返回：
 *
 * ```
 * {"ok":true,"keyReady":true,"recoveryReady":true,"entitlementReady":true}
 * ```
 *
 * 全绿。下单正常、付款正常、凭证签发正常。唯一死掉的是「换机找回」——
 * 而那件事只有等用户真的换了手机、点了找回、被告知「没有购买记录」时才会暴露，
 * 那时投诉已经到了客服。
 *
 * **「配没配」不等于「通不通」。** 本组件补的就是后者：
 * 记录最近一次真实找回的结果，把「有没有人用、用的时候命不命中」变成可观测的量。
 *
 * ## 它不改变任何功能
 *
 * 只累加计数、不做判断、不阻塞请求。刻意做成内存态：这些数字是运维观测，
 * 不是业务数据，重启归零完全可以接受（重启本身就是一次「重新开始观察」）。
 *
 * ## 怎么用它判断出问题
 *
 * | 观测到的形态 | 说明 |
 * |---|---|
 * | `attempts = 0` | 还没人用过 —— 不能证明可用，只能证明无人验证过 |
 * | `attempts > 0` 且 `hits = 0` | **强烈可疑**：有人找回但从未命中，八成是归属标识对不上（就是 11-26 那个故障的形态） |
 * | `attempts > 0` 且 `hits > 0` | 链路确实通 |
 * | `failures` 持续增长 | 授权兑换失败（authCode 换标识那步挂了），看日志里的 code/subCode |
 */
@Component
class RecoveryMetrics {

    private val log = LoggerFactory.getLogger(RecoveryMetrics::class.java)

    /** 最近一次找回的结论快照 */
    data class Snapshot(
        /** 累计找回请求数（走到了「已拿到买家标识」这一步的） */
        val attempts: Long,
        /** 其中命中了已支付订单的次数 */
        val hits: Long,
        /** 授权兑换失败（连买家标识都拿不到）的次数 */
        val failures: Long,
        /** 最近一次命中的时间（毫秒）；从未命中为 null */
        val lastHitAt: Long?,
        /** 最近一次找回的时间（毫秒） */
        val lastAttemptAt: Long?,
    ) {
        /**
         * 供人一眼看出的告警提示；没有可疑之处时返回 null。
         *
         * 把判断放在这里而不是塞进 health 的布尔位：布尔位会被人当成「过/不过」，
         * 而这里的结论是「需要人看一眼」——两者语义不同。
         */
        val warning: String?
            get() = when {
                attempts == 0L && failures == 0L -> null
                attempts > 0 && hits == 0L ->
                    "有人用过找回但从未命中：请检查买家标识（buyer_open_id）是否与订单一致"
                failures > 0 && failures == attempts + failures ->
                    "找回全部失败在授权兑换阶段：检查 appId/私钥与授权 scope"
                else -> null
            }
    }

    private val attempts = java.util.concurrent.atomic.AtomicLong()
    private val hits = java.util.concurrent.atomic.AtomicLong()
    private val failures = java.util.concurrent.atomic.AtomicLong()
    private val lastHitAt = AtomicReference<Long?>(null)
    private val lastAttemptAt = AtomicReference<Long?>(null)

    /** 找回拿到了买家标识、准备反查订单 */
    fun recordAttempt(matched: Boolean) {
        val now = System.currentTimeMillis()
        attempts.incrementAndGet()
        lastAttemptAt.set(now)
        if (matched) {
            hits.incrementAndGet()
            lastHitAt.set(now)
        } else {
            // 未命中不一定是故障（可能是真的没买过），但连续未命中就是信号，
            // 所以只打一条 INFO，由 Snapshot.warning 去汇总判断。
            log.info("找回未命中任何已支付订单（累计 {} 次请求 / {} 次命中）", attempts.get(), hits.get())
        }
    }

    /** 授权兑换阶段失败：连买家标识都没拿到 */
    fun recordFailure() {
        failures.incrementAndGet()
    }

    fun snapshot(): Snapshot = Snapshot(
        attempts = attempts.get(),
        hits = hits.get(),
        failures = failures.get(),
        lastHitAt = lastHitAt.get(),
        lastAttemptAt = lastAttemptAt.get(),
    )
}
