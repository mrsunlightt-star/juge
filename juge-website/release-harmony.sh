#!/bin/bash
# 句阁官网鸿蒙版发版：把签名 Release HAP 放到站点下载目录，并生成 harmony-version.json
#
# 用法：
#   ./release-harmony.sh                    # 取 ../../juge-harmony 最新的签名 HAP
#   ./release-harmony.sh path/to/app.hap    # 指定某个 HAP
#
# 与 release.sh 同构：
#   - HTML 只引用稳定路径 download/juge-harmony-latest.hap，发版永不改 HTML；
#   - 同时保留带版本号的归档副本 juge-harmony-<versionName>.hap；
#   - 生成 harmony-version.json（版本号 / 体积 / SHA-256 / 构建时间），
#     页面与客服核对下载包都以它为准。

set -euo pipefail
cd "$(dirname "$0")"

HARMONY_DIR="${JUGE_HARMONY_DIR:-../../juge-harmony}"
APP_JSON5="$HARMONY_DIR/AppScope/app.json5"
STABLE="juge-harmony-latest.hap"
VERSION_FILE="harmony-version.json"
DL_DIR="download"

# ---------- 1. 定位 HAP ----------
if [[ $# -ge 1 ]]; then
  HAP_SRC="$1"
else
  HAP_SRC=$(ls -t "$HARMONY_DIR"/entry/build/default/outputs/default/juge-release-*.hap 2>/dev/null | head -1 || true)
fi

if [[ -z "${HAP_SRC:-}" || ! -f "$HAP_SRC" ]]; then
  echo "❌ 找不到 HAP：${HAP_SRC:-$HARMONY_DIR/entry/build/default/outputs/default/juge-release-*.hap}" >&2
  echo "   先构建：cd $HARMONY_DIR && DEVECO_HOME=/Volumes/MacSSD/Applications/DevEco-Studio.app/Contents tools/build_release_signed.sh" >&2
  exit 1
fi

if [[ ! -f "$APP_JSON5" ]]; then
  echo "❌ 找不到鸿蒙工程配置：$APP_JSON5" >&2
  exit 1
fi

# ---------- 2. 从 app.json5 读版本号（唯一真源）----------
VERSION_NAME=$(grep -oE '"versionName"[[:space:]]*:[[:space:]]*"[^"]+"' "$APP_JSON5" \
  | head -1 | sed -E 's/.*"([^"]+)"$/\1/')
VERSION_CODE=$(grep -oE '"versionCode"[[:space:]]*:[[:space:]]*[0-9]+' "$APP_JSON5" \
  | head -1 | grep -oE '[0-9]+')
BUNDLE_NAME=$(grep -oE '"bundleName"[[:space:]]*:[[:space:]]*"[^"]+"' "$APP_JSON5" \
  | head -1 | sed -E 's/.*"([^"]+)"$/\1/')

if [[ -z "$VERSION_NAME" || -z "$VERSION_CODE" ]]; then
  echo "❌ 无法从 $APP_JSON5 读出 versionName / versionCode" >&2
  exit 1
fi

# ---------- 2b. 校验安装包本身 ----------
# 防止把旧产物/未重新构建的包复制成 latest：HAP 内的 pack.info 必须与 app.json5 同版本。
if command -v unzip >/dev/null 2>&1; then
  PACK_INFO=$(unzip -p "$HAP_SRC" pack.info 2>/dev/null || true)
  HAP_VERSION_NAME=$(sed -n 's/.*"version":{"code":[0-9]*,"name":"\([^"]*\)".*/\1/p' <<<"$PACK_INFO")
  if [[ -n "$HAP_VERSION_NAME" && "$HAP_VERSION_NAME" != "$VERSION_NAME" ]]; then
    echo "❌ HAP 里的版本是 $HAP_VERSION_NAME，与 app.json5 的 $VERSION_NAME 不一致" >&2
    echo "   先重新构建：cd $HARMONY_DIR && tools/build_release_signed.sh" >&2
    exit 1
  fi
  echo "  ✅ HAP 版本与鸿蒙工程一致（$VERSION_NAME）"
fi

echo "📦 源文件：$HAP_SRC"
echo "🏷  版本：$VERSION_NAME ($VERSION_CODE)"

# ---------- 3. 复制 ----------
mkdir -p "$DL_DIR"
cp "$HAP_SRC" "$DL_DIR/$STABLE"

ARCHIVE="$DL_DIR/juge-harmony-$VERSION_NAME.hap"
if [[ "$ARCHIVE" != "$DL_DIR/$STABLE" ]]; then
  cp "$HAP_SRC" "$ARCHIVE"
fi

# ---------- 4. 计算指纹 ----------
if command -v shasum >/dev/null 2>&1; then
  SHA256=$(shasum -a 256 "$DL_DIR/$STABLE" | awk '{print $1}')
elif command -v sha256sum >/dev/null 2>&1; then
  SHA256=$(sha256sum "$DL_DIR/$STABLE" | awk '{print $1}')
else
  echo "⚠️  没有 shasum/sha256sum，SHA-256 留空" >&2
  SHA256=""
fi

BYTES=$(wc -c < "$DL_DIR/$STABLE" | tr -d ' ')
MB=$(awk -v b="$BYTES" 'BEGIN { printf "%.1f", b/1048576 }')

# ---------- 5. 写 harmony-version.json ----------
# 只写站点根的一份：download/ 下所有文件都会按安装包返回，不能放清单。
cat > "$VERSION_FILE" <<JSON
{
  "app": "句阁 DeskQuotes",
  "platform": "harmonyos",
  "bundleName": "${BUNDLE_NAME:-com.juge.quote}",
  "versionName": "$VERSION_NAME",
  "versionCode": $VERSION_CODE,
  "fileName": "$STABLE",
  "url": "download/$STABLE",
  "bytes": $BYTES,
  "sizeText": "${MB} MB",
  "sha256": "$SHA256",
  "releasedAt": "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
}
JSON

echo ""
echo "✅ 鸿蒙版发版完成"
echo "   下载地址：/download/$STABLE"
echo "   归档副本：/$ARCHIVE"
echo "   体积：$MB MB（$BYTES 字节）"
echo "   SHA-256：$SHA256"
echo ""
echo "下一步：./deploy.sh  把站点（含新安装包）同步到服务器"
