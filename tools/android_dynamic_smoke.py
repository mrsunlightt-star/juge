#!/usr/bin/env python3
"""Drive the Android app through its real UI hierarchy and verify core flows.

The script uses only ``adb`` + ``uiautomator dump`` + input events.  Every tap
is followed by an explicit UI predicate (a new screen, a disappeared dialog, a
changed selected state, a changed numeric value, or the system picker taking
focus), so it does not treat "the build succeeds" as functional evidence.

Examples:

    # Safe isolated run against the Design Lab package.
    ./tools/android_dynamic_smoke.py \
      --device c88cab73 \
      --package com.juge.app.lab \
      --apk app/build/outputs/apk/designLab/app-designLab.apk \
      --reinstall --allow-data-wipe

    # Existing fresh install (the privacy dialog must still be on screen).
    ./tools/android_dynamic_smoke.py --device c88cab73 --package com.juge.app

By default the script refuses emulators.  ``--allow-emulator`` exists only for
developing the harness itself; a real-device report should not use it.
"""

from __future__ import annotations

import argparse
import dataclasses
import datetime as dt
import hashlib
import json
import queue
import re
import struct
import subprocess
import sys
import threading
import time
import xml.etree.ElementTree as ET
from pathlib import Path
from typing import Callable, Iterable, Optional


EMAIL = "787415091@qq.com"
SEED_QUOTE = "弱小和无知不是生存的障碍，傲慢才是。"
SEED_QUOTE_OTHER = "life is hard, always"


class SmokeFailure(RuntimeError):
    """A functional assertion failed."""


@dataclasses.dataclass
class CommandResult:
    returncode: int
    stdout: str
    stderr: str


class Adb:
    def __init__(self, device: str | None) -> None:
        self.device = device or self._pick_device()
        self.binary = "adb"

    @staticmethod
    def _pick_device() -> str:
        result = subprocess.run(
            ["adb", "devices"], capture_output=True, text=True, check=False
        )
        devices = []
        for line in result.stdout.splitlines()[1:]:
            parts = line.split()
            if len(parts) >= 2 and parts[1] == "device":
                devices.append(parts[0])
        if not devices:
            raise SmokeFailure("没有处于 device 状态的 adb 设备")
        if len(devices) > 1:
            raise SmokeFailure(
                "检测到多台设备，请用 --device 指定：" + ", ".join(devices)
            )
        return devices[0]

    def run(
        self, args: list[str], timeout: float = 30.0, check: bool = False
    ) -> CommandResult:
        command = [self.binary, "-s", self.device, *args]
        try:
            completed = subprocess.run(
                command,
                capture_output=True,
                text=True,
                errors="replace",
                timeout=timeout,
                check=False,
            )
        except subprocess.TimeoutExpired as error:
            raise SmokeFailure(f"adb 命令超时：{' '.join(command)}") from error
        result = CommandResult(
            completed.returncode, completed.stdout, completed.stderr
        )
        if check and result.returncode != 0:
            detail = (result.stderr or result.stdout).strip()
            raise SmokeFailure(f"adb 命令失败：{' '.join(command)}：{detail}")
        return result

    def shell(self, *args: str, timeout: float = 30.0) -> str:
        return self.run(["shell", *args], timeout=timeout, check=True).stdout

    def out(self, *args: str, timeout: float = 30.0) -> str:
        result = self.run(list(args), timeout=timeout)
        if result.returncode != 0:
            detail = (result.stderr or result.stdout).strip()
            raise SmokeFailure(f"adb 命令失败：{' '.join(args)}：{detail}")
        return result.stdout

    def raw(self, args: list[str], timeout: float = 30.0) -> bytes:
        command = [self.binary, "-s", self.device, *args]
        try:
            completed = subprocess.run(
                command,
                capture_output=True,
                timeout=timeout,
                check=False,
            )
        except subprocess.TimeoutExpired as error:
            raise SmokeFailure(f"adb 命令超时：{' '.join(command)}") from error
        if completed.returncode != 0:
            detail = completed.stderr.decode("utf-8", errors="replace").strip()
            raise SmokeFailure(f"adb 命令失败：{' '.join(command)}：{detail}")
        return completed.stdout


@dataclasses.dataclass
class UiNode:
    element: ET.Element
    snapshot: "Snapshot"

    @property
    def text(self) -> str:
        return (self.element.get("text") or "").strip()

    @property
    def desc(self) -> str:
        return (self.element.get("content-desc") or "").strip()

    @property
    def package(self) -> str:
        return self.element.get("package") or ""

    @property
    def klass(self) -> str:
        return self.element.get("class") or ""

    @property
    def resource_id(self) -> str:
        return self.element.get("resource-id") or ""

    @property
    def bounds(self) -> Optional[tuple[int, int, int, int]]:
        match = re.fullmatch(
            r"\[(-?\d+),(-?\d+)\]\[(-?\d+),(-?\d+)\]",
            self.element.get("bounds", ""),
        )
        if not match:
            return None
        return tuple(int(value) for value in match.groups())  # type: ignore[return-value]

    @property
    def center(self) -> tuple[int, int]:
        bounds = self.bounds
        if bounds is None:
            raise SmokeFailure("目标节点没有有效 bounds")
        x1, y1, x2, y2 = bounds
        return (x1 + x2) // 2, (y1 + y2) // 2

    @property
    def visible(self) -> bool:
        bounds = self.bounds
        if bounds is None:
            return False
        _, y1, _, y2 = bounds
        cx, cy = self.center
        return cx >= 0 and cy >= 0 and bounds[2] > cx and cy < self.snapshot.height and y2 > 0 and y1 < self.snapshot.height

    def attr(self, name: str) -> str:
        return self.element.get(name) or ""

    def ancestors(self) -> Iterable["UiNode"]:
        parent = self.snapshot.parents.get(self.element)
        while parent is not None:
            yield UiNode(parent, self.snapshot)
            parent = self.snapshot.parents.get(parent)

    def describe(self) -> str:
        value = self.text or self.desc or self.resource_id or self.klass
        return f"{value!r} package={self.package} bounds={self.bounds}"


class Snapshot:
    def __init__(self, xml_text: str) -> None:
        self.xml_text = xml_text
        self.root = ET.fromstring(xml_text)
        self.parents: dict[ET.Element, ET.Element] = {}
        for parent in self.root.iter():
            for child in parent:
                self.parents[child] = parent
        self.nodes = [UiNode(node, self) for node in self.root.iter("node")]
        first_bounds = self.nodes[0].bounds if self.nodes else None
        self.width = first_bounds[2] if first_bounds else 1080
        self.height = first_bounds[3] if first_bounds else 2400

    def find(
        self,
        value: str,
        *,
        by: str = "any",
        contains: bool = False,
        visible_only: bool = True,
    ) -> list[UiNode]:
        matches: list[UiNode] = []
        for node in self.nodes:
            if visible_only and not node.visible:
                continue
            fields = []
            if by in ("text", "any"):
                fields.append(node.text)
            if by in ("desc", "any"):
                fields.append(node.desc)
            for field in fields:
                if not field:
                    continue
                hit = value in field if contains else field == value
                if hit:
                    matches.append(node)
                    break
        return matches

    def has(
        self,
        value: str,
        *,
        by: str = "any",
        contains: bool = False,
    ) -> bool:
        return bool(self.find(value, by=by, contains=contains))

    def find_text_containing(self, value: str) -> list[UiNode]:
        return [
            node
            for node in self.nodes
            if node.visible and value in node.text
        ]

    def packages(self) -> set[str]:
        return {node.package for node in self.nodes if node.package}

    def label_summary(self, limit: int = 40) -> str:
        labels = []
        for node in self.nodes:
            if not node.visible:
                continue
            label = node.text or node.desc
            if label and label not in labels:
                labels.append(label.replace("\n", " ")[:100])
            if len(labels) >= limit:
                break
        return " | ".join(labels)

    def clickable_disabled(self, node: UiNode) -> bool:
        for candidate in [node, *node.ancestors()]:
            enabled = candidate.attr("enabled") != "false"
            clickable = candidate.attr("clickable") == "true"
            if not enabled and (clickable or candidate is node):
                return True
            if clickable:
                return not enabled
        return False

    def selected_state(self, label: str) -> Optional[bool]:
        for node in self.find(label):
            for candidate in [node, *node.ancestors()]:
                # Compose often merges a checkable chip onto its wrapper
                # View while leaving the inner TextView with selected=false.
                # Prefer the checkable ancestor's checked state.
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
                if candidate.attr("clickable") == "true" and selected in (
                    "true",
                    "false",
                ):
                    return selected == "true"
        return None

    def class_nodes(self, class_contains: str) -> list[UiNode]:
        return [
            node
            for node in self.nodes
            if node.visible and class_contains in node.klass
        ]


