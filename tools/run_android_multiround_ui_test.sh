#!/usr/bin/env bash
# 一键在当前 adb 设备/模拟器上执行安卓非支付功能多轮 UI 动态测试。
# 例：tools/run_android_multiround_ui_test.sh --rounds 2 --reset-each-round
set -euo pipefail
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
exec python3 "$SCRIPT_DIR/android_multiround_ui_test.py" "$@"
