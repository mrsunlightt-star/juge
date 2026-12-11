/* 句阁购买页交互。
 *
 * 与 site.js 同样的约束：无依赖、无 DOM 注入（不写 innerHTML / eval）、
 * 只在 DOMContentLoaded 后运行，便于 CSP 保持 script-src 'self'。
 *
 * 支付链路：
 *   点「支付宝支付」→ POST /api/webpay/create
 *     → 服务端返回 { formHtml } 或 { redirectUrl }
 *       formHtml    ：支付宝 wap.pay 自动提交表单，直接写进页面由浏览器提交
 *       redirectUrl ：服务端直接给了跳转地址，location 过去
 *     → 用户在支付宝完成付款
 *     → 支付宝回跳 /pay-result.html?token=xxx
 *
 * 注意：回跳地址只用于展示结果，**不是付款凭据**。
 * 真正的付款结论由服务端接收异步通知并主动查单后落库，与 App 内支付同一套逻辑。
 */
(function () {
  'use strict';

  var API_CREATE = '/api/webpay/create';
  var PRODUCT_ID = 'pro_permanent';

  /**
   * 是否从 App 内跳来的（`?from=app`）。
   *
   * 这个标记只影响**展示**与**付款后的回跳目标**，不参与任何金额/权限判断：
   * 金额永远由服务端商品目录决定。伪造它对攻击者没有收益 ——
   * 最多让页面多显示一句「付完自动回 App」。
   */
  function isFromApp() {
    return /[?&]from=app\b/.test(window.location.search || '');
  }

  /**
   * App 跳转购买页时带上的本机设备标识哈希（`?dk=…`）。
   *
   * 它只用于让服务端在结果页签出一份「绑定这台设备」的完整凭证，
   * 好让自动回跳失败的用户可以复制粘贴，而不是只能手抄 16 位码。
   * 这不是密钥：它是随机数的 SHA-256，不含 IMEI / MAC / ANDROID_ID；
   * 没有服务端私钥签名，拿到它也伪造不出凭证。
   */
  function deviceKey() {
    var m = /[?&]dk=([^&]+)/.exec(window.location.search || '');
    return m ? decodeURIComponent(m[1]) : '';
  }

  function showAlert(msg) {
    var el = document.getElementById('payAlert');
    if (!el) return;
    el.textContent = msg;
    el.setAttribute('show', '');
  }

  function clearAlert() {
    var el = document.getElementById('payAlert');
    if (!el) return;
    el.textContent = '';
    el.removeAttribute('show');
  }

  /* 微信内置浏览器：支付宝收银台在微信里会被拦截，提前说清楚而不是让用户白屏 */
  function isWeChat() {
    return /MicroMessenger/i.test(navigator.userAgent || '');
  }

  function submitForm(html) {
    // 只接受服务端返回的支付宝表单。这里刻意用 DOMParser 取 form 节点再插入，
    // 而不是整段 document.write：避免把响应里的任意脚本当页面内容执行。
    var doc = new DOMParser().parseFromString(html, 'text/html');
    var form = doc.querySelector('form');
    if (!form) {
      showAlert('支付页面生成失败，请稍后重试或联系客服。');
      return false;
    }
    var holder = document.getElementById('payFormHolder');
    if (!holder) return false;
    holder.textContent = '';
    holder.appendChild(document.importNode(form, true));
    form = holder.querySelector('form');
    form.submit();
    return true;
  }

  function setBusy(busy) {
    var btn = document.getElementById('payBtn');
    if (!btn) return;
    btn.disabled = busy;
  }

  function createOrder() {
    clearAlert();

    if (isWeChat()) {
      showAlert('微信内无法唤起支付宝付款。请点右上角「⋯」→「在浏览器打开」，再点支付。');
      return;
    }

    setBusy(true);

    fetch(API_CREATE, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      // fromApp 让服务端把 ?from=app 拼进 return_url：
      // 付款后回跳的结果页据此决定「自动唤起 App」还是「展示激活码」。
      // deviceKey 让服务端把订单绑到这台设备，结果页才能签出完整凭证。
      body: JSON.stringify({
        productId: PRODUCT_ID,
        fromApp: isFromApp(),
        deviceKey: deviceKey()
      })
    })
      .then(function (resp) {
        return resp.json().then(function (body) {
          return { ok: resp.ok, body: body };
        });
      })
      .then(function (r) {
        var body = r.body || {};
        // 服务端字段是 snake_case（Java 侧惯例），这里显式映射，
        // 不做驼峰转换 —— 两套命名混在同一个对象里最难排查。
        var data = body.data || {};

        if (r.ok && body.success && data.form_html) {
          if (submitForm(data.form_html)) return;
          showAlert('支付页面生成失败，请稍后重试或联系客服。');
          setBusy(false);
          return;
        }

        // CHANNEL_DISABLED：尚未签约手机网站支付，服务端如实说明，
        // 直接把这句话给用户看比「下单失败」有用得多。
        var msg = body.message || '下单失败，请稍后重试。';
        showAlert(msg);
        setBusy(false);
      })
      .catch(function () {
        showAlert('网络异常，请检查连接后重试。');
        setBusy(false);
      });
  }

  /* 结果页回跳后，token 换凭证的过程放在 pay-result.html，本站不处理 */

  function init() {
    var btn = document.getElementById('payBtn');
    if (btn) btn.addEventListener('click', createOrder);

    if (isFromApp()) {
      var tip = document.getElementById('fromAppTip');
      if (tip) tip.setAttribute('show', '');
      var sub = document.getElementById('subLine');
      if (sub) sub.textContent = '一次性买断，永久有效。付款后会自动回到句阁完成激活。';
    }
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
