/* 句阁付款结果页。
 *
 * 职责只有一个：用一次性 token 向服务端换出这笔订单的结论，然后展示凭证。
 *
 * ## 为什么不把订单号直接放 URL
 *
 * /api/alipay/query?outTradeNo=xxx 是一份「无鉴权凭据」：任何拿到订单号的人
 * 都能换出一份永久有效的 PRO 凭证（这笔账在 nginx 片段里已经算过一次：
 * access.log 曾能泄露订单号 → 即泄露全部 PRO）。所以回跳只带一个一次性 token：
 *
 *   - token 由服务端在 create 时生成，与 outTradeNo 关联，有效期 30 分钟
 *   - 兑换一次即失效（服务端 CAS），重放只会得到「已兑换」而不是凭证
 *   - 不进 nginx access.log（/api/ 路径本来就 access_log off）
 *
 * 服务端接口：POST /api/webpay/result  { token }  →  { success, data: { status, ... } }
 *   status = PAID     → data.credential 给出会员授权凭证
 *   status = PENDING  → 支付宝侧尚未回调，本页自动重试若干次
 *   status = CLOSED   → 订单已关闭/未付款
 */
(function () {
  'use strict';

  var API_RESULT = '/api/webpay/result';

  /* 轮询节奏：付款成功到异步通知到达通常 1~3 秒，最长给 40 秒。
     每次都重新请求而不是只轮询一次，是因为回调可能真的慢；但不无限等——
     超时后给出「订单号 + 客服」的兜底路径，比一直转圈有用。 */
  var RETRY_INTERVAL_MS = 2500;
  var MAX_ATTEMPTS = 16;

  /**
   * App 的深度链接 scheme。
   *
   * 与 AndroidManifest 里的 intent-filter 必须一致（`juge://activate`）。
   * 只带 token，不带订单号 —— token 是一次性凭据，订单号能直接换永久凭证。
   */
  var APP_SCHEME = 'juge://activate';

  /**
   * 是否从 App 内跳来的（服务端把 fromApp=1 拼进了 return_url）。
   *
   * 为 true 时付款成功后**自动唤起 App**：用户不需要看到、也不需要抄激活码，
   * App 拿到 token 直接换凭证落盘。这是「App 内点支付 → 网页付款 → 回 App 已激活」
   * 全自动的关键一步。
   */
  function isFromApp() {
    return /[?&]fromApp=1\b/.test(window.location.search || '');
  }

  var els = {};

  function $(id) { return document.getElementById(id); }

  function setState(kind, title, desc) {
    if (!els.stateTitle) return;
    els.stateTitle.textContent = title;
    els.stateDesc.textContent = desc || '';

    // 三枚图标都在 HTML 里，这里只切 class。不用 innerHTML —— 与 site.js 的取舍一致，
    // 让 CSP 的 script-src 'self' 之外不必再开任何口子，也躲开拼接字符串的转义风险。
    //
    // 为什么用 class 而不是 hidden：<svg> 是 SVGElement，没有 hidden 这个反射属性
    // （那是 HTMLElement 的 IDL 属性），赋 false 只会在 JS 对象上挂个字段，
    // DOM 里的 hidden 特性永不消失 —— 症状是三枚图标叠在一起显示。
    var icon = els.stateIcon;
    if (!icon) return;
    icon.classList.remove('err', 'wait');

    toggle(els.iconWait, kind === 'wait');
    toggle(els.iconOk, kind === 'ok');
    toggle(els.iconErr, kind === 'err');

    if (kind === 'err') icon.classList.add('err');
    if (kind === 'wait') icon.classList.add('wait');

    function toggle(el, on) {
      if (!el) return;
      if (on) el.classList.remove('off');
      else el.classList.add('off');
    }
  }

  function showVoucher(credential, redeemCode) {
    if (!els.voucherCard) return;
    // 两个都是「可选的展示物料」：服务端可能只给其中一个（例如兑换码签发失败）。
    // 只要有一个就展开卡片，不要因为缺一个就整段不显示。
    if (!credential && !redeemCode) return;

    if (els.redeemCode) els.redeemCode.textContent = redeemCode || '—';
    if (els.voucherCode) els.voucherCode.textContent = credential || '—';
    els.voucherCard.hidden = false;

    // 只有一个码时，隐藏「或者用完整凭证激活」那段折叠区，避免给出一个空盒子
    var alt = document.querySelector('.alt');
    if (alt) alt.hidden = !(credential && redeemCode);
  }

  function showOrder(data) {
    if (!els.orderCard) return;
    if (data.outTradeNo) els.orderNo.textContent = data.outTradeNo;
    if (data.amountYuan) els.orderAmount.textContent = '¥' + data.amountYuan;
    if (data.statusText) els.orderStatus.textContent = data.statusText;
    els.orderCard.hidden = false;
  }

  /**
   * 复制指定元素里的文本。
   *
   * @param targetEl 取文本的元素（激活码 / 完整凭证）
   * @param btn      点击的那个按钮，用于给「已复制」反馈
   */
  function copyFrom(targetEl, btn) {
    if (!targetEl) return;
    var text = targetEl.textContent || '';
    if (!text || text === '—') return;

    var done = function () {
      if (!btn) return;
      btn.textContent = '已复制';
      setTimeout(function () { btn.textContent = '复制'; }, 1600);
    };

    if (navigator.clipboard && navigator.clipboard.writeText) {
      navigator.clipboard.writeText(text).then(done).catch(fallback);
    } else {
      fallback();
    }

    function fallback() {
      // 老浏览器 / 非安全上下文：退化成选中文本，让用户手动复制
      var range = document.createRange();
      range.selectNodeContents(targetEl);
      var sel = window.getSelection();
      sel.removeAllRanges();
      sel.addRange(range);
      if (btn) btn.textContent = '请手动复制';
    }
  }

  /**
   * 唤起 App。
   *
   * 用 `location.href` 而不是 `window.open`：自定义 scheme 用 window.open
   * 在部分浏览器上会被当成弹窗拦掉，而改 href 是标准做法。页面不会被真的导航走
   * （浏览器不认识这个 scheme 时会静默失败或用系统弹窗询问），所以后面的兜底按钮
   * 仍然有效。
   */
  function openApp(token) {
    try {
      window.location.href = APP_SCHEME + '?token=' + encodeURIComponent(token);
    } catch (e) {
      // 部分浏览器会抛「不允许导航到未知协议」；兜底按钮还在，不影响用户
    }
  }

  /**
   * 「没自动跳过去」时的兜底入口。
   *
   * 自动唤起会失败的常见情况：用户用的浏览器对自定义 scheme 有限制、
   * 或者系统问「是否打开句阁」时用户点了取消。这时给一个明确的按钮，
   * 比让用户对着空白页发呆好。
   */
  function showReturnButton(token) {
    var act = document.querySelector('.act');
    if (!act) return;

    // 从 App 内进来的用户：App 已经装着、也刚付完款，
    // 「下载 APK」「返回购买页」这两个按钮对他没有意义，留着反而让人以为要走别的流程。
    // 用 class 而不是 hidden 特性：.btn 上的 display:flex 优先级高于 UA 的
    // [hidden]{display:none}，直接设 hidden 完全没效果（本文件踩过一次）。
    Array.prototype.forEach.call(act.children, function (el) { el.classList.add('gone'); });

    var btn = document.createElement('a');
    btn.className = 'btn btn-primary';
    btn.href = APP_SCHEME + '?token=' + encodeURIComponent(token);
    btn.textContent = '打开句阁并完成激活';
    act.insertBefore(btn, act.firstChild);

    // 文案必须给「下一步怎么做」，而且不能骗人：
    // 早先这里写的是「回到桌面手动打开句阁，会员会自动生效」—— 那是在假设
    // 深链最终一定会到。它不会：唤起失败就是失败，用户回到 App 只会看到付费墙。
    // 真正的兜底是页面下方那张激活码卡片（见上面 showVoucher 的调用）。
    var hint = document.createElement('p');
    hint.className = 'fine';
    hint.textContent = '如果点击没有反应，请回到桌面打开句阁，在「PRO 会员」里点'
      + '「付完没自动回来？用激活码激活」，输入本页下方的 16 位激活码即可。';
    act.parentNode.insertBefore(hint, act.nextSibling);
  }

  /**
   * token 失效时的自助出口：引导用户回 App 用「支付宝找回」。
   *
   * ## 为什么这条很重要
   *
   * token 是**一次性**的（首次查看后只留 10 分钟重试窗口），而它会出现在：
   * 浏览器历史、微信里转发的链接、用户随手截的图、以及「付完款把页面关了、
   * 第二天再点历史记录」这种最常见的时序。
   *
   * 一旦失效，服务端只能回 410 TOKEN_INVALID。此时用户的处境是
   * **「钱确实付了，但页面上什么都没有」** —— 这正是最容易变成客服投诉、
   * 甚至差评的场景。
   *
   * 而他手上其实有一条完全自助的路：App 里「已购买过？用支付宝找回」，
   * 凭付款时的支付宝账号就能把权益拿回来，不需要订单号、不需要 token、
   * 不需要人工。
   *
   * 旧版这里只写「请联系客服核对」—— 把一个能自助解决的问题推给了人工，
   * 客服还得手动查单补发。所以失效态必须给这个入口。
   *
   * 只在**非 App 内**的访问里显示：从 App 跳过来（fromApp=1）的用户
   * 本来就在 App 里，给他一个「打开 App」按钮是废话。
   */
  function showRecoveryHint() {
    var main = document.querySelector('main');
    if (!main || document.getElementById('recoverHint')) return;

    // 全程用 DOM API 构建，不用 innerHTML —— 本文件开头就写明了
    // 「不写 innerHTML」的约定（CSP 的 script-src 'self' 之外不必再开口子，
    // 也躲开拼接字符串的转义风险）。这里遵守它。
    var card = document.createElement('section');
    card.className = 'card';
    card.id = 'recoverHint';

    var h2 = document.createElement('h2');
    h2.textContent = '已经付过款？不用等客服';
    card.appendChild(h2);

    var p1 = document.createElement('p');
    p1.style.cssText = 'margin:0 0 14px;font-size:13px;line-height:1.9;color:var(--muted)';
    p1.appendChild(document.createTextNode('在句阁 App 里点「已购买过？用支付宝找回」，用'));
    var strong = document.createElement('strong');
    strong.textContent = '付款时那个支付宝账号';
    p1.appendChild(strong);
    p1.appendChild(document.createTextNode(
      '授权一下，会员会立刻恢复。不需要订单号，也不需要这串已失效的链接。'
    ));
    card.appendChild(p1);

    var ol = document.createElement('ol');
    ol.className = 'steps';
    ol.style.marginTop = '0';
    ['打开句阁 App，进入「PRO 会员」弹窗',
     '点「已购买过？用支付宝找回」',
     '用付款时的支付宝账号授权，自动恢复'
    ].forEach(function (text) {
      var li = document.createElement('li');
      li.textContent = text;
      ol.appendChild(li);
    });
    card.appendChild(ol);

    var p2 = document.createElement('p');
    p2.className = 'fine';
    p2.style.marginTop = '16px';
    p2.appendChild(document.createTextNode('如果找回也提示没有记录，请把支付宝交易记录发到 '));
    var mail = document.createElement('a');
    mail.href = 'mailto:787415091@qq.com';
    mail.textContent = '787415091@qq.com';
    p2.appendChild(mail);
    p2.appendChild(document.createTextNode('，我们人工核对。'));
    card.appendChild(p2);

    // 插到状态区后面：用户先看到「凭据失效」，紧接着就看到「怎么自助解决」
    var state = document.getElementById('state');
    (state || main.firstChild).insertAdjacentElement('afterend', card);
  }

  /**
   * 从 version.json 取当前包的体积，填到下载按钮上。
   *
   * 与 site.js 的 syncVersion 重复了「读 version.json」这一小段，但没有把
   * site.js 引进来：本页只需要体积一个字段，为了它多加载一个脚本、还要和
   * 首页的锚点滚动逻辑共存，不划算。两处都是十几行、且各自静默失败。
   */
  function syncDownloadSize() {
    if (!window.fetch) return;
    fetch('version.json', { cache: 'no-store' })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (info) {
        if (!info || !info.sizeText) return;
        var el = document.getElementById('dlSize');
        // 前面留一个空格：按钮文本是「下载句阁 APK」结尾，直接拼「·」会贴在一起
        if (el) el.textContent = ' · ' + info.sizeText;
      })
      .catch(function () { /* 静默 */ });
  }

  function getToken() {
    var m = /[?&]token=([^&]+)/.exec(window.location.search || '');
    return m ? decodeURIComponent(m[1]) : '';
  }

  var attempts = 0;

  function poll(token) {
    attempts += 1;

    fetch(API_RESULT, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ token: token })
    })
      .then(function (resp) {
        // status 必须一起带出去：下面要靠它区分「凭据失效(410)」与
        // 「网络/服务端问题」，前者要引导用户去 App 里自助找回，后者重试即可。
        // 只带 ok 的话 410 与 500 看起来一模一样。
        return resp.json().then(function (body) {
          return { ok: resp.ok, status: resp.status, body: body };
        });
      })
      .then(function (r) {
        var body = r.body || {};
        var data = body.data || {};

        if (!r.ok || !body.success) {
          setState('err', '查询失败', body.message || '暂时无法确认这笔订单，请稍后重试。');

          // 410 = 凭据失效。这是「钱付了但页面什么都没有」的高危情形，
          // 必须给一条自助出路（见 showRecoveryHint 的说明）。
          // 别的情形（网络、限流、服务端 5xx）不给这个提示 —— 那些重试就行，
          // 弹一个「用支付宝找回」反而让用户以为订单出了问题。
          if (r.status === 410 && !isFromApp()) {
            showRecoveryHint();
          }
          return;
        }

        showOrder(data);

        if (data.status === 'PAID') {
          syncDownloadSize();

    var token = getToken();

          if (isFromApp() && token) {
            // 从 App 内进来的：自动唤起 App 激活。这条是主路径，用户不需要看到任何码。
            //
            // 但**不能只给这一条**。自定义 scheme（juge://activate）会被拦住的情形很多：
            // 部分浏览器不允许导航到未知协议、国产 ROM 会弹「用哪个应用打开」而用户
            // 可能点了取消、有些人付完顺手把页面划掉了。此时钱已经付成功，
            // 用户却停在结果页上 —— 结果页必须同时把「可手输的凭据」摆在眼前，
            // 否则他唯一的出路是找客服人工补发。
            //
            // 所以这里两条一起给：先尝试唤起（主路径），再展开激活码卡片（兜底）。
            // 顺序不能反：卡片先展开会让「其实能自动跳」的用户误以为要手动输码。
            setState('ok', '付款成功', '正在返回句阁完成激活…没跳过去？用下方的激活码手动激活。');
            openApp(token);
            showReturnButton(token);
            showVoucher(data.credential, data.redeemCode);
            return;
          }

          // 已经绑到别的设备上（服务端回 deviceConflict）：
          // 这不是「凭证丢了」，而是「这台机器不是本单的绑定设备」。
          // 唯一的正路是 App 里的支付宝找回（会迁移授权）。
          if (data.deviceConflict) {
            setState(
              'err',
              '这份会员已在另一台设备上激活',
              '换机请打开句阁，在「PRO 会员」里点「已购买过？用支付宝找回」，用付款的支付宝账号确认即可迁移到本机。'
            );
            showVoucher(null, data.redeemCode);
            return;
          }

          // 纯网页流程（非 App 内跳转）本来就不签发凭证：产品定位是「一台设备」，
          // 而浏览器无法代表某台设备。用户拿激活码回 App 输，那一刻才完成绑定。
          setState('ok', '付款成功', '会员授权凭证见下方。请在句阁 App 里输入激活码完成激活（绑定当前设备）。');
          showVoucher(data.credential, data.redeemCode);
          return;
        }

        if (data.status === 'CLOSED') {
          setState(
            'err',
            '订单未支付或已关闭',
            '若你已扣款，请把支付宝交易记录发到 787415091@qq.com，我们会人工核对并补发凭证。'
          );
          return;
        }

        if (data.status === 'PENDING' && attempts < MAX_ATTEMPTS) {
          setState('wait', '正在确认付款结果…', '支付宝回调可能略有延迟，页面会自动重试。');
          setTimeout(function () { poll(token); }, RETRY_INTERVAL_MS);
          return;
        }

        // PENDING 且重试次数用尽
        setState(
          'err',
          '尚未收到付款确认',
          '若你已扣款，请把支付宝交易记录发到 787415091@qq.com，我们会人工核对并补发凭证。'
        );
      })
      .catch(function () {
        if (attempts < MAX_ATTEMPTS) {
          setTimeout(function () { poll(token); }, RETRY_INTERVAL_MS);
          return;
        }
        setState('err', '网络异常', '请检查网络后刷新本页，或联系我们人工核对。');
      });
  }

  function init() {
    els.stateTitle = $('stateTitle');
    els.stateDesc = $('stateDesc');
    els.stateIcon = $('stateIcon');
    els.voucherCard = $('voucherCard');
    els.voucherCode = $('voucherCode');
    els.redeemCode = $('redeemCode');
    els.orderCard = $('orderCard');
    els.orderNo = $('orderNo');
    els.orderAmount = $('orderAmount');
    els.orderStatus = $('orderStatus');
    els.iconWait = $('iconWait');
    els.iconOk = $('iconOk');
    els.iconErr = $('iconErr');

    var copyBtn = $('copyBtn');
    if (copyBtn) copyBtn.addEventListener('click', function () { copyFrom(els.voucherCode, copyBtn); });

    var copyRedeemBtn = $('copyRedeemBtn');
    if (copyRedeemBtn) copyRedeemBtn.addEventListener('click', function () { copyFrom(els.redeemCode, copyRedeemBtn); });

    syncDownloadSize();

    var token = getToken();
    if (!token) {
      setState('err', '缺少订单凭据', '这个页面需要从购买流程进入。如果你刚付过款，请查收支付宝交易记录并联系我们。');
      return;
    }
    poll(token);
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
