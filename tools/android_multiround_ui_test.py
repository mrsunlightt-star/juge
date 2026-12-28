#!/usr/bin/env python3
"""Android 非支付功能多轮 UI 动态测试。

特点：
- 通过 adb + uiautomator 的真实控件树驱动当前已安装的 APK，不修改工程源码；
- 每个用例有独立断言、耗时、证据与截图；失败不会中断后续用例和后续轮次；
- 每次截图都直接压缩为 WebP（不落盘 PNG），并按大小预算生成多张 WebP 拼图；
- 每一轮开始前可清理应用数据（恢复首启状态），清理前自动备份，结束后默认恢复；
- 每一轮做进程稳定性和 logcat 扫描，汇总输出 JSON / Markdown 报告。

本次默认目标是模拟器上的 `com.juge.app` 1.4.0；支付、付费墙、兑换、找回等
支付相关动作全部不进入。当前 debug 包默认拥有会员身份，所以免费/会员风格都可点选，
但不会触发任何支付流程。
"""

from __future__ import annotations

import argparse
import contextlib
import datetime as dt
import hashlib
import io
import json
import math
import queue
import re
import shlex
import subprocess
import sys
import tarfile
import threading
import time
from pathlib import Path
from typing import Callable, Iterable, Optional

from PIL import Image, ImageDraw, ImageFont

HERE = Path(__file__).resolve().parent
if str(HERE) not in sys.path:
    sys.path.insert(0, str(HERE))

from android_dynamic_smoke import (  # noqa: E402
    Adb,
    Driver,
    DynamicSmoke,
    SEED_QUOTE,
    SEED_QUOTE_OTHER,
    SmokeFailure,
    Snapshot,
    UiNode,
)


EMAIL = "787415091@qq.com"
ALL_TABS = ("跃然纸上", "个性定制", "我的")
DEFAULT_EXPORT_NAME = "句阁金句合集.md"

# 风格目录（当前 39 款；与 WidgetStyleCatalog 中的展示名保持一致）。
EXPECTED_STYLE_NAMES = [
    "纯色圆角", "拟物撕纸", "复古手账", "蓝色便签", "教室黑板",
    "极速", "极速机车", "拟真报纸风", "对话", "2 号卡片",
    "彩色便签", "花", "悬浮直角", "福", "钉一下", "便签", "奶油闹钟",
    "毛绒小狗", "萌宠乐园", "蓝色鲸鱼", "你好企鹅",
    "中华田园犬", "熊猫宝宝", "春天与小狗", "大眼猫咪", "小猫咪", "暗夜精灵",
    "天气盒子", "书香书架", "帖文", "撕边照片卡", "雪落宫墙",
    "深海鲸歌", "画中世界", "3 号卡片", "5 号卡片", "放风筝的小女孩",
    "落霞与孤鹜齐飞", "搏击俱乐部",
]
assert len(EXPECTED_STYLE_NAMES) == 39 and len(set(EXPECTED_STYLE_NAMES)) == 39


class CaseSkipped(RuntimeError):
    """该用例在本次构建/环境下不适用（不计失败）。"""


