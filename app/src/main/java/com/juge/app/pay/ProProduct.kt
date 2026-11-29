package com.juge.app.pay

/**
 * 在售商品的定义：商品 ID 与展示价。
 *
 * ## 为什么从 ProPurchase 里搬出来
 *
 * 2026-11-27 App 内支付（`alipay.trade.app.pay`）整体下线，`ProPurchase` 里
 * 90% 的代码（下单、拉收银台、查单确认、待查订单队列）随之删除。但**商品本身还在卖**，
 * 界面仍要显示价格、服务端仍要按商品目录定价 —— 这两个常量不该跟着一起消失。
 *
 * 留在 `ProPurchase` 里也不行：那个类已经不存在了，而 UI 层（顶栏胶囊、付费墙、
 * 会员状态卡）为了一句「￥2.99」去依赖一个支付流程类，本身就是错的分层。
 */
object ProProduct {

    /** 商品 ID，真实金额由服务端商品目录决定，App 不参与定价。 */
    const val PRODUCT_ID = "pro_permanent"

    /**
     * 仅用于界面展示的**本地兜底**文案。
     *
     * 权威价格只有一处：服务端 `pay.products.pro_permanent.amount-fen`。
     * 这里之所以还留一个常量，是因为付费墙在网络异常时也得显示点东西。
     * 改价时必须同时改这里与 application.yml —— 之前就出现过「App 写 ￥3.99、
     * 服务端 399 分、测试还停在 1.99」的三源不一致（2026-11-28 定价定为 ￥2.99 / 299 分）。
     * `ProProductTest` 会直接比对这两份值，漏改一侧就红。
     */
    const val PRICE_TEXT = "￥2.99"
}
