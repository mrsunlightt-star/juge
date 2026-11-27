package com.juge.lklpay.service

import jakarta.persistence.EntityManager
import jakarta.persistence.PersistenceContext
import org.slf4j.LoggerFactory
import org.springframework.boot.context.event.ApplicationReadyEvent
import org.springframework.context.event.EventListener
import org.springframework.stereotype.Component
import org.springframework.transaction.annotation.Transactional

/**
 * 历史订单的买家 open_id 回填。
 *
 * ## 为什么需要它
 *
 * 支付宝自 2026-11 起在交易类接口里**不再下发 `buyer_user_id`**，改发
 * `buyer_open_id`。而「换机找回 PRO」是按「下单时存下的买家标识」反查订单的 ——
 * 代码当时只读了 `buyer_user_id`，于是 2026-11 之后的所有订单这一列都是 null，
 * 找回对他们**必然失效**（查不到任何订单）。
 *
 * 代码侧已经修好（新订单会同时写 open_id），但**已经卖出去的订单**里那一列还是空的。
 * 这些是真实收款，用户的权益凭证已经发出去了，不能因为一次字段口径变更就让他们
 * 换机后找不回来。
 *
 * 好在每笔订单都留了完整异步通知原文（[com.juge.lklpay.domain.PayOrder.notifyRaw]），
 * 其中就带着 `buyer_open_id=...`。本组件在启动时把它提取出来补进订单，
 * 让「历史订单 + 新代码」也能被找回命中。
 *
 * ## 为什么做成启动时自动跑，而不是一次性 SQL
 *
 * 一次性 SQL 只解决「我此刻知道的那几笔」；而这次故障的教训正是
 * 「数据缺了一个字段，但所有自检都报正常」。做成幂等的启动任务后：
 *   - 任何时期遗漏的订单（比如某次 notify 解析又出问题）下次重启就自动补上
 *   - 不需要人记得去执行一次脚本
 *
 * 幂等性来自 `where buyer_open_id is null`：已回填过的永远不会被改动，
 * 重复启动零成本（空结果集直接返回）。
 */
@Component
class BuyerOpenIdBackfill(
    @PersistenceContext private val em: EntityManager,
    private val applicationContext: org.springframework.context.ApplicationContext,
) {

    private val log = LoggerFactory.getLogger(BuyerOpenIdBackfill::class.java)

    /**
     * 启动就绪后回填一次。
     *
     * 放在 [ApplicationReadyEvent] 而不是 `@PostConstruct`：
     * 后者在 Bean 初始化阶段执行，此时事务基础设施与连接池可能还没完全就绪；
     * 且启动失败会被误认为「应用起不来」，而回填失败其实不该阻止服务启动 ——
     * 它只是补数据，付不了款才是大事。
     */
    @EventListener(ApplicationReadyEvent::class)
    fun onReady() {
        // ⚠️ 必须经代理调用，不能在同一个 Bean 里直接 this.backfill()。
        //
        // 自调用会绕过 Spring 的事务代理，@Transactional 形同虚设 —— 于是
        // 实体虽然被改了字段，脏检查却永不 flush，事务提交后一个字都没落库，
        // 日志还会老老实实打「已回填 N 笔」。这与同一天踩到的
        // WebPayTokenService.peekOrderNo 是同一类错误：**注解写了 ≠ 代理生效**。
        //
        // 第一次上线就撞上了：日志报回填 1 笔，库里 buyer_open_id 仍是 null。
        // 所以这里显式取代理对象再调。
        runCatching {
            val self = applicationContext.getBean(BuyerOpenIdBackfill::class.java)
            self.backfill()
        }.onFailure {
            log.error("买家 open_id 回填失败（不影响收款，下次启动会重试）", it)
        }
    }

    /**
     * 从留档通知里抽出 open_id 并写回订单。
     *
     * @return 本次回填的订单数
     */
    @Transactional
    fun backfill(): Int {
        // 只处理「已支付 + 缺 open_id + 有留档」的订单：
        //   - 未支付的订单没有买家，补了也没用
        //   - 没有 notify_raw 的无从提取，留着等人工
        val candidates = em.createQuery(
            """
            select o from PayOrder o
             where o.buyerOpenId is null
               and o.notifyRaw is not null
               and o.status = :paid
            """,
            com.juge.lklpay.domain.PayOrder::class.java,
        )
            .setParameter("paid", com.juge.lklpay.domain.PayOrder.STATUS_PAID)
            .resultList

        if (candidates.isEmpty()) return 0

        var filled = 0
        for (order in candidates) {
            val openId = extractOpenId(order.notifyRaw) ?: continue
            order.buyerOpenId = openId
            filled += 1
        }

        if (filled > 0) {
            // 不逐条 save：这些实体已在持久化上下文里，脏检查会在事务提交时统一 flush。
            // 日志只打数量与订单号，不打 open_id 明文（它是用户标识）。
            log.info("已回填 {} 笔历史订单的买家 open_id（订单号：{}）", filled,
                candidates.take(filled).joinToString(",") { Sensitive.safeLog(it.outTradeNo) })
        }
        return filled
    }

    companion object {
        /**
         * 从 `a=1&b=2&buyer_open_id=066...&c=3` 形态的留档里取值。
         *
         * 用正则而不是 split("&") 再找：留档里的 fund_bill_list 等字段本身含 `&`，
         * 也含 URL 编码过的内容，整体解析反而更脆。open_id 的字符集是
         * 字母数字（支付宝当前口径），按它收边最稳。
         */
        private val OPEN_ID = Regex("""(?:^|&)buyer_open_id=([A-Za-z0-9]+)""")

        fun extractOpenId(notifyRaw: String?): String? {
            if (notifyRaw.isNullOrBlank()) return null
            return OPEN_ID.find(notifyRaw)?.groupValues?.getOrNull(1)?.takeIf { it.isNotBlank() }
        }
    }
}
