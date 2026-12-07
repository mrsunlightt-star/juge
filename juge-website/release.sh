#!/bin/bash
# 句阁官网发版：把 release APK 放到站点下载目录，并生成 version.json
#
# 用法：
#   ./release.sh                    # 用 app/build/outputs/apk/release 下最新的包
#   ./release.sh path/to/app.apk    # 指定某个包
#
# 为什么需要这个脚本
# ------------------
# 站点上原本 6 处硬编码 `download/juge-1.0.0.apk`，每次发版都得手动全局替换，
# 漏一处就是「用户下载到旧版本」——而这种问题在自测时几乎不可能发现
# （你点的那个按钮恰好是改对的那一个）。
#
# 现在改成：
#   - HTML 只引用 **稳定路径** `download/juge-latest.apk`，永不改动
#   - 每次发版把新包复制成这个名字
#   - 同时生成 `version.json`（版本号 / 体积 / SHA-256 / 构建时间）
#     → 页面从它读版本号，客服核对下载包时也能直接对指纹
#
# 归档：带版本号的副本也会保留（juge-1.0.0.apk 这类），
# 便于「用户说下载坏了」时确认他拿的是哪一版。

set -euo pipefail
cd "$(dirname "$0")"

APK_SRC="${1:-../app/build/outputs/apk/release/app-release.apk}"
DL_DIR="download"
STABLE="juge-latest.apk"
VERSION_FILE="version.json"

# ---------- 1. 定位 APK ----------
if [[ ! -f "$APK_SRC" ]]; then
  echo "❌ 找不到 APK：$APK_SRC" >&2
  echo "   先构建：cd .. && ./gradlew :app:assembleRelease --offline" >&2
  exit 1
fi

# ---------- 2. 从 gradle 配置读版本号（唯一真源）----------
# 不从文件名或 output-metadata.json 猜：前者随手的重命名就错，后者的字段名
# 在 AGP 大版本间改过。直接解析 build.gradle.kts 最稳。
VERSION_NAME=$(grep -oE 'versionName[[:space:]]*=[[:space:]]*"[^"]+"' ../app/build.gradle.kts \
  | head -1 | sed -E 's/.*"([^"]+)".*/\1/')
VERSION_CODE=$(grep -oE 'versionCode[[:space:]]*=[[:space:]]*[0-9]+' ../app/build.gradle.kts \
  | head -1 | grep -oE '[0-9]+')

if [[ -z "$VERSION_NAME" ]]; then
  echo "❌ 无法从 app/build.gradle.kts 读出 versionName" >&2
  exit 1
fi

echo "📦 源文件：$APK_SRC"
echo "🏷  版本：$VERSION_NAME ($VERSION_CODE)"

