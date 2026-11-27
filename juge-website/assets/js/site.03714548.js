/* 句阁官网交互脚本。
 *
 * 从 index.html 的内联 <script> 抽出来（2026-11-25），目的是让 CSP 可以去掉
 * script-src 的 'unsafe-inline' —— 内联脚本是 CSP 收紧时唯一的障碍，
 * 而这段逻辑很小、又没有加载时序要求，外置的成本几乎为零。
 *
 * 保持无依赖、无 DOM 注入（不使用 innerHTML / eval）、只在 DOMContentLoaded 后运行，
 * 与抽取前行为完全一致。
 */
(function () {
  'use strict';

  function init() {
    var hd = document.getElementById('hd');
    var mb = document.getElementById('menuBtn');
    if (mb) {
      mb.addEventListener('click', function () {
        var open = hd.classList.toggle('menu-open');
        mb.setAttribute('aria-expanded', open ? 'true' : 'false');
      });
    }

    var nav = document.getElementById('nav');
    if (nav) {
      nav.addEventListener('click', function (e) {
        if (e.target.tagName === 'A') {
          hd.classList.remove('menu-open');
          if (mb) mb.setAttribute('aria-expanded', 'false');
        }
      });
    }

    /* 2026-11-26：原先这里给「即将开放下载」模态框绑事件。
       站点已开放真实下载与购买，模态框连同 [data-open-download] 一起移除，
       按钮改成直接的 <a href="download/…"> 与 buy.html 链接 —— 不需要脚本参与，
       即便 JS 被拦截（企业内网、极简浏览器）也照常可点。 */

    // 版本号取自 version.json（由 release.sh 生成），而不是写死在 HTML 里。
    //
    // 为什么值得多一次请求：写死的话每次发版都要手改 HTML 里的两处版本号，
    // 而"页面说 1.0.0、实际下载到 1.1.0"这种不一致只有用户会碰到。
    // 失败时静默保留 HTML 里的兜底值 —— 版本号显示错不该影响任何功能。
    syncVersion();
  }

  /**
   * 用 version.json 的真值刷新页面上的版本号。
   *
   * 静默失败：拉不到就保留 HTML 里写的兜底值。这里是纯展示，
   * 没有理由为了一个版本字符串在控制台报错或阻塞渲染。
   */
  function syncVersion() {
    if (!window.fetch) return;
    fetch('version.json', { cache: 'no-store' })
      .then(function (r) { return r.ok ? r.json() : null; })
      .then(function (info) {
        if (!info || !info.versionName) return;
        var v = info.versionName;

        var badge = document.getElementById('verBadge');
        if (badge) badge.textContent = 'v' + v;

        var footer = document.getElementById('verFooter');
        if (footer) footer.textContent = v;

        // 下载按钮的 title 补上体积：用户点之前能知道要下多大
        if (info.sizeText) {
          Array.prototype.forEach.call(
            document.querySelectorAll('a[href$="juge-latest.apk"]'),
            function (a) { a.title = 'APK · ' + info.sizeText; }
          );
        }
      })
      .catch(function () { /* 静默：版本号是锦上添花，不是功能 */ });
  }

  if (document.readyState === 'loading') {
    document.addEventListener('DOMContentLoaded', init);
  } else {
    init();
  }
})();