class Driver:
    def __init__(self, adb: Adb) -> None:
        self.adb = adb
        self.last_snapshot: Optional[Snapshot] = None

    def dump(self) -> Snapshot:
        last_error = ""
        for _ in range(4):
            result = self.adb.run(
                ["exec-out", "uiautomator", "dump", "/dev/tty"], timeout=16
            )
            raw = result.stdout
            start = raw.find("<?xml")
            end = raw.rfind("</hierarchy>")
            if start >= 0 and end >= start:
                xml_text = raw[start : end + len("</hierarchy>")]
                try:
                    snapshot = Snapshot(xml_text)
                    self.last_snapshot = snapshot
                    return snapshot
                except ET.ParseError as error:
                    last_error = str(error)
            else:
                last_error = (result.stderr or raw).strip()[:200]
            time.sleep(0.45)
        raise SmokeFailure(f"uiautomator dump 未返回有效 XML：{last_error}")

    def current_focus(self) -> str:
        output = self.adb.shell("dumpsys", "window")
        for line in output.splitlines():
            if "mCurrentFocus=" in line:
                return line.strip()
        return ""

    def current_package(self) -> str:
        match = re.search(r"mCurrentFocus=Window\{[^}]*\s+u\d+\s+([^\s}/]+)", self.current_focus())
        return match.group(1) if match else ""

    def tap_node(self, node: UiNode) -> None:
        x, y = node.center
        self.adb.shell("input", "tap", str(x), str(y))

    def key_back(self) -> None:
        self.adb.shell("input", "keyevent", "4")

    def swipe(
        self,
        x1: int,
        y1: int,
        x2: int,
        y2: int,
        duration_ms: int = 300,
    ) -> None:
        self.adb.shell(
            "input",
            "swipe",
            str(x1),
            str(y1),
            str(x2),
            str(y2),
            str(duration_ms),
        )

    def region_hash(self, bounds: tuple[int, int, int, int]) -> str:
        """Hash raw framebuffer pixels for a rectangle, without writing an image.

        Some Compose nodes (notably a long Text inside verticalScroll) expose
        the complete text and a fixed viewport bounds even while their visible
        content scrolls.  A tiny in-memory pixel digest is the only reliable
        way to prove that gesture changed the rendered region.
        """
        raw = self.adb.raw(["exec-out", "screencap"])
        if len(raw) < 12:
            raise SmokeFailure("screencap 返回内容不足")
        width, height, pixel_format = struct.unpack("<III", raw[:12])
        if pixel_format not in (1, 2):
            raise SmokeFailure(f"不支持的 screencap pixel format：{pixel_format}")
        pixels = raw[12:]
        row_bytes = width * 4
        if len(pixels) < row_bytes * height:
            raise SmokeFailure("screencap 原始像素长度不足")
        x1, y1, x2, y2 = bounds
        x1, y1 = max(0, x1), max(0, y1)
        x2, y2 = min(width, x2), min(height, y2)
        if x2 <= x1 or y2 <= y1:
            raise SmokeFailure(f"截图比较区域无效：{bounds}")
        digest = hashlib.sha256()
        for y in range(y1, y2):
            start = y * row_bytes + x1 * 4
            end = y * row_bytes + x2 * 4
            digest.update(pixels[start:end])
        return digest.hexdigest()

    def wait(
        self,
        description: str,
        predicate: Callable[[Snapshot], object],
        timeout: float = 10.0,
    ) -> tuple[Snapshot, object]:
        deadline = time.monotonic() + timeout
        last_snapshot: Optional[Snapshot] = None
        while True:
            last_snapshot = self.dump()
            value = predicate(last_snapshot)
            if value:
                return last_snapshot, value
            if time.monotonic() >= deadline:
                raise SmokeFailure(
                    f"等待超时：{description}；当前界面：{last_snapshot.label_summary()}"
                )
            time.sleep(0.25)

    def wait_text(
        self,
        text: str,
        *,
        present: bool = True,
        by: str = "any",
        contains: bool = False,
        timeout: float = 10.0,
    ) -> Snapshot:
        description = (
            f"{'出现' if present else '消失'}文本/描述 {text!r}"
        )
        snapshot, _ = self.wait(
            description,
            lambda snap: (
                snap.has(text, by=by, contains=contains) == present
            ),
            timeout,
        )
        return snapshot

    def tap(
        self,
        label: str,
        *,
        by: str = "any",
        contains: bool = False,
        check: Optional[Callable[[Snapshot], object]] = None,
        description: str = "",
        timeout: float = 10.0,
        require_enabled: bool = True,
        pick: int = 0,
    ) -> Snapshot:
        snapshot = self.dump()
        matches = snapshot.find(label, by=by, contains=contains)
        if not matches:
            raise SmokeFailure(
                f"找不到可点击目标 {label!r}；当前界面：{snapshot.label_summary()}"
            )
        if len(matches) <= pick:
            raise SmokeFailure(
                f"目标 {label!r} 只有 {len(matches)} 个，无法取第 {pick + 1} 个"
            )
        node = matches[pick]
        if require_enabled and snapshot.clickable_disabled(node):
            raise SmokeFailure(f"目标 {label!r} 处于禁用状态")
        self.tap_node(node)
        if check is None:
            # A dump waits for the accessibility tree to settle and records the
            # post-click state.  Callers that assert a transition pass `check`.
            return self.dump()
        result_snapshot, _ = self.wait(
            description or f"点击 {label!r} 后界面变化", check, timeout
        )
        return result_snapshot

    def scroll_to(
        self,
        label: str,
        *,
        direction: str = "down",
        by: str = "any",
        contains: bool = False,
        max_swipes: int = 14,
    ) -> tuple[Snapshot, UiNode]:
        for attempt in range(max_swipes + 1):
            snapshot = self.dump()
            hits = snapshot.find(label, by=by, contains=contains)
            if hits:
                return snapshot, hits[0]
            if attempt == max_swipes:
                break
            width, height = snapshot.width, snapshot.height
            x = width // 2
            if direction == "down":
                # Short, slow drags avoid a Compose fling carrying the list
                # past an entire 48dp control group between two dumps.
                self.swipe(x, int(height * 0.67), x, int(height * 0.32), 650)
            else:
                # Keep both gesture endpoints inside the scrolling body.  On
                # 个性定制 the top preview and tab bar occupy roughly the
                # first 30% of the screen; starting there never reaches the
                # LazyColumn, so a "scroll up" gesture would silently do
                # nothing.
                self.swipe(x, int(height * 0.48), x, int(height * 0.70), 650)
        raise SmokeFailure(
            f"连续滚动 {max_swipes} 次仍未找到 {label!r}；"
            f"最后界面：{self.last_snapshot.label_summary() if self.last_snapshot else ''}"
        )