# ---------- 2b. 校验安装包本身 ----------
#
# 以前这里只按文件名复制：APK 是不是真的签名过、里面的版本号与 build.gradle.kts
# 是否一致，都没人看。发错包（debug 包拼成 release、旧产物没重建）时页面照常显示
# 新版本号，用户装上去还是旧的。
#
# 优先用 aapt / apksigner（装了 build-tools 才有）；没有就明确提示跳过，
# 而不是静默当作通过。
SDK_ROOT="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}"
BUILD_TOOLS=$(ls -d "$SDK_ROOT"/build-tools/* 2>/dev/null | sort -V | tail -1 || true)
if [[ -n "$BUILD_TOOLS" && -x "$BUILD_TOOLS/aapt2" ]]; then
  APK_BADGING=$("$BUILD_TOOLS/aapt2" dump badging "$APK_SRC" 2>/dev/null || true)
  APK_VERSION_CODE=$(sed -n "s/^package:.*versionCode='\([0-9]*\)'.*/\1/p" <<<"$APK_BADGING")
  APK_VERSION_NAME=$(sed -n "s/^package:.*versionName='\([^']*\)'.*/\1/p" <<<"$APK_BADGING")
  if [[ "$APK_VERSION_CODE" != "$VERSION_CODE" || "$APK_VERSION_NAME" != "$VERSION_NAME" ]]; then
    echo "❌ APK 里的版本是 $APK_VERSION_NAME ($APK_VERSION_CODE)，与 build.gradle.kts 的 $VERSION_NAME ($VERSION_CODE) 不一致" >&2
    echo "   先重新构建：cd .. && ./gradlew :app:assembleRelease" >&2
    exit 1
  fi
  echo "  ✅ APK 版本与构建配置一致"
else
  echo "  ⚠️  未找到 aapt2（ANDROID_HOME=${SDK_ROOT}），跳过 APK 版本校验" >&2
fi

if [[ -n "$BUILD_TOOLS" && -x "$BUILD_TOOLS/apksigner" ]]; then
  if "$BUILD_TOOLS/apksigner" verify "$APK_SRC" >/dev/null 2>&1; then
    echo "  ✅ APK 签名校验通过"
  else
    echo "❌ APK 未签名或签名损坏，拒绝发布" >&2
    exit 1
  fi
else
  echo "  ⚠️  未找到 apksigner，跳过签名校验" >&2
fi

# 混淆映射表：没有它，线上崩溃栈只能看到 a.a.a，等于放弃了排查能力。
# 按版本归档到 app/build/outputs/mapping/，并在控制台指出路径。
MAPPING_SRC="../app/build/outputs/mapping/release/mapping.txt"
# 归档到 build/ 而不是 download/：download/ 是站点公开发布目录，
# 把映射表放进去等于把混淆后的真实类名/行号坐标一起公开，给逆向省了最大一步。
# build/ 已被 .gitignore 忽略，需要时从本地取、或另行加密留存。
MAPPING_DIR="../app/build/outputs/mapping/archive"
if [[ -f "$MAPPING_SRC" ]]; then
  mkdir -p "$MAPPING_DIR"
  cp "$MAPPING_SRC" "$MAPPING_DIR/mapping-$VERSION_NAME.txt"
  echo "  ✅ 混淆映射表已归档（不随站点发布）：$MAPPING_DIR/mapping-$VERSION_NAME.txt"
else
  echo "  ⚠️  未找到 ${MAPPING_SRC}（可能是 minify 关闭或尚未构建），未归档映射表" >&2
fi

# ---------- 3. 复制 ----------
mkdir -p "$DL_DIR"

# 稳定路径：HTML 里引用的就是它
cp "$APK_SRC" "$DL_DIR/$STABLE"

# 归档副本：带版本号，便于事后核对
ARCHIVE="$DL_DIR/juge-$VERSION_NAME.apk"
if [[ "$ARCHIVE" != "$DL_DIR/$STABLE" ]]; then
  cp "$APK_SRC" "$ARCHIVE"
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

# ---------- 5. 写 version.json ----------
# 字段给前端与客服共用：
#   versionName / versionCode —— 页面显示、将来 App 内检查更新
#   fileName / url            —— 下载地址
#   bytes / sizeText          —— 展示体积（"27.6 MB"）
#   sha256                    —— 客服核对「用户下的是不是我们发的这版」
#   releasedAt                —— ISO 8601，带时区
# 只写站点根的一份：download/ 下的 location 会把所有文件都按 APK 的 MIME 返回，
# 多放一份 version.json 反而会被当成安装包下载（2026-12 审查发现）。
cat > "$VERSION_FILE" <<JSON
{
  "app": "句阁 DeskQuotes",
  "packageName": "com.juge.app",
  "versionName": "$VERSION_NAME",
  "versionCode": ${VERSION_CODE:-0},
  "fileName": "$STABLE",
  "url": "download/$STABLE",
  "bytes": $BYTES,
  "sizeText": "${MB} MB",
  "sha256": "$SHA256",
  "releasedAt": "$(date -u +%Y-%m-%dT%H:%M:%SZ)"
}
JSON

echo ""
echo "✅ 发版完成"
echo "   下载地址：/download/$STABLE"
echo "   归档副本：/$ARCHIVE"
echo "   体积：$MB MB（$BYTES 字节）"
echo "   SHA-256：$SHA256"
echo ""
echo "下一步：./deploy.sh  把站点（含新 APK）同步到服务器"
