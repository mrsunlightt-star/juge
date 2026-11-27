package com.juge.lklpay.repository

import com.juge.lklpay.domain.WebPayToken
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface WebPayTokenRepository : JpaRepository<WebPayToken, String> {

    fun findByOutTradeNo(outTradeNo: String): WebPayToken?

    /**
     * 一次性消费（compare-and-set）。
     *
     * 只有把 consumed_at 从 NULL 改成一个时间的那一次返回 1，其余返回 0。
     * 用「先读再写」在两个并发请求里都会读到 NULL，于是同一个 token 能换出两份凭证——
     * 这与 PayOrderRepository.markPaidIfCreated 是同一类错误的同一个修法。
     *
     * 条件里同时校验 expires_at：过期令牌连「消费」这一步都不该成功，
     * 否则会出现「过期了但仍被用掉、而使用方拿到的是过期结论」这种半状态。
     *
     * @return 1 = 本次消费成功；0 = 已被消费或已过期
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        """
        update WebPayToken t
           set t.consumedAt = :now
         where t.token = :token
           and t.consumedAt is null
           and t.expiresAt > :now
        """
    )
    fun consume(token: String, now: Long): Int

    /** 清理过期令牌（含未消费与已消费的），按时间批量删 */
    @Modifying(clearAutomatically = true)
    @Query("delete from WebPayToken t where t.expiresAt < :before")
    fun deleteExpired(before: Long): Int
}
