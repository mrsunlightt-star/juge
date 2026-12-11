package com.juge.lklpay.repository

import com.juge.lklpay.domain.RedeemCode
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface RedeemCodeRepository : JpaRepository<RedeemCode, String> {

    fun findByOutTradeNo(outTradeNo: String): RedeemCode?

    /**
     * 一次性兑换（compare-and-set）。
     *
     * 只有把 redeemed_at 从 NULL 改成一个时间的那一次返回 1。
     * 「先查后写」在两个并发请求里都会看到 NULL，于是同一个码能换出两份权益——
     * 与 `PayOrderRepository.markPaidIfCreated`、`WebPayTokenRepository.consume`
     * 是同一类错误的同一个修法。
     *
     * 条件里同时校验 expires_at：过期码连「兑换」这一步都不该成功。
     *
     * @return 1 = 本次兑换成功；0 = 已被兑换或已过期
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update RedeemCode c
           set c.redeemedAt = :now
         where c.code = :code
           and c.redeemedAt is null
           and c.expiresAt > :now
        """
    )
    fun redeemIfUnused(code: String, now: Long): Int

    /**
     * 退款时作废这笔订单的兑换码。
     *
     * 把 expiresAt 置为当前时间而不是删除：保留一行记录，客服还能看到
     * 「这单曾有码、因退款失效」，同时 `redeem` / `orderNoIfRedeemed` 都会拒绝它。
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update RedeemCode c
           set c.expiresAt = :now
         where c.outTradeNo = :outTradeNo
        """
    )
    fun expireForOrder(outTradeNo: String, now: Long): Int

    /** 清理过期码，避免这张表单调增长 */
    @Modifying(clearAutomatically = true)
    @Query("delete from RedeemCode c where c.expiresAt < :before")
    fun deleteExpired(before: Long): Int
}
