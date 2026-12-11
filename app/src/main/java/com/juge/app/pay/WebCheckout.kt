package com.juge.app.pay

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import com.juge.app.data.DeviceIdentity
import com.juge.app.data.TrialManager
import com.juge.app.net.ServerClient
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import timber.log.Timber

/**
 * 网页收银台（手机网站支付）的 App 侧对接。
 *
 * ## 为什么是「跳浏览器」而不是 App 内收银台
 *
 * App 支付（`alipay.trade.app.pay`）在支付宝侧要求「App 已上架」作为商户补全材料，
 * 而上架要求软著证书（审查 60 日）。2026-11-27 起 App 内支付**整体下线**，
 * 手机网站支付成为唯一通道 —— 它的材料清单只认营业执照 + ICP 备案 + 可访问的 H5 站点。
 *
 * ## 为什么用 Custom Tabs 而不是 WebView
 *
 * 支付宝的 H5 收银台会检测 WebView：部分版本直接拒绝渲染，另一些会尝试唤起
 * 支付宝 App，而「WebView 内唤起另一个 App」在国产 ROM 上极不稳定。
 * Custom Tabs 是浏览器级容器，收银台会当作普通浏览器处理，唤起链路正常，
 * 且用户能在地址栏看到真实域名（对支付场景是必要的信任信号）。
 *
 * 不需要引入 `androidx.browser`：Custom Tabs 的 Service Action 是约定好的
 * Intent（`android.support.customtabs.action.CustomTabsService`），
 * 直接用 `Intent.ACTION_VIEW` + 浏览器包名即可，省一个依赖。
 *
 * ## 完整链路
 *
 * ```
 * App 点「支付宝支付」
 *   → Custom Tabs 打开 https://puretxt.cn/buy.html?from=app
 *   → 付款
 *   → 支付宝回跳 https://puretxt.cn/pay-result.html?token=xxx&fromApp=1
 *   → 结果页自动跳 juge://activate?token=xxx
 *   → 系统唤起本 App（singleTask + onNewIntent）
 *   → [redeemByToken] 用 token 换凭证 → 验签落盘 → 已激活
 * ```
 *
 * 用户全程不需要看到、也不需要抄任何码。唯一的人工环节是浏览器问
 * 「是否打开句阁」时点允许。
 */
object WebCheckout {

    /**
     * 购买页地址。
     *
     * `from=app` 会让服务端把 `fromApp=1` 拼进回跳地址，结果页据此自动唤起本 App
     * 而不是展示激活码 —— 但那唤的是 `juge://activate`，正式包的身份。
     * 设计实验包（`jugelab://`）收不到，所以**不带**这个参数：结果页会正常展示
     * 16 位激活码，用户回实验包手动兑换。宁可不自动，也不要让用户对着
     * 「回到句阁激活」的提示等一个永远不会到的跳转。
     */
    fun checkoutUrl(siteBase: String = DEFAULT_SITE): String = checkoutUrl(null, siteBase)

    /**
     * 购买页地址，并带上本机设备标识的哈希（`dk`）。
     *
     * 为什么购买页需要它：结果页在浏览器里，本来没有设备标识，
     * 服务端只在「知道是哪台设备」时才签发完整凭证。把 `dk` 带进购买页、
     * 下单时存到订单上，结果页就能签出一份绑定本机的完整凭证——
     * 自动回跳失败时，用户可以复制粘贴它，而不是只能手抄 16 位码。
     *
     * 这个值只是随机数的 SHA-256，不是密钥、也不含硬件标识（见 [DeviceIdentity]）；
     * 即使出现在 URL / 浏览器历史里，也只能用来「认领一个设备位」，
     * 拿到凭证的前提仍然是服务端私钥签名。
     */
    fun checkoutUrl(context: Context?, siteBase: String = DEFAULT_SITE): String {
        val base = if (isDesignLab) "$siteBase/buy.html" else "$siteBase/buy.html?from=app"
        val deviceKey = context?.let { DeviceIdentity.deviceKeyHash(it) }?.takeIf { it.isNotBlank() }
            ?: return base
        val separator = if (base.contains('?')) '&' else '?'
        return "$base${separator}dk=${Uri.encode(deviceKey)}"
    }

    /**
     * 在 Custom Tabs 里打开付款页。
     *
     * 不用 `activity.startActivity` 直接开：那会跳出本 App 的进程，
     * 用户付完回来时本 Activity 可能已被回收 —— 虽然 token 兑换不依赖内存状态，
     * 但体验上会闪一次启动动画。Custom Tabs 与宿主共享进程，回退更顺。
     *
     * @return false 表示设备上没有可用的浏览器（极少见，但仍要给出提示）
     */
    fun openCheckout(activity: Activity, siteBase: String = DEFAULT_SITE): Boolean = try {
        val uri = Uri.parse(checkoutUrl(activity, siteBase))
        // CustomTabsService 的约定 Action。用 EXTRA_SESSION 之外的最简形式：
        // 只需要「在浏览器里打开这个 URL」，工具栏配色之类的属于锦上添花。
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            addCategory(Intent.CATEGORY_BROWSABLE)
            // 显式指定为「新任务」：从 Activity 上下文开始，否则某些 ROM 会在
            // 本 App 的任务栈里打开浏览器，返回行为会变得很奇怪
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        activity.startActivity(intent)
        true
    } catch (e: Exception) {
        Timber.e(e, "WebCheckout: 无法打开浏览器")
        false
    }

