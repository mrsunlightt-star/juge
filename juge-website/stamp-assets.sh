#!/bin/bash
# 给 HTML 引用的静态资源打上内容指纹（cache busting）
#
# 用法：./stamp-assets.sh
#
# ## 为什么需要它
#
# 2026-11-27 修「结果页凭据失效时引导用户去 App 找回」，代码已部署、接口确实返回 410，
# 真机却死活看不到新提示 —— 因为浏览器缓存着旧 pay-result.js。
#
# 当时先把 nginx 的 `expires 12h` 改成 `no-cache`（宝塔默认给 *.js 加 12 小时强缓存），
# 这解决了「以后」的问题，但**解决不了已经缓存过的旧副本**：用户在改配置之前
# 拿到的仍是旧文件的本地拷贝，`no-cache` 只是让它下次去问服务器。
# 而真机实测：HTML 是新版、JS 还是旧版 —— 因为 HTML 的 URL 变了（带 ?token=），
# 但 `assets/js/pay-result.js` 这个 URL 没变，仍是那个被强缓存的地址。
#
# 所以真正稳的做法是**让 URL 随内容变化**：内容一变，文件名就变，
# 浏览器不可能命中旧缓存，也不需要用户清缓存或等 12 小时。
#
# ## 做法
#
# 把 `assets/js/foo.js` 复制/改名为 `assets/js/foo.<hash8>.js`，
# 并把 HTML 里的引用改成新名字。哈希取文件内容的 sha256 前 8 位。
#
# 刻意**保留**无指纹的原文件：nginx 里可能有旧 HTML（缓存中）仍引用旧路径，
# 直接删掉会让那部分用户白屏。旧文件留着，只是不再被新 HTML 引用。
# 累计的无指纹文件不会多 —— 每个脚本始终只有一份「当前」和若干历史副本，
# 而历史副本因为没有引用会被 CDN/浏览器自然淘汰；定期人工清理即可。
#
# ## 幂等
#
# 重复执行是安全的：先把 HTML 里已有的 `foo.<hash>.js` 还原成 `foo.js`，
# 再按当前内容重新计算。所以内容没变时结果完全一致（不会反复改名）。
set -euo pipefail
cd "$(dirname "$0")"

HASH_LEN=8

# 需要指纹化的资源。新增脚本时记得加到这里，否则它又会走上「缓存里是旧代码」的老路。
ASSETS=(
  "assets/js/site.js"
  "assets/js/buy.js"
  "assets/js/pay-result.js"
)

sha() { shasum -a 256 "$1" | cut -c1-"$HASH_LEN"; }

echo "── 静态资源指纹 ──"

for asset in "${ASSETS[@]}"; do
  [[ -f "$asset" ]] || { echo "  ⚠️  跳过（不存在）：$asset"; continue; }

  base="${asset%.js}"
  cur=$(sha "$asset")
  stamped="${base}.${cur}.js"

  # 1) 把 HTML 里所有「同一脚本的任意历史指纹版本」统一回退成干净名，
  #    这样下面替换时不会出现双重指纹（foo.abc12345.def67890.js）
  clean_re=$(printf '%s' "$base" | sed 's/[.[\*^$()+?{|]/\\&/g')
  for html in *.html; do
    [[ -f "$html" ]] || continue
    perl -pi -e "s{${clean_re}\.[0-9a-f]{${HASH_LEN}}\.js}{${base}.js}g" "$html"
  done

  # 2) 产物与源同内容：复制而不是移动，保证「源文件永远在」
  if [[ ! -f "$stamped" ]] || ! cmp -s "$asset" "$stamped"; then
    cp -f "$asset" "$stamped"
    chmod 644 "$stamped"
  fi

  # 3) HTML 引用改成指纹名
  changed=0
  for html in *.html; do
    [[ -f "$html" ]] || continue
    if grep -q "${base}\.js" "$html"; then
      perl -pi -e "s{${clean_re}\.js}{${stamped}}g" "$html"
      changed=1
    fi
  done

  echo "  ✅ ${asset} → $(basename "$stamped")"
done

# 4) 清掉不再被任何 HTML 引用的旧指纹副本。
#    2026-12 审查时站上还留着 3 份旧 pay-result 的指纹文件（每份内容都含早已
#    修掉的漏洞代码），没有任何页面引用它们，却照样能被直接请求到。
#    只删「带指纹且无人引用」的：无指纹的源文件与历史无指纹副本不在删除范围，
#    避免把仍被缓存中旧 HTML 引用的备份删掉造成白屏。
echo ""
echo "── 清理无引用的旧指纹副本 ──"
for asset in "${ASSETS[@]}"; do
  [[ -f "$asset" ]] || continue
  base="${asset%.js}"
  for f in "${base}".*."js"; do
    [[ -f "$f" ]] || continue
    if ! grep -qF "$(basename "$f")" ./*.html 2>/dev/null; then
      rm -f "$f"
      echo "  🧹 已删除 $(basename "$f")（无页面引用）"
    fi
  done
done

echo ""
echo "完成。HTML 现在引用的是带内容指纹的文件名，发版后不会命中旧缓存。"
