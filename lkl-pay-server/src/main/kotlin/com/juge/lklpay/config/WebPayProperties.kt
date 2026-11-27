package com.juge.lklpay.config

import org.springframework.boot.context.properties.ConfigurationProperties

/**
 * 网页收银台（手机网站支付）的站点相关配置。
 *
 * 为什么单独一个类而不是塞进 [AlipayProperties]：
 * 换支付产品时（网页 → App 内），站点地址仍然有效，不该跟着一起改；
 * 反过来，换域名时必须改的是这里，不是支付宝密钥那一组。
 */
@ConfigurationProperties(prefix = "webpay")
data class WebPayProperties(
    /** 站点根地址，用于拼回跳与退出的绝对 URL。必须 https */
    var siteBaseUrl: String = "https://puretxt.cn",

    /** 付款完成后回跳的相对路径（站点内路径，服务端会拼成绝对地址） */
    var returnPath: String = "/pay-result.html",

    /** 用户在收银台点「放弃支付」时的回跳路径 */
    var quitPath: String = "/buy.html",

    /**
     * 是否开放网页收银台。
     *
     * 默认关闭 —— 手机网站支付尚未签约时，`alipay.trade.wap.pay` 会返回
     * 「未签约」错误。与其让用户点了支付收到一句看不懂的报错，
     * 不如让接口直接回 503 并说明「该通道暂未开通」，前端也能给出准确提示。
     * 签约通过后把它置 true 即生效，不需要改代码。
     */
    var enabled: Boolean = false,
)
