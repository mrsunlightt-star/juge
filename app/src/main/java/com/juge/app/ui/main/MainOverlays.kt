package com.juge.app.ui.main

import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.juge.app.ReminderWidgetProvider
import com.juge.app.data.LegalDocs
import com.juge.app.data.TrialManager
import com.juge.app.pay.PayFlow
import com.juge.app.ui.legal.LegalDocDialog

/**
 * 主界面之上的两个浮层：PRO 激活弹窗、协议全文弹窗。
 *
 * 权益既不绑设备也不绑账号，绑的是**付款人的支付宝账号**。
 * 所以这里只有两个动作：买（支付宝收银台）、已买过（支付宝授权核验）。
 * 没有任何登录态要维护，也就没有「换了手机登不上」这条失败路径。
 *
 * 声明顺序 = 窗口层级：协议全文最后声明——从付费墙里点协议要能盖住当前这一层。
 *
 * **流程本身不在这里跑**：收银台与授权都是阻塞调用，原先挂在
 * `activity.lifecycleScope` 上，旋转即中断（见 [PayFlow] 的类注释）。
 * 现在这里只做三件事：读 [PayFlow.state] 置忙、把点击转成 [PayFlow] 的启动调用、
 * 收 [PayFlow.events] 显示结果。
 */
@Composable
fun MainOverlays(
    showProDialog: Boolean,
    isActivated: Boolean,
    activity: ComponentActivity,
    onActivatedChange: (Boolean) -> Unit,
    onProDialogDismiss: () -> Unit,
    onRequestOpenPro: () -> Unit,
    showStatusDialog: Boolean,
    activationRecord: TrialManager.ActivationRecord?,
    isExportingQuotes: Boolean,
    onExportQuotes: () -> Unit,
    onStatusDismiss: () -> Unit,
    legalDoc: String?,
    onLegalDismiss: () -> Unit,
    /** 从付费墙里打开协议 / 隐私 / 客服（客服走系统邮件应用） */
    onOpenLegal: (String) -> Unit,
) {
    val context = LocalContext.current
    // collectAsStateWithLifecycle：界面不可见时停止收集。这里订阅的虽是进程级
    // StateFlow，但退到后台后每次状态变化仍会把重组排进主线程队列——不省内存，
    // 省的是不可见界面上的无用帧。真正不能在后台跑的是流程本身，那个在 PayFlow 里。
    val flowState by PayFlow.state.collectAsStateWithLifecycle()
    val isRecovering = flowState == PayFlow.State.Recovering
    val isRedeeming = flowState == PayFlow.State.Redeeming

    // 兑换弹窗的输入与错误都提到这里：错误要显示在弹窗里（不能只弹 Toast），
    // 而输入内容必须跨旋转保留 —— 放进弹窗内部就随重组丢了。
    var showRedeemDialog by rememberSaveable { mutableStateOf(false) }
    var redeemCode by rememberSaveable { mutableStateOf("") }
    var redeemError by rememberSaveable { mutableStateOf<String?>(null) }
    // 找回/兑换失败的常驻提示：刚付完钱的人常常错过 Toast，
    // 带客服邮箱的那句话必须留在付费墙里，不能几秒后消失。
    var payNotice by rememberSaveable { mutableStateOf<String?>(null) }

    // 结果事件只投递一次；旋转期间完成的那一笔会在重建后被补投到这里。
    LaunchedEffect(Unit) {
        for (event in PayFlow.events) {
            when (event) {
                is PayFlow.Event.Activated -> {
                    onActivatedChange(true)
                    onProDialogDismiss()
                    onStatusDismiss()
                    payNotice = null
                    // 桌面组件上未激活时的提示位图需要重绘
                    ReminderWidgetProvider.triggerUpdateAllWidgets(context)
                    Toast.makeText(context, event.text, Toast.LENGTH_SHORT).show()
                }
                is PayFlow.Event.Notice -> {
                    // 两处都要给：Toast 保证用户在**任何**入口（付费墙、会员状态卡）
                    // 发起找回时都立刻看到结果；常驻提示保证他不会几秒后回来找不着
                    // 那句带客服邮箱的说明。只留 Toast 是原来的问题，只留常驻
                    // 则从会员状态卡发起时付费墙没开，等于什么都没显示。
                    Toast.makeText(context, event.text, Toast.LENGTH_LONG).show()
                    if (event.text.contains(LegalDocs.EMAIL) || event.text.contains("找回")) {
                        payNotice = event.text
                    }
                }

                is PayFlow.Event.RedeemFailed -> {
                    // 弹窗留着，错误写在输入框下方：用户改一位就能再点「激活」，
                    // 比关窗 + Toast 之后让他重新输一遍有用得多。
                    redeemError = event.text
                }
            }
        }
    }

    ProActivationDialog(
        show = showProDialog,
        isActivated = isActivated,
        isRecovering = isRecovering,
        // App 内支付已下线（`alipay.trade.app.pay` 要求 App 已上架 + 商户额度），
        // 唯一购买路径是手机网站支付：跳浏览器付款 → 回 App 自动激活。
        onActivate = { PayFlow.startWebCheckout(activity) },
        onRecover = {
            payNotice = null
            PayFlow.startRecovery(activity)
        },
        onDismiss = {
            if (!isRecovering) {
                // 关掉即认为这条失败提示已读，避免下次打开付费墙时还挂着旧错误
                payNotice = null
                onProDialogDismiss()
            }
        },
        notice = payNotice,
        onOpenLegal = onOpenLegal,
        // 官网购买后回 App 激活的入口。放在付费墙里（而不是设置页），
        // 因为用户此刻正是在「想买但点不动收银台」的情境里，这是唯一想到它的时机。
        onOpenRedeem = {
            redeemError = null
            showRedeemDialog = true
        },
    )

    RedeemCodeDialog(
        show = showRedeemDialog,
        code = redeemCode,
        onCodeChange = {
            redeemCode = it
            // 用户开始改动就清掉上一次的错误：留着会让人以为新输入也是错的
            if (redeemError != null) redeemError = null
        },
        isSubmitting = isRedeeming,
        error = redeemError,
        onSubmit = { PayFlow.startRedeem(activity, redeemCode) },
        onDismiss = {
            if (!isRedeeming) {
                showRedeemDialog = false
                redeemError = null
            }
        }
    )

    // 会员状态卡：只在用户点顶栏 PRO 徽章时出现，纯本地读取，不触网。
    ProStatusDialog(
        show = showStatusDialog,
        isActivated = isActivated,
        record = activationRecord,
        isRecovering = isRecovering,
        isExportingQuotes = isExportingQuotes,
        onRecover = { PayFlow.startRecovery(activity) },
        onExportQuotes = onExportQuotes,
        onOpenPro = {
            onStatusDismiss()
            onRequestOpenPro()
        },
        onDismiss = onStatusDismiss,
    )

    val doc = legalDoc
    LegalDocDialog(
        show = doc != null,
        title = if (doc != null) LegalDocs.titleOf(doc) else "",
        body = if (doc != null) LegalDocs.bodyOf(doc) else "",
        onDismiss = onLegalDismiss
    )
}
