package com.juge.lklpay.service

import com.juge.lklpay.config.PayProperties
import com.juge.lklpay.domain.PayOrder
import com.juge.lklpay.repository.PayOrderRepository
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Service
import org.springframework.transaction.annotation.Transactional
import java.math.BigDecimal

/**
 * 订单落库与状态流转。
 *
 * 支付结果的三个来源（异步通知、主动查单、客户端同步回调）都可能重复到达，
 * 且顺序无法保证，因此所有状态变更必须幂等。
 *
 * 权益归属**不在本类处理**：PRO 绑的是付款人的支付宝用户号
 * （[PayOrder.buyerUserId]），由 App 侧「找回已购」凭同一账号核验后自行激活。
 * 服务端只负责把「这笔钱是谁付的」忠实记下来。
 */
@Service
class PayOrderService(
    private val orders: PayOrderRepository,
    private val payProperties: PayProperties,
) {

    private val log = LoggerFactory.getLogger(PayOrderService::class.java)

    @Transactional
    fun recordCreated(
        outTradeNo: String,
        productId: String,
        subject: String,
        amountFen: Long,
        /**
         * App 内下单时带来的设备标识哈希（`?dk=`）。纯网页流程为 null。
         * 只存哈希，结果页用它签发绑定设备的完整凭证。
         */
        checkoutDeviceKeyHash: String? = null,
    ): PayOrder =
        orders.save(
            PayOrder(
                outTradeNo = outTradeNo,
                productId = productId,
                subject = subject,
                amountFen = amountFen,
                createdAt = System.currentTimeMillis(),
                checkoutDeviceKeyHash = checkoutDeviceKeyHash,
            )
        )

    fun find(outTradeNo: String): PayOrder? = orders.findById(outTradeNo).orElse(null)

    /**
     * 找回入口：按支付宝用户号反查其已支付订单。
     *
     * 三重过滤，缺一不可：
     *   1. 只返回 PAID —— CREATED / CLOSED 不能用来恢复权益，
     *      否则用户凭一个「创建过但没付钱」的订单号就能骗到 PRO
     *   2. 只认 productId == [PRODUCT_ID] —— 之前不筛商品：
     *      只要这个 user_id 买过任何东西（哪怕是将来上架的 1 元小商品），
     *      都能凭它解锁 PRO。产品目录一旦不止一个 SKU，这就是资损口子
     *   3. 只认 amountFen == 该商品的目录价 —— 历史遗留的错价单（曾按 1.99 售出）
     *      不能顺手升级成 3.99 的权益判定依据，也让「金额被改过的异常单」无法恢复权益
     *
     * 三者都是内存里对已取回的集合做 filter。集合本身由 buyer_user_id 索引收窄，
     * 单用户的历史订单量是常数级，不值得再往 SQL 里塞条件。
     */
    fun findPaidByBuyer(buyerUserId: String): List<PayOrder> {
        val expectedFen = payProperties.products[PRODUCT_ID]?.amountFen
        return orders.findByBuyerUserId(buyerUserId).filter { isProEntitling(it, expectedFen) }
    }

    /**
     * 找回激活：按支付宝 **open_id** 反查。
     *
     * 2026-11-26 起支付宝不再下发 buyer_user_id，只有 open_id，
     * 因此这是当前唯一真正能命中的入口。为兼容调整前的老订单，
     * 调用方应同时用 [findPaidByBuyer] 查一次 user_id 再合并结果。
     */
    fun findPaidByBuyerOpenId(buyerOpenId: String): List<PayOrder> {
        val expectedFen = payProperties.products[PRODUCT_ID]?.amountFen
        return orders.findByBuyerOpenId(buyerOpenId).filter { isProEntitling(it, expectedFen) }
    }

    /**
     * 完整凭证兑换：按凭证里的 `paidAt` + `buyerHash` 找候选订单。
     *
     * 这里**不**过滤状态与商品：调用方需要区分「没找到」「找到了但已退款」
     * 「找到了且仍可授权」三种情况，退款要给出明确文案，不能混成「凭证无效」。
     * 商品/金额/状态仍由 [isProEntitling] 判定，本方法只负责身份匹配。
     */
    fun findForCredential(paidAt: Long, buyerHash: String): List<PayOrder> {
        if (paidAt <= 0L || buyerHash.isBlank()) return emptyList()
        return orders.findByPaidAt(paidAt).filter { order ->
            // 与 EntitlementIssuanceService 的 buyerIdentity 口径一致：
            // 历史订单没有 buyerUserId 时，签发用的是订单号。
            //
            // 同时试 buyerUserId 与 outTradeNo：订单可能在签发之后才补上 buyerUserId
            // （异步通知/回填），此时凭证里的 buyerHash 是按订单号算的；
            // 只认当前 buyerUserId 会把一份真凭证判成「找不到订单」。
            listOfNotNull(order.buyerUserId?.takeIf { it.isNotBlank() }, order.outTradeNo)
                .any { EntitlementSigner.sha256Hex(it) == buyerHash }
        }
    }

    /**
     * 幂等地把订单置为已支付。异步通知与主动查单共用此入口。
     *
     * 三处防护：
     *   1. 状态变更走带条件的 UPDATE（compare-and-set）——同一订单支付宝会在 25 小时内重投多次，
     *      且可能并发到达；只有 affected rows = 1 的那次才真正完成流转
     *   2. 金额核对——下单金额由服务端商品目录决定，客户端无法篡改；
     *      金额不符只可能是自身缺陷或伪造通知，一律拒绝置为已支付
     *   3. 买家标识只在首次流转时写入，重投不会覆盖；且 [buyerLogonId] 入库前脱敏
     */
    @Transactional
    fun markPaid(
        outTradeNo: String,
        tradeNo: String?,
        buyerUserId: String?,
        buyerLogonId: String?,
        paidAmountYuan: String?,
        notifyRaw: String? = null,
        /**
         * 支付宝 open_id。**当前权益归属的唯一可用依据** ——
         * 支付宝自 2026-11-26 起不再下发 buyer_user_id，
         * 不传这个参数的话订单存不下任何可用于找回的买家标识。
         */
        buyerOpenId: String? = null,
    ): MarkPaidOutcome {
        val order = orders.findById(outTradeNo).orElse(null)
            ?: return MarkPaidOutcome.OrderMissing

        // 退款后 25 小时内仍可能收到支付宝的 TRADE_SUCCESS 重投。退款是终态，
        // 不能再被成功通知覆盖；按「已处理」忽略，避免刷出“需人工核查”的假告警。
        if (order.status == PayOrder.STATUS_REFUNDED) {
            return MarkPaidOutcome.AlreadyPaid
        }

        // 已付款也必须核对本次结果的金额，不能让幂等分支绕过查询的校验闸门。
        val paidFen = yuanToFen(paidAmountYuan)
        if (paidFen == null) {
            // 金额缺失/解析失败时绝不放行：防改价是最后一道闸，没有「跳过核对」的安全分支
            log.error(
                "支付结果缺少可解析金额，拒绝置为已支付 outTradeNo={} totalAmount={}",
                Sensitive.safeLog(outTradeNo), Sensitive.safeLog(paidAmountYuan),
            )
            return MarkPaidOutcome.AmountMissing
        }
        if (paidFen != order.amountFen) {
            log.error(
                "支付金额与订单不符，拒绝置为已支付 outTradeNo={} 订单={}分 实付={}分",
                Sensitive.safeLog(outTradeNo), order.amountFen, paidFen,
            )
            return MarkPaidOutcome.AmountMismatch
        }
        if (order.status == PayOrder.STATUS_PAID) {
            return MarkPaidOutcome.AlreadyPaid
        }

        val now = System.currentTimeMillis()
        val nextTradeNo = tradeNo?.takeIf { it.isNotBlank() } ?: order.tradeNo
        val nextBuyerUserId = buyerUserId?.takeIf { it.isNotBlank() } ?: order.buyerUserId
        val nextBuyerOpenId = buyerOpenId?.takeIf { it.isNotBlank() } ?: order.buyerOpenId
        // 脱敏只在写入这一处做，两个调用方（notify / query）都覆盖到了
        val nextLogonId = Sensitive.maskLogonId(buyerLogonId) ?: order.buyerLogonId
        val nextNotifyRaw = notifyRaw?.let { Sensitive.maskNotifyRaw(it).take(4000) } ?: order.notifyRaw

        // compare-and-set：只有把状态从 CREATED 改成 PAID 的那一次才继续发货
        var affected = orders.markPaidIfCreated(
            outTradeNo = outTradeNo,
            paid = PayOrder.STATUS_PAID,
            created = PayOrder.STATUS_CREATED,
            paidAt = now,
            tradeNo = nextTradeNo,
            buyerUserId = nextBuyerUserId,
            buyerOpenId = nextBuyerOpenId,
            buyerLogonId = nextLogonId,
            notifyRaw = nextNotifyRaw,
        )

        // 已关闭的订单允许「上行」为已支付。
        //
        // 竞态：订单在第 119 分钟付款，支付宝的 TRADE_CLOSED（超时关单）与
        // TRADE_SUCCESS 几乎同时到达。若关闭先提交，上面那条 CAS 会命中 0 行，
        // 而 notify 分支仍然回 "success" —— 支付宝不再重投，这笔真实付款永久停在
        // CLOSED，用户 PRO 永远开不了。这里补一条受控的 CLOSED → PAID 通道。
        //
        // 安全性：走到这里金额已经核对通过（上面 AmountMissing/AmountMismatch 已拦），
        // 且只在 CLOSED 上生效，不影响未支付订单的正常关闭。
        if (affected == 0 && order.status == PayOrder.STATUS_CLOSED) {
            affected = orders.markPaidIfClosed(
                outTradeNo = outTradeNo,
                paid = PayOrder.STATUS_PAID,
                closed = PayOrder.STATUS_CLOSED,
                paidAt = now,
                tradeNo = nextTradeNo,
                buyerUserId = nextBuyerUserId,
                buyerOpenId = nextBuyerOpenId,
                buyerLogonId = nextLogonId,
                notifyRaw = nextNotifyRaw,
            )
            if (affected > 0) {
                log.warn(
                    "已关闭订单收到有效付款，已升级为已支付（需人工复核是否符合预期） outTradeNo={} amountFen={}",
                    Sensitive.safeLog(outTradeNo), order.amountFen,
                )
            }
        }

        if (affected == 0) {
            // CAS 失败也可能是订单已删除，只有重新确认 PAID 才算幂等成功。
            return unchangedOutcome(outTradeNo)
        }

        // 批量 UPDATE 已清掉持久化上下文；违反事务内状态不变量时回滚，不能报告成功。
        val paidOrder = checkNotNull(orders.findById(outTradeNo).orElse(null))
        check(paidOrder.status == PayOrder.STATUS_PAID)

        log.info(
            // buyerHash 而非 buyerUserId：用户号是权益归属的唯一依据，
            // 明文进日志等于把「谁买过」写进一个 0644、保留 14 天的文件。
            // buyerHash 与权益凭证 payload 里的字段同名同算法，可直接对照排查。
            "订单已置为已支付 outTradeNo={} tradeNo={} buyerHash={} amountFen={}",
            outTradeNo, paidOrder.tradeNo, Sensitive.buyerHash(paidOrder.buyerUserId), order.amountFen,
        )
        return MarkPaidOutcome.Marked
    }

    /**
     * 退款落库：PAID → REFUNDED（CAS）。
     *
     * 退款动作本身在支付宝商户后台完成，这里只标记终态，让 `isProEntitling`
     * 以后拒绝这笔订单。调用方还应同步作废兑换码（见 AdminController `/refund`）。
     *
     * @return true = 本次标记成功；false = 订单不存在或不是 PAID
     */
    @Transactional
    fun markRefunded(outTradeNo: String): Boolean {
        val affected = orders.markRefundedIfPaid(
            outTradeNo = outTradeNo,
            refunded = PayOrder.STATUS_REFUNDED,
            paid = PayOrder.STATUS_PAID,
        )
        if (affected > 0) {
            log.warn(
                "订单已标记为退款 outTradeNo={}（退款在支付宝后台执行；兑换码与权益资格已失效）",
                Sensitive.safeLog(outTradeNo),
            )
            return true
        }
        val current = orders.findById(outTradeNo).orElse(null)
        if (current?.status == PayOrder.STATUS_REFUNDED) return true
        log.warn(
            "退款标记未生效：订单不是已支付状态 outTradeNo={} status={}",
            Sensitive.safeLog(outTradeNo),
            Sensitive.safeLog(current?.status),
        )
        return false
    }

    /** 交易关闭（超时未付或用户主动关闭），未支付过的订单才需要落状态 */
    @Transactional
    fun markClosed(outTradeNo: String): MarkPaidOutcome {
        val affected = orders.markClosedIfCreated(outTradeNo, PayOrder.STATUS_CLOSED, PayOrder.STATUS_CREATED)
        if (affected == 0) return unchangedOutcome(outTradeNo)
        log.info("订单已置为已关闭 outTradeNo={}", outTradeNo)
        return MarkPaidOutcome.Marked
    }

    /**
     * 清理长期未支付的僵尸订单。
     *
     * 之前 `recordCreated` 只写不删：每来一次下单请求就多一行 CREATED，
     * 且没有任何清理任务。一个被刷的下单接口可以在几小时内把这个表撑到几十万行，
     * 而其中绝大多数永远不会变成 PAID。
     *
     * @return 删除行数
     */
    @Transactional
    fun cleanupStaleCreated(olderThanMillis: Long): Int {
        val removed = orders.deleteStaleCreated(PayOrder.STATUS_CREATED, System.currentTimeMillis() - olderThanMillis)
        if (removed > 0) log.info("已清理 {} 笔长期未支付的僵尸订单", removed)
        return removed
    }

    /** 只能在清理过旧实体的 CAS 之后调用，避免把并发闭单误报为付款成功。 */
    private fun unchangedOutcome(outTradeNo: String): MarkPaidOutcome {
        val current = orders.findById(outTradeNo).orElse(null) ?: return MarkPaidOutcome.OrderMissing
        return if (current.status == PayOrder.STATUS_PAID) MarkPaidOutcome.AlreadyPaid else MarkPaidOutcome.NotPaid
    }

    /** 解析「元」为「分」；非整分或溢出不能截断成一个恰好匹配订单的金额。 */
    private fun yuanToFen(yuan: String?): Long? {
        if (yuan.isNullOrBlank()) return null
        return runCatching { BigDecimal(yuan).movePointRight(2).longValueExact() }.getOrNull()
    }

    enum class MarkPaidOutcome {
        /** 本次成功流转状态（markPaid 为 PAID，markClosed 为 CLOSED） */
        Marked,

        /** 已确认是 PAID，幂等短路 */
        AlreadyPaid,

        /** 未能转为 PAID（如 CLOSED），绝非支付成功 */
        NotPaid,

        /** 本地无此订单，需人工核查 */
        OrderMissing,

        /** 金额不符，需人工介入 */
        AmountMismatch,

        /** 支付结果缺少可解析金额，需人工介入 */
        AmountMissing,
    }

    companion object {
        /** 唯一的 PRO 商品 ID，与 application.yml 的 pay.products 键一致 */
        const val PRODUCT_ID = "pro_permanent"

        /**
         * 「这笔订单是否足以支撑一份 PRO 权益」——**两条签发路径共用的唯一判据**。
         *
         * 抽出来的原因：`/recover` 一直有三重过滤（PAID + 商品 + 金额），
         * 而 `/query` 的 confirmedPaidFields 只判了 `status == PAID`。
         * 现在只有一个 SKU，两条路径恰好等价；但一旦上第二个商品——哪怕是个 1 元小商品——
         * 买它就能在 `/query` 换到 PRO 凭证，这是典型的「加商品时才炸」的资损口子。
         *
         * 写成 companion 的**纯函数**（而不是实例方法）有两个好处：
         *   - 两条路径共用同一实现，将来加 SKU 只改这一处；
         *   - 可以被直接单测，不需要 mock 整个 service。
         *
         * ## 改价会让旧订单失效（2026-11-28 确认，有意保留）
         *
         * `amountFen == expectedFen` 用的是**当前**目录价，所以调价之后，
         * 按旧价成交的订单不再满足条件（找回时会查不到可签发的权益）。
         *
         * 2026-11-28 定价从 ￥3.99 调到 ￥2.99 时确认过这个后果：库里按旧价成交的
         * 只有 1 笔（开发者自己的联调首单），因此**不做兼容**——为 1 个不需要被保护的
         * 对象在资损入口上加永久分支，收益为负。
         *
         * 将来若真有按旧价成交的外部订单，正确做法是引入历史价表；
         * **不要**改成 `paidAt < 某时刻` 的时间窗判据 —— 它会在下一次调价时再次失效，
         * 也覆盖不了灰度期「同一时刻两种价格」的情形。
         * 详见 `deploy/MIGRATION-2026-11-28.md` 第 5 节。
         *
         * @param expectedFen 当前目录价；为空表示商品目录里还没有该商品（此时不校验金额，
         *                    与原先 `expectedFen == null` 的行为一致）
         */
        fun isProEntitling(order: PayOrder?, expectedFen: Long?): Boolean =
            order != null &&
                order.status == PayOrder.STATUS_PAID &&
                order.productId == PRODUCT_ID &&
                (expectedFen == null || order.amountFen == expectedFen)
    }
}
