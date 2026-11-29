package com.juge.app

import com.juge.app.pay.ProProduct
import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/**
 * 商品定义与服务端定价的一致性。
 *
 * ## 为什么值得一条测试
 *
 * 「展示价」是客户端常量，「扣款价」是服务端 `application.yml` 里的配置，两者之间
 * 没有任何编译期约束。项目历史上真的改过两次价（￥1.99 → ￥3.99 → ￥2.99），漏改展示价的
 * 后果是**应用商店判定「标价与实际支付金额不符」**——那是最难解释的一类下架原因。
 *
 * 单测跑在仓库内，两份值都够得着，所以直接对齐它们：漏改一侧就红。
 *
 * ## 为什么从 ProPurchaseTest 搬来
 *
 * 2026-11-27 App 内支付下线，`ProPurchase` 整个类被删除（下单、拉收银台、查单确认、
 * 待查订单队列都随之消失），但商品本身还在卖 —— 这条约束与支付通道无关，
 * 只与「界面上写的价」和「服务端收的钱」有关，因此跟着 [ProProduct] 一起搬过来。
 */
class ProProductTest {

    @Test
    fun `应用内展示价必须与服务端 amount-fen 一致`() {
        // Gradle 单测的工作目录可能是仓库根或 :app 模块目录，逐级向上找
        val yml = listOf(
            File("lkl-pay-server/src/main/resources/application.yml"),
            File("../lkl-pay-server/src/main/resources/application.yml"),
            File("../../lkl-pay-server/src/main/resources/application.yml"),
        ).firstOrNull { it.isFile }
            ?: error("找不到服务端 application.yml；当前工作目录=${File(".").absolutePath}")

        val amountFen = Regex("""amount-fen:\s*(\d+)""")
            .find(yml.readText())?.groupValues?.get(1)?.toLong()
            ?: error("application.yml 中缺少 amount-fen")

        val shown = Regex("""(\d+)\.(\d{2})""").find(ProProduct.PRICE_TEXT)
            ?: error("PRICE_TEXT 不是 ￥x.yy 形式: ${ProProduct.PRICE_TEXT}")
        val shownFen = shown.groupValues[1].toLong() * 100 + shown.groupValues[2].toLong()

        assertEquals(
            "展示价 ${ProProduct.PRICE_TEXT} 与服务端定价 $amountFen 分不一致，" +
                "改价时必须同时改 ProProduct.PRICE_TEXT 与 application.yml",
            amountFen,
            shownFen,
        )
    }

    @Test
    fun `商品 ID 与服务端商品目录的键一致`() {
        val yml = listOf(
            File("lkl-pay-server/src/main/resources/application.yml"),
            File("../lkl-pay-server/src/main/resources/application.yml"),
            File("../../lkl-pay-server/src/main/resources/application.yml"),
        ).firstOrNull { it.isFile } ?: error("找不到服务端 application.yml")

        // App 只传商品 ID、不传金额；键名漂移的后果是服务端回 400「未知商品」，
        // 而用户看到的是「下单失败，请稍后重试」——两边都对，就是买不了
        val text = yml.readText()
        assert(text.contains("${ProProduct.PRODUCT_ID}:")) {
            "服务端商品目录里没有 ${ProProduct.PRODUCT_ID}，App 传这个 ID 会被拒"
        }
    }
}