    // ==================== 深度链接回跳 ====================

    /**
     * 深度链接的 scheme，必须与 AndroidManifest 的 intent-filter 一致。
     *
     * 由构建类型注入（见 build.gradle.kts）：正式包 `juge`，设计实验包 `jugelab`。
     * 两版同机共存时，各自只认自己的 scheme，不会互相抢回跳。
     */
    val SCHEME: String = com.juge.app.BuildConfig.DEEP_LINK_SCHEME

    /**
     * 本构建类型是否是设计实验包。
     *
     * 实验包不参与官网付款回跳（官网只会唤起 `juge://activate`，那是正式包的身份），
     * 所以付款后不展示「正在等浏览器自动回来」那套状态，直接给激活码兑换入口。
     */
    val isDesignLab: Boolean = com.juge.app.BuildConfig.DESIGN_LAB

    /** 深度链接的 host */
    const val HOST = "activate"

    /**
     * 从启动 Intent 里取出 token。
     *
     * @return token；不是本 App 的深度链接、或没带 token 时返回 null
     */
    fun extractToken(intent: Intent?): String? {
        val data: Uri = intent?.data ?: return null
        if (!SCHEME.equals(data.scheme, ignoreCase = true)) return null
        if (!HOST.equals(data.host, ignoreCase = true)) return null
        return data.getQueryParameter("token")?.takeIf { it.isNotBlank() }
    }

    /**
     * 本次创建 Activity 该兑换哪一枚 token。
     *
     * 首次创建（[savedInstanceState] == null）才从启动 Intent 里取。宿主 Activity 没有声明
     * configChanges，旋转屏幕、切深色模式、进程被杀后回来都会重建，而系统每次都把
     * **同一个**启动 Intent 原样再送进来：重建时若照读，上一轮已经兑换过的 token 就会
     * 被再提交一遍——兑换失败过的用户每转一次屏就重新请求一次、同一个错误提示再弹一次。
     *
     * 所以重建时只认 [STATE_PENDING_TOKEN]：兑换一结束调用方就把待兑换的 token 清空，
     * 存下来的是 null；还没兑换完的（进程在兑换途中被杀）原样带回，回来接着兑换。
     * 运行中浏览器再次唤起走的是 onNewIntent，那是新的一次投递，不经过这里。
     */
    fun pendingToken(launchIntent: Intent?, savedInstanceState: Bundle?): String? =
        if (savedInstanceState == null) extractToken(launchIntent)
        else savedInstanceState.getString(STATE_PENDING_TOKEN)

    /** [android.app.Activity.onSaveInstanceState] 里存「尚未兑换完的 token」用的 key */
    const val STATE_PENDING_TOKEN = "pending_web_token"

    // ==================== token 兑换 ====================

    sealed interface Outcome {
        /** 已激活并落盘 */
        data object Activated : Outcome

        /**
         * token 已不可用：不存在、已过期，或结果页首次打开后的重试窗口（10 分钟）已过。
         * 服务端回 410 TOKEN_INVALID。
         */
        data object Expired : Outcome

        /** 订单还没确认付款（支付宝回调可能还在路上），稍后重试即可 */
        data object NotPaidYet : Outcome

        /**
         * 订单已关闭 / 用户放弃支付。
         *
         * 与 [NotPaidYet] 分开：这是终态，重试同一个 token 不会变好。
         * 早先所有非 PAID 都落到 [NotPaidYet]，用户取消付款后会被引导去反复重试。
         */
        data object Closed : Outcome

        /** 流程性失败 */
        data class Failed(val message: String) : Outcome
    }

    internal data class RedeemResult(
        val credential: String,
    )

    internal data class Dependencies(
        val redeem: suspend (String, String) -> Result<RedeemResult> = ::redeemRemote,
        /**
         * 本机设备标识。**可注入**是为了让纯逻辑测试不必造 Context。
         *
         * 生产路径读 [com.juge.app.data.DeviceIdentity]；测试给一个固定串。
         * 单独抽出来而不是在方法里直接调 DeviceIdentity，是因为这个参数决定
         * 「凭证绑到哪台设备」，测试必须能指定它。
         */
        val deviceKey: (Context?) -> String? = { context ->
            context?.let { com.juge.app.data.DeviceIdentity.deviceKeyHash(it) }
        },
        val activate: (Context?, String) -> Boolean = { context, credential ->
            requireNotNull(context) { "生产路径必须传入 Context" }
            TrialManager.getInstance(context).activateWithEntitlement(
                credential = credential,
                payMethod = TrialManager.PAY_METHOD_WEB,
            )
        },
    )

