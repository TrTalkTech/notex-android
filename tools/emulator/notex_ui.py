"""Minimal adb + uiautomator driver for NoteX emulator checks.

Always targets one emulator serial (NOTEX_SERIAL, default emulator-5554) and
refuses anything that is not an emulator, so a USB phone is never touched.
"""
from __future__ import annotations

import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET
from dataclasses import dataclass
from pathlib import Path

ADB = os.environ.get("ADB", str(Path.home() / "Library/Android/sdk/platform-tools/adb"))
SERIAL = os.environ.get("NOTEX_SERIAL", "emulator-5554")
PACKAGE = "app.notex"

if not SERIAL.startswith("emulator-"):
    sys.exit(f"refusing non-emulator serial {SERIAL}")


def adb(*args: str, check: bool = True, binary: bool = False):
    out = subprocess.run([ADB, "-s", SERIAL, *args], capture_output=True, check=False)
    if check and out.returncode != 0:
        raise RuntimeError(f"adb {' '.join(args)}: {out.stderr.decode(errors='replace')}")
    return out.stdout if binary else out.stdout.decode(errors="replace")


def sh(*args: str) -> str:
    return adb("shell", *args)


@dataclass
class Node:
    text: str
    desc: str
    cls: str
    clickable: bool
    enabled: bool
    selected: bool
    checked: bool
    focused: bool
    bounds: tuple[int, int, int, int]
    hint: str

    @property
    def center(self) -> tuple[int, int]:
        l, t, r, b = self.bounds
        return (l + r) // 2, (t + b) // 2

    @property
    def label(self) -> str:
        return self.text or self.desc


def dump() -> list[Node]:
    for _ in range(4):
        raw = sh("uiautomator", "dump", "/sdcard/notex-ui.xml")
        if "dumped" in raw:
            break
        time.sleep(0.7)
    xml = adb("exec-out", "cat", "/sdcard/notex-ui.xml")
    nodes = []
    for n in ET.fromstring(xml).iter("node"):
        l, t, r, b = map(int, re.findall(r"\d+", n.get("bounds", "[0,0][0,0]")))
        nodes.append(Node(
            text=n.get("text") or "",
            desc=n.get("content-desc") or "",
            cls=(n.get("class") or "").split(".")[-1],
            clickable=n.get("clickable") == "true",
            enabled=n.get("enabled") == "true",
            selected=n.get("selected") == "true",
            checked=n.get("checked") == "true",
            focused=n.get("focused") == "true",
            bounds=(l, t, r, b),
            hint=n.get("hint") or "",
        ))
    return nodes


def find(nodes: list[Node], text: str | None = None, desc: str | None = None,
         contains: str | None = None, cls: str | None = None) -> list[Node]:
    out = []
    for n in nodes:
        if text is not None and n.text != text:
            continue
        if desc is not None and n.desc != desc:
            continue
        if contains is not None and contains not in n.text and contains not in n.desc:
            continue
        if cls is not None and n.cls != cls:
            continue
        out.append(n)
    return out


def tap(x: int, y: int, pause: float = 0.6) -> None:
    sh("input", "tap", str(x), str(y))
    time.sleep(pause)


def tap_node(node: Node, pause: float = 0.6) -> None:
    tap(*node.center, pause=pause)


def swipe(x1: int, y1: int, x2: int, y2: int, ms: int = 350) -> None:
    sh("input", "swipe", str(x1), str(y1), str(x2), str(y2), str(ms))
    time.sleep(0.6)


def type_ascii(text: str) -> None:
    if not text.isascii():
        raise ValueError("adb input text only types ASCII")
    sh("input", "text", text.replace("%", r"\%").replace(" ", "%s").replace("&", r"\&"))
    time.sleep(0.4)


def key(*codes: str) -> None:
    sh("input", "keyevent", *codes)
    time.sleep(0.3)


def keyboard_shown() -> bool:
    out = sh("dumpsys", "input_method")
    return "mInputShown=true" in out or "isInputViewShown=true" in out


def hide_keyboard() -> None:
    if keyboard_shown():
        key("KEYCODE_ESCAPE")
        if keyboard_shown():
            key("KEYCODE_BACK")


def screenshot(path: Path) -> Path:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_bytes(adb("exec-out", "screencap", "-p", binary=True))
    return path


def screen_size() -> tuple[int, int]:
    m = re.search(r"(\d+)x(\d+)", sh("wm", "size"))
    return int(m.group(1)), int(m.group(2))


def launch(clear: bool = False) -> None:
    if clear:
        sh("pm", "clear", PACKAGE)
    sh("am", "force-stop", PACKAGE)
    sh("am", "start", "-W", "-n", f"{PACKAGE}/.MainActivity")
    time.sleep(1.5)


def print_tree() -> None:
    for n in dump():
        if n.text or n.desc or n.hint:
            flags = "".join(c for c, on in (("C", n.clickable), ("E", n.enabled), ("S", n.selected),
                                           ("K", n.checked), ("F", n.focused)) if on)
            print(f"{n.text!r:40} {n.desc!r:30} {n.hint!r:16} {n.cls:14} {flags:5} {n.bounds}")


if __name__ == "__main__":
    print_tree()