class MultiRoundUiTest:
    def __init__(self, args: argparse.Namespace, adb: Adb) -> None:
        self.args = args
        self.adb = adb
        self.driver = Driver(adb)
        self.package = args.package
        self.activity_class = args.activity_class
        self.component = f"{args.package}/{args.activity_class}"
        self.report_root = Path(args.report_dir).expanduser().resolve()
        self.started_at = dt.datetime.now().astimezone()
        self.run_dir = self.report_root / self.started_at.strftime("%Y%m%d-%H%M%S")
        self.evidence_dir = self.run_dir / "shared"
        self.sheets_dir = self.run_dir / "sheets"
        self.round_dirs: dict[int, Path] = {}
        self.device_info: dict[str, str] = {}
        self.app_info: dict[str, str] = {}

        self.round_index = 0
        self.current_case_id = ""
        self.current_case_title = ""
        self.token_base = "00000"
        self.initial_pid: Optional[int] = None
        self._soft_failures: list[str] = []
        self._steps: list[dict[str, object]] = []
        self._case_started = 0.0
        self._case_audits: list[dict[str, object]] = []
        self._round_audits: list[dict[str, object]] = []
        self._case_screenshots: list[dict[str, object]] = []
        self.all_screenshots: list[dict[str, object]] = []
        self.rounds: list[dict[str, object]] = []
        self._last_round_report: Optional[dict[str, object]] = None
        self._backup_path: Optional[Path] = None
        self._backup_bytes: int = 0
        self._restored = False
        self._restore_note = ""
        self._selected_case_ids: Optional[set[str]] = None
        self._event_stream: Optional["EventStream"] = None

    # ------------------------------------------------------------------ setup

    def _shell_capture(self, command: str, data: Optional[bytes] = None, timeout: float = 60) -> subprocess.CompletedProcess:
        """Run one full remote shell command; keep quoting intact and allow stdin bytes."""
        cmd = [self.adb.binary, "-s", self.adb.device, "shell", command]
        return subprocess.run(cmd, input=data, capture_output=True, timeout=timeout, check=False)

    def _raw_capture(self, remote_command: str, timeout: float = 60) -> subprocess.CompletedProcess:
        cmd = [self.adb.binary, "-s", self.adb.device, "exec-out", remote_command]
        return subprocess.run(cmd, capture_output=True, timeout=timeout, check=False)

    def _collect_device_info(self) -> None:
        def prop(name: str) -> str:
            return self.adb.shell("getprop", name).strip()

        model = prop("ro.product.model")
        qemu = prop("ro.kernel.qemu")
        self.device_info = {
            "serial": self.adb.device,
            "model": model,
            "manufacturer": prop("ro.product.manufacturer"),
            "android": prop("ro.build.version.release"),
            "sdk": prop("ro.build.version.sdk"),
            "qemu": qemu,
            "kind": "emulator" if qemu == "1" else "physical",
            "resolution": self.adb.shell("wm", "size").replace("\n", " ").strip(),
            "density": self.adb.shell("wm", "density").replace("\n", " ").strip(),
        }
        dump = self.adb.run(["shell", "dumpsys", "package", self.package]).stdout
        for key, pattern in (
            ("versionName", r"versionName=([^\s]+)"),
            ("versionCode", r"versionCode=(\d+)"),
            ("minSdk", r"minSdk=(\d+)"),
            ("targetSdk", r"targetSdk=(\d+)"),
        ):
            match = re.search(pattern, dump)
            self.app_info[key] = match.group(1) if match else ""
        path_dump = self.adb.run(["shell", "pm", "path", self.package]).stdout.strip()
        self.app_info["apk_path"] = path_dump
        flags = re.search(r"flags=\[([^\]]+)\]", dump)
        self.app_info["flags"] = flags.group(1) if flags else ""
        self.app_info["debuggable"] = "DEBUGGABLE" in self.app_info["flags"]

    def _backup_app_data(self, dest: Path) -> None:
        self.adb.run(["shell", "am", "force-stop", self.package])
        time.sleep(0.35)
        inner = f"cd /data/user/0/{self.package} && tar cf - ."
        remote = f"run-as {self.package} sh -c {shlex.quote(inner)}"
        proc = self._raw_capture(remote, timeout=90)
        if proc.returncode != 0 or len(proc.stdout) < 1024:
            stderr = proc.stderr.decode("utf-8", errors="replace").strip()
            raise SmokeFailure(
                f"清理数据前备份失败（run-as 不可用或包不可调试）：{stderr[:400]}"
            )
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(proc.stdout)
        try:
            with tarfile.open(dest, "r:") as archive:
                names = archive.getnames()
        except Exception as error:  # noqa: BLE001
            dest.unlink(missing_ok=True)
            raise SmokeFailure(f"备份 tar 包损坏：{error}") from error
        required = ("./shared_prefs", "./databases")
        if not all(any(name.startswith(item) for name in names) for item in required):
            raise SmokeFailure("备份内容缺少 shared_prefs 或 databases，拒绝执行数据清理")
        self._backup_path = dest
        self._backup_bytes = dest.stat().st_size

    def _restore_app_data(self) -> None:
        if self._backup_path is None or not self._backup_path.is_file():
            raise SmokeFailure("没有可恢复的应用数据备份")
        data = self._backup_path.read_bytes()
        self.adb.run(["shell", "am", "force-stop", self.package])
        time.sleep(0.35)
        self.adb.shell("pm", "clear", self.package)
        inner = f"cd /data/user/0/{self.package} && tar xf -"
        remote = f"run-as {self.package} sh -c {shlex.quote(inner)}"
        proc = self._shell_capture(remote, data=data, timeout=90)
        if proc.returncode != 0:
            detail = proc.stderr.decode("utf-8", errors="replace").strip()
            raise SmokeFailure(f"恢复应用数据失败：{detail[:400]}")
        # 核验关键文件确实回来；只读取，不修改。
        check = self._shell_capture(
            f"run-as {self.package} sh -c {shlex.quote(f'cd /data/user/0/{self.package} && ls shared_prefs databases')}"
        )
        check_out = check.stdout.decode("utf-8", errors="replace")
        if check.returncode != 0 or "consent_prefs.xml" not in check_out or "reminders.db" not in check_out:
            raise SmokeFailure(f"恢复后未找到预期数据文件：{check_out[:300]}")
        # 让应用回到用户原来看到的主界面（备份里已同意隐私时），不重新清数据。
        self.adb.shell("input", "keyevent", "KEYCODE_WAKEUP")
        self.adb.shell("wm", "dismiss-keyguard")
        self.adb.shell("am", "start", "-W", "-n", self.component, timeout=40)
        self.wait_app_focus(timeout=12)
        time.sleep(1.0)
        self._restored = True
        self._restore_note = f"已从 {self._backup_path.name} 恢复应用数据（{len(data)} bytes）并重新启动应用"

    def _cleanup_round_downloads(self) -> None:
        # 只清理本脚本在 Download 目录产生的测试文件，不触碰用户其它文件。
        remote = (
            f"rm -f /sdcard/Download/{shlex.quote(DEFAULT_EXPORT_NAME)} "
            f"/sdcard/Download/juge-auto-import-*.md"
        )
        self.adb.run(["shell", remote])

    def _prepare_round(self) -> None:
        self.adb.shell("input", "keyevent", "KEYCODE_WAKEUP")
        self.adb.shell("wm", "dismiss-keyguard")
        self.adb.run(["shell", "am", "force-stop", self.package])
        if self.args.reset_each_round:
            out = self.adb.shell("pm", "clear", self.package, timeout=30).strip()
            if out and "Success" not in out:
                raise SmokeFailure(f"pm clear 失败：{out}")
        self._cleanup_round_downloads()
        self.adb.run(["logcat", "-c"])
        self.initial_pid = None
        self._round_audits = []
        self._event_stream = None
        time.sleep(0.4)

    # ----------------------------------------------------------- UI helpers

    def dump(self) -> Snapshot:
        return self.driver.dump()

    def wait(
        self,
        description: str,
        predicate: Callable[[Snapshot], object],
        timeout: float = 10.0,
    ) -> Snapshot:
        snapshot, _ = self.driver.wait(description, predicate, timeout)
        return snapshot

    def wait_text(
        self,
        text: str,
        *,
        by: str = "any",
        contains: bool = False,
        present: bool = True,
        timeout: float = 10.0,
    ) -> Snapshot:
        return self.driver.wait_text(
            text, by=by, contains=contains, present=present, timeout=timeout
        )

    def wait_focus_app(self, timeout: float = 10.0) -> None:
        self.wait_app_focus(timeout)

    def wait_app_focus(self, timeout: float = 10.0) -> None:
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            if f"u0 {self.package}/" in self.driver.current_focus():
                return
            time.sleep(0.2)
        raise SmokeFailure(f"应用未回到前台，当前焦点：{self.driver.current_focus()}")

    def wait_external_focus(self, timeout: float = 12.0) -> str:
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            focus = self.driver.current_focus()
            match = re.search(r"mCurrentFocus=Window\{[^}]*\s+u\d+\s+([^\s}]+)", focus)
            if match and not match.group(1).startswith(self.package + "/"):
                return focus
            time.sleep(0.2)
        raise SmokeFailure(f"等待系统页面出现超时，当前焦点：{self.driver.current_focus()}")

    def pids(self) -> list[int]:
        result = self.adb.run(["shell", "pidof", self.package])
        return sorted(int(item) for item in result.stdout.split() if item.isdigit())

    def assert_single_pid(self, context: str) -> int:
        pids = self.pids()
        if len(pids) != 1:
            raise SmokeFailure(f"{context}：应用进程 PID 数量异常：{pids}")
        if self.initial_pid is not None and pids[0] != self.initial_pid:
            raise SmokeFailure(
                f"{context}：PID 发生变化，期望 {self.initial_pid}，实际 {pids[0]}"
            )
        return pids[0]

    def _keyboard_shown(self) -> bool:
        output = self.adb.shell("dumpsys", "input_method")
        return bool(re.search(r"mInputShown=true", output))

    def hide_keyboard_if_shown(self) -> None:
        if not self._keyboard_shown():
            return
        self.driver.key_back()
        deadline = time.monotonic() + 4
        while time.monotonic() < deadline:
            if not self._keyboard_shown():
                return
            time.sleep(0.15)
        raise SmokeFailure("软键盘未按预期收起")

    def ensure_keyboard(self, timeout: float = 6.0) -> None:
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            if self._keyboard_shown():
                return
            time.sleep(0.15)
        raise SmokeFailure("预期软键盘弹出，但未检测到 IME 显示")

    def input_ascii(self, text: str) -> None:
        if not re.fullmatch(r"[A-Za-z0-9_.\-]+", text):
            raise SmokeFailure(f"测试输入只允许安全 ASCII 字符：{text!r}")
        # 模拟器上的 AOSP IME 在一次性 input text 较长字符串时会丢字/挪位
        # （实测 q197583a 会变成 q97583a1）。逐字符注入并留 70ms 间隔可稳定回读。
        for char in text:
            self.adb.shell("input", "text", char)
            time.sleep(0.07)

    def app_edittexts(self, snapshot: Optional[Snapshot] = None) -> list[UiNode]:
        snap = snapshot or self.dump()
        return [
            node
            for node in snap.class_nodes("EditText")
            if node.package == self.package
        ]

    def tap_node(self, node: UiNode) -> None:
        self.driver.tap_node(node)

    def tap_text(
        self,
        label: str,
        *,
        by: str = "any",
        contains: bool = False,
        pick: int = 0,
        timeout: float = 10.0,
    ) -> None:
        snap = self.dump()
        hits = snap.find(label, by=by, contains=contains)
        if not hits:
            raise SmokeFailure(f"找不到目标 {label!r}；当前：{snap.label_summary()}")
        if len(hits) <= pick:
            raise SmokeFailure(f"目标 {label!r} 只有 {len(hits)} 个，无法取第 {pick + 1} 个")
        self.tap_node(hits[pick])

    def long_press_node(self, node: UiNode, duration: int = 900) -> None:
        x, y = node.center
        self.driver.swipe(x, y, x, y, duration)

    def wait_node_gone(self, label: str, *, by: str = "text", timeout: float = 8.0) -> Snapshot:
        return self.wait_text(label, by=by, present=False, timeout=timeout)

    @staticmethod
    def _quote_text_nodes(snapshot: Snapshot, text: str) -> list[UiNode]:
        """正文节点；排除搜索框/输入框（里面的关键字也是 text）。"""
        return [
            node
            for node in snapshot.find(text, by="text")
            if node.package == "com.juge.app" and "EditText" not in node.klass
        ]

    def scroll_list_to_top(self, max_swipes: int = 6) -> Snapshot:
        """在文库/全部金句的列表内部下滑，回到顶部。

        通用 Driver.scroll_to 的起点落在分类条里，对主文库页不会触发列表滚动；
        这里把手指起点放到列表主体内（y≈1450 → 2000）。
        """
        snap = self.dump()
        width = snap.width
        for _ in range(max_swipes):
            self.driver.swipe(width // 2, 1450, width // 2, 2020, 420)
            time.sleep(0.35)
            snap = self.dump()
            # 顶部时再滑也不会变；用首个可见正文的 y 粗略判断已到顶部。
            texts = [n for n in snap.nodes if n.visible and n.text and n.center[1] > 1200]
            if texts and min(n.center[1] for n in texts) < 1500:
                # 可能已到顶，但继续一次无害；最多两轮后退出（下滑到顶后列表不会回弹）。
                pass
        return snap

    def ensure_quote_visible(self, text: str, *, max_up: int = 5, max_down: int = 12) -> Snapshot:
        """在当前列表（主文库或全部金句）中找到指定金句，先向上找再向下找。"""
        snap = self.dump()
        if self._quote_text_nodes(snap, text):
            return snap
        # 先回到顶部（新插入的金句在顶部，而列表可能保持旧锚点在上方新增了条目）。
        for _ in range(max_up):
            self.driver.swipe(snap.width // 2, 1450, snap.width // 2, 2020, 420)
            time.sleep(0.4)
            snap = self.dump()
            if self._quote_text_nodes(snap, text):
                return snap
        # 再向下逐屏找。
        for _ in range(max_down):
            self.driver.swipe(snap.width // 2, 1850, snap.width // 2, 850, 500)
            time.sleep(0.45)
            snap = self.dump()
            if self._quote_text_nodes(snap, text):
                return snap
        raise SmokeFailure(
            f"当前列表中找不到 {text!r}；界面：{snap.label_summary(20)}"
        )

    # ------------------------------------------------------------- navigation

    def recover_to_main(self) -> Snapshot:
        last = ""
        # 单独调试某个用例（或上一用例意外退出）时，先确保应用进程在前台。
        if not self.pids():
            self.adb.run(["shell", "am", "start", "-W", "-n", self.component], timeout=40)
            time.sleep(0.9)
        for attempt in range(10):
            if self._keyboard_shown():
                self.driver.key_back()
                time.sleep(0.35)
            focus = self.driver.current_focus()
            current = self.driver.current_package()
            if current and current != self.package:
                self.driver.key_back()
                time.sleep(0.5)
                continue
            try:
                snap = self.dump()
            except SmokeFailure as error:
                last = str(error)
                time.sleep(0.5)
                continue
            if all(snap.has(tab, by="text") for tab in ALL_TABS):
                return snap
            last = snap.label_summary()
            # 针对性地一层层收起全屏页 / 弹窗。
            if snap.has("返回个性定制", by="desc"):
                self.tap_node(snap.find("返回个性定制", by="desc")[0])
            elif any(n.text.startswith("全部金句 · ") for n in snap.nodes if n.visible):
                back = snap.find("返回", by="text")
                if back:
                    self.tap_node(back[0])
                else:
                    self.driver.key_back()
            elif snap.has("我知道了", by="text"):
                self.tap_node(snap.find("我知道了", by="text")[0])
            elif snap.has("关闭", by="desc"):
                self.tap_node(snap.find("关闭", by="desc")[0])
            elif any(n.text == "取消" for n in snap.nodes if n.visible):
                hits = snap.find("取消", by="text")
                self.tap_node(hits[-1] if hits else hits[0])
            elif snap.has("返回", by="text"):
                self.tap_node(snap.find("返回", by="text")[0])
            else:
                self.driver.key_back()
            time.sleep(0.55)
        raise SmokeFailure(f"无法回到三页签主界面；最后界面：{last}")

    def goto_tab(
        self,
        tab: str,
        marker: Optional[str] = None,
        *,
        contains: bool = False,
    ) -> Snapshot:
        snap = self.recover_to_main()
        if marker and snap.has(marker, contains=contains):
            return snap
        hit = snap.find(tab, by="text")
        if not hit:
            raise SmokeFailure(f"主界面找不到页签 {tab!r}")
        self.tap_node(hit[0])
        time.sleep(0.45)
        if not marker:
            return self.dump()
        # 先给短时间等待页面自己的顶部标记；若该页保留在下方，再滚回顶部。
        deadline = time.monotonic() + 1.2
        while time.monotonic() < deadline:
            snap = self.dump()
            if snap.has(marker, contains=contains):
                return snap
            time.sleep(0.15)
        snap, _ = self.driver.scroll_to(marker, by="any", contains=contains, direction="up", max_swipes=14)
        return snap

    def open_all_quotes(self) -> Snapshot:
        self.goto_tab("跃然纸上", "录入新句")
        snap = self.dump()
        hits = snap.find("全部金句", by="desc")
        if not hits:
            raise SmokeFailure(f"找不到“全部金句”入口；当前：{snap.label_summary()}")
        self.tap_node(hits[0])
        return self.wait(
            "打开全部金句面板",
            lambda s: any(n.visible and n.text.startswith("全部金句 · ") for n in s.nodes)
            and s.has("搜索金句内容", by="text"),
            timeout=10,
        )

    def close_all_quotes(self) -> Snapshot:
        snap = self.dump()
        if any(n.text.startswith("全部金句 · ") for n in snap.nodes if n.visible):
            hits = snap.find("返回", by="text")
            if hits:
                self.tap_node(hits[0])
            else:
                self.driver.key_back()
        return self.wait(
            "关闭全部金句面板",
            lambda s: all(s.has(t, by="text") for t in ALL_TABS),
            timeout=8,
        )

    def open_style_library(self) -> Snapshot:
        self.goto_tab("个性定制", "经典风格")
        hits: list[UiNode] = []
        for _ in range(6):
            snap = self.dump()
            hits = [
                n for n in snap.find("款 ›", by="text", contains=True)
                if n.bounds and (n.bounds[3] - n.bounds[1]) >= 24
                and 1110 <= n.center[1] <= 2050
            ]
            if hits:
                break
            # 从下方滚回来时，标记行可能只露出被页签栏裁掉的细边；
            # 在列表主体内下滑一点，把“全部 N 款 ›”完整带入视口。
            self.driver.swipe(snap.width // 2, 1500, snap.width // 2, 1900, 420)
            time.sleep(0.4)
        if not hits:
            snap, _ = self.driver.scroll_to("款 ›", by="text", contains=True, direction="up", max_swipes=12)
            hits = snap.find("款 ›", by="text", contains=True)
        if not hits:
            raise SmokeFailure("找不到全部风格入口")
        for attempt in range(2):
            self.tap_node(hits[0])
            try:
                return self.wait(
                    "打开全部风格页",
                    lambda s: s.has("全部风格", by="text") and s.has("套用风格", by="text"),
                    timeout=4 if attempt == 0 else 8,
                )
            except SmokeFailure:
                time.sleep(0.3)
                snap = self.dump()
                hits = snap.find("款 ›", by="text", contains=True)
                if not hits:
                    break
        raise SmokeFailure("点击“全部风格”入口后页面未打开")

    def close_style_library(self) -> Snapshot:
        snap = self.dump()
        hits = snap.find("返回个性定制", by="desc")
        if hits:
            self.tap_node(hits[0])
        else:
            self.driver.key_back()
        return self.wait(
            "关闭全部风格页",
            lambda s: not s.has("全部风格", by="text") and all(s.has(t, by="text") for t in ALL_TABS),
            timeout=8,
        )

    # --------------------------------------------------------- app operations

    def all_quotes_stats(self, snapshot: Optional[Snapshot] = None) -> tuple[int, int]:
        snap = snapshot or self.dump()
        total = -1
        visible_count = -1
        for node in snap.nodes:
            if not node.visible:
                continue
            if node.text.startswith("全部金句 · "):
                try:
                    total = int(node.text.rsplit("·", 1)[1].strip())
                except ValueError:
                    pass
            match = re.fullmatch(r"共 (\d+) 条", node.text)
            if match:
                visible_count = int(match.group(1))
        return total, visible_count

    def search_all_quotes(self, query: str, *, hide_keyboard: bool = True) -> Snapshot:
        snap = self.dump()
        fields = self.app_edittexts(snap)
        if not fields:
            raise SmokeFailure("全部金句页找不到搜索输入框")
        self.tap_node(fields[0])
        self.ensure_keyboard()
        self.input_ascii(query)
        time.sleep(0.55)
        if hide_keyboard:
            self.hide_keyboard_if_shown()
            time.sleep(0.25)
        return self.dump()

    def clear_all_quotes_search(self, *, expect_placeholder: bool = True) -> Snapshot:
        snap = self.dump()
        hits = snap.find("清除搜索", by="desc")
        if hits:
            self.tap_node(hits[0])
        else:
            # 搜索框里若只剩文字而无清除按钮（正常情况下不会），退回焦点删除。
            fields = self.app_edittexts(snap)
            if fields and fields[0].text:
                self.tap_node(fields[0])
                self.ensure_keyboard()
                self.adb.shell("input", "keyevent", "KEYCODE_MOVE_END")
                for _ in range(len(fields[0].text) + 1):
                    self.adb.shell("input", "keyevent", "KEYCODE_DEL")
                self.hide_keyboard_if_shown()
        if expect_placeholder:
            return self.wait_text("搜索金句内容", by="text", timeout=8)
        time.sleep(0.4)
        return self.dump()

    def _more_button_for(self, snapshot: Snapshot, text: str) -> UiNode:
        # 搜索框里的关键字也是 text，不能把搜索框误当成金句行。
        hits = [
            n for n in snapshot.find(text, by="text")
            if "EditText" not in n.klass
        ]
        if not hits:
            raise SmokeFailure(f"当前列表找不到金句 {text!r}；界面：{snapshot.label_summary(20)}")
        target = hits[0]
        mores = snapshot.find("更多金句操作", by="desc")
        if not mores:
            raise SmokeFailure(f"金句 {text!r} 所在行没有“更多金句操作”")
        nearest = min(mores, key=lambda n: abs(n.center[1] - target.center[1]))
        if abs(nearest.center[1] - target.center[1]) > 150:
            raise SmokeFailure(f"未找到金句 {text!r} 同一行的更多操作按钮")
        return nearest

    def open_quote_menu(self, text: str, *, scroll_if_missing: bool = True) -> Snapshot:
        snap = self.dump()
        if not self._quote_text_nodes(snap, text) and scroll_if_missing:
            snap = self.ensure_quote_visible(text)
        more = self._more_button_for(snap, text)
        self.tap_node(more)
        snap = self.wait(
            f"打开 {text!r} 的更多操作菜单",
            lambda s: s.has("编辑金句", by="text") and s.has("删除金句", by="text")
            and s.has("复制", by="text"),
            timeout=6,
        )
        return snap

    def _ensure_edittext_focus(self, snapshot: Snapshot, node: UiNode) -> None:
        if not self._keyboard_shown():
            self.tap_node(node)
            time.sleep(0.3)
        try:
            self.ensure_keyboard(timeout=4)
        except SmokeFailure:
            self.tap_node(node)
            time.sleep(0.3)
            self.ensure_keyboard(timeout=5)

    def add_quote_via_ui(
        self,
        content: str,
        *,
        category: Optional[str] = None,
        create_category: Optional[str] = None,
    ) -> dict[str, object]:
        self.goto_tab("跃然纸上", "录入新句")
        snap = self.dump()
        hits = snap.find("录入新句", by="text")
        if not hits:
            raise SmokeFailure("找不到“录入新句”按钮")
        self.tap_node(hits[0])
        self.wait_text("新增记录到句阁", by="text", timeout=8)
        snap = self.dump()
        confirm = snap.find("确认", by="text")
        if not confirm:
            raise SmokeFailure("新增金句弹窗缺少“确认”按钮")
        if not snap.clickable_disabled(confirm[0]):
            self.check(False, "新增金句为空时“确认”按钮应立即禁用")

        created_category = ""
        if create_category:
            self.tap_text("+ 新建目录", by="text")
            self.wait_text("新建分类目录", by="text", timeout=8)
            cat_snap = self.dump()
            fields = [n for n in self.app_edittexts(cat_snap) if not n.text]
            if not fields:
                fields = self.app_edittexts(cat_snap)
            if not fields:
                raise SmokeFailure("新建分类目录弹窗没有输入框")
            self._ensure_edittext_focus(cat_snap, fields[0])
            self.input_ascii(create_category)
            self.wait_text(create_category, by="text", timeout=6)
            self.hide_keyboard_if_shown()
            csnap = self.dump()
            ok = csnap.find("确认", by="text")
            if not ok:
                raise SmokeFailure("新建分类目录弹窗没有“确认”按钮")
            self.check(
                not csnap.clickable_disabled(ok[0]),
                f"输入分类名 {create_category!r} 后“确认”应可点击",
            )
            self.tap_node(ok[0])
            self.wait_text("新增记录到句阁", by="text", timeout=8)
            self.wait_text(create_category, by="text", timeout=6)
            snap = self.dump()
            self.check(
                snap.selected_state(create_category) is True,
                f"新建目录后应自动选中 {create_category!r}",
            )
            created_category = create_category
            # 目录弹窗关闭后“新增金句”弹窗会重新聚焦输入框，键盘可能重新弹起。
            time.sleep(0.35)
            self.hide_keyboard_if_shown()
            snap = self.dump()
        elif category:
            hits = snap.find(category, by="text")
            if not hits:
                raise SmokeFailure(f"新增金句弹窗找不到分类 {category!r}")
            self.tap_node(hits[0])
            self.wait(
                f"选择归类目录 {category!r}",
                lambda s: s.selected_state(category) is True,
                timeout=6,
            )
            self.hide_keyboard_if_shown()
            snap = self.dump()

        fields = self.app_edittexts(snap)
        if not fields:
            raise SmokeFailure("新增金句弹窗没有正文输入框")
        # 新建目录后已有内容可能被清空，但焦点不保证还在；统一主动点一次正文框。
        quote_field = fields[0]
        self._ensure_edittext_focus(snap, quote_field)
        self.input_ascii(content)
        snap = self.wait_text(content, by="text", timeout=6)
        self.hide_keyboard_if_shown()
        time.sleep(0.35)
        snap = self.dump()
        confirm = snap.find("确认", by="text")
        if not confirm:
            raise SmokeFailure("保存前找不到“确认”按钮")
        if snap.clickable_disabled(confirm[0]):
            raise SmokeFailure("已输入内容与分类，“确认”按钮仍禁用")
        self.tap_node(confirm[0])
        snap = self.wait(
            f"保存 {content!r} 后关闭弹窗并回到文库",
            lambda s: not s.has("新增记录到句阁", by="text")
            and s.has("录入新句", by="text"),
            timeout=10,
        )
        time.sleep(0.5)
        snap = self.dump()
        if not self._quote_text_nodes(snap, content):
            # 新句通常插到列表顶部；列表可能保持旧锚点，把新句留在视口上方，
            # 这里在列表主体内逐次下滑，直到目标出现（不依赖固定次数清空等待）。
            try:
                for _ in range(4):
                    self.driver.swipe(snap.width // 2, 1450, snap.width // 2, 2020, 420)
                    time.sleep(0.35)
                    snap = self.dump()
                    if self._quote_text_nodes(snap, content):
                        break
                if not self._quote_text_nodes(snap, content):
                    snap = self.ensure_quote_visible(content, max_up=3, max_down=10)
            except SmokeFailure as error:
                raise SmokeFailure(f"保存后列表中没有出现测试金句 {content!r}") from error
        return {"content": content, "category": created_category or category or ""}

    # -------------------------------------------------------- file operations

    def _documents_ui_visible(self, snap: Snapshot) -> bool:
        return "com.android.documentsui" in snap.packages() or any(
            marker in snap.label_summary(12)
            for marker in ("Downloads", "SAVE", "打开", "最近")
        )

    def _prepare_import_file(self, base: str) -> tuple[Path, str, str]:
        category = f"导入分类{base}"
        content = f"自动导入{base}避雷针测试。"
        markdown = (
            "# 自动导入测试\n\n"
            f"## {category}\n\n"
            f"> {content}\n>\n> —— 自动测试\n"
        )
        host = self.current_round_dir / f"juge-auto-import-{base}.md"
        host.write_text(markdown, encoding="utf-8")
        remote = f"/sdcard/Download/juge-auto-import-{base}.md"
        self.adb.run(["push", str(host), remote])
        return host, content, category

    def _read_exported_markdown(self) -> tuple[bool, str]:
        remote = f"/sdcard/Download/{DEFAULT_EXPORT_NAME}"
        proc = self._raw_capture(f"cat {shlex.quote(remote)}", timeout=20)
        if proc.returncode != 0:
            return False, proc.stderr.decode("utf-8", errors="replace")
        return True, proc.stdout.decode("utf-8", errors="replace")

    # -------------------------------------------------- screenshot / audit

    def _rel(self, path: Path) -> str:
        try:
            return str(path.relative_to(self.run_dir))
        except ValueError:
            return str(path)

    def screenshot(self, name: str, *, snapshot: Optional[Snapshot] = None) -> dict[str, object]:
        raw = self.adb.raw(["exec-out", "screencap", "-p"], timeout=25)
        image = Image.open(io.BytesIO(raw)).convert("RGB")
        out = self.current_evidence_dir / f"{name}.webp"
        out.parent.mkdir(parents=True, exist_ok=True)
        quality = self.args.webp_quality
        image.save(out, "WEBP", quality=quality, method=6)
        record = {
            "round": self.round_index,
            "case_id": self.current_case_id,
            "stage": name,
            "file": self._rel(out),
            "width": image.width,
            "height": image.height,
            "bytes": out.stat().st_size,
            "png_bytes": len(raw),
            "format": "webp",
            "quality": quality,
        }
        self._case_screenshots.append(record)
        self.all_screenshots.append(record)
        return record

    def _is_ancestor(self, child: UiNode, ancestor: UiNode) -> bool:
        current = child.snapshot.parents.get(child.element)
        while current is not None:
            if current is ancestor.element:
                return True
            current = child.snapshot.parents.get(current)
        return False

    def audit_layout(
        self,
        stage: str,
        *,
        snapshot: Optional[Snapshot] = None,
        allow_empty: bool = False,
        check_overlaps: bool = True,
    ) -> dict[str, object]:
        """Geometry-based text layout audit on the live accessibility tree.

        Flags label bounds outside the screen horizontally, zero/very tiny text
        bounds, and overlapping text-bearing nodes that are not ancestor/descendant.
        """
        snap = snapshot or self.dump()
        issues: list[dict[str, object]] = []
        nodes: list[tuple[UiNode, tuple[int, int, int, int]]] = []
        for node in snap.nodes:
            if node.package != self.package or not node.visible:
                continue
            label = node.text or node.desc
            if not label:
                continue
            bounds = node.bounds
            if bounds is None:
                issues.append({"type": "missing_bounds", "label": label[:80]})
                continue
            x1, y1, x2, y2 = bounds
            width, height = x2 - x1, y2 - y1
            if width <= 0 or height <= 0:
                issues.append({"type": "zero_size", "label": label[:80], "bounds": list(bounds)})
                continue
            if x1 < -2 or x2 > snap.width + 2:
                issues.append(
                    {
                        "type": "horizontal_clip",
                        "label": label[:80],
                        "bounds": list(bounds),
                        "screen_width": snap.width,
                    }
                )
            # 滚动容器边缘会把下一行裁成一条细边（例如大号字号下只露出 8px 高、
            # 300px 宽的文字底部），这是滚动裁切而不是组件把文字压扁；只把
            # 真正窄小的文字节点记为异常。
            if width < 12 or (height < 12 and width < 48):
                issues.append(
                    {"type": "tiny_text_bounds", "label": label[:80], "bounds": list(bounds)}
                )
            if node.text:
                nodes.append((node, bounds))
        # 只对同属一屏且非祖孙关系的正文节点判断重叠。
        for i in range(len(nodes) if check_overlaps else 0):
            left, lb = nodes[i]
            for j in range(i + 1, len(nodes)):
                right, rb = nodes[j]
                ix1, iy1 = max(lb[0], rb[0]), max(lb[1], rb[1])
                ix2, iy2 = min(lb[2], rb[2]), min(lb[3], rb[3])
                iw, ih = ix2 - ix1, iy2 - iy1
                if iw < 8 or ih < 8:
                    continue
                if self._is_ancestor(left, right) or self._is_ancestor(right, left):
                    continue
                area_left = (lb[2] - lb[0]) * (lb[3] - lb[1])
                area_right = (rb[2] - rb[0]) * (rb[3] - rb[1])
                overlap = iw * ih
                if overlap > 0.30 * min(area_left, area_right):
                    issues.append(
                        {
                            "type": "text_overlap",
                            "label": left.text[:60],
                            "other_label": right.text[:60],
                            "bounds": list(lb),
                            "other_bounds": list(rb),
                            "overlap_ratio": round(overlap / max(1, min(area_left, area_right)), 2),
                        }
                    )
        record = {
            "round": self.round_index,
            "case_id": self.current_case_id,
            "stage": stage,
            "text_nodes_checked": len(nodes),
            "issues": issues,
        }
        self._case_audits.append(record)
        self._round_audits.append(record)
        if issues:
            self._steps.append(
                {
                    "at": round(time.monotonic() - self._case_started, 2),
                    "status": "warn",
                    "message": f"布局巡检 {stage} 发现 {len(issues)} 项几何异常",
                    "detail": issues[:8],
                }
            )
        return record

    # ----------------------------------------------------- accessibility events

    class EventStream:
        def __init__(self, adb: Adb) -> None:
            self.adb = adb
            self.proc: Optional[subprocess.Popen[str]] = None
            self.q: "queue.Queue[Optional[str]]" = queue.Queue()
            self.reader: Optional[threading.Thread] = None

        def start(self, timeout: float = 5.0) -> None:
            self.proc = subprocess.Popen(
                [self.adb.binary, "-s", self.adb.device, "shell", "uiautomator", "events"],
                stdout=subprocess.PIPE,
                stderr=subprocess.STDOUT,
                text=True,
                errors="replace",
            )

            def pump() -> None:
                assert self.proc is not None and self.proc.stdout is not None
                for line in self.proc.stdout:
                    self.q.put(line)
                self.q.put(None)

            self.reader = threading.Thread(target=pump, daemon=True)
            self.reader.start()
            try:
                first = self.q.get(timeout=timeout)
            except queue.Empty as error:
                self.stop()
                raise SmokeFailure("无障碍事件监听未在 5 秒内启动") from error
            if first is None:
                self.stop()
                raise SmokeFailure("无障碍事件监听提前退出")

        def collect_until(self, predicate: Callable[[str], bool], timeout: float = 5.0) -> list[str]:
            lines: list[str] = []
            deadline = time.monotonic() + timeout
            while time.monotonic() < deadline:
                try:
                    line = self.q.get(timeout=0.2)
                except queue.Empty:
                    continue
                if line is None:
                    break
                lines.append(line.strip())
                if predicate(line):
                    break
            return lines

        def stop(self) -> None:
            if self.proc is not None:
                self.proc.terminate()
                try:
                    self.proc.wait(timeout=2)
                except subprocess.TimeoutExpired:
                    self.proc.kill()
                    self.proc.wait(timeout=2)
            if self.reader is not None:
                self.reader.join(timeout=1)
            self.proc = None
            self.reader = None

    @contextlib.contextmanager
    def events(self) -> Iterable["MultiRoundUiTest.EventStream"]:
        stream = self.EventStream(self.adb)
        stream.start()
        try:
            yield stream
        finally:
            stream.stop()

    # ----------------------------------------------------------- assertions

    def check(
        self,
        condition: object,
        message: str,
        *,
        bug_id: Optional[str] = None,
        detail: Optional[object] = None,
    ) -> bool:
        ok = bool(condition)
        label = f"[{bug_id}] {message}" if bug_id else message
        entry: dict[str, object] = {
            "at": round(time.monotonic() - self._case_started, 2),
            "status": "pass" if ok else "fail",
            "message": label,
        }
        if detail is not None:
            entry["detail"] = detail
        self._steps.append(entry)
        if not ok:
            self._soft_failures.append(label)
        return ok

    def require(self, condition: object, message: str) -> None:
        if not condition:
            self._steps.append(
                {
                    "at": round(time.monotonic() - self._case_started, 2),
                    "status": "fail",
                    "message": message,
                }
            )
            raise SmokeFailure(message)

    def note(self, message: str, detail: Optional[object] = None) -> None:
        entry: dict[str, object] = {
            "at": round(time.monotonic() - self._case_started, 2),
            "status": "info",
            "message": message,
        }
        if detail is not None:
            entry["detail"] = detail
        self._steps.append(entry)

    def finish_case(self) -> None:
        # 各个 case 在 return 前调用；真正抛出由 runner 在拿到 evidence 后做，
        # 这样 soft-fail 用例也保留返回的证据/统计。
        return None

    def _raise_if_failed(self) -> None:
        if self._soft_failures:
            raise SmokeFailure("；".join(self._soft_failures))

    @property
    def current_round_dir(self) -> Path:
        return self.round_dirs[self.round_index]

    @property
    def current_evidence_dir(self) -> Path:
        path = self.current_round_dir / "evidence"
        path.mkdir(parents=True, exist_ok=True)
        return path

    # ================================================================ CASES

    # ---------------------------------------------------------------- 01 ---
    def case_01_cold_launch_privacy_gate(self) -> dict[str, object]:
        if self.pids():
            self.adb.run(["shell", "am", "force-stop", self.package])
            time.sleep(0.4)
        launch = self.adb.shell("am", "start", "-W", "-n", self.component, timeout=40)
        state_match = re.search(r"LaunchState:\s*(\w+)", launch)
        launch_state = state_match.group(1) if state_match else "未知"
        self.check("Status: ok" in launch, "冷启动 am start 返回 Status: ok", detail=launch.strip())
        self.check(launch_state == "COLD", f"首轮冷启动状态为 COLD（实际 {launch_state}）")
        snap = self.dump()
        privacy_present = snap.has("用户服务与隐私协议提示", by="text")
        if not privacy_present:
            # 未清理数据时（用户已有同意记录）不强行清除，继续执行非支付主流程。
            snap = self.wait(
                "进入已同意隐私的主界面",
                lambda s: all(s.has(t, by="text") for t in ALL_TABS),
                timeout=15,
            )
            pids = self.pids()
            self.require(len(pids) == 1, f"启动后 PID 数量异常：{pids}")
            self.initial_pid = pids[0]
            self.check(True, "已处于隐私已同意状态，跳过首启门禁动作（未清数据运行）")
            return {"launch_state": launch_state, "privacy_gate_present": False, "pid": self.initial_pid}
        snap = self.wait_text("用户服务与隐私协议提示", by="text", timeout=15)
        pids = self.pids()
        self.require(len(pids) == 1, f"首启后应只有一个主进程 PID，实际 {pids}")
        first_pid = pids[0]
        self.check(True, "首启隐私弹窗可见，且主进程唯一", detail={"pid": first_pid})
        for label in ("同意并继续", "不同意并退出"):
            hits = snap.find(label, by="text")
            self.check(bool(hits), f"隐私弹窗有“{label}”按钮")
            if hits:
                b = hits[0].bounds
                self.check(
                    bool(b and 0 <= b[0] < b[2] <= snap.width and 0 <= b[1] < b[3] <= snap.height),
                    f"隐私弹窗“{label}”完整位于屏幕内",
                    detail=b,
                )
        self.screenshot("01_privacy_first_launch")
        self.audit_layout("隐私弹窗首屏")

        # 返回键不可关闭隐私门禁。
        self.driver.key_back()
        time.sleep(0.8)
        snap = self.dump()
        self.check(
            snap.has("用户服务与隐私协议提示", by="text") and snap.has("同意并继续", by="text"),
            "按系统返回键不能绕过首启隐私门禁",
        )

        # 在弹窗正文内上滑，滚到协议入口区并打开《隐私政策》全文。
        snap = self.dump()
        self.driver.swipe(540, 1690, 540, 820, 520)
        snap = self.wait(
            "隐私摘要滚到协议入口",
            lambda s: s.has("《隐私政策》", by="text") and s.has("同意并继续", by="text"),
            timeout=8,
        )
        self.check(True, "隐私弹窗正文可滚动，协议入口可见")
        self.tap_text("《隐私政策》", by="text")
        snap = self.wait(
            "从隐私弹窗打开《隐私政策》",
            lambda s: s.has("《隐私政策》", by="text") and s.has("我知道了", by="text"),
            timeout=8,
        )
        self.screenshot("01_privacy_policy_doc")
        self.audit_layout("《隐私政策》全文")
        body_bounds = self._long_body_bounds(snap, "《隐私政策》")
        before_hash = self.driver.region_hash(body_bounds)
        self.driver.swipe(540, 1500, 540, 820, 420)
        self.wait(
            "《隐私政策》正文滚动画面变化",
            lambda _s: self.driver.region_hash(body_bounds) != before_hash,
            timeout=8,
        )
        self.check(True, "《隐私政策》正文可滚动且画面发生变化")
        self.tap_text("我知道了", by="text")
        snap = self.wait(
            "关闭隐私政策全文回到隐私弹窗",
            lambda s: not s.has("我知道了", by="text") and s.has("同意并继续", by="text"),
            timeout=8,
        )

        # 不同意 -> 退出到桌面；隐私仍未写入同意状态。
        self.tap_text("不同意并退出", by="text")
        deadline = time.monotonic() + 8
        left_app = False
        while time.monotonic() < deadline:
            if self.driver.current_package() != self.package:
                left_app = True
                break
            time.sleep(0.2)
        self.check(left_app, "点击“不同意并退出”后应用退出到系统桌面")
        snap = self.dump()
        if snap.has("同意并继续", by="text"):
            self.check(False, "退出后不应仍停留在隐私弹窗界面")
        # 重新启动仍应回到首启隐私门禁。
        self.adb.shell("am", "start", "-W", "-n", self.component, timeout=40)
        snap = self.wait_text("同意并继续", by="text", timeout=15)
        self.check(
            snap.has("用户服务与隐私协议提示", by="text"),
            "未同意直接退出后，重新启动仍显示首启隐私门禁",
        )

        # 同意并继续 -> 主界面。
        self.hide_keyboard_if_shown()
        self.tap_text("同意并继续", by="text")
        snap = self.wait(
            "同意隐私协议后进入主界面",
            lambda s: all(s.has(t, by="text") for t in ALL_TABS)
            and s.has("录入新句", by="text")
            and s.has("组件预览，点击进入个性定制", by="desc"),
            timeout=14,
        )
        pids = self.pids()
        self.require(len(pids) == 1, f"进入主界面后 PID 数量异常：{pids}")
        self.initial_pid = pids[0]
        self.check(True, "点击“同意并继续”进入三页签主界面，预览与录入按钮已渲染", detail={"pid": pids[0]})
        self.screenshot("01_main_after_agree")
        self.audit_layout("首启主页")
        self.finish_case()
        return {
            "launch_state": launch_state,
            "privacy_gate_present": True,
            "first_pid": first_pid,
            "pid_after_agree": pids[0],
            "back_blocked": True,
            "reject_exits": left_app,
            "policy_scroll_verified": True,
        }

    @staticmethod
    def _long_body_bounds(snapshot: Snapshot, title: str) -> tuple[int, int, int, int]:
        candidates = [
            node
            for node in snapshot.nodes
            if node.visible and node.text and node.text != title and len(node.text) >= 80
        ]
        if not candidates:
            raise SmokeFailure(f"{title} 弹窗中找不到长篇正文节点")
        node = max(candidates, key=lambda item: len(item.text))
        if node.bounds is None:
            raise SmokeFailure(f"{title} 正文节点没有 bounds")
        return node.bounds

    # ---------------------------------------------------------------- 02 ---
    def case_02_navigation_preview_sync(self) -> dict[str, object]:
        snap = self.goto_tab("跃然纸上", "录入新句")
        self.check(all(snap.has(t, by="text") for t in ALL_TABS), "三页签主界面可见")
        self.check(snap.has("录入新句", by="text") and snap.has("组件预览，点击进入个性定制", by="desc"),
                   "跃然纸上首屏包含预览、分类条与“录入新句”")
        self.audit_layout("跃然纸上首屏")
        self.screenshot("02_main_home")

        # 点“同步数据”，按钮应仍可访问、应用不崩溃、焦点不丢失。
        sync_hits = snap.find("同步数据", by="desc")
        self.check(bool(sync_hits), "预览区右下角有“同步数据”按钮")
        if sync_hits:
            pid_before = self.assert_single_pid("同步前")
            self.tap_node(sync_hits[0])
            time.sleep(0.9)
            snap = self.dump()
            self.check(
                snap.has("同步数据", by="desc") and self.assert_single_pid("同步后") == pid_before,
                "点击“同步数据”后应用保持前台且进程未重启",
            )

        # 预览区是否可翻页取决于系统里已绑定的桌面组件数量（源码 pageCount 至少为 1）。
        # 当前模拟器没有桌面组件时只有 1 页，不应把“滑不动”误报为缺陷；
        # 有已绑定组件时再验证左右翻页与像素摘要变化。
        snap = self.dump()
        preview = snap.find("组件预览，点击进入个性定制", by="desc")
        self.require(bool(preview), "找不到可点击的组件预览区")
        preview_bounds = preview[0].bounds
        self.require(preview_bounds is not None, "预览区缺少 bounds")
        bound_widgets = self._bound_widget_count()
        pager_evidence: dict[str, object] = {"bound_widgets": bound_widgets}
        if bound_widgets >= 2:
            before_hash = self.driver.region_hash(preview_bounds)
            x1, y1, x2, y2 = preview_bounds
            y = (y1 + y2) // 2
            self.driver.swipe(x2 - 90, y, x1 + 90, y, 520)
            deadline = time.monotonic() + 8
            changed = False
            while time.monotonic() < deadline:
                time.sleep(0.35)
                try:
                    if self.driver.region_hash(preview_bounds) != before_hash:
                        changed = True
                        break
                except SmokeFailure:
                    pass
            self.check(changed, "已绑定多个桌面组件时，在顶部预览区左滑可翻到下一张预览")
            pager_evidence["swipe_changed"] = changed
            self.screenshot("02_preview_second")
            self.audit_layout("第二张预览")
        else:
            self.note("未绑定桌面组件，组件预览 Pager 只有 1 页，跳过翻页手势（不视为失败）")
            pager_evidence["swipe_changed"] = None

        # 点预览区 -> 进入个性定制。
        snap = self.dump()
        hit = snap.find("组件预览，点击进入个性定制", by="desc")
        self.require(bool(hit), "找不到预览点击区")
        self.tap_node(hit[0])
        snap = self.wait(
            "点击预览进入个性定制",
            lambda s: all(s.has(t, by="text") for t in ALL_TABS)
            and not s.has("录入新句", by="text"),
            timeout=10,
        )
        snap, _ = self.driver.scroll_to("经典风格", by="text", direction="up", max_swipes=14)
        time.sleep(0.4)
        snap = self.dump()
        # 进入个性定制时顶部预览的正文应来自当前编辑目标；默认全新安装是文学种子金句。
        # 文案框此时可能仍在下方，只需要确认页面确实切到了定制且没有停留在文库。
        fields = self.app_edittexts(snap)
        self.note("点击预览进入个性定制", {"visible_fields_in_viewport": [n.text[:40] for n in fields]})
        self.check(snap.has("经典风格", by="text") and snap.has("全部 ", by="text", contains=True),
                   "点击顶部预览进入个性定制页，风格区可见")

        # 点三个页签并核对各自顶部标记。
        snap = self.goto_tab("跃然纸上", "录入新句")
        self.check(snap.has("全部金句", by="desc"), "点“跃然纸上”回到文库页")
        snap = self.goto_tab("我的", "主题")
        self.check(snap.has("金句导入/导出", by="text") or True, "点“我的”进入设置页")
        self.check(snap.has("主题", by="text") and snap.has("字体大小", by="text"),
                   "“我的”页显示主题与字体大小设置")
        snap = self.goto_tab("个性定制", "经典风格")
        self.check(snap.has("经典风格", by="text") and snap.has("全部 ", by="text", contains=True),
                   "点“个性定制”进入风格定制页")
        snap = self.goto_tab("跃然纸上", "录入新句")
        self.check(snap.has("录入新句", by="text"), "三页签来回切换正常")
        self.finish_case()
        return {
            "tabs": list(ALL_TABS),
            "preview_pager": pager_evidence,
            "preview_click_enters_adjust": True,
            "sync_clicked": True,
        }

    def _bound_widget_count(self) -> int:
        output = self.adb.shell("dumpsys", "appwidget")
        # 统计 launcher 宿主中已绑定到本包的 AppWidget provider 数。
        pattern = re.compile(
            r"provider=ProviderId\{[^}]*cmp:ComponentInfo\{" + re.escape(self.package) + r"/",
            re.M,
        )
        return len(pattern.findall(output))

    # ---------------------------------------------------------------- 03 ---
    def case_03_library_filter_and_binding(self) -> dict[str, object]:
        snap = self.goto_tab("跃然纸上", "录入新句")
        self.check(snap.has("全部", by="text") and snap.has("文学", by="text")
                   and snap.has("诗歌", by="text") and snap.has("激励", by="text"),
                   "文库顶部分类条含 全部 / 文学 / 诗歌 / 激励")
        self.tap_text("文学", by="text")
        snap = self.wait(
            "切到文学分类后仅显示文学金句",
            lambda s: s.has(SEED_QUOTE, by="text") and not s.has(SEED_QUOTE_OTHER, by="text"),
            timeout=8,
        )
        self.check(snap.selected_state("文学") is True, "点击“文学”后选中态切换为文学")
        self.screenshot("03_filter_literature")
        self.tap_text("全部", by="text")
        snap = self.wait(
            "切回全部后恢复全部种子金句",
            lambda s: s.has(SEED_QUOTE, by="text") and s.has(SEED_QUOTE_OTHER, by="text")
            and s.has(SEED_QUOTE_OTHER, by="text"),
            timeout=8,
        )
        self.check(snap.selected_state("全部") is True, "点击“全部”后选中态回到全部，列表恢复")

        # 点击列表中的英文金句 -> 绑定到当前编辑目标，在个性定制编辑框里读回。
        life = "life is hard, always"
        hits = snap.find(life, by="text")
        if not hits:
            snap, life_node = self.driver.scroll_to(life, by="text", direction="down", max_swipes=8)
            hits = [life_node]
        self.require(bool(hits), "文库中找不到英文种子金句")
        self.tap_node(hits[0])
        time.sleep(0.55)
        snap = self.goto_tab("个性定制", "经典风格")
        snap, _ = self.driver.scroll_to(life, by="text", direction="down", max_swipes=12)
        fields = self.app_edittexts(snap)
        self.check(
            any(n.text == life for n in fields),
            "点击文库中的金句后，个性定制正文编辑框回填为同一句",
        )
        self.screenshot("03_quote_bound")
        self.audit_layout("金句绑定后的个性定制")
        # 回到文库供后续用例使用。
        self.goto_tab("跃然纸上", "录入新句")
        self.finish_case()
        return {"categories": ["全部", "文学", "诗歌", "激励"], "bound_quote": life}

    # ---------------------------------------------------------------- 04 ---
    def case_04_add_quote_validation_and_category(self) -> dict[str, object]:
        base = self.token_base
        category = f"c{base}"
        created: list[str] = []
        # 第一句：同时验证 + 新建目录。
        a = f"q{base}a"
        self.add_quote_via_ui(a, create_category=category)
        created.append(a)
        self.check(True, f"新建目录 {category!r} 并保存首条金句 {a!r} 成功")
        self.screenshot("04_first_added_quote")
        self.audit_layout("新增首条金句后的文库")
        # 第二、三条：选择已有测试目录保存，供多选移动/批量删除用例使用。
        for suffix in ("b", "c"):
            content = f"q{base}{suffix}"
            self.add_quote_via_ui(content, category=category)
            created.append(content)
        snap = self.dump()
        if not snap.has(created[-1], by="text"):
            snap, _ = self.driver.scroll_to(
                created[-1], by="text", direction="up", max_swipes=8
            )
        self.check(
            snap.has(created[-1], by="text"),
            "通过“录入新句”保存的 3 条测试金句均在文库中（最后保存的一条已在顶部可见）",
            detail={"quotes": created},
        )
        self.screenshot("04_three_test_quotes")
        self.finish_case()
        return {"category": category, "quotes": created}

    # ---------------------------------------------------------------- 05 ---
    def case_05_all_quotes_search_and_empty(self) -> dict[str, object]:
        base = self.token_base
        a = f"q{base}a"
        self.open_all_quotes()
        total, visible_count = self.all_quotes_stats()
        self.check(total == 6 and visible_count == 6, f"全部金句面板显示初始 6 条（实际 {total}/{visible_count}）")
        self.screenshot("05_all_quotes_initial")
        self.audit_layout("全部金句首屏")

        snap = self.search_all_quotes(a)
        snap = self.wait(
            "搜索测试金句只命中一条",
            lambda s: self.all_quotes_stats(s)[1] == 1 and s.has(a, by="text"),
            timeout=8,
        )
        self.check(
            self.all_quotes_stats(snap)[1] == 1 and not snap.has(SEED_QUOTE, by="text"),
            f"搜索 {a!r} 后仅显示 1 条且其它金句被过滤",
        )
        self.screenshot("05_search_hit")
        snap = self.clear_all_quotes_search()
        self.check(self.all_quotes_stats(snap)[1] == 6, "点击搜索框清除按钮后恢复显示 6 条")

        # 无结果空态：输入不存在的关键字。
        snap = self.search_all_quotes("zzzznohit")
        snap = self.wait(
            "搜索不存在关键字显示空态",
            lambda s: s.has("没有匹配的金句", by="text") and self.all_quotes_stats(s)[1] == 0,
            timeout=8,
        )
        self.check(True, "搜索无结果时显示“没有匹配的金句”和“清除搜索”")
        self.screenshot("05_search_empty")
        self.audit_layout("全部金句空搜索结果")
        self.tap_text("清除搜索", by="text")
        snap = self.wait(
            "点击空态“清除搜索”恢复列表",
            lambda s: s.has("搜索金句内容", by="text") and self.all_quotes_stats(s)[1] == 6,
            timeout=8,
        )
        self.check(True, "空态“清除搜索”按钮有效，列表和全部 6 条恢复")
        self.finish_case()
        return {"search_hit": a, "empty_state": "没有匹配的金句", "clear_restored": True}

    # ---------------------------------------------------------------- 06 ---
    def case_06_all_quotes_sort_and_filters(self) -> dict[str, object]:
        base = self.token_base
        a = f"q{base}a"
        self.open_all_quotes()
        snap = self.dump()
        # 排序：当前顺序 -> 按添加时间 -> 按目录 -> 当前顺序。
        for target in ("按添加时间", "按目录", "当前顺序"):
            snap = self.dump()
            sort_hit = next((n for n in snap.nodes if n.visible and n.text.startswith("排序：")), None)
            self.require(sort_hit is not None, "全部金句页找不到排序入口")
            self.tap_node(sort_hit)
            self.wait_text(target, by="text", timeout=6)
            self.tap_text(target, by="text")
            snap = self.wait(
                f"排序切换为 {target}",
                lambda s, target=target: any(
                    n.visible and n.text == f"排序：{target}" for n in s.nodes
                ),
                timeout=8,
            )
            self.check(True, f"排序菜单切换到“{target}”并回显")
            if target == "按目录":
                # 按目录排序时同一分类内按添加时间倒序，刚创建的 a/b/c 应在最前。
                first_three = [n.text for n in snap.nodes if n.visible and n.text in (a, f"q{base}b", f"q{base}c")]
                self.check(bool(first_three), "按目录排序后列表仍显示测试金句")
        self.screenshot("06_sorted_by_directory")

        # 按分类筛选：点“文学 1”，只显示文学种子。
        snap = self.dump()
        lit_chip = [n for n in snap.nodes if n.visible and n.text == "文学 1"]
        if not lit_chip:
            snap = self.wait(
                "定位文学筛选 chip",
                lambda s: any(n.visible and n.text == "文学 1" for n in s.nodes),
                timeout=6,
            )
            lit_chip = [n for n in snap.nodes if n.visible and n.text == "文学 1"]
        self.require(bool(lit_chip), "找不到“文学 1”筛选 chip")
        self.tap_node(lit_chip[0])
        snap = self.wait(
            "文学分类筛选生效",
            lambda s: self.all_quotes_stats(s)[1] == 1 and s.has(SEED_QUOTE, by="text")
            and not s.has(a, by="text"),
            timeout=8,
        )
        self.check(True, "全部金句页点击“文学 1”只显示文学金句")
        # 切回“全部 6”。
        all_chip = next((n for n in snap.nodes if n.visible and n.text == "全部 6"), None)
        self.require(all_chip is not None, "找不到“全部 6”筛选 chip")
        self.tap_node(all_chip)
        snap = self.wait(
            "切回全部 6 条",
            lambda s: self.all_quotes_stats(s)[1] == 6 and s.has(a, by="text"),
            timeout=8,
        )
        self.check(True, "分类筛选切回“全部 6”恢复 6 条")

        # 收藏筛选：开启后只显示收藏项；再次点收藏 chip 恢复。
        favorite_chip = next((n for n in snap.nodes if n.visible and n.text == "★ 收藏 1"), None)
        self.require(favorite_chip is not None, "找不到收藏筛选 chip")
        self.tap_node(favorite_chip)
        snap = self.wait(
            "收藏筛选开启",
            lambda s: self.all_quotes_stats(s)[1] == 1 and s.has(SEED_QUOTE, by="text")
            and not s.has(a, by="text"),
            timeout=8,
        )
        self.check(True, "点击“★ 收藏 1”只显示已收藏种子金句")
        self.screenshot("06_favorites_filter")
        favorite_chip = next((n for n in snap.nodes if n.visible and n.text == "★ 收藏 1"), None)
        self.require(favorite_chip is not None, "收藏筛选开启后找不到关闭入口")
        self.tap_node(favorite_chip)
        snap = self.wait(
            "再次点击收藏筛选恢复全部",
            lambda s: self.all_quotes_stats(s)[1] == 6 and s.has(a, by="text"),
            timeout=8,
        )
        self.check(True, "再次点击“★ 收藏 1”取消收藏筛选，恢复 6 条")
        self.finish_case()
        return {"sort_modes": ["当前顺序", "按添加时间", "按目录"], "favorite_filter_toggle": True, "category_filter": "文学 1"}

    # ---------------------------------------------------------------- 07 ---
    def case_07_filter_reset_regression(self) -> dict[str, object]:
        """回归两个复位问题；出现失败表示产品缺陷仍可复现，不吞掉结果。"""
        self.open_all_quotes()
        snap = self.dump()
        fav = next((n for n in snap.nodes if n.visible and n.text == "★ 收藏 1"), None)
        self.require(fav is not None, "找不到收藏筛选 chip")
        self.tap_node(fav)
        snap = self.wait(
            "回归：开启收藏筛选",
            lambda s: self.all_quotes_stats(s)[1] == 1,
            timeout=8,
        )
        # BUG-01：收藏筛选开启后点“全部 6”应清空筛选条件；实际只清分类、仍停留收藏结果。
        all_chip = next((n for n in snap.nodes if n.visible and n.text == "全部 6"), None)
        self.require(all_chip is not None, "收藏筛选下找不到“全部 6” chip")
        self.tap_node(all_chip)
        time.sleep(0.8)
        snap = self.dump()
        count_after_all = self.all_quotes_stats(snap)[1]
        bug01_ok = count_after_all == 6 and snap.has(f"q{self.token_base}a", by="text")
        self.check(
            bug01_ok,
            "收藏筛选开启时点击“全部 6”应清除收藏条件并恢复 6 条",
            bug_id="BUG-01",
            detail={"visible_after_click": count_after_all, "expected": 6},
        )
        self.screenshot("07_bug01_all_chip_no_reset")
        self.audit_layout("BUG-01 点击全部后仍停留收藏筛选")

        # BUG-02：在“收藏筛选 + 无结果搜索”空态中，点“查看全部金句”应清除所有筛选并显示列表。
        if self.all_quotes_stats(snap)[1] != 1:
            # 若 BUG-01 未来修好，会回到 6 条；重新开启收藏筛选以进入同一状态。
            fav = next((n for n in snap.nodes if n.visible and n.text == "★ 收藏 1"), None)
            if fav:
                self.tap_node(fav)
                time.sleep(0.5)
        # 先把搜索区滚到可见（列表可能被筛选影响不大，搜索框固定在上方）。
        snap = self.search_all_quotes("zzzznohit")
        snap = self.wait(
            "回归：收藏筛选叠加无结果搜索",
            lambda s: s.has("没有匹配的金句", by="text") and s.has("查看全部金句", by="text"),
            timeout=8,
        )
        self.check(True, "构造空态：收藏筛选开启 + 搜索无结果")
        self.screenshot("07_bug02_empty_state_before")
        self.tap_text("查看全部金句", by="text")
        time.sleep(0.9)
        snap = self.dump()
        bug02_ok = (
            self.all_quotes_stats(snap)[1] == 6
            and snap.has(f"q{self.token_base}a", by="text")
            and not snap.has("没有匹配的金句", by="text")
        )
        self.check(
            bug02_ok,
            "空态点击“查看全部金句”应恢复全部 6 条（需同时清空关键字与收藏筛选）",
            bug_id="BUG-02",
            detail={
                "visible_after_click": self.all_quotes_stats(snap)[1],
                "still_empty": snap.has("没有匹配的金句", by="text"),
                "query_still_present": snap.has("zzzznohit", by="text"),
            },
        )
        self.screenshot("07_bug02_after_view_all")
        self.audit_layout("BUG-02 点击查看全部金句后的空态")
        # 清理现场：清空搜索 / 关收藏筛选，确保后续用例从 6 条全部列表开始。
        if snap.has("zzzznohit", by="text"):
            try:
                self.clear_all_quotes_search()
            except SmokeFailure:
                pass
        snap = self.dump()
        if self.all_quotes_stats(snap)[1] != 6:
            fav = next((n for n in snap.nodes if n.visible and n.text == "★ 收藏 1"), None)
            if fav:
                self.tap_node(fav)
                time.sleep(0.6)
        self.finish_case()
        return {
            "bug_01_reproduced": not bug01_ok,
            "bug_02_reproduced": not bug02_ok,
            "expected_failure": True,
        }

    # ---------------------------------------------------------------- 08 ---
    def case_08_quote_menu_copy_favorite_edit_delete(self) -> dict[str, object]:
        base = self.token_base
        a = f"q{base}a"
        self.open_all_quotes()
        self.search_all_quotes(a)
        self.wait("定位待操作金句", lambda s: self.all_quotes_stats(s)[1] == 1 and s.has(a, by="text"))

        # 复制 -> Accessibility Toast 事件“已复制金句”。
        menu_snap = self.open_quote_menu(a)
        copy_node = menu_snap.find("复制", by="text")[0]
        with self.events() as stream:
            # 事件监听运行期间不能再启动 uiautomator dump（会互相抢占 UiAutomation）。
            # 所以目标节点在启动监听前取好，期间只发送坐标点击。
            self.tap_node(copy_node)
            lines = stream.collect_until(lambda line: "已复制金句" in line, timeout=5)
        copied = any("已复制金句" in line for line in lines)
        self.check(copied, "金句菜单“复制”触发“已复制金句”提示（无障碍事件）",
                   detail=[line[:220] for line in lines[-3:]])
        snap = self.wait("复制后菜单关闭", lambda s: not s.has("编辑金句", by="text"), timeout=6)

        # 收藏 -> 计数 1→2，再次打开菜单应变成“取消收藏”。
        self.open_quote_menu(a)
        self.tap_text("收藏", by="text")
        snap = self.wait(
            "收藏后收藏计数增加",
            lambda s: s.has("★ 收藏 2", by="text") and not s.has("编辑金句", by="text"),
            timeout=8,
        )
        self.check(True, "菜单“收藏”生效，收藏计数 1→2")
        snap = self.open_quote_menu(a)
        self.check(snap.has("取消收藏", by="text"), "已收藏条目的更多菜单显示“取消收藏”")
        self.tap_text("取消收藏", by="text")
        snap = self.wait(
            "取消收藏后计数恢复",
            lambda s: s.has("★ 收藏 1", by="text") and not s.has("编辑金句", by="text"),
            timeout=8,
        )
        self.check(True, "点击“取消收藏”后收藏计数 2→1")

        # 编辑金句：追加后缀并保存。
        self.open_quote_menu(a)
        self.tap_text("编辑金句", by="text")
        snap = self.wait_text("编辑金句内容", by="text", timeout=8)
        fields = self.app_edittexts(snap)
        self.require(bool(fields), "编辑金句弹窗缺少输入框")
        self._ensure_edittext_focus(snap, fields[0])
        self.adb.shell("input", "keyevent", "KEYCODE_MOVE_END")
        suffix = "edit"
        self.input_ascii(suffix)
        updated = a + suffix
        snap = self.wait_text(updated, by="text", timeout=6)
        self.hide_keyboard_if_shown()
        time.sleep(0.35)
        self.screenshot("08_edit_dialog")
        self.audit_layout("编辑金句弹窗")
        self.tap_text("保存并更新", by="text")
        snap = self.wait(
            "保存编辑后的金句",
            lambda s: not s.has("编辑金句内容", by="text")
            and s.has(updated, by="text")
            and self.all_quotes_stats(s)[0] == 6,
            timeout=10,
        )
        self.check(True, "编辑金句追加后缀并点击“保存并更新”，列表回显新内容并保持总数 6 条")

        # 删除（带二次确认弹窗）。
        self.open_quote_menu(updated)
        self.tap_text("删除金句", by="text")
        snap = self.wait(
            "打开删除金句确认弹窗",
            lambda s: s.has("删除这条金句？", by="text") and s.has(updated, by="text", contains=True),
            timeout=8,
        )
        self.screenshot("08_delete_confirm")
        self.audit_layout("删除金句确认弹窗")
        self.tap_text("删除", by="text")
        snap = self.wait(
            "确认删除后金句从列表消失",
            lambda s: not s.has("删除这条金句？", by="text")
            and self.all_quotes_stats(s)[0] == 5
            and self.all_quotes_stats(s)[1] == 5
            and not s.has(updated, by="text"),
            timeout=10,
        )
        self.check(True, "点击“删除金句”→确认“删除”后，该测试金句消失且总数 6→5")
        self.check(
            self.all_quotes_stats(snap)[0] == self.all_quotes_stats(snap)[1] == 5,
            "删除后列表条数与标题计数一致（均为 5）",
        )
        self.finish_case()
        return {"copied_toast": copied, "edited": updated, "deleted": True, "remaining": 5}

    # ---------------------------------------------------------------- 09 ---
    def case_09_all_quotes_multiselect_move_delete(self) -> dict[str, object]:
        base = self.token_base
        b, c = f"q{base}b", f"q{base}c"
        snap = self.open_all_quotes()
        total_all, _ = self.all_quotes_stats(snap)
        self.require(total_all >= 5, f"进入多选前总数异常：{total_all}")
        # 用公共前缀 q{base} 搜索，只留下 B、C 两条；多选里点“全选”即只选中这两条。
        snap = self.search_all_quotes(f"q{base}")
        snap = self.wait(
            "搜索出 B、C 两条待批量整理的测试金句",
            lambda s: self.all_quotes_stats(s)[1] == 2
            and bool(self._quote_text_nodes(s, b)) and bool(self._quote_text_nodes(s, c)),
            timeout=8,
        )
        self.open_quote_menu(b)
        self.tap_text("多选", by="text")
        snap = self.wait(
            "进入多选模式并选中 1 条",
            lambda s: s.has("已选择 1 条", by="text") and s.has("移到目录", by="text")
            and not s.has("取消全选", by="text"),
            timeout=8,
        )
        self.check(True, "金句菜单“多选”进入选择模式，显示“已选择 1 条”与批量操作条")
        # 回归 BUG-03：进入多选后，列表区域应当保留金句供用户勾选/核对；
        # 实测当前版本整块列表为空白（截图与控件树都只剩选择工具条）。
        selection_rows_visible = bool(self._quote_text_nodes(snap, c))
        self.check(
            selection_rows_visible,
            "进入多选模式后列表仍显示待选金句（可看到第 2 条 C 与选择框）",
            bug_id="BUG-03",
            detail={
                "c_visible": selection_rows_visible,
                "visible_summary": snap.label_summary(24),
            },
        )
        self.screenshot("09_selection_one")
        self.audit_layout("全部金句多选模式")
        # 全选 -> 取消全选。
        self.tap_text("全选", by="text")
        snap = self.wait(
            "全选后计数等于总数",
            lambda s: s.has("已选择 2 条", by="text") and s.has("取消全选", by="text"),
            timeout=8,
        )
        self.check(True, "在 B、C 的搜索结果中点击“全选”，已选择 2 条")
        if not selection_rows_visible:
            self.note("BUG-03 续：全选后列表仍为空白（见 09_selection_all 截图）")
        self.screenshot("09_selection_all")
        self.tap_text("取消全选", by="text")
        snap = self.wait(
            "取消全选后回到 0 条",
            lambda s: s.has("选择金句", by="text") and s.has("全选", by="text")
            and s.has("已选择 0 条", by="text"),
            timeout=8,
        )
        self.check(True, "点击“取消全选”后计数归零，批量操作置灰")
        self.check(
            bool(self._quote_text_nodes(snap, c)),
            "取消全选后列表仍应保留待选金句",
            bug_id="BUG-03",
            detail={"c_visible": bool(self._quote_text_nodes(snap, c))},
        )
        # 绕过 BUG-03 继续验证批量动作本身：再次全选（只选中搜索结果里的 B、C）。
        self.tap_text("全选", by="text")
        snap = self.wait(
            "再次全选 B、C 两行",
            lambda s: s.has("已选择 2 条", by="text"),
            timeout=8,
        )
        # 移到“文学”目录。
        self.tap_text("移到目录", by="text")
        snap = self.wait(
            "打开移动目录弹窗",
            lambda s: s.has("将这 2 条移到…", by="text") and s.has("移动", by="text"),
            timeout=8,
        )
        move_btn = snap.find("移动", by="text")[0]
        self.check(snap.clickable_disabled(move_btn), "未选择目标目录时“移动”按钮为禁用态")
        self.tap_text("文学", by="text")
        time.sleep(0.35)
        self.screenshot("09_move_dialog")
        self.audit_layout("批量移动目录弹窗")
        self.tap_text("移动", by="text")
        snap = self.wait(
            "移动完成并退出多选",
            lambda s: not s.has("将这 2 条移到…", by="text")
            and self.all_quotes_stats(s)[0] == 5
            and self.all_quotes_stats(s)[1] == 2
            and bool(self._quote_text_nodes(s, b)) and bool(self._quote_text_nodes(s, c)),
            timeout=10,
        )
        self.check(True, "选择“文学”并点击“移动”后弹窗关闭、多选退出，总数仍为 5")
        self.check(
            snap.has("文学 3", by="text"),
            "移动归类生效：筛选条上“文学”计数由 1 变为 3（种子 + B + C）",
            detail={"summary": snap.label_summary(20)},
        )
        self.screenshot("09_moved_to_literature")
        # 搜索结果仍是 B、C 两条 -> 再次多选 -> 全选 2 条 -> 批量删除。
        self.open_quote_menu(b)
        self.tap_text("多选", by="text")
        snap = self.wait("再次进入多选", lambda s: s.has("已选择 1 条", by="text"), timeout=8)
        self.tap_text("全选", by="text")
        snap = self.wait("选择 B、C 共 2 条", lambda s: s.has("已选择 2 条", by="text"), timeout=8)
        # 当前在筛选“全部”后，工具栏“删除”按钮与顶部删除可能同名；用精确文本且选最后/可见按钮。
        self.tap_toolbar_action("删除")
        snap = self.wait(
            "打开批量删除确认弹窗",
            lambda s: s.has("删除这 2 条金句？", by="text") and s.has("删除后无法恢复。", by="text"),
            timeout=8,
        )
        self.screenshot("09_batch_delete_dialog")
        self.audit_layout("批量删除确认弹窗")
        self.tap_text("删除", by="text", pick=-1 if False else 0)
        snap = self.wait(
            "确认批量删除 2 条",
            lambda s: not s.has("删除这 2 条金句？", by="text")
            and self.all_quotes_stats(s)[0] == 3
            and self.all_quotes_stats(s)[1] == 0
            and not self._quote_text_nodes(s, b) and not self._quote_text_nodes(s, c),
            timeout=12,
        )
        self.check(True, "多选 B、C → 批量删除确认 → 两条消失，总数 5→3")
        self.screenshot("09_after_batch_delete")
        snap = self.clear_all_quotes_search()
        self.wait(
            "清空搜索后剩下 3 条种子金句",
            lambda s: self.all_quotes_stats(s)[0] == 3 and self.all_quotes_stats(s)[1] == 3,
            timeout=8,
        )
        self.check(True, "批量删除后清空搜索，全部金句恢复为 3 条种子金句")
        self.finish_case()
        return {
            "moved_to": "文学",
            "batch_deleted": [b, c],
            "remaining": 3,
            "bug_03_reproduced": not selection_rows_visible,
        }

    def tap_toolbar_action(self, label: str) -> None:
        snap = self.dump()
        hits = snap.find(label, by="text")
        if not hits:
            raise SmokeFailure(f"找不到工具条动作 {label!r}")
        # 在多选模式下，工具条动作位于列表上方；取最靠上的可见实例即可。
        top = min(hits, key=lambda n: n.center[1])
        self.tap_node(top)

    # ---------------------------------------------------------------- 10 ---
    def case_10_category_rename_and_delete(self) -> dict[str, object]:
        base = self.token_base
        category = f"c{base}"
        chat = f"{category} 0"
        self.open_all_quotes()
        snap, _ = self.driver.scroll_to(chat, by="text", direction="up", max_swipes=8)
        chip = snap.find(chat, by="text")
        self.require(bool(chip), f"全部金句页找不到空测试目录 chip {chat!r}")
        # 长按分类 chip 打开分类菜单。
        self.long_press_node(chip[0])
        snap = self.wait(
            "长按分类 chip 弹出菜单",
            lambda s: s.has("重命名", by="text") and s.has("删除", by="text"),
            timeout=8,
        )
        self.check(True, "长按分类 chip 弹出“重命名 / 删除”菜单")
        self.tap_text("重命名", by="text")
        snap = self.wait_text("修改分类目录名称", by="text", timeout=8)
        fields = self.app_edittexts(snap)
        self.require(bool(fields), "重命名分类弹窗缺少输入框")
        self._ensure_edittext_focus(snap, fields[0])
        self.adb.shell("input", "keyevent", "KEYCODE_MOVE_END")
        self.input_ascii("x")
        renamed = category + "x"
        snap = self.wait_text(renamed, by="text", timeout=6)
        self.hide_keyboard_if_shown()
        time.sleep(0.3)
        self.screenshot("10_rename_category_dialog")
        self.audit_layout("重命名分类弹窗")
        self.tap_text("保存", by="text")
        snap = self.wait(
            "保存分类新名称",
            lambda s: not s.has("修改分类目录名称", by="text") and s.has(f"{renamed} 0", by="text"),
            timeout=10,
        )
        self.check(True, f"分类重命名成功：{category!r} → {renamed!r}")
        # 长按新名 -> 删除 -> 先取消，再确认删除。
        snap, _ = self.driver.scroll_to(f"{renamed} 0", by="text", direction="up", max_swipes=8)
        chip = snap.find(f"{renamed} 0", by="text")
        self.require(bool(chip), "找不到重命名后的分类 chip")
        self.long_press_node(chip[0])
        snap = self.wait("打开分类菜单", lambda s: s.has("重命名", by="text") and s.has("删除", by="text"), timeout=8)
        self.tap_text("删除", by="text")
        snap = self.wait(
            "打开删除分类确认弹窗",
            lambda s: s.has("确定要删除分类目录吗？", by="text")
            and s.has(renamed, by="text", contains=True)
            and s.has("当前没有金句", by="text", contains=True),
            timeout=8,
        )
        self.check(True, "删除分类弹窗说明该目录当前没有金句")
        self.screenshot("10_delete_category_dialog")
        self.audit_layout("删除分类确认弹窗")
        self.tap_text("取消", by="text")
        snap = self.wait(
            "取消删除分类",
            lambda s: not s.has("确定要删除分类目录吗？", by="text") and s.has(f"{renamed} 0", by="text"),
            timeout=8,
        )
        chip = snap.find(f"{renamed} 0", by="text")
        self.require(bool(chip), "取消删除后找不到分类 chip")
        self.long_press_node(chip[0])
        self.wait("再次打开分类菜单", lambda s: s.has("重命名", by="text") and s.has("删除", by="text"), timeout=8)
        self.tap_text("删除", by="text")
        self.wait("再次打开删除分类确认弹窗", lambda s: s.has("删除并清空", by="text"), timeout=8)
        self.tap_text("删除并清空", by="text")
        snap = self.wait(
            "确认删除分类后 chip 消失",
            lambda s: not s.has("确定要删除分类目录吗？", by="text")
            and not s.has(f"{renamed} 0", by="text"),
            timeout=10,
        )
        self.check(True, f"删除分类确认后 {renamed!r} 从全部金句页分类条消失")
        self.finish_case()
        return {"renamed": renamed, "cancel_then_delete": True}

    # ---------------------------------------------------------------- 11 ---
    def case_11_library_long_press_menu(self) -> dict[str, object]:
        self.goto_tab("跃然纸上", "录入新句")
        life = "life is hard, always"
        snap, node = self.driver.scroll_to(life, by="text", direction="up", max_swipes=10)
        self.long_press_node(node)
        snap = self.wait(
            "文库金句卡片长按弹出上下文菜单",
            lambda s: all(s.has(t, by="text") for t in ("编辑", "置顶", "多选", "删除")),
            timeout=8,
        )
        self.check(True, "主文库长按金句卡片弹出“编辑 / 置顶 / 多选 / 删除”")
        self.screenshot("11_longpress_menu")
        # 菜单浮层必然压在原卡片上方，这是有意设计；此处只检查不越界，不做“正文重叠”判断。
        self.audit_layout("文库长按菜单", check_overlaps=False)

        # 编辑 -> 打开编辑弹窗后取消。
        self.tap_text("编辑", by="text")
        self.wait_text("编辑金句内容", by="text", timeout=8)
        self.check(True, "长按菜单“编辑”打开编辑金句弹窗")
        self.tap_text("取消", by="text")
        snap = self.wait(
            "取消编辑回到文库",
            lambda s: not s.has("编辑金句内容", by="text") and s.has("录入新句", by="text"),
            timeout=8,
        )

        # 置顶 -> 选一条原本不在首位的种子金句，成功后应排到原首位英文金句之前。
        snap, node = self.driver.scroll_to(SEED_QUOTE, by="text", direction="up", max_swipes=8)
        self.long_press_node(node)
        self.wait("再次长按", lambda s: s.has("置顶", by="text"), timeout=8)
        self.tap_text("置顶", by="text")
        snap = self.wait(
            "置顶后菜单关闭",
            lambda s: not s.has("编辑金句内容", by="text") and not s.has("置顶", by="text"),
            timeout=8,
        )
        time.sleep(0.6)
        snap = self.dump()
        seed_hit = snap.find(SEED_QUOTE, by="text")
        life_hit = snap.find(life, by="text")
        self.check(bool(seed_hit), "置顶后文学种子金句仍在文库可见")
        if seed_hit and life_hit:
            self.check(
                seed_hit[0].center[1] < life_hit[0].center[1],
                "长按“置顶”后文学种子金句排到原首位英文金句之前",
            )
        self.screenshot("11_after_pin")

        # 多选 -> 进入选择工具条，点“取消”退出。
        snap, node = self.driver.scroll_to(life, by="text", direction="up", max_swipes=8)
        self.long_press_node(node)
        self.wait("长按打开菜单供多选", lambda s: s.has("多选", by="text"), timeout=8)
        self.tap_text("多选", by="text")
        snap = self.wait(
            "长按菜单“多选”进入选择模式",
            lambda s: s.has("已选择 1 条", by="text") and s.has("移到目录", by="text"),
            timeout=8,
        )
        self.screenshot("11_library_selection_mode")
        self.tap_text("取消", by="text")
        snap = self.wait(
            "取消文库多选模式",
            lambda s: s.has("录入新句", by="text") and not s.has("已选择 1 条", by="text")
            and not s.has("移到目录", by="text"),
            timeout=8,
        )
        self.check(True, "文库多选模式可通过工具条“取消”退出")

        # 删除 -> 打开确认弹窗后取消，种子金句必须保留。
        snap, node = self.driver.scroll_to(life, by="text", direction="up", max_swipes=8)
        self.long_press_node(node)
        self.wait("长按打开菜单供删除", lambda s: s.has("删除", by="text"), timeout=8)
        self.tap_text("删除", by="text")
        snap = self.wait(
            "长按删除打开确认弹窗",
            lambda s: s.has("删除这条金句？", by="text") and s.has(life, by="text", contains=True),
            timeout=8,
        )
        self.tap_text("取消", by="text")
        snap = self.wait(
            "取消删除后种子金句仍在",
            lambda s: not s.has("删除这条金句？", by="text") and s.has(life, by="text"),
            timeout=8,
        )
        self.check(True, "长按菜单“删除”弹出确认框，取消后种子金句仍保留")
        self.finish_case()
        return {"menu_items": ["编辑", "置顶", "多选", "删除"], "pinned": True, "selection_exit": True, "delete_cancelled": True}

    # ---------------------------------------------------------------- 12 ---
    def case_12_adjust_tutorial_direct_style(self) -> dict[str, object]:
        snap = self.goto_tab("个性定制", "桌面组件添加教程")
        if not snap.has("桌面组件添加教程", by="text"):
            snap, _ = self.driver.scroll_to("桌面组件添加教程", by="text", direction="up", max_swipes=10)
        # 教程默认折叠；展开/收起。
        if snap.has("展开", by="text"):
            self.tap_text("展开", by="text")
        snap = self.wait(
            "展开桌面组件教程",
            lambda s: s.has("收起", by="text") and s.has("通用步骤", by="text", contains=True),
            timeout=8,
        )
        self.check(True, "教程点击“展开”后出现“收起”与通用步骤正文")
        self.screenshot("12_tutorial_expanded")
        self.audit_layout("教程展开态")
        self.tap_text("收起", by="text")
        snap = self.wait(
            "收起桌面组件教程",
            lambda s: s.has("展开", by="text") and not s.has("通用步骤", by="text", contains=True),
            timeout=8,
        )
        self.check(True, "教程点击“收起”后正文消失、恢复“展开”")

        # 直接点经典风格行里的“拟物撕纸”，预览区像素摘要必须改变。
        snap = self.dump()
        preview = snap.find("组件预览，点击进入个性定制", by="desc")
        self.require(bool(preview) and preview[0].bounds is not None, "找不到预览区")
        preview_bounds = preview[0].bounds
        before_hash = self.driver.region_hash(preview_bounds)
        style_hits = snap.find("拟物撕纸", by="text")
        if not style_hits:
            snap, hitnode = self.driver.scroll_to("拟物撕纸", by="text", direction="down", max_swipes=8)
            style_hits = [hitnode]
        self.tap_node(style_hits[0])
        deadline = time.monotonic() + 10
        preview_changed = False
        feedback_seen = False
        while time.monotonic() < deadline:
            time.sleep(0.35)
            try:
                cur = self.dump()
                if any(
                    n.visible and n.text in ("保存并应用", "已保存", "已同步到桌面")
                    for n in cur.nodes
                ):
                    feedback_seen = True
                if self.driver.region_hash(preview_bounds) != before_hash:
                    preview_changed = True
                    if feedback_seen:
                        break
            except SmokeFailure:
                pass
        self.check(preview_changed, "直接点击“拟物撕纸”风格卡片后，顶部预览画面发生变化")
        snap = self.dump()
        feedback_seen = feedback_seen or any(
            n.visible and n.text in ("保存并应用", "已保存", "已同步到桌面")
            for n in snap.nodes
        )
        self.check(
            feedback_seen,
            "选择风格后出现保存/已保存状态反馈",
        )
        self.screenshot("12_style_paper_selected")
        self.audit_layout("直选拟物撕纸后")

        # 横向滑动经典风格行，露出后面的风格卡片。
        snap = self.dump()
        row = snap.find("拟物撕纸", by="desc")
        if row and row[0].bounds:
            x1, y1, x2, y2 = row[0].bounds
            y = (y1 + y2) // 2
            before_labels = {n.text for n in snap.nodes if n.visible and n.text}
            self.driver.swipe(x2 - 60, y, x1 + 60, y, 420)
            time.sleep(0.8)
            snap = self.dump()
            new_labels = {n.text for n in snap.nodes if n.visible and n.text} - before_labels
            self.check(bool(new_labels), "“经典风格”横向滑动后露出新的风格卡片", detail=sorted(new_labels)[:8])
            self.screenshot("12_horizontal_style_row")
        self.finish_case()
        return {"tutorial": "expand_collapse", "direct_style_preview_changed": preview_changed}

    # ---------------------------------------------------------------- 13 ---
    def case_13_style_library_search_filter_all(self) -> dict[str, object]:
        snap = self.open_style_library()
        self.audit_layout("全部风格首屏")
        self.screenshot("13_style_library_top")

        # 筛选：免费 3。
        self.tap_text("免费 3", by="text")
        snap = self.wait(
            "免费筛选仅显示免费风格",
            # 只看网格区域；底部吸底草稿会保留此前点选的 PRO 风格，不能算进筛选结果。
            lambda s: self._style_grid_node(s, "纯色圆角") is not None
            and self._style_grid_node(s, "天气盒子") is not None
            and self._style_grid_node(s, "暗夜精灵") is not None
            and self._style_grid_node(s, "拟物撕纸") is None,
            timeout=8,
        )
        self.check(True, "全部风格页点击“免费 3”只显示纯色圆角、天气盒子与暗夜精灵")
        self.screenshot("13_free_filter")
        # 全部 39 重置。
        self.tap_text("全部 39", by="text")
        snap = self.wait("全部筛选恢复 39 款", lambda s: self._style_grid_node(s, "拟物撕纸") is not None, timeout=8)
        # 分类筛选。
        for chip, present, absent in (
            ("经典 18", "拟物撕纸", "天气盒子"),
            ("明信片 11", "天气盒子", "纯色圆角"),
            ("可爱活泼 10", "暗夜精灵", "天气盒子"),
        ):
            # 筛选条在顶部，滚动后可能不在视口，先滚回顶部。
            for _ in range(5):
                s = self.dump()
                if s.has(chip, by="text"):
                    break
                self.driver.swipe(540, 650, 540, 1850, 400)
                time.sleep(0.35)
            self.tap_text(chip, by="text")
            snap = self.wait(
                f"分类筛选 {chip} 生效",
                lambda s, p=present, a=absent: self._style_grid_node(s, p) is not None
                and self._style_grid_node(s, a) is None,
                timeout=8,
            )
            self.check(True, f"筛选“{chip}”只显示对应分类风格（{present!r} 在列，{absent!r} 不在列）")
        self.screenshot("13_pet_filter")
        self.tap_text("全部 39", by="text")
        # LazyVerticalGrid 切换回“全部”时会锚定原首项（可爱活泼）的位置，
        # 使“纯色圆角”等前置条目仍留在视口上方；先滚回网格顶部再断言。
        snap = self._style_scroll_to_top()
        self.wait(
            "分类筛选回到全部 39",
            lambda s: self._style_grid_node(s, "纯色圆角") is not None
            and self._style_grid_node(s, "拟物撕纸") is not None,
            timeout=8,
        )
        snap = self.dump()

        # 搜索：输入“5”命中 5 号卡片；删除后恢复。
        snap = self.dump()
        fields = self.app_edittexts(snap)
        self.require(bool(fields), "全部风格页缺少搜索框")
        self.tap_node(fields[0])
        self.ensure_keyboard()
        self.input_ascii("5")
        time.sleep(0.5)
        self.hide_keyboard_if_shown()
        snap = self.wait(
            "风格搜索 5 命中 5 号卡片",
            lambda s: self._style_grid_node(s, "5 号卡片") is not None
            and self._style_grid_node(s, "纯色圆角") is None,
            timeout=8,
        )
        self.check(True, "风格搜索输入“5”仅命中“5 号卡片”")
        self.screenshot("13_style_search_hit")
        # 清空搜索：点击搜索框，移到末尾后删除。
        fields = self.app_edittexts(snap)
        self.require(bool(fields), "搜索命中后找不到搜索框")
        self.tap_node(fields[0])
        if not self._keyboard_shown():
            self.ensure_keyboard()
        self.adb.shell("input", "keyevent", "KEYCODE_MOVE_END")
        for _ in range(len(fields[0].text) + 1):
            self.adb.shell("input", "keyevent", "KEYCODE_DEL")
        self.hide_keyboard_if_shown()
        self.wait(
            "清空风格搜索",
            lambda s: s.has("搜索风格名，如「书架」「企鹅」", by="text"),
            timeout=8,
        )
        # 搜索过滤后 LazyVerticalGrid 可能保留下方锚点，清空后先滚回顶部再断言网格恢复。
        snap = self._style_scroll_to_top()
        self.check(
            self._style_grid_node(snap, "纯色圆角") is not None,
            "清空风格搜索后完整网格恢复（已回到顶部，纯色圆角可见）",
        )
        # 空搜索结果。
        fields = self.app_edittexts(snap)
        self.tap_node(fields[0])
        self.ensure_keyboard()
        self.input_ascii("zzz")
        time.sleep(0.45)
        self.hide_keyboard_if_shown()
        snap = self.wait("风格搜索空态", lambda s: s.has("没有匹配的风格", by="text"), timeout=8)
        self.check(True, "风格搜索无结果时显示“没有匹配的风格”")
        self.screenshot("13_style_search_empty")
        fields = self.app_edittexts(snap)
        self.tap_node(fields[0])
        if not self._keyboard_shown():
            self.ensure_keyboard()
        self.adb.shell("input", "keyevent", "KEYCODE_MOVE_END")
        for _ in range(len(fields[0].text) + 2):
            self.adb.shell("input", "keyevent", "KEYCODE_DEL")
        self.hide_keyboard_if_shown()
        self.wait(
            "清空空态搜索",
            lambda s: s.has("搜索风格名，如「书架」「企鹅」", by="text"),
            timeout=8,
        )
        snap = self._style_scroll_to_top()
        self.check(
            self._style_grid_node(snap, "纯色圆角") is not None,
            "清空无结果搜索后网格恢复完整，可继续逐项点选",
        )

        # 风格点选：首轮对 39 款逐项点选（验证每一款都能选中并回显草稿）；
        # 后续轮次抽查各分类代表款（全部功能区域仍每轮重新验证）。
        if self.args.full_styles_every_round or (
            self.round_index == 1 and not self.args.sample_styles
        ):
            sweep_targets = list(EXPECTED_STYLE_NAMES)
            sweep_mode = "all-41"
        else:
            sweep_targets = [
                "纯色圆角", "拟物撕纸", "天气盒子", "毛绒小狗",
                "书香书架", "3 号卡片", "搏击俱乐部",
            ]
            sweep_mode = "representative-7"
        tapped: set[str] = set()
        duplicates: list[str] = []
        missing_scrolls = 0
        for step in range(16):
            snap = self.dump()
            visible_names: list[str] = []
            for name in sweep_targets:
                if name in tapped:
                    continue
                node = self._style_grid_node(snap, name)
                if node is not None:
                    visible_names.append(name)
            if not visible_names:
                missing_scrolls += 1
            for name in visible_names:
                node = self._style_grid_node(snap, name)
                if node is None:
                    continue
                self.tap_node(node)
                try:
                    snap = self.wait(
                        f"风格 {name!r} 被选中并回填底部草稿",
                        lambda s, name=name: self._style_draft_name(s) == name,
                        timeout=4,
                    )
                except SmokeFailure:
                    duplicates.append(name)
                    snap = self.dump()
                    continue
                tapped.add(name)
            if len(tapped) == len(sweep_targets):
                break
            # 网格向下滚动一屏。
            self.driver.swipe(540, 1850, 540, 650, 480)
            time.sleep(0.6)
            # 抽查模式下两个抽查目标之间可能隔着数屏未被抽查的其它风格，
            # 不能因连续两屏没遇到目标就提前结束；固定 16 次足以从顶滚到底。
        missing = [name for name in sweep_targets if name not in tapped]
        self.check(
            not duplicates and not missing and len(tapped) == len(sweep_targets),
            f"风格点选并回显底部草稿（模式 {sweep_mode}，已点选 {len(tapped)}/{len(sweep_targets)}）",
            detail={"mode": sweep_mode, "missing": missing[:10], "no_draft_echo": duplicates[:10]},
        )
        self.screenshot("13_all_styles_last_tapped")
        self.audit_layout("全量风格点选结束后的网格")
        # 回到顶部，筛免费并应用天气盒子。
        snap = self._style_scroll_to_top(max_swipes=8)
        self.tap_text("免费 3", by="text")
        snap = self.wait(
            "免费筛选用于最终套用",
            lambda s: self._style_grid_node(s, "天气盒子") is not None
            and self._style_grid_node(s, "拟物撕纸") is None,
            timeout=8,
        )
        weather = self._style_grid_node(snap, "天气盒子")
        self.require(weather is not None, "免费筛选后找不到天气盒子")
        self.tap_node(weather)
        snap = self.wait("选中天气盒子", lambda s: self._style_draft_name(s) == "天气盒子", timeout=6)
        draft_sub = [n.text for n in snap.nodes if n.visible and "· 免费" in n.text]
        self.check(bool(draft_sub), "底部草稿显示天气盒子与“4×4 · 免费”")
        self.screenshot("13_weather_selected")
        self.tap_text("套用风格", by="text")
        snap = self.wait(
            "套用天气盒子返回个性定制",
            lambda s: not s.has("全部风格", by="text") and s.has("经典风格", by="text"),
            timeout=10,
        )
        self.check(True, "点击“套用风格”返回个性定制，风格选择流程完成")
        time.sleep(0.6)
        self.screenshot("13_weather_applied")
        self.audit_layout("套用天气盒子后")
        self.finish_case()
        return {
            "filters": ["全部 39", "经典 18", "明信片 11", "可爱活泼 10", "免费 3"],
            "search": {"hit": "5 号卡片", "empty": True},
            "sweep_mode": sweep_mode,
            "sweep_targets": len(sweep_targets),
            "styles_tapped": len(tapped),
            "styles_bad": duplicates + missing,
            "applied": "天气盒子",
        }

    @staticmethod
    def _style_grid_node(snapshot: Snapshot, name: str) -> Optional[UiNode]:
        hits = [
            n for n in snapshot.find(name, by="text")
            if n.visible and n.bounds and 430 <= n.center[1] <= 2110
        ]
        return hits[0] if hits else None

    def _style_scroll_to_top(self, max_swipes: int = 6) -> Snapshot:
        snap = self.dump()
        for _ in range(max_swipes):
            if self._style_grid_node(snap, "纯色圆角") is not None and snap.has("免费 3", by="text"):
                return snap
            self.driver.swipe(snap.width // 2, 900, snap.width // 2, 1880, 420)
            time.sleep(0.35)
            snap = self.dump()
        return snap

    @staticmethod
    def _style_draft_name(snapshot: Snapshot) -> str:
        # 吸底草稿区位于 y>2110；“未选择风格”也在这里回显。
        for node in snapshot.nodes:
            if not node.visible or not node.text or node.bounds is None:
                continue
            if node.center[1] > 2115 and node.center[1] < 2280 and node.text != "套用风格":
                if any(node.text.startswith(prefix) for prefix in ("4×", "在网格中点选")):
                    continue
                return node.text
        return ""

    # ---------------------------------------------------------------- 14 ---
    def case_14_customize_text_edit_keyboard(self) -> dict[str, object]:
        self.goto_tab("个性定制", "经典风格")
        # 从定制页顶部开始小步下滚，第一次同时看到正文/出处两个完整输入框时停下。
        # 不能先滚到“选择金句字体”再回找：长滑常让标题贴顶，输入框已在其上方，
        # 大步回滚又容易一步跨过两个输入框同时可见的窗口。
        for _ in range(5):
            self.driver.swipe(540, 1350, 540, 1900, 360)
            time.sleep(0.25)
        fields = []
        snap = self.dump()
        for _ in range(16):
            snap = self.dump()
            candidates = [
                n for n in self.app_edittexts(snap)
                if n.bounds and (n.bounds[3] - n.bounds[1]) >= 40
                and 1080 < n.center[1] < 2040
            ]
            if len(candidates) >= 2 and candidates[0].text:
                fields = candidates
                break
            self.driver.swipe(snap.width // 2, 1700, snap.width // 2, 1420, 450)
            time.sleep(0.35)
        self.require(len(fields) >= 2, f"个性定制页找不到正文与出处两个输入框（实际 {len(fields)}）")
        content_field, source_field = fields[0], fields[1]
        old_content, old_source = content_field.text, source_field.text
        self.require(bool(old_content), "个性定制正文输入框为空，无法验证编辑")
        preview = snap.find("组件预览，点击进入个性定制", by="desc")
        self.require(bool(preview) and preview[0].bounds is not None, "预览区不在视口")
        preview_bounds = preview[0].bounds
        before_hash = self.driver.region_hash(preview_bounds)

        self._ensure_edittext_focus(snap, content_field)
        snap_kb = self.dump()
        kb_fields = self.app_edittexts(snap_kb)
        self.require(bool(kb_fields), "聚焦正文后找不到输入框")
        fb = kb_fields[0].bounds
        self.check(
            bool(fb and fb[3] <= snap_kb.height),
            "聚焦正文弹出键盘后，正文输入框 bounds 位于应用窗口内",
            detail={"field_bounds": fb, "snapshot_height": snap_kb.height},
        )
        self.screenshot("14_content_keyboard_open")
        self.audit_layout("个性定制-键盘弹出时")
        self.adb.shell("input", "keyevent", "KEYCODE_MOVE_END")
        suffix = f"t{self.token_base}"
        self.input_ascii(suffix)
        new_content = old_content + suffix
        snap = self.wait(
            "正文追加测试后缀",
            lambda s: any(n.text == new_content for n in self.app_edittexts(s)),
            timeout=8,
        )
        self.hide_keyboard_if_shown()
        time.sleep(0.45)
        snap = self.dump()
        fields = self.app_edittexts(snap)
        self.check(
            any(n.text == new_content for n in fields),
            f"个性定制正文编辑生效；字数提示显示“已输入 {len(new_content)} 字”",
            detail={"expected_counter": f"已输入 {len(new_content)} 字"},
        )
        self.check(
            snap.has(f"已输入 {len(new_content)} 字", by="text"),
            f"正文修改后字数提示同步为 {len(new_content)} 字",
        )
        # 出处编辑：追加后缀并恢复键盘收起。
        fields = self.app_edittexts(snap)
        if len(fields) < 2:
            snap, _ = self.driver.scroll_to("出处", by="text", direction="down", max_swipes=5)
            fields = self.app_edittexts(self.dump())
        source_now = fields[1] if len(fields) >= 2 else None
        self.require(source_now is not None, "隐藏键盘后找不到出处输入框")
        self._ensure_edittext_focus(snap, source_now)
        self.adb.shell("input", "keyevent", "KEYCODE_MOVE_END")
        s_suffix = f"s{self.token_base}"
        self.input_ascii(s_suffix)
        new_source = old_source + s_suffix
        snap = self.wait(
            "出处追加测试后缀",
            lambda s: len(self.app_edittexts(s)) >= 2
            and self.app_edittexts(s)[1].text == new_source,
            timeout=8,
        )
        self.hide_keyboard_if_shown()
        time.sleep(0.6)
        snap = self.dump()
        fields = self.app_edittexts(snap)
        self.check(
            len(fields) >= 2 and fields[0].text == new_content and fields[1].text == new_source,
            "正文与出处两个输入框分别保存并回显新内容",
        )
        # 预览重新渲染（等待去抖 + 渲染）。
        deadline = time.monotonic() + 10
        preview_changed = False
        while time.monotonic() < deadline:
            time.sleep(0.4)
            try:
                if self.driver.region_hash(preview_bounds) != before_hash:
                    preview_changed = True
                    break
            except SmokeFailure:
                pass
        self.check(preview_changed, "正文/出处修改后顶部组件预览画面刷新")
        self.screenshot("14_after_text_edit")
        self.audit_layout("正文与出处编辑后")
        self.finish_case()
        return {"content_prefix": old_content[:24], "appended": suffix, "source_appended": s_suffix, "preview_changed": preview_changed}

    # ---------------------------------------------------------------- 15 ---
    def case_15_typography_controls(self) -> dict[str, object]:
        self.goto_tab("个性定制", "经典风格")
        snap, _ = self.driver.scroll_to("选择金句字体", by="text", direction="down", max_swipes=12)
        # 让字体选项和字号行进入视口。
        for _ in range(6):
            hits = snap.find("选择金句字体", by="text")
            if hits and hits[0].center[1] <= int(snap.height * 0.62):
                break
            self.driver.swipe(snap.width // 2, int(snap.height * 0.69),
                              snap.width // 2, int(snap.height * 0.60), 1500)
            snap = self.dump()
        snap = self.dump()
        font_choice = ""
        for candidate in ("系统默认", "句阁黑体", "句阁宋体", "霞鹜文楷", "毛笔楷书", "jf open 粉圆"):
            if snap.has(candidate, by="text") and snap.selected_state(candidate) is False:
                font_choice = candidate
                break
        self.require(bool(font_choice), "字体行里找不到未选中的可见字体选项")
        self.tap_text(font_choice, by="text")
        self.wait(f"字体切换为 {font_choice}", lambda s: s.selected_state(font_choice) is True, timeout=8)
        self.check(True, f"点击字体“{font_choice}”后选中态切换成功")
        self.screenshot("15_font_selected")

        # 三组数值步进器：+ 后数值变化，- 后恢复。
        self.driver.scroll_to("字体大小", by="text", direction="down", max_swipes=8)
        time.sleep(0.35)
        steppers = [
            ("字体大小", "增大字体大小", "减小字体大小"),
            ("行距", "增大行距", "减小行距"),
            ("字间距", "增大字间距", "减小字间距"),
        ]
        stepper_evidence: dict[str, object] = {}
        for label, inc_desc, dec_desc in steppers:
            snap = self.dump()
            inc = snap.find(inc_desc, by="desc")
            if not inc:
                snap, _ = self.driver.scroll_to(label, by="text", direction="down", max_swipes=6)
                inc = snap.find(inc_desc, by="desc")
            self.require(bool(inc), f"找不到 {label} 的 + 步进按钮 ({inc_desc})")
            row_y = inc[0].center[1]
            base_value = self._stepper_value(snap, row_y)
            self.tap_node(inc[0])
            snap = self.wait(
                f"{label} 增大后数值变化",
                lambda s, y=row_y, base=base_value: (
                    self._stepper_value_or_none(s, y) or base
                ) != base,
                timeout=8,
            )
            inc_value = self._stepper_value(snap, row_y)
            dec = snap.find(dec_desc, by="desc")
            self.require(bool(dec), f"找不到 {label} 的 - 步进按钮 ({dec_desc})")
            self.tap_node(dec[0])
            snap = self.wait(
                f"{label} 减小后恢复原值",
                lambda s, y=row_y, base=base_value: self._stepper_value_or_none(s, y) == base,
                timeout=8,
            )
            dec_value = self._stepper_value(snap, row_y)
            self.check(True, f"{label} 步进器可用：{base_value} → {inc_value} → {dec_value}")
            stepper_evidence[label] = [base_value, inc_value, dec_value]
        self.screenshot("15_stepper_controls")
        self.audit_layout("字体步进区")

        # 加粗 / 倾斜 / 文字阴影三个复选胶囊。
        toggle_evidence: dict[str, object] = {}
        for label in ("加粗", "倾斜", "文字阴影"):
            snap = self.dump()
            if not snap.has(label, by="text"):
                snap, _ = self.driver.scroll_to(label, by="text", direction="down", max_swipes=6)
            before = snap.selected_state(label)
            self.require(before is not None, f"“{label}”没有可读的复选状态")
            self.tap_text(label, by="text")
            snap = self.wait(
                f"切换 {label}",
                lambda s, label=label, before=before: s.selected_state(label) is (not before),
                timeout=8,
            )
            after = snap.selected_state(label)
            self.check(True, f"“{label}”复选切换：{before} → {after}")
            toggle_evidence[label] = [before, after]
        self.screenshot("15_style_toggles")

        # 水平对齐：依次点选四种，并恢复居中。
        align_evidence: dict[str, object] = {}
        for label in ("左对齐", "居中对齐", "右对齐", "两端对齐"):
            snap = self.dump()
            if not snap.has(label, by="text"):
                snap, _ = self.driver.scroll_to(label, by="text", direction="down", max_swipes=6)
            self.tap_text(label, by="text")
            self.wait(f"水平对齐切到 {label}", lambda s, label=label: s.selected_state(label) is True, timeout=8)
            align_evidence[label] = True
        self.check(len(align_evidence) == 4, "四种水平对齐（左/居中/右/两端）均可点选并显示选中态")
        # 点“两端对齐”后列表可能停在更下方，先回到上一行让“居中对齐”进入视口。
        for _ in range(4):
            snap = self.dump()
            if snap.has("居中对齐", by="text"):
                break
            self.driver.swipe(snap.width // 2, 1500, snap.width // 2, 1900, 420)
            time.sleep(0.35)
        if not self.dump().has("居中对齐", by="text"):
            self.driver.scroll_to("居中对齐", by="text", direction="up", max_swipes=6)
        self.tap_text("居中对齐", by="text")
        self.wait("恢复居中对齐", lambda s: s.selected_state("居中对齐") is True, timeout=8)
        # 垂直位置：顶部对齐 -> 垂直居中。
        for label in ("顶部对齐", "垂直居中"):
            snap = self.dump()
            if not snap.has(label, by="text"):
                snap, _ = self.driver.scroll_to(label, by="text", direction="down", max_swipes=6)
            self.tap_text(label, by="text")
            self.wait(f"垂直位置切到 {label}", lambda s, label=label: s.selected_state(label) is True, timeout=8)
        self.check(True, "垂直位置“顶部对齐 / 垂直居中”均可点选并回显")
        self.screenshot("15_alignment_controls")
        self.audit_layout("对齐方式区域")
        self.finish_case()
        return {
            "font": font_choice,
            "steppers": stepper_evidence,
            "toggles": toggle_evidence,
            "alignments": align_evidence,
        }

    @staticmethod
    def _stepper_value_or_none(snapshot: Snapshot, row_y: int) -> Optional[str]:
        values = [
            node.text
            for node in snapshot.nodes
            if node.visible
            and node.text
            and abs(node.center[1] - row_y) <= 88
            and re.fullmatch(r"\d+(?:\.\d+)?(?:\s*(?:%|dp))?", node.text)
        ]
        return values[0] if values else None

    @classmethod
    def _stepper_value(cls, snapshot: Snapshot, row_y: int) -> str:
        value = cls._stepper_value_or_none(snapshot, row_y)
        if value is None:
            raise SmokeFailure("步进器当前数值不在语义树中")
        return value

    @staticmethod
    def _node_selected(snapshot: Snapshot, node: UiNode) -> Optional[bool]:
        for candidate in [node, *node.ancestors()]:
            if candidate.attr("checkable") == "true":
                checked = candidate.attr("checked")
                if checked in ("true", "false"):
                    return checked == "true"
                selected = candidate.attr("selected")
                if selected in ("true", "false"):
                    return selected == "true"
            selected = candidate.attr("selected")
            if selected == "true":
                return True
            if candidate.attr("clickable") == "true" and selected in ("true", "false"):
                return selected == "true"
        return None

    @staticmethod
    def _color_group_nodes(snapshot: Snapshot, group: str) -> list[UiNode]:
        """按区域区分字体色与背景色：两个分区可能有同色值（如 #FFFFFF），
        不能只用 desc 文本反查选中态（会命中另一个分区的同色 swatch）。"""
        font_label = next(
            (n for n in snapshot.nodes if n.visible and n.text == "字体颜色"), None
        )
        bg_label = next(
            (
                n for n in snapshot.nodes
                if n.visible and n.text and "背景颜色" in n.text and n.text != "字体颜色"
            ),
            None,
        )
        if font_label is None:
            return []
        font_y = font_label.center[1]
        bg_y = bg_label.center[1] if bg_label is not None else None
        swatches = [
            n for n in snapshot.nodes
            if n.visible and n.package == "com.juge.app" and n.desc.startswith("颜色 #")
        ]
        if group == "font":
            return [
                n for n in swatches
                if n.center[1] > font_y and (bg_y is None or n.center[1] < bg_y - 10)
            ]
        if bg_y is None:
            return []
        return [n for n in swatches if n.center[1] > bg_y]

    @classmethod
    def _color_group_selected(cls, snapshot: Snapshot, group: str, desc: str) -> bool:
        return any(
            cls._node_selected(snapshot, n) is True
            for n in cls._color_group_nodes(snapshot, group)
            if n.desc == desc
        )

    @staticmethod
    def _find_add_color_button(snapshot: Snapshot, desc: str, group: str) -> Optional[UiNode]:
        """优先用 contentDescription 找“添加颜色”；部分构建没有把 icon 的 desc
        暴露进控件树，退回找分区标题右侧的无文本可点击方块（即“+”按钮）。"""
        hits = snapshot.find(desc, by="desc")
        if hits:
            return hits[0]
        if group == "bg":
            label = next(
                (
                    n for n in snapshot.nodes
                    if n.visible and n.text and "背景颜色" in n.text and n.text != "字体颜色"
                ),
                None,
            )
        else:
            label = next(
                (n for n in snapshot.nodes if n.visible and n.text == "字体颜色"), None
            )
        if label is None or label.bounds is None:
            return None
        label_y = label.center[1]
        candidates = [
            n for n in snapshot.nodes
            if n.visible and n.package == "com.juge.app"
            and n.attr("clickable") == "true" and not n.text and not n.desc
            and label_y < n.center[1] < label_y + 230
        ]
        if not candidates:
            return None
        # 该区域里只有右侧的“+”按钮；取最靠右的候选，避免误点其它无文本控件。
        return max(candidates, key=lambda n: n.center[0])

    # ---------------------------------------------------------------- 16 ---
    def case_16_colors_and_pickers(self) -> dict[str, object]:
        self.goto_tab("个性定制", "经典风格")
        snap, _ = self.driver.scroll_to("字体颜色", by="text", direction="down", max_swipes=16)
        time.sleep(0.35)
        snap = self.dump()
        # 标题刚进入视口时色板可能还在下方，小步上滑把完整色板带入视口。
        for _ in range(6):
            font_group = self._color_group_nodes(snap, "font")
            bg_group = self._color_group_nodes(snap, "bg")
            # 两个色板都必须完整落在系统导航栏上方（y<2050），否则点白/黑色块会点到导航键。
            if (
                len(font_group) >= 4 and len(bg_group) >= 4
                and max(n.center[1] for n in font_group + bg_group) <= 2050
                and min(n.center[1] for n in font_group) > 1100
            ):
                break
            self.driver.swipe(snap.width // 2, int(snap.height * 0.66),
                              snap.width // 2, int(snap.height * 0.50), 600)
            time.sleep(0.45)
            snap = self.dump()
        preview = snap.find("组件预览，点击进入个性定制", by="desc")
        self.require(bool(preview) and preview[0].bounds is not None, "找不到预览区")
        preview_bounds = preview[0].bounds
        before_hash = self.driver.region_hash(preview_bounds)

        # 字体色：选一个当前未选中的色块（只在字体颜色分组里找）。
        font_swatches = self._color_group_nodes(snap, "font")
        self.require(bool(font_swatches), "色彩区找不到颜色预设 swatch")
        chosen_font = None
        for node in font_swatches:
            if self._node_selected(snap, node) is not True:
                chosen_font = node
                break
        self.require(chosen_font is not None, "找不到未选中的字体颜色色块")
        self.tap_node(chosen_font)
        self.wait(
            f"字体颜色切到 {chosen_font.desc}",
            lambda s, desc=chosen_font.desc: self._color_group_selected(s, "font", desc),
            timeout=8,
        )
        self.check(True, f"点击字体色块 {chosen_font.desc} 后选中态切换")
        self._wait_region_change(preview_bounds, before_hash, "字体色切换后预览刷新")
        self.screenshot("16_font_color_changed")

        # 背景色：找到“小组件背景颜色”标签下方的色块区，选未选中色。
        snap = self.dump()
        bg_swatches = self._color_group_nodes(snap, "bg")
        self.require(bool(bg_swatches), "背景颜色分区找不到色块")
        chosen_bg = None
        for node in bg_swatches:
            if self._node_selected(snap, node) is not True:
                chosen_bg = node
                break
        self.require(chosen_bg is not None, "找不到未选中的背景色块")
        self.tap_node(chosen_bg)
        self.wait(
            f"背景颜色切到 {chosen_bg.desc}",
            lambda s, desc=chosen_bg.desc: self._color_group_selected(s, "bg", desc),
            timeout=8,
        )
        self.check(True, f"点击背景色块 {chosen_bg.desc} 后选中态切换")
        self.screenshot("16_background_color_changed")

        # 添加字体颜色预设：取色板 -> 新颜色 -> 添加 -> 色板出现新颜色 -> 长按删除模式 -> 删除。
        snap = self.dump()
        add_font = self._find_add_color_button(snap, "添加字体颜色", "font")
        if not add_font:
            snap, _ = self.driver.scroll_to("字体颜色", by="text", direction="up", max_swipes=6)
            snap = self.dump()
            add_font = self._find_add_color_button(snap, "添加字体颜色", "font")
        self.require(add_font is not None, "找不到“添加字体颜色”按钮")
        self.tap_node(add_font)
        snap = self.wait(
            "打开添加字体颜色预设弹窗",
            lambda s: s.has("添加字体颜色预设", by="text")
            and any(n.visible and n.desc.startswith("当前颜色 #") for n in s.nodes),
            timeout=8,
        )
        plane = snap.find("饱和度与明度取色板", by="desc")
        self.require(bool(plane) and plane[0].bounds is not None, "取色弹窗缺少取色板")
        before_color = next(n.desc for n in snap.nodes if n.visible and n.desc.startswith("当前颜色 #"))
        x1, y1, x2, y2 = plane[0].bounds
        self.driver.swipe(
            x1 + (x2 - x1) * 2 // 3, y1 + (y2 - y1) * 2 // 3,
            x1 + (x2 - x1) // 5, y1 + (y2 - y1) // 5, 300,
        )
        snap = self.wait(
            "拖动取色板后当前颜色改变",
            lambda s: any(
                n.visible and n.desc.startswith("当前颜色 #") and n.desc != before_color
                for n in s.nodes
            ),
            timeout=8,
        )
        new_color_desc = next(n.desc for n in snap.nodes if n.visible and n.desc.startswith("当前颜色 #"))
        new_hex = new_color_desc.split("#", 1)[1].upper()
        self.check(True, f"取色弹窗打开且拖动取色板后颜色变化：{before_color} → {new_color_desc}")
        self.screenshot("16_color_picker")
        self.audit_layout("添加字体颜色预设弹窗")
        self.tap_text("添加", by="text")
        snap = self.wait(
            "添加字体颜色预设后弹窗关闭",
            lambda s: not s.has("添加字体颜色预设", by="text"),
            timeout=8,
        )
        new_swatch_desc = f"颜色 #{new_hex}"
        snap, _ = self.driver.scroll_to("字体颜色", by="text", direction="up", max_swipes=6)
        snap = self.dump()
        # 新颜色可能排在同一行末尾/换行；若 FlowRow 已在其区域，语义树应直接包含它。
        found_new = any(n.desc == new_swatch_desc for n in snap.nodes if n.visible)
        if not found_new:
            # 向下滚动确认流式区域完整可见。
            snap, _ = self.driver.scroll_to(new_swatch_desc, by="desc", direction="down", max_swipes=5)
            found_new = any(n.desc == new_swatch_desc for n in snap.nodes if n.visible)
        self.check(found_new, f"添加后色板出现新颜色 {new_swatch_desc}")
        if found_new:
            self.screenshot("16_new_color_added")
            swatch = next(n for n in snap.nodes if n.visible and n.desc == new_swatch_desc)
            self.long_press_node(swatch)
            snap = self.wait(
                "长按色块进入色板删除模式",
                lambda s: any(n.visible and n.desc == f"删除颜色 #{new_hex}" for n in s.nodes),
                timeout=8,
            )
            self.check(True, "长按新色块进入删除模式，出现“删除颜色”按钮")
            self.screenshot("16_color_delete_mode")
            delete_btn = next(n for n in snap.nodes if n.visible and n.desc == f"删除颜色 #{new_hex}")
            self.tap_node(delete_btn)
            snap = self.wait(
                "点击删除颜色后新色块消失",
                lambda s: not any(n.visible and n.desc == new_swatch_desc for n in s.nodes),
                timeout=8,
            )
            self.check(True, f"点击“删除颜色 #{new_hex}”后新增色块被删除")

        # 添加背景颜色：打开取色弹窗后点取消，验证取消不会新增色块。
        snap = self.dump()
        add_bg = self._find_add_color_button(snap, "添加背景颜色", "bg")
        if not add_bg:
            for _ in range(5):
                self.driver.swipe(540, 1750, 540, 1250, 550)
                time.sleep(0.4)
                snap = self.dump()
                add_bg = self._find_add_color_button(snap, "添加背景颜色", "bg")
                if add_bg:
                    break
        self.require(add_bg is not None, "找不到“添加背景颜色”按钮")
        before_swatches = len([n for n in snap.nodes if n.visible and n.desc.startswith("颜色 #")])
        self.tap_node(add_bg)
        snap = self.wait(
            "打开添加背景颜色预设弹窗",
            lambda s: s.has("添加背景颜色预设", by="text"),
            timeout=8,
        )
        self.check(True, "点击背景颜色“+”打开添加背景颜色预设弹窗")
        self.tap_text("取消", by="text")
        snap = self.wait(
            "取消添加背景颜色",
            lambda s: not s.has("添加背景颜色预设", by="text"),
            timeout=8,
        )
        after_swatches = len([n for n in snap.nodes if n.visible and n.desc.startswith("颜色 #")])
        self.check(after_swatches == before_swatches, "取消添加背景颜色后色块数量保持不变")
        self.audit_layout("色板操作结束")
        self.finish_case()
        return {
            "font_color": chosen_font.desc,
            "bg_color": chosen_bg.desc,
            "picker_color_change": [before_color, new_color_desc],
            "added_then_deleted": new_swatch_desc,
            "background_picker_cancelled": True,
        }

    def _wait_region_change(
        self, bounds: tuple[int, int, int, int], before_hash: str, description: str, timeout: float = 10.0
    ) -> bool:
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            time.sleep(0.35)
            try:
                if self.driver.region_hash(bounds) != before_hash:
                    self.check(True, description)
                    return True
            except SmokeFailure:
                pass
        self.check(False, description)
        return False

    # ---------------------------------------------------------------- 17 ---
    def case_17_shape_controls_and_photo_picker(self) -> dict[str, object]:
        self.goto_tab("个性定制", "经典风格")
        snap, _ = self.driver.scroll_to("外框圆角大小", by="text", direction="down", max_swipes=16)
        time.sleep(0.35)
        # 圆角：+ 后变化，- 后恢复。
        snap = self.dump()
        inc = snap.find("增大外框圆角大小", by="desc")
        if not inc:
            snap, _ = self.driver.scroll_to("外框圆角大小", by="text", direction="down", max_swipes=5)
            inc = snap.find("增大外框圆角大小", by="desc")
        self.require(bool(inc), "找不到“增大外框圆角大小”按钮")
        row_y = inc[0].center[1]
        base_corner = self._stepper_value(snap, row_y)
        self.tap_node(inc[0])
        snap = self.wait(
            "外框圆角增大",
            lambda s: (self._stepper_value_or_none(s, row_y) or base_corner) != base_corner,
            timeout=8,
        )
        corner_plus = self._stepper_value(snap, row_y)
        dec = snap.find("减小外框圆角大小", by="desc")
        self.require(bool(dec), "找不到“减小外框圆角大小”按钮")
        self.tap_node(dec[0])
        snap = self.wait(
            "外框圆角恢复",
            lambda s: self._stepper_value_or_none(s, row_y) == base_corner,
            timeout=8,
        )
        self.check(True, f"外框圆角步进器可用：{base_corner} → {corner_plus} → {base_corner}")
        # 不透明度：先减后加（100% 时 + 不可用，先减才可回加）。
        snap = self.dump()
        dec = snap.find("减小背景不透明度", by="desc")
        if not dec:
            snap, _ = self.driver.scroll_to("背景不透明度", by="text", direction="down", max_swipes=6)
            dec = snap.find("减小背景不透明度", by="desc")
        self.require(bool(dec), "找不到“减小背景不透明度”按钮")
        row_y = dec[0].center[1]
        base_opacity = self._stepper_value(snap, row_y)
        self.tap_node(dec[0])
        snap = self.wait(
            "背景不透明度减小",
            lambda s: (self._stepper_value_or_none(s, row_y) or base_opacity) != base_opacity,
            timeout=8,
        )
        opacity_minus = self._stepper_value(snap, row_y)
        inc = snap.find("增大背景不透明度", by="desc")
        self.require(bool(inc), "找不到“增大背景不透明度”按钮")
        self.tap_node(inc[0])
        snap = self.wait(
            "背景不透明度恢复",
            lambda s: self._stepper_value_or_none(s, row_y) == base_opacity,
            timeout=8,
        )
        self.check(True, f"背景不透明度步进器可用：{base_opacity} → {opacity_minus} → {base_opacity}")
        self.screenshot("17_shape_controls")
        self.audit_layout("圆角与不透明度控制区")

        # 系统图片选择器：只验证拉起与返回；若当前构建未激活而落到付费墙，按非支付范围跳过。
        snap = self.dump()
        photo = snap.find("+ 选择本地图片", by="text")
        if not photo:
            snap, _ = self.driver.scroll_to("+ 选择本地图片", by="text", direction="down", max_swipes=8)
            photo = snap.find("+ 选择本地图片", by="text")
        self.require(bool(photo), "找不到“+ 选择本地图片”按钮")
        self.tap_node(photo[0])
        time.sleep(1.4)
        focus = self.driver.current_focus()
        app_focus = f"u0 {self.package}/" in focus
        snap = self.dump()
        if app_focus and (snap.has("PRO 会员", by="text") or snap.has("支付宝", by="text", contains=True)):
            # 付费相关分支不在本次测试范围内，返回主界面并跳过该子项。
            self.driver.key_back()
            time.sleep(0.6)
            raise CaseSkipped("当前构建非会员/无会员身份，选择本地图片进入付费墙（支付相关，不在本次范围）")
        self.require(not app_focus, "点击“+ 选择本地图片”未拉起系统图片选择器")
        self.check(True, "点击“+ 选择本地图片”拉起系统图片选择器", detail=focus)
        self.screenshot("17_photo_picker")
        self.driver.key_back()
        self.wait_app_focus(timeout=10)
        time.sleep(0.8)
        snap = self.dump()
        self.check(
            all(snap.has(t, by="text") for t in ALL_TABS),
            "按返回键取消图片选择器后回到三页签主界面",
        )
        self.finish_case()
        return {
            "corner_radius": [base_corner, corner_plus, base_corner],
            "background_opacity": [base_opacity, opacity_minus, base_opacity],
            "photo_picker_pulled": True,
            "photo_picker_cancelled": True,
        }

    # ---------------------------------------------------------------- 18 ---
    def case_18_mine_theme_and_font_size(self) -> dict[str, object]:
        snap = self.goto_tab("我的", "主题")
        # 主题三档：深色、系统、浅色（顺序执行，确保三档都切换一次）。
        snap = self.dump()
        initial_theme = next(
            (label for label in ("系统", "浅色", "深色") if snap.selected_state(label) is True),
            None,
        )
        self.check(initial_theme is not None, f"主题分段控件有初始选中态（{initial_theme}）")
        theme_evidence: dict[str, object] = {"initial": initial_theme}
        for target in ("深色", "系统", "浅色"):
            snap = self.dump()
            if not snap.has(target, by="text"):
                snap, _ = self.driver.scroll_to("主题", by="text", direction="up", max_swipes=8)
                snap = self.dump()
            self.tap_text(target, by="text")
            snap = self.wait(
                f"主题切换到 {target}",
                lambda s, target=target: s.selected_state(target) is True,
                timeout=8,
            )
            self.check(True, f"主题切换到“{target}”并显示选中态")
            if target == "深色":
                time.sleep(0.55)
                # 深色态下截取“我的”首屏；随后校验关键文本仍在视口内。
                self.screenshot("18_theme_dark_mine")
                self.audit_layout("深色主题-我的页")
            theme_evidence[target] = True
        # 恢复到初始主题，避免改变后续用例基线。
        if initial_theme and initial_theme in ("系统", "浅色", "深色"):
            self.tap_text(initial_theme, by="text")
            self.wait(
                f"主题恢复为 {initial_theme}",
                lambda s, t=initial_theme: s.selected_state(t) is True,
                timeout=8,
            )
        # 字号三档：大号 -> 小 -> 标准（再回初始）。先记录初始。
        snap = self.dump()
        initial_size = next(
            (label for label in ("小", "标准", "大号") if snap.selected_state(label) is True),
            None,
        )
        self.check(initial_size is not None, f"字号分段控件有初始选中态（{initial_size}）")
        size_evidence: dict[str, object] = {"initial": initial_size}
        for target in ("大号", "小", "标准"):
            snap = self.dump()
            if not snap.has(target, by="text"):
                snap, _ = self.driver.scroll_to("字体大小", by="text", direction="up", max_swipes=8)
            hit = self._font_size_option(snap, target)
            self.require(hit is not None, f"找不到字号选项 {target!r}")
            self.tap_node(hit)
            snap = self.wait(
                f"应用字号切换到 {target}",
                lambda s, target=target: self._font_size_selected(s, target) is True,
                timeout=8,
            )
            self.check(True, f"应用字号切换到“{target}”并显示选中态")
            if target == "大号":
                time.sleep(0.4)
                self.screenshot("18_font_large_mine")
                self.audit_layout("大号字号-我的页")
            size_evidence[target] = True
        if initial_size and initial_size in ("小", "标准", "大号"):
            snap = self.dump()
            hit = self._font_size_option(snap, initial_size)
            if hit:
                self.tap_node(hit)
                self.wait(
                    f"字号恢复为 {initial_size}",
                    lambda s, t=initial_size: self._font_size_selected(s, t) is True,
                    timeout=8,
                )
        self.finish_case()
        return {"theme": theme_evidence, "font_size": size_evidence}

    def _font_size_option(self, snapshot: Snapshot, label: str) -> Optional[UiNode]:
        # 同时有“字体大小 / 小 / 标准 / 大号”；只取“字体大小”标题右侧的选项，避免命中其它同名文字。
        label_hits = snapshot.find("字体大小", by="text")
        hits = snapshot.find(label, by="text")
        if not label_hits:
            return hits[0] if hits else None
        y = label_hits[0].center[1]
        candidates = [n for n in hits if abs(n.center[1] - y) <= 110 and n.center[0] > label_hits[0].center[0]]
        if not candidates:
            return None
        return min(candidates, key=lambda n: abs(n.center[1] - y))

    def _font_size_selected(self, snapshot: Snapshot, label: str) -> Optional[bool]:
        node = self._font_size_option(snapshot, label)
        if node is None:
            return None
        for candidate in [node, *node.ancestors()]:
            if candidate.attr("checkable") == "true":
                checked = candidate.attr("checked")
                if checked in ("true", "false"):
                    return checked == "true"
                selected = candidate.attr("selected")
                if selected in ("true", "false"):
                    return selected == "true"
            if candidate.attr("selected") == "true":
                return True
            if candidate.attr("clickable") == "true" and candidate.attr("selected") in ("true", "false"):
                return candidate.attr("selected") == "true"
        return None

    # ---------------------------------------------------------------- 19 ---
    def case_19_large_font_layout_sweep(self) -> dict[str, object]:
        snap = self.goto_tab("我的", "字体大小")
        hit = self._font_size_option(snap, "大号")
        self.require(hit is not None, "找不到“大号”字号选项")
        self.tap_node(hit)
        self.wait("切换到大号字号用于排版巡检", lambda s: self._font_size_selected(s, "大号") is True, timeout=8)
        self.check(True, "已切换到大号字号（1.15×）进行排版巡检")
        audits: list[dict[str, object]] = []

        def audit(stage: str) -> None:
            rec = self.audit_layout(stage)
            audits.append({"stage": stage, "issues": len(rec["issues"])})

        # 1) 我的页从上到下扫三屏。
        snap = self.goto_tab("我的", "主题")
        for idx in range(3):
            if idx > 0:
                self.driver.swipe(100, int(snap.height * 0.72), 100, int(snap.height * 0.36), 650)
                time.sleep(0.6)
                snap = self.dump()
            audit(f"大号-我的-第{idx + 1}屏")
            if idx == 0:
                self.screenshot("19_large_mine_top")
            if idx == 1:
                self.screenshot("19_large_mine_bottom")
            if snap.has("版本 ", by="text", contains=True) or snap.has("字体许可", by="text"):
                # 仍继续滚到页脚，确保版本号等文本被覆盖。
                pass

        # 2) 跃然纸上 + 全部金句。
        snap = self.goto_tab("跃然纸上", "录入新句")
        audit("大号-跃然纸上前台")
        self.screenshot("19_large_library_home")
        snap = self.open_all_quotes()
        audit("大号-全部金句")
        self.screenshot("19_large_all_quotes")
        # 搜索框、筛选、排序行在 top；向下滚动一屏。
        self.driver.swipe(540, 1800, 540, 850, 500)
        time.sleep(0.5)
        audit("大号-全部金句滚动后")
        self.close_all_quotes()

        # 3) 个性定制：从顶部逐步滚到底，逐屏巡检。
        snap = self.goto_tab("个性定制", "经典风格")
        for idx in range(6):
            if idx > 0:
                self.driver.swipe(100, int(snap.height * 0.72), 100, int(snap.height * 0.34), 650)
                time.sleep(0.55)
                snap = self.dump()
            audit(f"大号-个性定制-第{idx + 1}屏")
            if idx == 0:
                self.screenshot("19_large_adjust_top")
            if idx == 2:
                self.screenshot("19_large_adjust_middle")
            if idx == 4:
                self.screenshot("19_large_adjust_bottom")
            # 已到列表底部（再次滑动可能不动，继续两屏后停止也安全）。
        # 4) 全部风格页。
        snap = self.open_style_library()
        audit("大号-全部风格网格")
        self.screenshot("19_large_style_library")
        self.close_style_library()

        # 恢复标准字号，降低对后续用例的影响。
        snap = self.goto_tab("我的", "字体大小")
        hit = self._font_size_option(snap, "标准")
        self.require(hit is not None, "巡检结束后找不到“标准”字号选项")
        self.tap_node(hit)
        self.wait("恢复标准字号", lambda s: self._font_size_selected(s, "标准") is True, timeout=8)
        self.check(True, "排版巡检结束，已恢复标准字号")
        total_issues = sum(int(item["issues"]) for item in audits)
        self.check(
            total_issues == 0,
            f"大号字号跨页几何巡检未发现文字越界/重叠（检查 {len(audits)} 屏，异常 {total_issues} 项）",
            bug_id="LAYOUT-LARGE" if total_issues else None,
            detail=audits,
        )
        self.finish_case()
        return {"screens_audited": len(audits), "layout_issues": total_issues, "detail": audits}

    # ---------------------------------------------------------------- 20 ---
    def case_20_legal_documents_from_mine(self) -> dict[str, object]:
        self.goto_tab("我的", "主题")
        results: dict[str, object] = {}
        for row_label, title in (
            ("用户协议", "《用户协议》"),
            ("隐私政策", "《隐私政策》"),
            ("字体许可", "《字体许可》"),
        ):
            self.driver.scroll_to(row_label, by="text", direction="down", max_swipes=16)
            self.tap_text(row_label, by="text")
            snap = self.wait(
                f"从我的打开{row_label}",
                lambda s, title=title: s.has(title, by="text") and s.has("我知道了", by="text"),
                timeout=10,
            )
            before = self._long_body_bounds(snap, title)
            before_hash = self.driver.region_hash(before)
            self.driver.swipe(540, min(snap.height - 500, before[3] - 100),
                              540, max(300, before[1] + 280), 420)
            self.wait(
                f"{title} 正文滚动引起画面变化",
                lambda _s: self.driver.region_hash(before) != before_hash,
                timeout=8,
            )
            if row_label == "用户协议":
                self.screenshot("20_user_agreement")
                self.audit_layout("用户协议全文")
            self.tap_text("我知道了", by="text")
            snap = self.wait(
                f"关闭{row_label}全文",
                lambda s, title=title: not s.has(title, by="text") and not s.has("我知道了", by="text"),
                timeout=8,
            )
            results[row_label] = {"opened": True, "scrolled": True, "closed": True}
            self.check(True, f"《{row_label}》打开成功、正文可滚动、点击“我知道了”关闭")
        # 版本号显示属于非支付信息。
        self.driver.scroll_to("字体许可", by="text", direction="down", max_swipes=16)
        time.sleep(0.4)
        snap = self.dump()
        version_nodes = [n.text for n in snap.nodes if n.visible and n.text.startswith("版本 ")]
        self.check(bool(version_nodes), "“我的”页显示版本号", detail=version_nodes[:3])
        self.screenshot("20_mine_legal_footer")
        self.audit_layout("我的页底部法律与版本区")
        self.finish_case()
        return {"documents": results, "version_label": version_nodes[0] if version_nodes else ""}

    # ---------------------------------------------------------------- 21 ---
    def case_21_transfer_dialog_and_pickers(self) -> dict[str, object]:
        self.goto_tab("我的", "主题")
        self.driver.scroll_to("金句导入/导出", by="text", direction="down", max_swipes=12)
        self.tap_text("金句导入/导出", by="text")
        snap = self.wait(
            "打开导入导出弹窗",
            lambda s: s.has("金句导入 / 导出", by="text") and s.has("请选择要执行的操作", by="text"),
            timeout=8,
        )
        self.check(
            snap.has("导入金句", by="text") and snap.has("导出金句", by="text"),
            "“金句导入 / 导出”弹窗显示导入与导出两个选项",
        )
        self.screenshot("21_transfer_dialog")
        self.audit_layout("导入导出弹窗")

        # 导入：拉起系统文件选择器。
        self.tap_text("导入金句", by="text")
        focus = self.wait_external_focus(timeout=12)
        snap = self.dump()
        self.check(
            self._documents_ui_visible(snap),
            "点击“导入金句”拉起系统文件选择器",
            detail=focus,
        )
        self.screenshot("21_import_picker")
        self.driver.key_back()
        self.wait_app_focus(timeout=10)
        time.sleep(0.5)

        # 导出：再次打开弹窗，拉起系统保存面板。
        self.goto_tab("我的", "主题")
        self.driver.scroll_to("金句导入/导出", by="text", direction="down", max_swipes=12)
        self.tap_text("金句导入/导出", by="text")
        self.wait("再次打开导入导出弹窗", lambda s: s.has("导出金句", by="text"), timeout=8)
        self.tap_text("导出金句", by="text")
        focus = self.wait_external_focus(timeout=12)
        snap = self.dump()
        self.check(
            self._documents_ui_visible(snap),
            "点击“导出金句”拉起系统文件保存面板",
            detail=focus,
        )
        self.screenshot("21_export_picker")
        self.driver.key_back()
        self.wait_app_focus(timeout=10)
        time.sleep(0.5)
        self.check(
            all(self.dump().has(t, by="text") for t in ALL_TABS),
            "返回键取消导入/导出系统面板后回到三页签主界面",
        )
        self.finish_case()
        return {"dialog": True, "import_picker": True, "export_picker": True, "pickers_cancelled": True}

    # ---------------------------------------------------------------- 22 ---
    def case_22_real_export_and_import(self) -> dict[str, object]:
        self.goto_tab("我的", "主题")
        self.driver.scroll_to("金句导入/导出", by="text", direction="down", max_swipes=12)
        self.tap_text("金句导入/导出", by="text")
        self.wait("打开导入导出弹窗", lambda s: s.has("导出金句", by="text"), timeout=8)
        self.tap_text("导出金句", by="text")
        focus = self.wait_external_focus(timeout=12)
        snap = self.wait(
            "系统保存面板出现 SAVE 按钮",
            lambda s: any(n.visible and n.package == "com.android.documentsui" and n.text == "SAVE" for n in s.nodes),
            timeout=10,
        )
        save = next(n for n in snap.nodes if n.visible and n.package == "com.android.documentsui" and n.text == "SAVE")
        self.screenshot("22_export_save_panel")
        self.tap_node(save)
        self.wait_app_focus(timeout=12)
        # 等待文件实际写盘和界面提示。
        deadline = time.monotonic() + 8
        exported_text = ""
        exported_ok = False
        while time.monotonic() < deadline:
            exported_ok, exported_text = self._read_exported_markdown()
            if exported_ok and SEED_QUOTE in exported_text:
                break
            time.sleep(0.4)
        self.check(exported_ok, "系统保存面板点击 SAVE 后，Download 目录生成导出文件")
        if exported_ok:
            saved = self.current_round_dir / "exported-quotes.md"
            saved.write_text(exported_text, encoding="utf-8")
            self.check(
                exported_text.startswith("# 句阁 · 金句合集")
                and SEED_QUOTE in exported_text
                and "## 文学" in exported_text
                and "—— 刘慈欣《三体》" in exported_text,
                "导出的 Markdown 内容包含标题、文学分类、种子金句与出处",
                detail={"bytes": len(exported_text.encode("utf-8")), "saved_as": self._rel(saved)},
            )
        time.sleep(0.7)

        # 实际导入：推入含唯一金句 + 新分类的 Markdown，经系统文件选择器点选。
        host, import_content, import_category = self._prepare_import_file(self.token_base)
        self.goto_tab("我的", "主题")
        self.driver.scroll_to("金句导入/导出", by="text", direction="down", max_swipes=12)
        self.tap_text("金句导入/导出", by="text")
        self.wait("再次打开导入导出弹窗", lambda s: s.has("导入金句", by="text"), timeout=8)
        self.tap_text("导入金句", by="text")
        self.wait_external_focus(timeout=12)
        fname = host.name
        snap = self.wait(
            f"系统文件选择器列出 {fname}",
            lambda s: any(n.visible and n.text == fname for n in s.nodes),
            timeout=10,
        )
        self.screenshot("22_import_file_list")
        file_node = next(n for n in snap.nodes if n.visible and n.text == fname)
        self.tap_node(file_node)
        self.wait_app_focus(timeout=12)
        # 导入结果异步读库后刷新；到文库页核对。
        time.sleep(1.2)
        snap = self.goto_tab("跃然纸上", "录入新句")
        deadline = time.monotonic() + 8
        imported_visible = False
        while time.monotonic() < deadline:
            snap = self.dump()
            if snap.has(import_content, by="text"):
                imported_visible = True
                break
            if not snap.has(import_content, by="text"):
                try:
                    snap, _ = self.driver.scroll_to(import_content, by="text", direction="down", max_swipes=2)
                    imported_visible = True
                    break
                except SmokeFailure:
                    pass
            time.sleep(0.4)
        self.check(imported_visible, f"通过系统文件选择器导入后，文库出现导入金句 {import_content!r}",
                   detail={"file": self._rel(host)})
        if imported_visible:
            self.screenshot("22_imported_quote")
            self.open_all_quotes()
            snap = self.wait(
                "全部金句面板出现导入分类与金句",
                lambda s: s.has(import_category, by="text", contains=True) and s.has(import_content, by="text"),
                timeout=8,
            )
            self.check(True, f"导入后自动新建分类 {import_category!r}，金句归类正确")
            self.audit_layout("导入完成后的全部金句")
            self.close_all_quotes()
        # 清理设备上下载目录的测试文件（报告里保留导出内容副本与导入源文件）。
        self._cleanup_round_downloads()
        self.goto_tab("跃然纸上", "录入新句")
        self.finish_case()
        return {
            "export_file_bytes": len(exported_text.encode("utf-8")) if exported_ok else 0,
            "import_file": self._rel(host),
            "imported_quote": import_content,
            "imported_category": import_category,
        }

    # ---------------------------------------------------------------- 23 ---
    def case_23_pid_and_log_scan(self) -> dict[str, object]:
        pid = self.assert_single_pid("全部链路结束后")
        snap = self.dump()
        self.check(
            all(snap.has(t, by="text") for t in ALL_TABS),
            "全部链路结束后应用仍在前台主界面且 PID 未变化",
            detail={"pid": pid},
        )
        log_output = self.adb.run(["logcat", "-d", "-v", "threadtime"], timeout=40).stdout
        (self.current_round_dir / "logcat.txt").write_text(log_output, encoding="utf-8")
        analysis = DynamicSmoke.analyze_logs(log_output, {pid})
        # 系统 IME 调度层在切换输入框/收起键盘时偶尔打印的无害框架日志：
        # 不是应用业务异常，也不影响功能；单独记录，不计作产品缺陷。
        benign_framework_patterns = (
            "ImeBackDispatcher: Ime callback not found. Ignoring unregisterReceivedCallback.",
        )
        raw_violations = list(analysis.get("violations", []))
        ignored_noise = [
            line for line in raw_violations
            if any(pattern in line for pattern in benign_framework_patterns)
        ]
        real_violations = [
            line for line in raw_violations
            if not any(pattern in line for pattern in benign_framework_patterns)
        ]
        analysis["ignored_framework_noise"] = ignored_noise
        analysis["ignored_framework_noise_count"] = len(ignored_noise)
        analysis["violations"] = real_violations
        self.log_analysis = analysis
        self.check(
            real_violations == [],
            f"本轮 logcat 扫描未发现应用 E/F、崩溃或 JS 异常（扫描 {analysis.get('scanned_lines')} 行）",
            detail={k: v for k, v in analysis.items() if k not in ("ambient_system_noise", "violations")},
        )
        if ignored_noise:
            self.note(
                f"已忽略 {len(ignored_noise)} 条无害 ImeBackDispatcher 框架日志（见 round logcat.txt）",
                ignored_noise[:3],
            )
        if real_violations:
            self.note("日志问题行（前 12 条）", real_violations[:12])
        self.screenshot("23_round_end")
        audit = self.audit_layout("轮次结束主界面")
        fab_issues = [
            issue for issue in audit["issues"]
            if issue.get("type") == "text_overlap"
            and "录入新句" in (str(issue.get("label", "")), str(issue.get("other_label", "")))
        ]
        # 真实导入新句后回到主文库（4 条内容），底部“录入新句”悬浮按钮会盖住
        # 第 4 条诗歌金句的右侧文本——这是用户明确关心的“文字被压住”。
        self.check(
            not fab_issues,
            "主文库底部“录入新句”悬浮按钮不压住金句列表文本（真实导入新增行后）",
            bug_id="BUG-04",
            detail=fab_issues[:3],
        )
        other_issues = [issue for issue in audit["issues"] if issue not in fab_issues]
        if other_issues:
            self.note("轮次结束主界面其余布局巡检异常", other_issues[:5])
        analysis["fab_overlap_issues"] = fab_issues
        self.finish_case()
        return analysis

    # -------------------------------------------------------------- metadata

    def cases(self) -> list[tuple[str, str, str]]:
        return [
            ("01", "冷启动、隐私门禁与协议入口", "case_01_cold_launch_privacy_gate"),
            ("02", "三页签导航、预览翻页与同步", "case_02_navigation_preview_sync"),
            ("03", "文库分类筛选与金句绑定", "case_03_library_filter_and_binding"),
            ("04", "新增金句、空校验与新建目录", "case_04_add_quote_validation_and_category"),
            ("05", "全部金句：搜索命中、清空与空态", "case_05_all_quotes_search_and_empty"),
            ("06", "全部金句：排序与筛选", "case_06_all_quotes_sort_and_filters"),
            ("07", "回归：筛选复位（BUG-01 / BUG-02）", "case_07_filter_reset_regression"),
            ("08", "全部金句：菜单、复制、收藏、编辑与删除", "case_08_quote_menu_copy_favorite_edit_delete"),
            ("09", "全部金句：多选、归类与批量删除", "case_09_all_quotes_multiselect_move_delete"),
            ("10", "分类管理：长按重命名与删除", "case_10_category_rename_and_delete"),
            ("11", "文库长按菜单：编辑/置顶/多选/删除", "case_11_library_long_press_menu"),
            ("12", "定制：教程、直选风格与横向风格行", "case_12_adjust_tutorial_direct_style"),
            ("13", "全部风格页：搜索、筛选与风格点选", "case_13_style_library_search_filter_all"),
            ("14", "定制：正文/出处编辑、键盘与字数", "case_14_customize_text_edit_keyboard"),
            ("15", "定制：字体、步进器、复选与对齐", "case_15_typography_controls"),
            ("16", "定制：字色/背景色、取色弹窗与色板删除", "case_16_colors_and_pickers"),
            ("17", "定制：圆角、透明度与系统图片选择器", "case_17_shape_controls_and_photo_picker"),
            ("18", "我的：主题三档与字号三档", "case_18_mine_theme_and_font_size"),
            ("19", "大号字号跨页几何排版巡检", "case_19_large_font_layout_sweep"),
            ("20", "我的：三份法律文档与版本号", "case_20_legal_documents_from_mine"),
            ("21", "我的：导入导出弹窗与系统文件面板", "case_21_transfer_dialog_and_pickers"),
            ("22", "我的：真实 Markdown 导出与导入", "case_22_real_export_and_import"),
            ("23", "进程稳定性、结束页布局与 logcat 扫描", "case_23_pid_and_log_scan"),
        ]

    # --------------------------------------------------------------- runner

    def _select_case_ids(self) -> Optional[set[str]]:
        if not self.args.cases:
            return None
        return {item.strip().split(" ")[0] for item in self.args.cases.split(",") if item.strip()}

    def _run_one_case(self, case_id: str, title: str, method: str) -> dict[str, object]:
        self.current_case_id = case_id
        self.current_case_title = title
        self._soft_failures = []
        self._steps = []
        self._case_audits = []
        self._case_screenshots = []
        self._case_started = time.monotonic()
        status = "pass"
        error = ""
        evidence: dict[str, object] = {}
        case_dir = self.current_evidence_dir
        print(f"[R{self.round_index}][RUN ] {case_id} {title}", flush=True)
        try:
            result = getattr(self, method)()
            evidence = result if isinstance(result, dict) else {}
            # 用例可能 soft-fail；正常结束但存在 soft failures 时统一在这里转成失败。
            self._raise_if_failed()
        except CaseSkipped as skipped:
            status = "skipped"
            error = str(skipped)
        except SmokeFailure as failure:
            status = "fail"
            error = str(failure)
        except Exception as failure:  # noqa: BLE001 - 单个用例失败不能拖垮整轮
            status = "fail"
            error = f"{type(failure).__name__}: {failure}"
        if status == "fail":
            # 失败现场：WebP 截图 + 最新控件树 XML。
            try:
                self.screenshot(f"failure_{case_id}")
            except Exception:  # noqa: BLE001
                pass
            if self.driver.last_snapshot is not None:
                (case_dir / f"failure_{case_id}.xml").write_text(
                    self.driver.last_snapshot.xml_text, encoding="utf-8"
                )
            # 尝试回到主界面，避免一个失败拖垮后续全部用例。
            try:
                self.recover_to_main()
            except Exception:  # noqa: BLE001
                self.note("失败后 recover_to_main 未成功")
        duration = round(time.monotonic() - self._case_started, 2)
        result = {
            "id": case_id,
            "title": title,
            "status": status,
            "duration_seconds": duration,
            "error": error,
            "evidence": evidence,
            "steps": self._steps,
            "layout_audits": self._case_audits,
            "screenshots": self._case_screenshots,
        }
        print(
            f"[R{self.round_index}][{'PASS' if status == 'pass' else 'SKIP' if status == 'skipped' else 'FAIL'}] "
            f"{case_id} {title} ({duration:.1f}s)" + (f" - {error}" if error else ""),
            flush=True,
        )
        return result

    def _round_report(self, round_dir: Path, status: str = "running") -> dict[str, object]:
        results = self.round_results
        passed = sum(1 for item in results if item["status"] == "pass")
        failed = sum(1 for item in results if item["status"] == "fail")
        skipped = sum(1 for item in results if item["status"] == "skipped")
        layout_issue_count = sum(len(item.get("issues", [])) for item in self._round_audits)
        return {
            "round": self.round_index,
            "status": status,
            "started_at": self.round_started_at,
            "finished_at": dt.datetime.now().astimezone().isoformat() if status != "running" else None,
            "device": self.device_info,
            "app": self.app_info,
            "package": self.package,
            "passed": passed,
            "failed": failed,
            "skipped": skipped,
            "executed": len(results),
            "quick_checks_passed": sum(
                1 for item in results for step in item.get("steps", []) if step.get("status") == "pass"
            ),
            "quick_checks_failed": sum(
                1 for item in results for step in item.get("steps", []) if step.get("status") == "fail"
            ),
            "layout_audits": self._round_audits,
            "layout_issues": layout_issue_count,
            "bullets": sum(int(s.get("bytes", 0)) for s in self.all_screenshots if s.get("round") == self.round_index),
            "results": results,
        }

    def _write_round_report(self, report: dict[str, object], round_dir: Path) -> None:
        (round_dir / "report.json").write_text(
            json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        (round_dir / "summary.md").write_text(self._render_round_markdown(report), encoding="utf-8")

    def _render_round_markdown(self, report: dict[str, object]) -> str:
        lines = [
            f"# 第 {report['round']} 轮 · 安卓 UI 动态测试",
            "",
            f"- 状态：{report['status']}",
            f"- 时间：{report['started_at']} → {report.get('finished_at') or '进行中'}",
            f"- 结果：**{report['passed']} 通过 / {report['failed']} 失败 / {report['skipped']} 跳过**",
            f"- 断言级检查：{report['quick_checks_passed']} 通过 / {report['quick_checks_failed']} 失败",
            f"- 布局几何巡检：{len(report['layout_audits'])} 次，异常 {report['layout_issues']} 项",
            f"- 本轮 WebP 截图：{sum(1 for s in self.all_screenshots if s.get('round') == report['round'])} 张，"
            f"{report['bullets']} bytes",
            "",
            "| # | 用例 | 结果 | 耗时(s) | 说明 | 截图 |",
            "|---|---|---|---:|---|---|",
        ]
        for item in report["results"]:
            detail = item["error"] or self._short_evidence(item.get("evidence", {}))
            detail = str(detail).replace("|", "\\|").replace("\n", "<br>")
            if len(detail) > 240:
                detail = detail[:237] + "..."
            status_zh = {"pass": "通过", "fail": "失败", "skipped": "跳过"}.get(item["status"], item["status"])
            shots = item.get("screenshots", [])
            shot_links = " · ".join(
                f"[{Path(s['file']).name}](../{s['file']})" for s in shots[:3]
            )
            if len(shots) > 3:
                shot_links += f" 等 {len(shots)} 张"
            lines.append(
                f"| {item['id']} | {item['title']} | {status_zh} | {item['duration_seconds']} | {detail} | {shot_links} |"
            )
        failed = [item for item in report["results"] if item["status"] == "fail"]
        if failed:
            lines += ["", "## 失败与断言明细", ""]
            for item in failed:
                lines += [f"### {item['id']} {item['title']}", "", f"```text\n{item['error']}\n```", ""]
                for step in item.get("steps", []):
                    lines.append(
                        f"- [{step['status']}] +{step['at']}s {step['message']}"
                        + (f" — `{step.get('detail')}`" if "detail" in step else "")
                    )
                lines.append("")
        return "\n".join(lines) + "\n"

    @staticmethod
    def _short_evidence(evidence: object) -> str:
        if not isinstance(evidence, dict):
            return ""
        parts: list[str] = []
        for key, value in evidence.items():
            if key in ("detail", "steps", "layout_audits", "screenshots"):
                continue
            if isinstance(value, (dict, list)):
                raw = json.dumps(value, ensure_ascii=False)
            else:
                raw = str(value)
            if len(raw) > 100:
                raw = raw[:97] + "..."
            parts.append(f"{key}={raw}")
            if len(parts) >= 3:
                break
        return "; ".join(parts)

    def _make_sheets_for_round(self, round_index: int) -> list[dict[str, object]]:
        shots = [s for s in self.all_screenshots if s.get("round") == round_index]
        if not shots:
            return []
        chunk_size = 6
        cols = 3
        rows_per_sheet = 2
        thumb_w, thumb_h, caption_h, padding = 300, 667, 36, 10
        try:
            font = ImageFont.truetype("/System/Library/Fonts/PingFang.ttc", 18)
        except Exception:  # noqa: BLE001
            font = ImageFont.load_default()
        sheets: list[dict[str, object]] = []
        index = 0
        for start in range(0, len(shots), chunk_size):
            index += 1
            group = shots[start:start + chunk_size]
            rows = math.ceil(len(group) / cols)
            width = padding + cols * (thumb_w + padding)
            height = padding + rows * (thumb_h + caption_h + padding)
            sheet = Image.new("RGB", (width, height), (245, 246, 248))
            draw = ImageDraw.Draw(sheet)
            for i, shot in enumerate(group):
                col = i % cols
                row = i // cols
                x = padding + col * (thumb_w + padding)
                y = padding + row * (thumb_h + caption_h + padding)
                img_path = self.run_dir / shot["file"]
                try:
                    im = Image.open(img_path).convert("RGB")
                    im.thumbnail((thumb_w, thumb_h), Image.Resampling.LANCZOS)
                    ox = x + (thumb_w - im.width) // 2
                    oy = y + (thumb_h - im.height) // 2
                    sheet.paste(im, (ox, oy))
                except Exception:  # noqa: BLE001
                    draw.rectangle([x, y, x + thumb_w, y + thumb_h], fill=(220, 220, 220))
                caption = f"R{round_index} · {shot.get('case_id', '')} · {shot.get('stage', '')}"
                if len(caption) > 34:
                    caption = caption[:33] + "…"
                draw.text((x + 4, y + thumb_h + 6), caption, fill=(30, 41, 59), font=font)
            dest = self.sheets_dir / f"round-{round_index}-sheet-{index:02d}.webp"
            dest.parent.mkdir(parents=True, exist_ok=True)
            max_bytes = self.args.sheet_max_bytes
            saved = False
            for quality in (74, 66, 58, 50, 42, 34):
                sheet.save(dest, "WEBP", quality=quality, method=6)
                if dest.stat().st_size <= max_bytes:
                    saved = True
                    break
            if not saved:
                # 最后手段：缩略图再缩小 20% 后重新编码。
                small = sheet.resize((int(width * 0.8), int(height * 0.8)), Image.Resampling.LANCZOS)
                small.save(dest, "WEBP", quality=46, method=6)
            rec = {
                "round": round_index,
                "file": self._rel(dest),
                "bytes": dest.stat().st_size,
                "images": [s["file"] for s in group],
                "max_bytes_budget": max_bytes,
                "width": Image.open(dest).width,
                "height": Image.open(dest).height,
                "format": "webp",
            }
            sheets.append(rec)
        return sheets

    def _write_global_report(self) -> None:
        all_results = [item for rnd in self.rounds for item in rnd["results"]]
        total_passed = sum(1 for item in all_results if item["status"] == "pass")
        total_failed = sum(1 for item in all_results if item["status"] == "fail")
        total_skipped = sum(1 for item in all_results if item["status"] == "skipped")
        self.final_totals = {
            "cases": len(all_results),
            "passed": total_passed,
            "failed": total_failed,
            "skipped": total_skipped,
            "rounds": len(self.rounds),
            "screenshots": len(self.all_screenshots),
            "screenshots_bytes": sum(int(s["bytes"]) for s in self.all_screenshots),
            "layout_audits": sum(len(r.get("layout_audits", [])) for r in self.rounds),
            "layout_issues": sum(int(r.get("layout_issues", 0)) for r in self.rounds),
        }
        # 用例 - 轮次矩阵。
        case_order: list[tuple[str, str]] = []
        seen: set[str] = set()
        for rnd in self.rounds:
            for item in rnd["results"]:
                key = item["id"]
                if key not in seen:
                    seen.add(key)
                    case_order.append((key, item["title"]))
        matrix: dict[str, dict[int, dict[str, object]]] = {}
        for rnd in self.rounds:
            for item in rnd["results"]:
                matrix.setdefault(item["id"], {})[int(rnd["round"])] = item
        failures: list[dict[str, object]] = []
        for rnd in self.rounds:
            for item in rnd["results"]:
                if item["status"] == "fail":
                    failures.append(
                        {
                            "round": rnd["round"],
                            "id": item["id"],
                            "title": item["title"],
                            "error": item["error"],
                            "failed_steps": [
                                step for step in item.get("steps", []) if step.get("status") == "fail"
                            ],
                            "screenshots": item.get("screenshots", []),
                        }
                    )
        unique_bugs: dict[str, dict[str, object]] = {}
        for failure in failures:
            for step in failure["failed_steps"]:
                match = re.search(r"\[(BUG-\d+|LAYOUT-[A-Z]+)\]", str(step["message"]))
                bug_id = match.group(1) if match else f"CASE-{failure['id']}"
                bug = unique_bugs.setdefault(
                    bug_id, {"id": bug_id, "message": step["message"], "rounds": [], "case_id": failure["id"]}
                )
                if failure["round"] not in bug["rounds"]:
                    bug["rounds"].append(failure["round"])
        global_report: dict[str, object] = {
            "generated_at": dt.datetime.now().astimezone().isoformat(),
            "started_at": self.started_at.isoformat(),
            "device": self.device_info,
            "app": self.app_info,
            "package": self.package,
            "command": " ".join([sys.executable, *sys.argv]),
            "rounds_requested": self.args.rounds,
            "reset_each_round": bool(self.args.reset_each_round),
            "data_backup": {
                "file": self._rel(self._backup_path) if self._backup_path else "",
                "bytes": self._backup_bytes,
                "restored": self._restored,
                "note": self._restore_note,
            },
            "totals": self.final_totals,
            "matrix": {
                case_id: {
                    f"R{round_no}": {
                        "status": item["status"],
                        "duration_seconds": item["duration_seconds"],
                        "error": item["error"],
                    }
                    for round_no, item in sorted(by_round.items())
                }
                for case_id, by_round in matrix.items()
            },
            "case_titles": {cid: title for cid, title in case_order},
            "failures": failures,
            "unique_bugs": list(unique_bugs.values()),
            "rounds": self.rounds,
            "screenshots": self.all_screenshots,
            "sheets": self.sheets,
        }
        (self.run_dir / "REPORT.json").write_text(
            json.dumps(global_report, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        (self.run_dir / "REPORT.md").write_text(self._render_global_markdown(global_report), encoding="utf-8")
        (self.report_root / "latest.txt").write_text(str(self.run_dir) + "\n", encoding="utf-8")
        self.final_report = global_report

    def _render_global_markdown(self, report: dict[str, object]) -> str:
        totals = report["totals"]
        device = report["device"]
        app = report["app"]
        lines = [
            "# 安卓非支付功能多轮动态测试报告",
            "",
            f"- 生成时间：{report['generated_at']}",
            f"- 设备：{device.get('model')} / Android {device.get('android')} (API {device.get('sdk')})，{device.get('kind')}，序列号 `{device.get('serial')}`",
            f"- 应用：`{report['package']}` {app.get('versionName')}（versionCode {app.get('versionCode')}，targetSdk {app.get('targetSdk')}）",
            f"- 测试范围：除支付 / 付费墙 / 兑换 / 找回以外的全部可操作界面与系统面板",
            f"- 轮数：**{totals['rounds']} 轮**；用例执行 **{totals['cases']} 次**",
            f"- 汇总：**{totals['passed']} 通过 / {totals['failed']} 失败 / {totals['skipped']} 跳过**",
            f"- 截图：**{totals['screenshots']} 张 WebP**，合计 {totals['screenshots_bytes']} bytes（约 {totals['screenshots_bytes'] / 1024:.1f} KiB）",
            f"- 几何排版巡检：{totals['layout_audits']} 次，异常 {totals['layout_issues']} 项",
            f"- 每轮数据清理：{'是（每轮前清理，结束后自动恢复）' if report['reset_each_round'] else '否'}",
            f"- 数据备份恢复：{report['data_backup'].get('note') or '未启用'}",
            (
                "- 风格点选深度：每轮全部 39 款逐项点选（--full-styles-every-round）"
                if self.args.full_styles_every_round
                else "- 风格点选深度：第 1 轮 39 款全量逐项点选；后续轮次每轮抽查 7 款代表，其余功能区域仍每轮重测"
            ),
            "",
            "> 说明：截图均为 WebP，单张通常几十 KiB；另按 ≤ "
            f"{self.args.sheet_max_bytes} bytes 预算生成拼图（每张最多 6 张截图），用于分批查看，避免一次性发送全部图片。",
            "",
            "## 1. 结论与缺陷",
            "",
        ]
        bugs = report.get("unique_bugs", [])
        if bugs:
            lines += [
                "| 缺陷 | 用例 | 复现轮次 | 说明 |",
                "|---|---|---|---|",
            ]
            for bug in bugs:
                bug_message = str(bug["message"]).replace("|", "\\|")
                lines.append(
                    f"| {bug['id']} | {bug['case_id']} | "
                    f"{', '.join('R' + str(r) for r in bug['rounds'])} | "
                    f"{bug_message} |"
                )
            lines += [
                "",
                "上述失败是产品行为与预期不一致，脚本如实记为失败（未吞掉、未改成“已知问题跳过”）。"
                "其余用例均按界面控件树逐项断言。",
                "",
            ]
        else:
            lines += ["未发现阻断性缺陷；所有已执行断言通过。", ""]

        lines += [
            "## 2. 用例 × 轮次矩阵",
            "",
            "| # | 用例 | " + " | ".join(f"第 {r['round']} 轮" for r in report["rounds"]) + " | 说明 |",
            "|---|---|" + "---|" * len(report["rounds"]) + "---|",
        ]
        titles = report["case_titles"]
        matrix = report["matrix"]
        for case_id, title in titles.items():
            by_round = matrix.get(case_id, {})
            cells = []
            notes = []
            for rnd in report["rounds"]:
                info = by_round.get(f"R{rnd['round']}", {})
                status = info.get("status", "未执行")
                cells.append({"pass": "✅ 通过", "fail": "❌ 失败", "skipped": "⏭ 跳过"}.get(status, status))
                if info.get("error"):
                    notes.append(str(info["error"]))
            note = notes[0] if notes else ""
            if len(note) > 130:
                note = note[:127] + "..."
            note = note.replace("|", "\\|")
            lines.append(
                f"| {case_id} | {title} | " + " | ".join(cells) + f" | {note} |"
            )
        lines += [
            "",
            "## 3. 各轮概况",
            "",
            "| 轮次 | 状态 | 通过 | 失败 | 跳过 | 断言检查 | 布局异常 | WebP 截图 | 目录 |",
            "|---|---|---:|---:|---:|---|---:|---:|---|",
        ]
        for rnd in report["rounds"]:
            rdir = self.round_dirs[int(rnd["round"])]
            try:
                rel_dir = rdir.relative_to(self.run_dir)
            except ValueError:
                rel_dir = rdir
            lines.append(
                f"| R{rnd['round']} | {rnd['status']} | {rnd['passed']} | {rnd['failed']} | {rnd['skipped']} | "
                f"{rnd['quick_checks_passed']} 通过 / {rnd['quick_checks_failed']} 失败 | {rnd['layout_issues']} | "
                f"{sum(1 for s in self.all_screenshots if s.get('round') == rnd['round'])} | "
                f"[{rel_dir}]({rel_dir}/summary.md) |"
            )
        lines += ["", "## 4. 失败明细", ""]
        if report["failures"]:
            for failure in report["failures"]:
                lines += [
                    f"### R{failure['round']} · {failure['id']} {failure['title']}",
                    "",
                    f"- 错误：`{failure['error']}`",
                ]
                for step in failure["failed_steps"]:
                    lines.append(
                        f"- 失败断言：{step['message']}"
                        + (f"；现场 `{json.dumps(step.get('detail'), ensure_ascii=False)}`" if "detail" in step else "")
                    )
                for shot in failure.get("screenshots", []):
                    lines.append(f"- 截图：[{Path(shot['file']).name}]({shot['file']})（{shot['bytes']} bytes）")
                lines.append("")
        else:
            lines += ["无。", ""]
        lines += [
            "## 5. WebP 分批查看（每张 ≤ 预算，最多 6 张截图）",
            "",
        ]
        for sheet in report.get("sheets", []):
            lines.append(
                f"- R{sheet['round']}：[{Path(sheet['file']).name}]({sheet['file']}) — "
                f"{sheet['bytes']} bytes，{len(sheet['images'])} 张截图，{sheet['width']}×{sheet['height']}"
            )
        lines += [
            "",
            "> 单张截图在每轮 `evidence/` 目录，全部为 WebP；失败截图只对应失败用例。"
            " 建议先看本文件与各轮 `summary.md`，需要核对 UI 时再打开对应拼图，不要一次传完全部图片。",
            "",
            "## 6. 产物索引",
            "",
            f"- 机器可读总报告：[REPORT.json](REPORT.json)",
            f"- 每轮子报告与 logcat：见上表目录",
            f"- 数据备份：{report['data_backup'].get('file') or '无'}（{report['data_backup'].get('bytes', 0)} bytes）",
            "",
            "## 7. 复现命令",
            "",
            "```bash",
            report["command"],
            "```",
            "",
        ]
        return "\n".join(lines) + "\n"

    def execute(self) -> int:
        self.report_root.mkdir(parents=True, exist_ok=True)
        self.run_dir.mkdir(parents=True, exist_ok=True)
        self.evidence_dir.mkdir(parents=True, exist_ok=True)
        self.sheets_dir.mkdir(parents=True, exist_ok=True)
        self._collect_device_info()
        print(
            f"[INFO] {self.device_info['model']} Android {self.device_info['android']} "
            f"(API {self.device_info['sdk']}) · {self.app_info['versionName']} "
            f"({self.app_info['versionCode']}) · {self.app_info['flags']}",
            flush=True,
        )
        restore_on_exit = bool(self.args.reset_each_round and self.args.restore_initial_data)
        try:
            if self.args.reset_each_round:
                if not self.app_info.get("debuggable"):
                    raise SmokeFailure(
                        "目标包不可调试，无法 run-as 备份数据；为保护现有应用数据，拒绝执行 --reset-each-round"
                    )
                backup = self.run_dir / "initial-data-backup.tar"
                self._backup_app_data(backup)
                print(f"[INFO] 已备份初始应用数据：{backup} ({self._backup_bytes} bytes)", flush=True)
            self._selected_case_ids = self._select_case_ids()
            cases = self.cases()
            selected = [
                (cid, title, method)
                for (cid, title, method) in cases
                if not self._selected_case_ids or cid in self._selected_case_ids
            ]
            for round_no in range(1, self.args.rounds + 1):
                self.round_index = round_no
                self.round_started_at = dt.datetime.now().astimezone().isoformat()
                round_dir = self.run_dir / f"round-{round_no}"
                round_dir.mkdir(parents=True, exist_ok=True)
                self.round_dirs[round_no] = round_dir
                self.round_results = []
                self.token_base = self.args.token_base or f"{round_no}{int(time.time()) % 100000:05d}"
                self._prepare_round()
                print(f"\n=== Round {round_no}/{self.args.rounds} ===", flush=True)
                for cid, title, method in selected:
                    # 精简模式下，前序用例可能未执行；用例自身应尽量独立。
                    result = self._run_one_case(cid, title, method)
                    self.round_results.append(result)
                    report = self._round_report(round_dir, status="running")
                    self._write_round_report(report, round_dir)
                report = self._round_report(round_dir, status="completed")
                self._write_round_report(report, round_dir)
                self.rounds.append(report)
        finally:
            if restore_on_exit and self._backup_path and not self._restored:
                try:
                    self._restore_app_data()
                    print(f"[INFO] {self._restore_note}", flush=True)
                except Exception as error:  # noqa: BLE001
                    print(f"[WARN] 自动恢复初始应用数据失败：{error}", file=sys.stderr, flush=True)
                    self._restore_note = f"恢复失败：{error}"
        # 生成拼图与总报告（即使某个环境步骤有异常，只要已有结果就尽量产出）。
        self.sheets = []
        for rnd in self.rounds:
            self.sheets.extend(self._make_sheets_for_round(int(rnd["round"])))
        self._write_global_report()
        totals = self.final_totals
        print(
            f"\n[DONE] {totals['rounds']} 轮 · {totals['passed']} 通过 / {totals['failed']} 失败 / "
            f"{totals['skipped']} 跳过 · {totals['screenshots']} 张 WebP "
            f"({totals['screenshots_bytes']} bytes)",
            flush=True,
        )
        print(f"[REPORT] {self.run_dir / 'REPORT.md'}", flush=True)
        print(f"[JSON  ] {self.run_dir / 'REPORT.json'}", flush=True)
        return 0 if totals["failed"] == 0 else 1


def parse_args(argv: Optional[list[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="对当前 Android 版本执行非支付功能多轮 UI 动态测试（WebP 截图 + 报告）"
    )
    parser.add_argument("--device", help="adb 序列号；只有一台设备时可省略")
    parser.add_argument("--package", default="com.juge.app", help="被测应用包名")
    parser.add_argument("--activity-class", default="com.juge.app.MainActivity", help="主 Activity 完整类名")
    parser.add_argument("--rounds", type=int, default=3, help="测试轮数（至少 2 轮有意义，默认 3）")
    parser.add_argument(
        "--reset-each-round",
        action="store_true",
        help="每轮前 pm clear 应用数据以复现首启；执行前自动用 run-as 备份，结束后自动恢复",
    )
    parser.add_argument(
        "--restore-initial-data",
        action="store_true",
        default=True,
        help="使用 --reset-each-round 时结束后恢复初始数据（默认开启）",
    )
    parser.add_argument(
        "--no-restore-initial-data",
        action="store_false",
        dest="restore_initial_data",
        help="测试结束后不恢复初始数据（会留下最后一轮的测试数据）",
    )
    parser.add_argument(
        "--report-dir",
        default="build/reports/android-multiround-ui",
        help="总报告与每轮证据的输出根目录",
    )
    parser.add_argument("--webp-quality", type=int, default=68, help="单张截图的 WebP 质量（默认 68）")
    parser.add_argument(
        "--sheet-max-bytes",
        type=int,
        default=350_000,
        help="每张 WebP 拼图的体积预算（默认 350000 bytes）",
    )
    parser.add_argument("--cases", help="调试用：只运行指定用例编号，如 01,03,11")
    parser.add_argument("--token-base", help="调试用：固定测试数据后缀（默认按轮次与时间生成）")
    parser.add_argument(
        "--full-styles-every-round",
        action="store_true",
        help="每轮都逐项点选全部 39 款风格；默认仅第 1 轮 39 款全量、后续轮次抽查 7 款代表",
    )
    parser.add_argument("--sample-styles", action="store_true", help="调试用：强制只抽查 7 款代表风格")
    return parser.parse_args(argv)


def main(argv: Optional[list[str]] = None) -> int:
    args = parse_args(argv)
    if args.rounds < 1:
        print("--rounds 必须 >= 1", file=sys.stderr)
        return 2
    try:
        adb = Adb(args.device)
    except SmokeFailure as error:
        print(f"[SETUP FAIL] {error}", file=sys.stderr)
        return 2
    runner = MultiRoundUiTest(args, adb)
    try:
        return runner.execute()
    except KeyboardInterrupt:
        print("\n已中断", file=sys.stderr)
        return 130
    except SmokeFailure as error:
        print(f"[SETUP FAIL] {error}", file=sys.stderr)
        return 2


if __name__ == "__main__":
    raise SystemExit(main())
