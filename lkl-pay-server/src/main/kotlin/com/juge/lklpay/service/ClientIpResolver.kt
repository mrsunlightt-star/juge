package com.juge.lklpay.service

import jakarta.servlet.http.HttpServletRequest
import org.slf4j.LoggerFactory
import org.springframework.stereotype.Component

/**
 * 来源 IP 解析（限流桶的 key 来源）。
 *
 * 从 `AlipayController` 里抽出来的原因：网页收银台（`WebPayController`）是第二个
 * 需要按 IP 限流的入口，两份 `clientIp()` 一定会漂移——限流这种东西，一处松就等于没有。
 *
 * ## 规则
 *
 * 只有在**直连对端是可信反代**（回环地址，即本机 nginx）时才采信转发头；
 * 否则一律用 TCP 层的 remoteAddr——安全组一旦被放开 8081，伪造 XFF 也绕不过限流。
 *
 * 采信时取 `X-Forwarded-For` 的**最后一个值**，而不是第一个：
 *   - nginx 按 `deploy/nginx-juge-api.conf` 覆写为 $remote_addr 时只有一个值，取哪个都对
 *   - 万一有人按旧文档写成 $proxy_add_x_forwarded_for（追加），最左值完全由客户端控制，
 *     任何人都能靠加一个请求头拿到无限配额；最后一个值才是 nginx 追加的真实来源
 */
@Component
class ClientIpResolver {

    private val log = LoggerFactory.getLogger(ClientIpResolver::class.java)

    /**
     * 「来源不可识别」的哨兵键。
     *
     * 不用 127.0.0.1：那会与真实回环请求混在一起，也无法在日志里一眼认出
     * 「这批请求其实没拿到 XFF」。
     */
    val unidentified: String = UNIDENTIFIED_CLIENT

    fun resolve(request: HttpServletRequest): String? {
        val direct = request.remoteAddr?.takeIf { it.isNotBlank() }
        if (direct == null || !isTrustedProxy(direct)) return direct

        request.getHeader("X-Forwarded-For")
            ?.split(",")
            ?.map { it.trim() }
            ?.lastOrNull { it.isNotEmpty() }
            ?.let { return it }

        request.getHeader("X-Real-IP")?.trim()?.takeIf { it.isNotEmpty() }?.let { return it }

        // 对端是回环，但没有任何转发头：nginx 忘了配 proxy_set_header X-Forwarded-For，
        // 或者有人本机直接 curl 127.0.0.1:8081。
        //
        // 直接返回 "127.0.0.1" 会让**全站共用一个桶**：所有真实用户被算成同一个地址，
        // 于是 query 的 60 次/分钟变成全局配额，任意一个用户刷满就把所有人挡在门外
        // （可用性事故，且看起来像「服务挂了」）。
        //
        // 这里改用一个不会与真实地址冲突的哨兵键，并单独放大配额——它的作用是
        // 「防止单机直连被无限刷」而不是「按用户限流」（此时根本分不出用户是谁）。
        // 真正的按 IP 限流依赖 nginx 正确传递 XFF，这在部署检查单里。
        log.warn("来源 IP 无法识别（回环直连且无转发头），限流退化为共享桶；请检查 nginx 的 X-Forwarded-For 配置")
        return unidentified
    }

    /** 可信反代：只认本机回环。以后若加 LB，把它的地址加进来。 */
    private fun isTrustedProxy(addr: String): Boolean =
        addr == "127.0.0.1" || addr == "0:0:0:0:0:0:0:1" || addr == "::1" || addr.startsWith("127.")

    companion object {
        const val UNIDENTIFIED_CLIENT = "unidentified-client"
    }
}