class DynamicSmoke:
    def __init__(self, args: argparse.Namespace, adb: Adb) -> None:
        self.args = args
        self.adb = adb
        self.driver = Driver(adb)
        self.package = args.package
        self.component = f"{args.package}/{args.activity_class}"
        self.initial_pid: Optional[int] = None
        # Digits only: some vendor IMEs reorder or autocorrect Latin words
        # while `adb shell input text` is still injecting characters.
        self.nonce = f"731{int(time.time())}"
        self.results: list[dict[str, object]] = []
        self.artifacts: Optional[Path] = None
        self.device_info: dict[str, str] = {}
        self.log_analysis: dict[str, object] = {}

    # ---------- Setup and platform helpers ----------

    def device_property(self, name: str) -> str:
        return self.adb.shell("getprop", name).strip()

    def pids(self) -> list[int]:
        # pidof exits 1 when the package has no process; that is an expected
        # answer for the pre-cold-start check, not an adb failure.
        result = self.adb.run(["shell", "pidof", self.package])
        output = result.stdout
        return sorted(int(item) for item in output.split() if item.isdigit())

    def assert_single_pid(self, context: str) -> int:
        pids = self.pids()
        if len(pids) != 1:
            raise SmokeFailure(f"{context}：应用主进程 PID 数量异常：{pids}")
        if self.initial_pid is not None and pids[0] != self.initial_pid:
            raise SmokeFailure(
                f"{context}：PID 发生变化，期望 {self.initial_pid}，实际 {pids[0]}"
            )
        return pids[0]

    def wait_app_focus(self, timeout: float = 8.0) -> None:
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            focus = self.driver.current_focus()
            if f"u0 {self.package}/" in focus:
                return
            time.sleep(0.2)
        raise SmokeFailure(
            f"应用未回到前台，当前焦点：{self.driver.current_focus()}"
        )

    def wait_external_focus(self, timeout: float = 12.0) -> str:
        deadline = time.monotonic() + timeout
        while time.monotonic() < deadline:
            focus = self.driver.current_focus()
            match = re.search(r"mCurrentFocus=Window\{[^}]*\s+u\d+\s+([^\s}]+)", focus)
            if match and not match.group(1).startswith(self.package + "/"):
                return focus
            time.sleep(0.2)
        raise SmokeFailure(
            f"等待系统页面出现超时，当前焦点：{self.driver.current_focus()}"
        )

    def install_with_ui_confirmation(self, apk: Path) -> None:
        command = ["adb", "-s", self.adb.device, "install", "-r", str(apk)]
        process = subprocess.Popen(
            command,
            stdout=subprocess.PIPE,
            stderr=subprocess.PIPE,
            text=True,
            errors="replace",
        )
        last_tap = 0.0
        while process.poll() is None:
            focus = self.driver.current_focus()
            lower = focus.lower()
            if (
                time.monotonic() - last_tap > 1.5
                and any(
                    marker in lower
                    for marker in (
                        "installguide",
                        "packageinstaller",
                        "oplus.appdetail",
                    )
                )
            ):
                try:
                    snapshot = self.driver.dump()
                    for label in ("继续安装", "仍要安装", "安装"):
                        hits = snapshot.find(label, by="text")
                        if hits:
                            self.driver.tap_node(hits[0])
                            last_tap = time.monotonic()
                            break
                except SmokeFailure:
                    pass
            time.sleep(0.35)
        stdout, stderr = process.communicate()
        if process.returncode != 0 or "Success" not in (stdout + stderr):
            raise SmokeFailure(
                f"安装 APK 失败（exit={process.returncode}）：{stdout} {stderr}"
            )

    def reinstall(self) -> None:
        if not self.args.allow_data_wipe:
            raise SmokeFailure(
                "--reinstall 会卸载包并清空其数据，必须同时显式传入 --allow-data-wipe"
            )
        apk = Path(self.args.apk).expanduser().resolve()
        if not apk.is_file():
            raise SmokeFailure(f"--apk 不存在：{apk}")
        self.adb.run(["uninstall", self.package])
        self.install_with_ui_confirmation(apk)

    def prepare(self) -> None:
        model = self.device_property("ro.product.model")
        product = self.device_property("ro.product.product")
        release = self.device_property("ro.build.version.release")
        sdk = self.device_property("ro.build.version.sdk")
        qemu = self.device_property("ro.kernel.qemu")
        self.device_info = {
            "serial": self.adb.device,
            "model": model,
            "product": product,
            "android": release,
            "sdk": sdk,
            "qemu": qemu,
        }
        if qemu == "1" and not self.args.allow_emulator:
            raise SmokeFailure(
                "当前是模拟器；此脚本默认只接受物理真机。仅自检脚本时可传 --allow-emulator"
            )

        if self.args.reinstall:
            self.reinstall()

        self.adb.shell("input", "keyevent", "KEYCODE_WAKEUP")
        self.adb.shell("wm", "dismiss-keyguard")
        self.adb.shell("am", "force-stop", self.package)
        self.adb.run(["logcat", "-c"])

    # ---------- UI navigation and assertions ----------

    def dismiss_overlay_step(self, snapshot: Snapshot) -> bool:
        for label in (
            "返回个性定制",
            "暂不需要",
            "取消",
            "我知道了",
            "关闭",
            "返回",
        ):
            nodes = snapshot.find(label)
            if nodes:
                self.driver.tap_node(nodes[0])
                time.sleep(0.35)
                return True
        return False

    def recover_to_main(self) -> Snapshot:
        for _ in range(8):
            current_package = self.driver.current_package()
            if current_package and current_package != self.package:
                self.driver.key_back()
                self.wait_app_focus()
                continue
            snapshot = self.driver.dump()
            if all(
                snapshot.has(tab, by="text")
                for tab in ("跃然纸上", "个性定制", "我的")
            ):
                return snapshot
            if self.dismiss_overlay_step(snapshot):
                continue
            self.driver.key_back()
            time.sleep(0.4)
        raise SmokeFailure(
            f"无法回到三页签主界面；当前界面：{self.driver.last_snapshot.label_summary() if self.driver.last_snapshot else ''}"
        )

    def goto_tab(
        self,
        tab: str,
        marker: str,
        *,
        contains: bool = False,
        timeout: float = 10.0,
    ) -> Snapshot:
        snapshot = self.recover_to_main()
        if snapshot.has(marker, contains=contains):
            return snapshot
        # Tap the tab, then wait for a page-specific top-of-page marker.  A
        # tab can preserve its previous scroll position, so a pure "marker
        # visible right now" predicate would time out even though the tab
        # switch succeeded.  Rolling to the top gives us an explicit UI state
        # to wait for without reading private Compose state.
        self.driver.tap(tab, by="text", check=None)
        deadline = time.monotonic() + min(timeout, 1.2)
        while time.monotonic() < deadline:
            if self.driver.dump().has(marker, contains=contains):
                return self.driver.last_snapshot  # type: ignore[return-value]
            time.sleep(0.15)
        snapshot, _ = self.driver.scroll_to(
            marker, by="any", contains=contains, direction="up", max_swipes=14
        )
        return snapshot

    def require_selected(self, label: str, expected: bool = True) -> None:
        def check(snapshot: Snapshot) -> bool:
            return snapshot.selected_state(label) is expected

        self.driver.wait(
            f"{label!r} selected={expected}",
            check,
            timeout=8,
        )

    def hide_keyboard_if_shown(self) -> None:
        output = self.adb.shell("dumpsys", "input_method")
        if re.search(r"mInputShown=true", output):
            self.driver.key_back()
            deadline = time.monotonic() + 4
            while time.monotonic() < deadline:
                output = self.adb.shell("dumpsys", "input_method")
                if not re.search(r"mInputShown=true", output):
                    return
                time.sleep(0.2)
            raise SmokeFailure("软键盘未按预期收起")

    def dialog_body_bounds(self, title: str) -> tuple[int, int, int, int]:
        snapshot = self.driver.dump()
        candidates = []
        for node in snapshot.nodes:
            if not node.visible or not node.text or node.text == title:
                continue
            if len(node.text) >= 80:
                candidates.append(node)
        if not candidates:
            raise SmokeFailure(
                f"协议弹窗 {title!r} 没有找到长篇正文节点；当前界面：{snapshot.label_summary()}"
            )
        node = max(candidates, key=lambda item: len(item.text))
        if node.bounds is None:
            raise SmokeFailure("协议正文节点没有 bounds")
        return node.bounds

    # ---------- Widget setup (needed for the real paywall branch) ----------

    def widget_bound(self) -> bool:
        output = self.adb.shell("dumpsys", "appwidget")
        pattern = (
            r"^\s+provider=ProviderId\{.*cmp:ComponentInfo\{"
            + re.escape(self.package)
            + r"/com\.juge\.app\.ReminderWidgetProvider"
        )
        return re.search(pattern, output, flags=re.M) is not None

    def ensure_bound_widget(self) -> dict[str, str]:
        if self.widget_bound():
            return {"action": "already-bound"}
        if not self.args.setup_widget:
            raise SmokeFailure(
                "桌面没有已绑定的组件，无法进入“付费风格保存到桌面”的真实拦截分支。"
                "如确认要由脚本在 ColorOS 桌面上添加测试组件，请传 --setup-widget"
            )

        self.adb.shell("input", "keyevent", "KEYCODE_HOME")
        time.sleep(0.7)
        home_snapshot = self.driver.dump()
        if self.args.home_longpress_x and self.args.home_longpress_y:
            candidates = [
                (self.args.home_longpress_x, self.args.home_longpress_y)
            ]
        else:
            candidates = self._home_blank_candidates(home_snapshot)
        if not candidates:
            raise SmokeFailure("当前桌面页找不到可安全长按的空白网格")
        long_x, long_y = candidates[0]
        for candidate in candidates:
            long_x, long_y = candidate
            self.driver.swipe(long_x, long_y, long_x, long_y, 900)
            try:
                self.driver.wait(
                    "ColorOS 桌面进入编辑模式",
                    lambda snap: snap.has("卡片", by="text"),
                    timeout=3.2,
                )
                break
            except SmokeFailure:
                # The point may have hit an icon/folder because a launcher
                # rearranged itself between the dump and the gesture.
                self.driver.key_back()
                time.sleep(0.35)
        else:
            raise SmokeFailure("多次长按候选空白网格后仍未进入桌面编辑模式")
        self.driver.tap(
            "卡片",
            by="text",
            check=lambda snap: snap.has("全部卡片", by="text"),
            description="打开卡片中心",
        )
        self.driver.tap(
            "全部卡片",
            by="text",
            check=lambda snap: snap.has("卡片分类", by="text"),
            description="显示全部卡片",
        )

        # The Android widget section is named 插件 at the bottom of ColorOS's
        # 全部卡片 page.
        page = self.driver.dump()
        for _ in range(16):
            if page.has("插件", by="text"):
                break
            self.driver.swipe(
                page.width // 2,
                int(page.height * 0.84),
                page.width // 2,
                int(page.height * 0.25),
                300,
            )
            page = self.driver.dump()
        else:
            raise SmokeFailure("ColorOS 卡片中心未找到“插件”分区")
        self.driver.tap(
            "插件",
            by="text",
            check=lambda snap: snap.has("插件", by="text")
            and not snap.has("全部卡片", by="text"),
            description="打开 Android 插件列表",
        )

        widget_title = self.args.widget_title
        if not widget_title:
            widget_title = (
                "句阁 Lab" if self.package.endswith(".lab") else "句阁"
            )
        widget_label = f"{widget_title} 4×2"
        for _ in range(16):
            snapshot = self.driver.dump()
            hits = snapshot.find(widget_label, by="text")
            if hits:
                self.driver.tap_node(hits[0])
                break
            self.driver.swipe(
                snapshot.width // 2,
                int(snapshot.height * 0.84),
                snapshot.width // 2,
                int(snapshot.height * 0.24),
                300,
            )
        else:
            raise SmokeFailure(f"插件列表中未找到 {widget_label!r}")

        deadline = time.monotonic() + 10
        while time.monotonic() < deadline:
            if self.widget_bound():
                break
            time.sleep(0.25)
        else:
            raise SmokeFailure("点击桌面组件后，系统 appwidget 绑定仍未出现")

        snapshot = self.driver.dump()
        done = snapshot.find("完成", by="text")
        if done:
            self.driver.tap_node(done[0])
            time.sleep(0.4)

        self.adb.shell("am", "start", "-W", "-n", self.component)
        self.wait_app_focus()
        self.driver.dump()
        return {
            "action": "added-through-launcher-ui",
            "widget": widget_label,
            "home_longpress": f"{long_x},{long_y}",
        }

    @staticmethod
    def _home_blank_candidates(snapshot: Snapshot) -> list[tuple[int, int]]:
        """Return grid points that are inside no launcher label/icon/widget.

        Hard-coding a "blank" coordinate is fragile: folders, widgets and app
        icons move between test runs.  Inspect the real home tree and reject
        every point covered by an interactive node, a labelled row, or a
        remote-view widget.
        """
        launcher_package = next(
            (node.package for node in snapshot.nodes if node.package), ""
        )
        occupied: list[tuple[int, int, int, int]] = []
        for node in snapshot.nodes:
            bounds = node.bounds
            if bounds is None:
                continue
            x1, y1, x2, y2 = bounds
            if x2 <= x1 or y2 <= y1:
                continue
            full_screen_chrome = (
                x2 - x1 >= snapshot.width * 0.95
                and y2 - y1 >= snapshot.height * 0.80
            )
            if full_screen_chrome:
                continue
            if (
                node.attr("clickable") == "true"
                or node.package != launcher_package
                or bool(node.text or node.desc)
            ):
                occupied.append(bounds)

        points: list[tuple[int, int]] = []
        for y_ratio in (0.56, 0.44, 0.68, 0.31, 0.77):
            for x_ratio in (0.87, 0.63, 0.38, 0.13):
                x = int(snapshot.width * x_ratio)
                y = int(snapshot.height * y_ratio)
                if any(
                    x1 - 24 <= x <= x2 + 24 and y1 - 24 <= y <= y2 + 24
                    for x1, y1, x2, y2 in occupied
                ):
                    continue
                points.append((x, y))
        return points

    # ---------- The 15 core cases ----------

    def case_01_cold_launch(self) -> dict[str, object]:
        if self.pids():
            raise SmokeFailure("启动前应用进程仍存在，无法证明本次是冷启动")
        output = self.adb.shell(
            "am", "start", "-W", "-n", self.component, timeout=30
        )
        state_match = re.search(r"LaunchState:\s*(\w+)", output)
        state = state_match.group(1) if state_match else "未知"
        if "Status: ok" not in output:
            raise SmokeFailure(f"am start 未成功：{output}")
        if state != "COLD":
            raise SmokeFailure(f"期望 LaunchState=COLD，实际 {state}：{output}")
        snapshot = self.driver.wait_text(
            "用户服务与隐私协议提示", by="text", timeout=15
        )
        pids = self.pids()
        if len(pids) != 1:
            raise SmokeFailure(f"冷启动后主进程 PID 异常：{pids}")
        self.initial_pid = pids[0]
        return {
            "launch_state": state,
            "pid": self.initial_pid,
            "first_screen": snapshot.label_summary(8),
            "am_start": output.strip(),
        }

    def case_02_privacy_gate(self) -> dict[str, object]:
        self.assert_single_pid("隐私门禁前")
        snapshot = self.driver.dump()
        if not snapshot.has("用户服务与隐私协议提示", by="text"):
            raise SmokeFailure("首启隐私弹窗未显示")
        self.driver.key_back()
        time.sleep(0.7)
        after_back = self.driver.dump()
        if not after_back.has("用户服务与隐私协议提示", by="text"):
            raise SmokeFailure("按返回键绕过了首启隐私门禁")
        if not after_back.has("同意并继续", by="text"):
            raise SmokeFailure("隐私弹窗缺少“同意并继续”")

        self.driver.tap(
            "同意并继续",
            by="text",
            check=lambda snap: not snap.has(
                "用户服务与隐私协议提示", by="text"
            )
            and snap.has("跃然纸上", by="text")
            and snap.has("录入新句", by="text"),
            description="同意隐私协议后进入主界面",
            timeout=12,
        )
        return {
            "back_cannot_dismiss": True,
            "entered_main_after_agree": True,
            "pid": self.assert_single_pid("同意隐私协议后"),
        }

    def case_03_tabs_and_category(self) -> dict[str, object]:
        self.goto_tab("跃然纸上", "录入新句")
        snapshot = self.driver.scroll_to(SEED_QUOTE, by="text", direction="down")[0]
        if not snapshot.has(SEED_QUOTE, by="text"):
            raise SmokeFailure("“跃然纸上”没有显示种子金句")

        self.goto_tab("个性定制", "组件风格")
        self.goto_tab("我的", "会员")
        self.goto_tab("跃然纸上", "录入新句")
        self.driver.scroll_to("文学", by="text", direction="up")

        self.driver.tap(
            "文学",
            by="text",
            check=lambda snap: snap.has(SEED_QUOTE, by="text")
            and not snap.has(SEED_QUOTE_OTHER, by="text"),
            description="切换到“文学”分类后列表被过滤",
        )
        self.driver.tap(
            "全部",
            by="text",
            check=lambda snap: snap.has(SEED_QUOTE_OTHER, by="text")
            and snap.has("文学", by="text"),
            description="切回“全部”分类后恢复其他金句",
        )
        return {
            "tabs": ["跃然纸上", "个性定制", "我的"],
            "category_filter": {"selected": "文学", "excluded": SEED_QUOTE_OTHER},
            "category_reset": "全部",
        }

    def case_04_quote_binding(self) -> dict[str, object]:
        self.goto_tab("跃然纸上", "录入新句")
        self.driver.scroll_to(SEED_QUOTE, by="text", direction="down")
        self.driver.tap(
            SEED_QUOTE,
            by="text",
            # The preview bitmap has no per-quote accessibility text; binding
            # is verified immediately afterwards in the editable content field
            # on 个性定制, which is backed by the same selected-content state.
            check=None,
        )
        self.goto_tab("个性定制", "桌面组件添加教程")
        self.driver.scroll_to(SEED_QUOTE, by="text", direction="down", max_swipes=12)
        return {
            "bound_quote": SEED_QUOTE,
            "verified_in": "个性定制/金句内容",
            "quote_visible_in_editor": True,
        }

    def case_05_add_quote_and_empty_validation(self) -> dict[str, object]:
        self.goto_tab("跃然纸上", "录入新句")
        self.driver.tap(
            "录入新句",
            by="text",
            check=lambda snap: snap.has("新增记录到句阁", by="text"),
            description="打开新增金句弹窗",
        )

        snapshot = self.driver.dump()
        confirm_hits = snapshot.find("确认", by="text")
        if not confirm_hits:
            raise SmokeFailure("新增金句弹窗没有“确认”按钮")
        if not snapshot.clickable_disabled(confirm_hits[0]):
            raise SmokeFailure("金句内容为空时，“确认”按钮没有禁用")

        fields = [
            node
            for node in snapshot.class_nodes("EditText")
            if node.package == self.package
        ]
        if not fields:
            raise SmokeFailure("新增金句弹窗没有可输入的 EditText")
        self.driver.tap_node(fields[0])
        deadline = time.monotonic() + 6
        while time.monotonic() < deadline:
            method = self.adb.shell("dumpsys", "input_method")
            if re.search(r"mInputShown=true", method):
                break
            time.sleep(0.15)
        else:
            raise SmokeFailure("点击金句输入框后软键盘未在 6 秒内出现")
        self.adb.shell("input", "text", self.nonce)
        self.driver.wait_text(self.nonce, by="text", timeout=8)
        self.hide_keyboard_if_shown()

        self.driver.tap(
            "确认",
            by="text",
            check=lambda snap: not snap.has("新增记录到句阁", by="text"),
            description="保存新增金句并关闭弹窗",
            timeout=12,
        )
        self.driver.scroll_to(
            self.nonce, by="text", direction="down", max_swipes=10
        )
        return {
            "empty_confirm_disabled": True,
            "saved_quote": self.nonce,
            "saved_visible_in_list": True,
        }

    def case_06_all_quotes_and_delete(self) -> dict[str, object]:
        self.goto_tab("跃然纸上", "录入新句")
        self.driver.scroll_to(
            "全部金句", by="desc", direction="up", max_swipes=12
        )
        self.driver.tap(
            "全部金句",
            by="desc",
            check=lambda snap: snap.has("返回", by="text")
            and any(
                re.fullmatch(r"共 \d+ 条", node.text)
                for node in snap.nodes
                if node.visible
            ),
            description="打开全部金句面板",
        )
        before_snapshot = self.driver.dump()
        count_before = self._all_quotes_count(before_snapshot)
        self.driver.scroll_to(
            self.nonce, by="text", direction="down", max_swipes=12
        )

        quote_snapshot = self.driver.dump()
        quote_hits = quote_snapshot.find(self.nonce, by="text")
        if not quote_hits:
            raise SmokeFailure("全部金句面板未显示新增金句")
        more_hits = quote_snapshot.find("更多金句操作", by="desc")
        if not more_hits:
            raise SmokeFailure("全部金句行没有“更多金句操作”")
        quote_y = quote_hits[0].center[1]
        more = min(more_hits, key=lambda node: abs(node.center[1] - quote_y))
        if abs(more.center[1] - quote_y) > 180:
            raise SmokeFailure("未找到该金句同一行的更多操作按钮")
        self.driver.tap_node(more)
        self.driver.wait_text("删除金句", by="text", timeout=6)

        self.driver.tap(
            "删除金句",
            by="text",
            check=lambda snap: snap.has("删除这条金句？", by="text"),
            description="打开单条金句删除确认框",
        )
        self.driver.tap(
            "删除",
            by="text",
            check=lambda snap: not snap.has("删除这条金句？", by="text")
            and not snap.has(self.nonce, by="text"),
            description="确认删除并等待测试金句消失",
            timeout=12,
        )
        count_after = self._all_quotes_count(self.driver.dump())
        if count_after != count_before - 1:
            raise SmokeFailure(
                f"删除后数量不符：删除前 {count_before}，删除后 {count_after}"
            )
        self.driver.tap(
            "返回",
            by="text",
            check=lambda snap: snap.has("跃然纸上", by="text")
            and snap.has("录入新句", by="text"),
            description="关闭全部金句面板",
        )
        return {
            "count_before_delete": count_before,
            "count_after_delete": count_after,
            "deleted_quote_absent": True,
        }

    @staticmethod
    def _all_quotes_count(snapshot: Snapshot) -> int:
        for node in snapshot.nodes:
            match = re.fullmatch(r"共 (\d+) 条", node.text)
            if match and node.visible:
                return int(match.group(1))
        raise SmokeFailure("全部金句面板未显示“共 N 条”")

    def case_07_tutorial(self) -> dict[str, object]:
        self.goto_tab("个性定制", "桌面组件添加教程")
        self.driver.scroll_to(
            "桌面组件添加教程", by="text", direction="up", max_swipes=12
        )
        self.driver.tap(
            "展开",
            by="text",
            check=lambda snap: snap.has("收起", by="text")
            and snap.has("通用步骤", contains=True),
            description="展开桌面组件教程",
        )
        self.driver.tap(
            "收起",
            by="text",
            check=lambda snap: snap.has("展开", by="text")
            and not snap.has("通用步骤", contains=True),
            description="收起的桌面组件教程",
        )
        return {"expanded": True, "collapsed": True}

    def case_08_style_library_and_apply(self) -> dict[str, object]:
        self.goto_tab("个性定制", "桌面组件添加教程")
        self.driver.scroll_to(
            "款 ›", by="text", contains=True, direction="up", max_swipes=8
        )
        self.driver.tap(
            "款 ›",
            by="text",
            contains=True,
            check=lambda snap: snap.has("全部风格", by="text")
            and snap.has("套用风格", by="text"),
            description="打开全部风格页",
        )
        self.driver.tap(
            # ColorOS/Compose exposes the chip as "免费 2" (label + live
            # count).  The trailing space distinguishes it from the many
            # literal "免费" badges rendered on style tiles.
            "免费 ",
            by="text",
            contains=True,
            check=lambda snap: snap.has("天气盒子", by="text")
            and snap.has("纯色圆角", by="text"),
            description="使用“免费”风格筛选",
        )
        self.driver.tap(
            "天气盒子",
            by="text",
            check=lambda snap: any(
                "· 免费" in node.text for node in snap.nodes if node.visible
            ),
            description="选中天气盒子并更新底部草稿信息",
        )
        self.driver.tap(
            "套用风格",
            by="text",
            check=lambda snap: not snap.has("全部风格", by="text")
            and snap.has("组件风格", by="text"),
            description="套用风格并返回个性定制",
        )

        # Re-open the library: its bottom draft is initialized from the applied
        # selectedStyle, so this proves the selection persisted in app state.
        self.driver.scroll_to(
            "款 ›", by="text", contains=True, direction="up", max_swipes=8
        )
        self.driver.tap(
            "款 ›",
            by="text",
            contains=True,
            check=lambda snap: snap.has("全部风格", by="text")
            and any("· 免费" in node.text for node in snap.nodes if node.visible)
            and not snap.has("未选择风格", by="text"),
            description="重新打开全部风格页并验证已套用状态回填",
        )
        self.driver.tap(
            "返回个性定制",
            by="desc",
            check=lambda snap: not snap.has("全部风格", by="text"),
            description="返回个性定制",
        )
        return {"filter": "免费", "applied": "天气盒子", "reopened_with_applied_state": True}

    def case_09_paid_style_intercept_and_pro_dialog(self) -> dict[str, object]:
        self.ensure_bound_widget()
        self.goto_tab("个性定制", "组件风格")
        self.driver.scroll_to(
            "款 ›", by="text", contains=True, direction="up", max_swipes=10
        )
        self.driver.tap(
            "款 ›",
            by="text",
            contains=True,
            check=lambda snap: snap.has("全部风格", by="text"),
            description="再次打开全部风格页",
        )
        self.driver.tap(
            "经典 ",
            by="text",
            contains=True,
            check=lambda snap: snap.has("拟物撕纸", by="text"),
            description="筛选经典风格",
        )
        self.driver.scroll_to(
            "拟物撕纸", by="text", direction="up", max_swipes=8
        )
        self.driver.tap(
            "拟物撕纸",
            by="text",
            check=lambda snap: any(
                "会员专属" in node.text for node in snap.nodes if node.visible
            ),
            description="选中 PRO 风格并更新底部会员标识",
        )
        self.driver.tap(
            "套用风格",
            by="text",
            check=lambda snap: not snap.has("全部风格", by="text")
            and snap.has("保存并应用", by="text")
            and snap.has("升级会员后可应用到桌面", by="text"),
            description="套用 PRO 风格并出现受限保存条",
            timeout=12,
        )
        self.driver.tap(
            "保存并应用",
            by="text",
            check=lambda snap: snap.has("PRO 会员", by="text")
            and snap.has("支付宝支付", by="text", contains=True),
            description="非会员保存到桌面时打开 PRO 付费墙",
            timeout=12,
        )
        return {
            "style": "拟物撕纸",
            "bound_widget_required": True,
            "save_blocked_by_paywall": True,
            "pro_dialog_visible": True,
        }

    def case_10_contact_email_copy_hint(self) -> dict[str, object]:
        snapshot = self.driver.dump()
        if not snapshot.has("PRO 会员", by="text"):
            raise SmokeFailure("联系客服测试前 PRO 弹窗不在前台")
        contact_hits = snapshot.find("联系客服", by="text")
        if not contact_hits:
            raise SmokeFailure("PRO 弹窗没有“联系客服”入口")

        # Android 16's uiautomator dump excludes Toast windows.  The same
        # platform emits the Toast text as TYPE_NOTIFICATION_STATE_CHANGED on
        # the accessibility stream, so listen there before tapping the real
        # button bounds from the UI tree.
        event_process = subprocess.Popen(
            [
                self.adb.binary,
                "-s",
                self.adb.device,
                "shell",
                "uiautomator",
                "events",
            ],
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            errors="replace",
        )
        events: list[str] = []
        event_queue: "queue.Queue[Optional[str]]" = queue.Queue()

        def pump_events() -> None:
            assert event_process.stdout is not None
            for line in event_process.stdout:
                event_queue.put(line)
            event_queue.put(None)

        reader = threading.Thread(target=pump_events, daemon=True)
        reader.start()
        try:
            # Wait until UiAutomation is connected and emits its first
            # accessibility snapshot; only then touch the button.
            try:
                first = event_queue.get(timeout=5)
            except queue.Empty as error:
                raise SmokeFailure("无障碍事件监听未在 5 秒内启动") from error
            if first:
                events.append(first)
            else:
                raise SmokeFailure("无障碍事件监听提前退出")
            self.driver.tap_node(contact_hits[0])
            deadline = time.monotonic() + 5
            external_window = False
            while time.monotonic() < deadline:
                try:
                    line = event_queue.get(timeout=0.25)
                except queue.Empty:
                    continue
                if line is None:
                    break
                events.append(line)
                if (
                    "TYPE_NOTIFICATION_STATE_CHANGED" in line
                    and "客服邮箱已复制" in line
                    and EMAIL in line
                ):
                    break
                if (
                    "TYPE_WINDOW_STATE_CHANGED" in line
                    and f"PackageName: {self.package}" not in line
                ):
                    external_window = True
                    break
            if external_window:
                time.sleep(0.2)
        finally:
            event_process.terminate()
            try:
                event_process.wait(timeout=2)
            except subprocess.TimeoutExpired:
                event_process.kill()
                event_process.wait(timeout=2)
            reader.join(timeout=1)
            while True:
                try:
                    remaining = event_queue.get_nowait()
                except queue.Empty:
                    break
                if remaining:
                    events.append(remaining)

        copy_feedback_events = [
            line
            for line in events
            if "TYPE_NOTIFICATION_STATE_CHANGED" in line
            and "客服邮箱已复制" in line
            and EMAIL in line
        ]
        if copy_feedback_events:
            return {
                "email": EMAIL,
                "copy_feedback_visible": True,
                "accessibility_event": "TYPE_NOTIFICATION_STATE_CHANGED",
                "event_excerpt": copy_feedback_events[0].strip()[:300],
            }
        observed_focus = self.driver.current_focus()
        raise SmokeFailure(
            "未观察到“客服邮箱已复制”的内置提示；"
            f"点击后焦点为：{observed_focus or '未知'}，"
            "无障碍事件中也未出现包含客服邮箱的复制回执。"
        )

    def case_11_typography_controls(self) -> dict[str, object]:
        self.recover_to_main()
        self.goto_tab("个性定制", "组件风格")
        font_snapshot = self.driver.scroll_to(
            "选择金句字体", by="text", direction="down", max_swipes=12
        )[0]
        # The first visible match can be the heading at the very bottom edge.
        # Move in small, slow increments so no fling skips the whole font/
        # stepper band; after selecting a font the save bar appears at the
        # bottom and would otherwise cover the size row.
        for _ in range(4):
            heading_hits = font_snapshot.find("选择金句字体", by="text")
            if not heading_hits:
                raise SmokeFailure("定位字体设置时标题离开了视口")
            if heading_hits[0].center[1] <= int(font_snapshot.height * 0.62):
                break
            self.driver.swipe(
                font_snapshot.width // 2,
                int(font_snapshot.height * 0.69),
                font_snapshot.width // 2,
                int(font_snapshot.height * 0.60),
                1800,
            )
            font_snapshot = self.driver.dump()

        font_snapshot = self.driver.dump()
        font_to_choose = ""
        for candidate in (
            "系统默认",
            "句阁黑体",
            "句阁宋体",
            "霞鹜新致宋",
            "霞鹜新晰黑 Screen",
            "霞鹜文楷",
        ):
            if (
                font_snapshot.has(candidate, by="text")
                and font_snapshot.selected_state(candidate) is False
            ):
                font_to_choose = candidate
                break
        if not font_to_choose:
            raise SmokeFailure("可见字体选项中没有未选中的字体，无法验证切换")
        self.driver.tap(
            font_to_choose,
            by="text",
            check=lambda snap: snap.selected_state(font_to_choose) is True,
            description="选择字体并等待选中状态切换",
        )

        snapshot = self.driver.dump()
        increment_hits = snapshot.find("增大字体大小", by="desc")
        if not increment_hits:
            raise SmokeFailure("未找到“字体大小”的 + 步进按钮")
        row_y = increment_hits[0].center[1]
        base_value = self._stepper_value(snapshot, row_y)
        self.driver.tap_node(increment_hits[0])
        stepped_snapshot, _ = self.driver.wait(
            "字体大小数值步进",
            lambda snap: self._stepper_value(snap, row_y) != base_value,
            timeout=8,
        )
        stepped_value = self._stepper_value(stepped_snapshot, row_y)

        self.driver.scroll_to(
            "加粗", by="text", direction="down", max_swipes=8
        )
        bold_snapshot = self.driver.dump()
        bold_before = bold_snapshot.selected_state("加粗")
        if bold_before is None:
            raise SmokeFailure("“加粗”复选框没有 selected 语义")
        self.driver.tap(
            "加粗",
            by="text",
            check=lambda snap: snap.selected_state("加粗") is (not bold_before),
            description="切换“加粗”复选状态",
        )

        self.driver.scroll_to(
            "字体颜色", by="text", direction="down", max_swipes=12
        )
        snapshot = self.driver.dump()
        add_hits = snapshot.find("添加字体颜色", by="desc")
        if not add_hits:
            # Compose maps onClickLabel to an accessibility action on some
            # versions.  Find the empty-text clickable button in the row under
            # the 字体颜色 label as a fallback.
            label_hits = snapshot.find("字体颜色", by="text")
            if not label_hits:
                raise SmokeFailure("未找到“字体颜色”分区")
            label_bottom = label_hits[0].bounds[3]  # type: ignore[index]
            candidates = [
                node
                for node in snapshot.nodes
                if node.visible
                and node.attr("clickable") == "true"
                and not node.text
                and not node.desc
                and node.center[1] > label_bottom
                and node.center[1] < label_bottom + 260
            ]
            if not candidates:
                raise SmokeFailure("未找到“添加字体颜色”按钮")
            add_hits = [min(candidates, key=lambda node: node.center[0])]
        self.driver.tap_node(add_hits[0])
        self.driver.wait_text("添加字体颜色预设", by="text", timeout=8)

        dialog_snapshot = self.driver.dump()
        preview_before = next(
            (
                node.desc
                for node in dialog_snapshot.nodes
                if node.visible and node.desc.startswith("当前颜色 #")
            ),
            "",
        )
        plane_hits = dialog_snapshot.find("饱和度与明度取色板", by="desc")
        if not preview_before or not plane_hits:
            raise SmokeFailure("自定义取色弹窗缺少颜色预览或取色板")
        bounds = plane_hits[0].bounds
        if bounds is None:
            raise SmokeFailure("取色板没有 bounds")
        x1, y1, x2, y2 = bounds
        self.driver.swipe(
            x1 + (x2 - x1) * 2 // 3,
            y1 + (y2 - y1) * 2 // 3,
            x1 + (x2 - x1) // 5,
            y1 + (y2 - y1) // 5,
            280,
        )
        self.driver.wait(
            "自定义取色预览变化",
            lambda snap: any(
                node.visible
                and node.desc.startswith("当前颜色 #")
                and node.desc != preview_before
                for node in snap.nodes
            ),
            timeout=8,
        )
        self.driver.tap(
            "取消",
            by="text",
            check=lambda snap: not snap.has("添加字体颜色预设", by="text"),
            description="取消自定义取色弹窗",
        )
        return {
            "font": font_to_choose,
            "stepper": {"from": base_value, "to": stepped_value},
            "checkbox": {"加粗": {"from": bold_before, "to": not bold_before}},
            "color_picker": {
                "opened": True,
                "preview_changed_from": preview_before,
                "cancelled": True,
            },
        }

    @staticmethod
    def _stepper_value(snapshot: Snapshot, row_y: int) -> str:
        values = [
            node.text
            for node in snapshot.nodes
            if node.visible
            and re.fullmatch(r"\d+(?:\.\d+)?\s*(?:sp|x|em)", node.text)
            and abs(node.center[1] - row_y) <= 90
        ]
        if not values:
            raise SmokeFailure("步进器当前数值不在语义树中")
        return values[0]

    def case_12_theme_and_font_size(self) -> dict[str, object]:
        self.goto_tab("我的", "会员")
        if not self.driver.dump().has("字体大小", by="text"):
            self.driver.scroll_to("字体大小", by="text", direction="down")

        initial_dark = self.driver.dump().selected_state("深色")
        if initial_dark is None:
            raise SmokeFailure("主题分段控件没有 selected 语义")
        self.driver.tap(
            "深色",
            by="text",
            check=lambda snap: snap.selected_state("深色") is True,
            description="切换深色主题并等待选中状态",
        )
        self.driver.tap(
            "浅色",
            by="text",
            check=lambda snap: snap.selected_state("浅色") is True,
            description="切回浅色主题并等待选中状态",
        )

        initial_large = self.driver.dump().selected_state("大号")
        if initial_large is None:
            raise SmokeFailure("字号分段控件没有 selected 语义")
        self.driver.tap(
            "大号",
            by="text",
            check=lambda snap: snap.selected_state("大号") is True,
            description="切换大号字体并等待选中状态",
        )
        self.driver.tap(
            "标准",
            by="text",
            check=lambda snap: snap.selected_state("标准") is True,
            description="恢复标准字体并等待选中状态",
        )
        return {
            "theme": ["深色", "浅色"],
            "font_size": ["大号", "标准"],
            "selected_semantics_verified": True,
        }

    def case_13_legal_documents(self) -> dict[str, object]:
        self.goto_tab("我的", "会员")
        results = {}
        for row_label, title in (
            ("用户协议", "《用户协议》"),
            ("隐私政策", "《隐私政策》"),
            ("字体许可", "《字体许可》"),
        ):
            self.driver.scroll_to(
                row_label, by="text", direction="down", max_swipes=12
            )
            self.driver.tap(
                row_label,
                by="text",
                check=lambda snap, title=title: snap.has(title, by="text")
                and snap.has("我知道了", by="text"),
                description=f"打开 {row_label}",
            )
            before = self.dialog_body_bounds(title)
            self._longest_text_value(self.driver.dump(), title)
            before_pixels = self.driver.region_hash(before)
            snapshot = self.driver.dump()
            self.driver.swipe(
                snapshot.width // 2,
                min(snapshot.height - 500, before[3] - 80),
                snapshot.width // 2,
                max(250, before[1] + 280),
                420,
            )
            self.driver.wait(
                f"{title} 正文滚动",
                lambda _snap: self.driver.region_hash(before) != before_pixels,
                timeout=8,
            )
            self.driver.tap(
                "我知道了",
                by="text",
                check=lambda snap, title=title: not snap.has(title, by="text")
                and snap.has("主题", by="text"),
                description=f"关闭 {title}",
            )
            results[row_label] = {"opened": True, "scrolled": True, "closed": True}
        return results

    @staticmethod
    def _longest_text_value(snapshot: Snapshot, title: str) -> str:
        candidates = [
            node
            for node in snapshot.nodes
            if node.visible
            and node.text
            and node.text != title
            and len(node.text) >= 80
        ]
        if not candidates:
            raise SmokeFailure(f"关闭/滚动中的 {title} 正文节点消失")
        return max(candidates, key=lambda node: len(node.text)).text

    def case_14_import_export_and_system_pickers(self) -> dict[str, object]:
        self.goto_tab("我的", "会员")
        self.driver.scroll_to(
            "金句导入/导出", by="text", direction="down", max_swipes=12
        )
        self.driver.tap(
            "金句导入/导出",
            by="text",
            check=lambda snap: snap.has("金句导入 / 导出", by="text")
            and snap.has("请选择要执行的操作", by="text"),
            description="打开导入导出弹窗",
        )
        self.driver.tap(
            "导入金句",
            by="text",
            check=lambda snap: not snap.has("请选择要执行的操作", by="text")
            or self.package not in snap.packages(),
            description="选择导入并拉起系统文件选择器",
        )
        import_focus = self.wait_external_focus()
        import_snapshot = self.driver.dump()
        if not self._looks_like_system_document_ui(import_focus, import_snapshot):
            raise SmokeFailure(
                f"导入后前台不是系统文件选择器：{import_focus}；"
                f"界面：{import_snapshot.label_summary(12)}"
            )
        self.driver.key_back()
        self.wait_app_focus()
        self.goto_tab("我的", "会员")
        self.driver.scroll_to(
            "金句导入/导出", by="text", direction="down", max_swipes=10
        )
        self.driver.tap(
            "金句导入/导出",
            by="text",
            check=lambda snap: snap.has("金句导入 / 导出", by="text"),
            description="再次打开导入导出弹窗",
        )
        self.driver.tap(
            "导出金句",
            by="text",
            check=lambda snap: not snap.has("请选择要执行的操作", by="text")
            or self.package not in snap.packages(),
            description="选择导出并拉起系统保存面板",
        )
        export_focus = self.wait_external_focus()
        export_snapshot = self.driver.dump()
        if not self._looks_like_system_document_ui(export_focus, export_snapshot):
            raise SmokeFailure(
                f"导出后前台不是系统保存面板：{export_focus}；"
                f"界面：{export_snapshot.label_summary(12)}"
            )
        self.driver.key_back()
        self.wait_app_focus()
        self.goto_tab("我的", "会员")
        return {
            "import_picker": {"opened": True, "cancelled": True, "focus": import_focus},
            "export_picker": {"opened": True, "cancelled": True, "focus": export_focus},
        }

    @staticmethod
    def _looks_like_system_document_ui(
        focus: str, snapshot: Snapshot
    ) -> bool:
        lower = focus.lower()
        if any(
            marker in lower
            for marker in (
                "documentsui",
                "filepicker",
                "filemanager",
                "files",
                "picker",
            )
        ):
            return True
        labels = " ".join(
            node.text for node in snapshot.nodes if node.text
        )
        return any(marker in labels for marker in ("最近", "保存", "最近项目", "新建文件夹"))

    def case_15_pid_and_log_scan(self) -> dict[str, object]:
        pid = self.assert_single_pid("全部链路结束后")
        log_output = self.adb.run(
            ["logcat", "-d", "-v", "threadtime"], timeout=30
        ).stdout
        if self.artifacts is not None:
            (self.artifacts / "logcat.txt").write_text(
                log_output, encoding="utf-8"
            )
        analysis = self.analyze_logs(log_output, {pid})
        self.log_analysis = analysis
        if analysis["violations"]:
            raise SmokeFailure(
                "日志扫描发现 "
                f"{len(analysis['violations'])} 条问题：\n"
                + "\n".join(analysis["violations"][:15])
            )
        return analysis

    @staticmethod
    def analyze_logs(log_text: str, app_pids: set[int]) -> dict[str, object]:
        line_pattern = re.compile(
            r"^\d\d-\d\d\s+\d\d:\d\d:\d\d\.\d+\s+"
            r"(\d+)\s+(\d+)\s+([VDIWEF])\s+"
        )
        js_pattern = re.compile(
            r"(?i)(?:uncaught\s+)?(?:TypeError|ReferenceError|SyntaxError|"
            r"RangeError|EvalError|URIError|ChunkLoadError)|"
            r"javascript\s+exception|js\s+exception|unhandled\s+promise\s+rejection"
        )
        crash_pattern = re.compile(
            r"FATAL EXCEPTION|Fatal signal\s+\d+|Abort message:|ANR in |"
            r"am_crash|am_anr|Process:\s+com\.juge|Force finishing activity|"
            r"has died|Native crash|SIGSEGV|SIGABRT"
        )
        app_error_lines: list[str] = []
        ambient_system_noise: list[str] = []
        domain_error_lines: list[str] = []
        js_exception_lines: list[str] = []
        crash_lines: list[str] = []
        app_line_count = 0

        for line in log_text.splitlines():
            match = line_pattern.match(line)
            pid = int(match.group(1)) if match else None
            priority = match.group(3) if match else ""
            is_app_line = pid in app_pids
            if is_app_line:
                app_line_count += 1
            if is_app_line and priority in ("E", "F"):
                app_error_lines.append(line)
            if "A00000" in line and priority in ("E", "F"):
                domain_error_lines.append(line)
            if (
                js_pattern.search(line)
                and (is_app_line or "com.juge.app" in line or "A00000" in line)
            ):
                js_exception_lines.append(line)
            if crash_pattern.search(line) and (
                is_app_line
                or "com.juge.app" in line
                or "A00000" in line
            ):
                crash_lines.append(line)

        # These are Android platform / ColorOS calls printed while the app
        # process is alive, not application-domain failures.  Keep them in
        # the report (and still count them as raw app-PID E/F), but do not
        # misclassify them as product errors.
        system_noise_pattern = re.compile(
            r"\sE FrameTracker: force finish cuj, time out: .*IME_INSETS_|"
            r"\sE OplusBracketLog: \[OplusViewMirrorManager\].*not support "
            r"android\.view\.ViewRootImpl@"
        )
        product_errors: list[str] = []
        for line in app_error_lines:
            if system_noise_pattern.search(line):
                ambient_system_noise.append(line)
            else:
                product_errors.append(line)

        violations = [
            "[app E/F] " + line
            for line in product_errors[:30]
        ]
        violations += [
            "[A00000 E/F] " + line
            for line in domain_error_lines[:30]
        ]
        violations += [
            "[JS exception] " + line
            for line in js_exception_lines[:30]
        ]
        violations += [
            "[crash keyword] " + line
            for line in crash_lines[:30]
        ]
        # Preserve order while removing duplicates (a line may hit multiple rules).
        violations = list(dict.fromkeys(violations))
        return {
            "app_pids": sorted(app_pids),
            "scanned_lines": len(log_text.splitlines()),
            "app_lines": app_line_count,
            "app_ef_count": len(app_error_lines),
            "ambient_system_noise_count": len(ambient_system_noise),
            "ambient_system_noise": ambient_system_noise[:30],
            "domain_A00000_ef_count": len(domain_error_lines),
            "js_exception_count": len(js_exception_lines),
            "crash_keyword_count": len(crash_lines),
            "violations": violations,
        }

    # ---------- Execution and reporting ----------

    def cases(self) -> list[tuple[str, str, Callable[[], dict[str, object]]]]:
        return [
            ("01", "冷启动", self.case_01_cold_launch),
            ("02", "首启隐私门禁与同意进入", self.case_02_privacy_gate),
            ("03", "三页签切换与分类筛选", self.case_03_tabs_and_category),
            ("04", "点击金句绑定到卡片", self.case_04_quote_binding),
            ("05", "新增金句、空校验与保存", self.case_05_add_quote_and_empty_validation),
            ("06", "全部金句面板与删除", self.case_06_all_quotes_and_delete),
            ("07", "教程展开与收起", self.case_07_tutorial),
            ("08", "全部风格页与套用风格", self.case_08_style_library_and_apply),
            (
                "09",
                "付费风格拦截与 PRO 弹窗",
                self.case_09_paid_style_intercept_and_pro_dialog,
            ),
            ("10", "客服邮箱复制提示", self.case_10_contact_email_copy_hint),
            ("11", "字体、步进、复选与自定义取色", self.case_11_typography_controls),
            ("12", "主题与字号切换", self.case_12_theme_and_font_size),
            ("13", "法律文档打开、滚动、关闭", self.case_13_legal_documents),
            (
                "14",
                "导入导出弹窗与系统文件面板",
                self.case_14_import_export_and_system_pickers,
            ),
            ("15", "PID 一致性与应用日志扫描", self.case_15_pid_and_log_scan),
        ]

    def execute(self) -> int:
        started = dt.datetime.now().astimezone()
        stamp = started.strftime("%Y%m%d-%H%M%S")
        artifacts = Path(self.args.report_dir).expanduser().resolve() / stamp
        artifacts.mkdir(parents=True, exist_ok=True)
        self.artifacts = artifacts

        self.prepare()
        for case_id, title, function in self.cases():
            case_started = time.monotonic()
            print(f"[RUN ] {case_id} {title}", flush=True)
            try:
                evidence = function()
                status = "pass"
                error = ""
            except Exception as exc:  # noqa: BLE001 - report every failure
                status = "fail"
                error = f"{type(exc).__name__}: {exc}"
                evidence = {}
                if self.driver.last_snapshot is not None:
                    (artifacts / f"failure-{case_id}.xml").write_text(
                        self.driver.last_snapshot.xml_text, encoding="utf-8"
                    )
            result = {
                "id": case_id,
                "title": title,
                "status": status,
                "duration_seconds": round(time.monotonic() - case_started, 2),
                "evidence": evidence,
                "error": error,
            }
            self.results.append(result)
            print(
                f"[{'PASS' if status == 'pass' else 'FAIL'}] {case_id} {title}"
                + (f" - {error}" if error else ""),
                flush=True,
            )
            if error and self.args.fail_fast:
                break

        passed = sum(1 for item in self.results if item["status"] == "pass")
        failed = sum(1 for item in self.results if item["status"] == "fail")
        setup_error = ""
        if not self.results:
            setup_error = "测试用例未开始执行"
        report = {
            "generated_at": started.isoformat(),
            "device": self.device_info,
            "package": self.package,
            "component": self.component,
            "command": " ".join([sys.executable, *sys.argv]),
            "pid_initial": self.initial_pid,
            "passed": passed,
            "failed": failed,
            "executed": len(self.results),
            "results": self.results,
            "log_analysis": self.log_analysis,
            "setup_error": setup_error,
        }
        json_path = artifacts / "report.json"
        json_path.write_text(
            json.dumps(report, ensure_ascii=False, indent=2), encoding="utf-8"
        )
        markdown_path = artifacts / "summary.md"
        markdown_path.write_text(self.render_markdown(report), encoding="utf-8")
        print(f"\n报告：{json_path}")
        print(f"摘要：{markdown_path}")
        print(f"结果：{passed} 通过，{failed} 失败")
        return 0 if failed == 0 and passed == 15 else 1

    @staticmethod
    def render_markdown(report: dict[str, object]) -> str:
        device = report["device"]
        lines = [
            "# 安卓真机动态测试报告",
            "",
            f"- 时间：{report['generated_at']}",
            f"- 设备：{device.get('model')} / Android {device.get('android')} (API {device.get('sdk')})",
            f"- 序列号：{device.get('serial')}",
            f"- 包名：`{report['package']}`",
            f"- 初始 PID：`{report.get('pid_initial')}`",
            f"- 结果：**{report['passed']} 通过 / {report['failed']} 失败**",
            "",
            "| # | 链路 | 结果 | 耗时(s) | 说明 |",
            "|---|---|---|---:|---|",
        ]
        for item in report["results"]:  # type: ignore[index]
            detail = item["error"] or json.dumps(
                item["evidence"], ensure_ascii=False
            )
            detail = str(detail).replace("|", "\\|").replace("\n", "<br>")
            if len(detail) > 240:
                detail = detail[:237] + "..."
            lines.append(
                f"| {item['id']} | {item['title']} | "
                f"{'通过' if item['status'] == 'pass' else '失败'} | "
                f"{item['duration_seconds']} | {detail} |"
            )
        analysis = report.get("log_analysis") or {}
        lines += ["", "## 日志扫描", ""]
        if analysis:
            lines += [
                f"- 扫描总行数：{analysis.get('scanned_lines')}",
                f"- 应用 PID 日志行数：{analysis.get('app_lines')}",
                f"- 应用 E/F：{analysis.get('app_ef_count')}",
                f"- 其中桌面/系统框架噪声：{analysis.get('ambient_system_noise_count')}",
                f"- A00000 E/F：{analysis.get('domain_A00000_ef_count')}",
                f"- JS 异常：{analysis.get('js_exception_count')}",
                f"- 崩溃关键字：{analysis.get('crash_keyword_count')}",
            ]
        else:
            lines.append("- 因流程提前失败，未执行到日志扫描。")
        lines.append("")
        return "\n".join(lines)


