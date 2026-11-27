#!/bin/bash
# 句阁真机投屏：把手机屏幕镜像到电脑，用鼠标键盘直接操作
#
# 为什么需要它
# -----------
# 调 App 时要在手机和电脑之间来回切：改一行代码 → 抬头看手机 → 低头改代码。
# scrcpy 把手机画面投到电脑窗口里，鼠标点、键盘打字直接作用在手机上，
# 断点日志和界面在同一个屏幕里，不用物理切换。
#
# 用法
# ----
#   ./tools/screen-mirror.sh              # USB 连接（推荐，最稳）
#   ./tools/screen-mirror.sh --wireless   # 无线（同一 WiFi，先插一次 USB 配对）
#   ./tools/screen-mirror.sh --game       # 低延迟模式，看动画/滑动更顺
#
# 常用快捷键（投屏窗口获得焦点时）
#   Cmd+H        回到 HOME
#   Cmd+B        返回
#   Cmd+S        最近任务
#   Cmd+P        息屏（手机屏幕关掉，投屏仍显示 —— 省电且防误触）
#   Cmd+O        亮屏
#   Cmd+Shift+V  粘贴电脑剪贴板到手机
#   Cmd+F        全屏
#   Cmd+Q        退出

set -euo pipefail
cd "$(dirname "$0")/.."

MODE="${1:-usb}"

# ---------- 前置检查 ----------
if ! command -v scrcpy >/dev/null 2>&1; then
  echo "❌ 没有 scrcpy，先安装：brew install scrcpy" >&2
  exit 1
fi
if ! command -v adb >/dev/null 2>&1; then
  echo "❌ 没有 adb，先安装：brew install --cask android-platform-tools" >&2
  exit 1
fi

# ---------- 找设备 ----------
echo "── 查找设备"
adb start-server >/dev/null 2>&1 || true
sleep 1

DEVICE_COUNT=$(adb devices | awk 'NR>1 && $2=="device"' | wc -l | tr -d ' ')

if [[ "$DEVICE_COUNT" == "0" ]]; then
  if [[ "$MODE" == "--wireless" ]]; then
    # 无线调试的端口每次开「无线调试」都会变，所以让用户从手机上看
    echo "❌ 没有可用的无线设备。" >&2
    echo "" >&2
    echo "   首次配对步骤（手机与电脑必须在同一 WiFi）：" >&2
    echo "   1. 手机：设置 → 开发者选项 → 无线调试 → 打开" >&2
    echo "   2. 点「使用配对码配对设备」，记下显示的 IP:端口 和 6 位配对码" >&2
    echo "   3. 执行：adb pair <IP:端口>   （然后输入配对码）" >&2
    echo "   4. 回到「无线调试」主页面，记下「IP 地址和端口」" >&2
    echo "   5. 执行：adb connect <IP:端口>" >&2
    echo "   6. 再跑本脚本" >&2
    exit 1
  fi

  echo "❌ 没有检测到手机。" >&2
  echo "" >&2
  echo "   请检查：" >&2
  echo "   1. USB 线是否插好（换根线试试，有些线只能充电不能传数据）" >&2
  echo "   2. 手机是否弹了「允许 USB 调试」——要选「允许」，建议勾选「一律允许」" >&2
  echo "   3. USB 连接模式是否为「传输文件(MTP)」或「USB 调试」，纯充电模式不行" >&2
  echo "   4. 手机是否灭屏休眠 —— 部分机型拔插后需要重新解锁才认调试" >&2
  echo "" >&2
  echo "   当前 adb 看到的设备：" >&2
  adb devices -l >&2
  exit 1
fi

echo "✅ 找到 $DEVICE_COUNT 台设备"
adb devices -l | awk 'NR>1 && $2=="device" {printf "   %s  model=%s\n", $1, $5}'

# ---------- 组装参数 ----------
ARGS=()

# 画质：一加 PJF110 是 1080×2414，默认码率在 USB 下够用；
# 但 60fps 全分辨率在慢机器上会掉帧，这里给一个稳妥的默认值
ARGS+=(--max-size=1080)
ARGS+=(--max-fps=60)
ARGS+=(--video-bit-rate=8M)

# 息屏投屏：手机屏幕关掉，电脑上照常显示。省电、防误触、不发烫。
# 调试时非常实用 —— 手机可以扔在一边不管。
ARGS+=(--turn-screen-off)
# 但保留「触摸后亮屏」的行为：偶尔要拿起来看真实效果时不用改参数
ARGS+=(--no-audio)

if [[ "$MODE" == "--game" ]]; then
  # 低延迟优先：降分辨率、提码率
  ARGS=(--max-size=900 --max-fps=60 --video-bit-rate=12M --turn-screen-off --no-audio)
  echo "── 低延迟模式"
else
  echo "── 标准模式"
fi

# 窗口标题带上机型，多设备时好区分
ARGS+=(--window-title="句阁真机")

echo "── 启动投屏（关闭窗口或 Cmd+Q 退出）"
echo "   Cmd+P 息屏 / Cmd+H 主页 / Cmd+B 返回 / Cmd+Shift+V 粘贴"
echo ""

exec scrcpy "${ARGS[@]}"
