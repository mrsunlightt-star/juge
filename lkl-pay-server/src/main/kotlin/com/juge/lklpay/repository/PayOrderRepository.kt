package com.juge.lklpay.repository

import com.juge.lklpay.domain.PayOrder
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface PayOrderRepository : JpaRepository<PayOrder, String> {

    /** 找回激活：按支付宝用户 ID 反查其历史订单（2026-11 之前的存量数据） */
    fun findByBuyerUserId(buyerUserId: String): List<PayOrder>

    /**
     * 找回激活：按支付宝 **open_id** 反查其历史订单。
     *
     * 这条是当前真正生效的入口 —— 支付宝自 2026-11-26 起在异步通知与查单里
     * 都不再返回 buyer_user_id，只返回 buyer_open_id。仍保留 [findByBuyerUserId]
     * 是为了让调整之前买过的老用户依然能找回。
     */
    fun findByBuyerOpenId(buyerOpenId: String): List<PayOrder>

    /**
     * 完整凭证兑换：用凭证里的 `paidAt` 缩小候选订单，再用 buyerHash 精确匹配。
     *
     * 凭证里刻意不带订单号（订单号能直接换凭证，不该出现在客户端可保存的字符串里），
     * 所以先按付款时间取候选，再由调用方逐笔核对 buyerHash 与商品/金额。
     * 同一毫秒同一买家出现多笔订单的概率极低；即使出现，调用方也会优先选 PAID 的那笔。
     */
    fun findByPaidAt(paidAt: Long): List<PayOrder>

    /**
     * 原子地把订单从 [created] 置为 [paid]（compare-and-set）。
     *
     * 支付宝会对同一笔订单并发重投通知，服务端也可能同时被查单接口触发。
     * 「先读状态再改」在两个事务里都会读到 CREATED，导致重复发货；
     * 把状态作为 WHERE 条件后，只有一个 UPDATE 能命中（返回 1），另一个返回 0。
     *
     * clearAutomatically：批量 UDPATE 不走持久化上下文，必须清掉缓存的旧实体，
     * 否则紧随其后的 findById 会读到过期的状态。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update PayOrder o
           set o.status = :paid,
               o.paidAt = :paidAt,
               o.tradeNo = :tradeNo,
               o.buyerUserId = :buyerUserId,
               o.buyerOpenId = :buyerOpenId,
               o.buyerLogonId = :buyerLogonId,
               o.notifyRaw = :notifyRaw
         where o.outTradeNo = :outTradeNo
           and o.status = :created
        """
    )
    fun markPaidIfCreated(
        outTradeNo: String,
        paid: String,
        created: String,
        paidAt: Long,
        tradeNo: String?,
        buyerUserId: String?,
        buyerOpenId: String?,
        buyerLogonId: String?,
        notifyRaw: String?,
    ): Int

    /**
     * 把**已关闭**的订单升级为已支付（TRADE_CLOSED 与付款通知的竞态兜底）。
     *
     * 背景：`markPaidIfCreated` 与 `markClosedIfCreated` 争同一个 `CREATED` 状态。
     * 若「超时关闭」先提交（用户在第 119 分钟付款、支付宝的 TRADE_CLOSED 与
     * TRADE_SUCCESS 几乎同时到达），`markPaid` 会拿到 NotPaid，而 notify 分支
     * 仍然回 "success" —— 支付宝于是不再重投，这笔**真实付款**永久停在 CLOSED，
     * 用户的 PRO 永远开不了，且没有任何自动补偿。
     *
     * PaymentConcurrencyTest 里的 `T_CLOSE_WINS` 曾把这个竞态当作期望行为固化，
     * 那是错的：幂等要求的是「同一结果的重复到达只生效一次」，
     * 不是「先到的终态永久压制后到的相反终态」。
     *
     * 这里给出一条受控的上行通道：only CLOSED → PAID，且仍要求金额已核对
     * （调用方在 markPaid 里先校验金额才会走到这）。CREATED → PAID 仍走原 CAS。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update PayOrder o
           set o.status = :paid,
               o.paidAt = :paidAt,
               o.tradeNo = :tradeNo,
               o.buyerUserId = :buyerUserId,
               o.buyerOpenId = :buyerOpenId,
               o.buyerLogonId = :buyerLogonId,
               o.notifyRaw = :notifyRaw
         where o.outTradeNo = :outTradeNo
           and o.status = :closed
        """
    )
    fun markPaidIfClosed(
        outTradeNo: String,
        paid: String,
        closed: String,
        paidAt: Long,
        tradeNo: String?,
        buyerUserId: String?,
        buyerOpenId: String?,
        buyerLogonId: String?,
        notifyRaw: String?,
    ): Int

    /**
     * 退款落库（CAS）：只允许 PAID → REFUNDED。
     *
     * 退款本身在支付宝商户后台人工发起；本方法只负责把本地订单标成终态、
     * 让 `isProEntitling` 从此拒绝它，防止「退款到账后用同一笔订单的激活码激活」。
     * 已激活的本地凭证无法远程撤回（见 PayOrder 注释）。
     *
     * @return 1 = 本次标记成功；0 = 订单不是 PAID（不存在 / 未支付 / 已退款）
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update PayOrder o
           set o.status = :refunded
         where o.outTradeNo = :outTradeNo
           and o.status = :paid
        """
    )
    fun markRefundedIfPaid(outTradeNo: String, refunded: String, paid: String): Int

    /** 闭单同样用 CAS，不能让读到 CREATED 的旧实体覆盖已经提交的付款。 */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update PayOrder o set o.status = :closed
         where o.outTradeNo = :outTradeNo and o.status = :created
        """
    )
    fun markClosedIfCreated(outTradeNo: String, closed: String, created: String): Int

    /**
     * 删除长期未支付的僵尸订单。
     *
     * 只删 CREATED：PAID 是资产凭证不能动，CLOSED 是争议处理需要的留档。
     * 用 JPQL 批量 DELETE 而非查出实体逐个删，避免把几十万行拉进持久化上下文。
     */
    @Modifying(clearAutomatically = true)
    @Query(
        """
        delete from PayOrder o
         where o.status = :created
           and o.createdAt < :before
        """
    )
    fun deleteStaleCreated(created: String, before: Long): Int
}
