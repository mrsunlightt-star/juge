package com.juge.lklpay.repository

import com.juge.lklpay.domain.EntitlementBinding
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Modifying
import org.springframework.data.jpa.repository.Query

interface EntitlementBindingRepository : JpaRepository<EntitlementBinding, String> {

    fun findByDeviceKeyHash(deviceKeyHash: String): List<EntitlementBinding>

    /**
     * 首次占用（compare-and-set）。
     *
     * 只有「这一行还不存在」时插入才成功。并发两台设备同时激活同一份订单时，
     * 数据库主键保证只有一个 INSERT 成功，另一个拿到 0 —— **不能**先 `findById`
     * 再 `save`：两步之间没有任何互斥，两个请求都会看到「不存在」。
     *
     * 用原生 INSERT ... WHERE NOT EXISTS 而不是 `save()`：
     * `save()` 在实体带主键时走的是 merge（先查再插），拿到的是
     * 「覆盖」而不是「占位」，正好是本表最不该允许的语义。
     *
     * @return 1 = 本次占位成功；0 = 已被占用
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query(
        value = """
        insert into entitlement_binding
            (out_trade_no, device_key_hash, bound_at, rebind_count)
        select :outTradeNo, :deviceKeyHash, :now, 0
         where not exists (
               select 1 from entitlement_binding b where b.out_trade_no = :outTradeNo
         )
        """,
        nativeQuery = true,
    )
    fun bindIfAbsent(outTradeNo: String, deviceKeyHash: String, now: Long): Int

    /**
     * 换机迁移（受控改写）。
     *
     * 条件里带 `where device_key_hash = :expectedCurrent`，让「读到旧值」与
     * 「写回新值」之间发生的并发换机不会互相覆盖：第二个请求的 CAS 返回 0，
     * 由调用方决定是「已经迁过了」还是「状态不对」。
     *
     * @return 1 = 本次迁移成功；0 = 当前占用者已不是预期值
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("""
        update EntitlementBinding b
           set b.prevDeviceKeyHash = b.deviceKeyHash,
               b.deviceKeyHash = :newDeviceKeyHash,
               b.reboundAt = :now,
               b.rebindCount = b.rebindCount + 1
         where b.outTradeNo = :outTradeNo
           and b.deviceKeyHash = :expectedCurrent
    """)
    fun rebindIfCurrent(outTradeNo: String, expectedCurrent: String, newDeviceKeyHash: String, now: Long): Int
}