    /**
     * 用结果页带回的 token 换凭证并激活。
     *
     * 与 [WebPurchaseRedeem]（手输激活码）走同一个服务端接口 `/api/webpay/result`，
     * 区别只在凭据来源：这里是浏览器自动带回的 token，那边是用户手抄的码。
     * 两条路最终都落到「服务端签凭证 → 客户端验签落盘」，判据完全一致。
     */
    suspend fun redeemByToken(context: Context?, token: String): Outcome =
        redeemByToken(context, token, Dependencies())

    internal suspend fun redeemByToken(
        context: Context?,
        token: String,
        dependencies: Dependencies,
    ): Outcome {
        if (token.isBlank()) return Outcome.Expired

        // 设备标识：App 内流程（fromApp=1）带回 token 时，服务端据此签发
        // 绑定到本机的凭证。纯网页流程没有 App，也就不会走到这里。
        val deviceKey = withContext(Dispatchers.IO) { dependencies.deviceKey(context) }
        if (deviceKey.isNullOrBlank()) {
            return Outcome.Failed("无法读取本机设备信息，请更新到最新版本后重试")
        }

        val result = dependencies.redeem(token, deviceKey).getOrElse { e ->
            Timber.e(e, "WebCheckout: token 兑换失败")
            val api = e as? PayApi.ApiException
            return when (api?.code) {
                // 订单还没变成已支付：用户可能还没在支付宝里点确认就切回来了，
                // 或者结果页那边还没确认完。这是正常时序，不是错误 —— 单独成一类，
                // 让界面能把人领到「稍后再试」而不是「出错了」。
                CODE_NOT_PAID -> Outcome.NotPaidYet

                // 订单已关闭：终态，不能提示“稍后重试”。
                CODE_ORDER_CLOSED -> Outcome.Closed

                // 订单已退款：终态，也不该建议重试或找回（找回会把它过滤掉）。
                CODE_ORDER_REFUNDED -> Outcome.Failed("这笔订单已退款，无法激活会员")

                // 410：token 不存在 / 已过期 / 已过了结果页的重试窗口。按 code 判，
                // 不按文案里的「失效」二字猜 —— 文案一改，分支就悄悄失效了。
                PayApi.CODE_TOKEN_INVALID -> Outcome.Expired

                else -> Outcome.Failed(api?.message?.takeIf { it.isNotBlank() } ?: "激活失败，请稍后重试")
            }
        }

        return withContext(Dispatchers.IO) {
            if (dependencies.activate(context, result.credential)) Outcome.Activated
            else {
                Timber.e("WebCheckout: 服务端返回的凭证本地验签失败")
                Outcome.Failed("凭证校验失败，请更新到最新版本或联系客服")
            }
        }
    }

    private suspend fun redeemRemote(token: String, deviceKey: String): Result<RedeemResult> = withContext(Dispatchers.IO) {
        runCatching {
            val body = JSONObject().apply {
                put("token", token)
                put("deviceKey", deviceKey)
            }
            val resp = ServerClient.post("/api/webpay/result", body)
            if (!resp.isOk) throw PayApi.failure(resp, "激活失败，请稍后重试")

            val data = resp.body.getJSONObject("data")
            val status = data.optString("status")
            if (status != "PAID") {
                // CREATED：还没付款成功，支付宝回调可能还在路上，可重试。
                // CLOSED：订单已关闭，是终态；重试同一个 token 只会得到同一个答复。
                // 两者都用专门的异常让上层区分，不能合并成一句“稍后重试”。
                when (status) {
                    "CLOSED" -> throw PayApi.ApiException("订单未支付或已关闭", CODE_ORDER_CLOSED)
                    "REFUNDED" -> throw PayApi.ApiException("订单已退款", CODE_ORDER_REFUNDED)
                    else -> throw PayApi.ApiException("尚未收到付款确认", CODE_NOT_PAID)
                }
            }
            val credential = data.optString("credential")
            if (credential.isBlank()) {
                // deviceConflict = 这份权益已绑在另一台设备上（服务端明确告知）。
                // 换机必须走支付宝找回 —— 提示语要直接指向那条路，而不是让人重试。
                if (data.optBoolean("deviceConflict")) {
                    throw PayApi.ApiException(
                        "该会员已在另一台设备上激活。请在 App 内点「已购买过？用支付宝找回」迁移授权",
                        CODE_DEVICE_CONFLICT,
                    )
                }
                throw PayApi.ApiException("服务端暂时无法签发凭证，请稍后重试或联系客服")
            }
            RedeemResult(credential)
        }
    }

    private const val CODE_NOT_PAID = "NOT_PAID"

    /** 订单已关闭：终态，不再提示“稍后重试”。与 PayApi 的错误码空间分开。 */
    internal const val CODE_ORDER_CLOSED = "ORDER_CLOSED"

    /** 订单已退款：终态，退款订单不再满足权益条件。 */
    internal const val CODE_ORDER_REFUNDED = "ORDER_REFUNDED"

    private const val CODE_DEVICE_CONFLICT = "DEVICE_CONFLICT"

    private const val DEFAULT_SITE = "https://puretxt.cn"
}