def parse_args(argv: Optional[list[str]] = None) -> argparse.Namespace:
    parser = argparse.ArgumentParser(
        description="通过 adb + 真实 UI 控件树执行安卓核心链路动态测试"
    )
    parser.add_argument("--device", help="adb 序列号；只有一台设备时可省略")
    parser.add_argument(
        "--package", default="com.juge.app.lab", help="被测应用包名"
    )
    parser.add_argument(
        "--activity-class",
        default="com.juge.app.MainActivity",
        help="主 Activity 的完整类名（不是相对 .MainActivity）",
    )
    parser.add_argument(
        "--apk", help="配合 --reinstall 使用的 APK 路径"
    )
    parser.add_argument(
        "--reinstall",
        action="store_true",
        help="卸载并安装 APK，以获得真正的首启隐私状态",
    )
    parser.add_argument(
        "--allow-data-wipe",
        action="store_true",
        help="允许 --reinstall 清除被测包数据；这是防误操作硬门槛",
    )
    parser.add_argument(
        "--setup-widget",
        action="store_true",
        help="没有已绑定桌面组件时，通过 ColorOS 桌面 UI 添加一个 4×2 测试组件",
    )
    parser.add_argument("--widget-title", help="桌面插件标题，默认 句阁 / 句阁 Lab")
    parser.add_argument("--home-longpress-x", type=int)
    parser.add_argument("--home-longpress-y", type=int)
    parser.add_argument(
        "--report-dir",
        default="build/reports/android-dynamic-smoke",
        help="JSON、Markdown、logcat 和失败控件树输出目录",
    )
    parser.add_argument("--fail-fast", action="store_true")
    parser.add_argument(
        "--allow-emulator",
        action="store_true",
        help="仅用于自检测试脚本；正式真机报告不要使用",
    )
    return parser.parse_args(argv)


def main(argv: Optional[list[str]] = None) -> int:
    args = parse_args(argv)
    try:
        adb = Adb(args.device)
        smoke = DynamicSmoke(args, adb)
        return smoke.execute()
    except SmokeFailure as error:
        print(f"[SETUP FAIL] {error}", file=sys.stderr)
        return 2
    except KeyboardInterrupt:
        print("\n已中断", file=sys.stderr)
        return 130


if __name__ == "__main__":
    raise SystemExit(main())
