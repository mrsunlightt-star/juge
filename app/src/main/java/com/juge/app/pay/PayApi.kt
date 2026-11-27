
package com.juge.app.pay

import com.juge.app.net.ServerClient

/**
 * 支付服务端接口的**共用错误映射**。
 *
 * ## 为什么只剩这一件事
 *
 * 2026-11-27 App 内支付下线后，本类原先的三块内容各有了归宿：
 *
 * | 原内容 | 现在在哪 |
 * |---|---|
 * | `/api/alipay/create`、`/api/alipay/query` 的请求封装 | **已删除**（服务端端点一并下线） |
 * | 商品 ID / 展示价 | [ProProduct]（与支付流程无关，UI 层直接用） |
 * | 「HTTP 状态 + 响应体 → 带 code 的异常」 | 就是这里 |
 *
 * 剩下这层映射被三条**仍然存在**的链路共用：网页付款回跳（[WebCheckout]）、
 * 手输激活码（[WebPurchaseRedeem]）、换机找回（[AlipayRecovery]）。
 * 它们都在做同一件事：把服务端的 `{success:false, code, message}` 翻成
 * 「该退避重试」还是「该停手找客服」。三处各写一遍必然漂移 ——
 * 而漂移的代价是用户看到一句与实际原因无关的「失败，请重试」。
 */
object PayApi {

    /** 服务端明确返回的业务失败，message 为可直接展示给用户的中文提示 */
    class ApiException(message: String, val code: String = "") : Exception(message) {
        /** 429：本窗口调用次数超限，应当退避而不是当失败停手 */
        val isRateLimited: Boolean
            get() = code == CODE_RATE_LIMITED

        /** 503 CONFIG_UNAVAILABLE：服务端密钥没配好，重试无用，要联系客服 */
        val isConfigUnavailable: Boolean
            get() = code == CODE_CONFIG_UNAVAILABLE

        /** 503 RECOVERY_UNAVAILABLE：服务端未配置 alipay.pid，找回功能整体不可用 */
        val isRecoveryUnavailable: Boolean
            get() = code == CODE_RECOVERY_UNAVAILABLE
    }

    /**
     * 把「HTTP 状态 + 响应体」翻译成一个带 code 的异常。
     *
     * code 的优先级：响应体里的业务 code（服务端会带 RATE_LIMITED /
     * CONFIG_UNAVAILABLE / RECOVERY_UNAVAILABLE / CODE_INVALID），没有的话按状态码兜底。
     * 这一步是早先实现缺的：它把 429 和 200+success:false 当成同一件事，
     * 于是限流、配置缺失在客户端全都退化成「请稍后重试」。
     *
     * @param fallback 服务端没给 message 时的兜底文案（各链路语境不同，由调用方给）
     */
    fun failure(resp: ServerClient.Response, fallback: String): ApiException {
        val code = resp.code.ifBlank {
            when (resp.httpStatus) {
                429 -> CODE_RATE_LIMITED
                503 -> CODE_CONFIG_UNAVAILABLE
                410 -> CODE_TOKEN_INVALID
                else -> ""
            }
        }
        val message = resp.message.ifBlank {
            when (resp.httpStatus) {
                429 -> "操作过于频繁，请稍后再试"
                503 -> "服务暂时不可用，请稍后重试"
                else -> fallback
            }
        }
        return ApiException(message, code)
    }

    /** 调用过于频繁：应退避，不应判为失败 */
    const val CODE_RATE_LIMITED = "RATE_LIMITED"

    /** 服务端密钥/配置不可用：重试无用，让用户联系客服 */
    const val CODE_CONFIG_UNAVAILABLE = "CONFIG_UNAVAILABLE"

    /** 服务端未配置 alipay.pid：找回整体不可用 */
    const val CODE_RECOVERY_UNAVAILABLE = "RECOVERY_UNAVAILABLE"

    /** 结果页一次性 token 已失效（410） */
    const val CODE_TOKEN_INVALID = "TOKEN_INVALID"
}
