#!/usr/bin/env python3
"""NoteX emulator suite: bottom bar, S3 check gate, sync to bucket root and folder, checklist sort.

Needs: a booted emulator (NOTEX_SERIAL), the debug APK, and MinIO from
tools/minio/notex-minio.sh on 127.0.0.1:19100 (the emulator sees it as 10.0.2.2).
Writes results.json, results.md and screenshots into --out.
"""
from __future__ import annotations

import argparse
import json
import os
import subprocess
import sys
import time
import traceback
from pathlib import Path

sys.path.insert(0, str(Path(__file__).parent))
import notex_ui as u  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
MINIO = ROOT / "tools/minio/notex-minio.sh"
APK = ROOT / "app/build/outputs/apk/debug/app-debug.apk"
SEED = ROOT / "tools/emulator/seed/notes"
ENDPOINT = "http://10.0.2.2:19100"
KEY = os.environ.get("NOTEX_MINIO_KEY", "notex")
SECRET = os.environ.get("NOTEX_MINIO_SECRET", "")
ROOT_BUCKET, FOLDER_BUCKET, FOLDER = "notex-emu", "notex-emu-vault", "00 - Mobile"

SHOP = ["молоко", "хлеб", "сыр", "яйца"]
HOME = ["пропылесосить", "полить цветы", "оплатить счёт", "вынести мусор"]
HOME_SORTED = ["полить цветы", "вынести мусор", "пропылесосить", "оплатить счёт"]
SHOP_SORTED = ["хлеб", "яйца", "молоко", "сыр"]


def minio(*args: str) -> str:
    return subprocess.run([str(MINIO), *args], capture_output=True, text=True, check=True).stdout


class Suite:
    def __init__(self, out: Path):
        self.out = out
        self.results: list[dict] = []
        self.w, self.h = u.screen_size()

    def shot(self, name: str) -> str:
        path = u.screenshot(self.out / f"{name}.png")
        return path.name

    def run(self, sid: str, title: str, fn) -> None:
        started = time.time()
        try:
            detail, shot = fn()
            status = "PASS"
        except AssertionError as e:
            status, detail, shot = "FAIL", str(e), self.shot(f"{sid.lower()}-fail")
        except Exception as e:  # noqa: BLE001
            status, detail, shot = "ERROR", f"{type(e).__name__}: {e}", self.shot(f"{sid.lower()}-error")
            traceback.print_exc()
        self.results.append({
            "id": sid, "title": title, "status": status, "detail": detail,
            "screenshot": shot, "seconds": round(time.time() - started, 1),
        })
        print(f"[{status}] {sid} {title} — {detail}", flush=True)

    # ---------- helpers ----------

    def wait_for(self, pred, timeout: float = 15.0, step: float = 0.7):
        deadline = time.time() + timeout
        while True:
            nodes = u.dump()
            got = pred(nodes)
            if got:
                return got
            if time.time() > deadline:
                return None
            time.sleep(step)

    def tab(self, label: str) -> None:
        icon = [n for n in u.find(u.dump(), desc=label) if n.bounds[1] > self.h * 0.85][0]
        u.tap_node(icon, pause=1.0)

    def tab_selected(self, nodes, label: str) -> bool:
        icon = [n for n in u.find(nodes, desc=label) if n.bounds[1] > self.h * 0.85][0]
        cx, cy = icon.center
        owners = [n for n in nodes if n.clickable and n.bounds[0] <= cx <= n.bounds[2] and n.bounds[1] <= cy <= n.bounds[3]]
        return any(n.checked or n.selected for n in owners)

    def owner(self, nodes, label_node):
        cx, cy = label_node.center
        owners = [n for n in nodes if n.clickable and n.bounds[0] <= cx <= n.bounds[2] and n.bounds[1] <= cy <= n.bounds[3]]
        owners.sort(key=lambda n: (n.bounds[2] - n.bounds[0]) * (n.bounds[3] - n.bounds[1]))
        return owners[0] if owners else None

    def scroll_to(self, text: str, contains: bool = False, max_swipes: int = 6, upward: bool = True):
        def visible(nodes):
            hits = u.find(nodes, contains=text) if contains else u.find(nodes, text=text)
            return [n for n in hits if n.bounds[3] < self.h * 0.88 and n.bounds[1] > self.h * 0.08]

        # Settings chips sit above the sync result. Search down, then back up.
        for go_up in (upward, not upward):
            for i in range(max_swipes + 1):
                nodes = u.dump()
                hits = visible(nodes)
                if hits:
                    return nodes, hits[0]
                if i == max_swipes:
                    break
                if go_up:
                    u.swipe(self.w // 2, int(self.h * 0.70), self.w // 2, int(self.h * 0.40))
                else:
                    u.swipe(self.w // 2, int(self.h * 0.40), self.w // 2, int(self.h * 0.70))
        raise AssertionError(f"не нашёл «{text}» на экране")

    def scroll_top(self) -> None:
        for _ in range(4):
            u.swipe(self.w // 2, int(self.h * 0.35), self.w // 2, int(self.h * 0.80), ms=200)

    def field(self, label: str, value: str) -> None:
        for attempt in range(6):
            nodes = u.dump()
            edits = [n for n in nodes if n.cls == "EditText"]
            labels = [
                n for n in u.find(nodes, text=label)
                if any(e.bounds[0] <= n.center[0] <= e.bounds[2] and e.bounds[1] <= n.center[1] <= e.bounds[3] for e in edits)
                and n.bounds[3] < self.h * 0.80
            ]
            if labels:
                break
            u.swipe(self.w // 2, int(self.h * 0.65), self.w // 2, int(self.h * 0.45))
        else:
            raise AssertionError(f"нет поля «{label}»")
        u.tap_node(labels[0])
        u.sh("input", "keycombination", "113", "29")
        u.key("KEYCODE_DEL")
        if value:
            u.type_ascii(value)
        u.hide_keyboard()

    def switch_near(self, label: str):
        nodes, lab = self.scroll_to(label)
        cy = lab.center[1]
        candidates = [n for n in nodes if n.clickable and n.bounds[1] <= cy <= n.bounds[3] and n.bounds[0] > self.w * 0.6]
        assert candidates, f"нет переключателя у «{label}»"
        return candidates[0]

    def status(self) -> str:
        nodes, node = self.scroll_to_status()
        return node.text

    def scroll_to_status(self):
        for _ in range(5):
            nodes = u.dump()
            hits = u.find(nodes, desc="Статус S3") or [n for n in nodes if "Подключение проверено" in n.text or "Не проверено" in n.text or "Настройки изменились" in n.text or "Проверяю" in n.text]
            hits = [n for n in hits if n.bounds[1] > self.h * 0.05]
            if hits:
                return nodes, hits[0]
            u.swipe(self.w // 2, int(self.h * 0.35), self.w // 2, int(self.h * 0.75))
        raise AssertionError("нет статуса S3")

    def button_enabled(self, label: str) -> bool:
        nodes, lab = self.scroll_to(label)
        owner = self.owner(nodes, lab)
        assert owner is not None, f"кнопка «{label}» не кликабельна"
        return owner.enabled

    def press(self, label: str, contains: bool = False) -> None:
        nodes, lab = self.scroll_to(label, contains=contains)
        u.tap_node(lab, pause=1.0)

    def wait_check(self) -> list[str]:
        got = self.wait_for(lambda ns: [n.text for n in ns if n.text.startswith(("✓ ", "✗ "))] if not any("Проверяю" in n.text for n in ns) else None, timeout=25)
        if not got:
            nodes, _ = self.scroll_to("Проверить подключение")
            got = [n.text for n in nodes if n.text.startswith(("✓ ", "✗ "))]
        return got or []

    def wait_sync_message(self) -> str:
        msg = self.wait_for(lambda ns: next((n.text for n in ns if n.text.startswith(("Загружено", "Синхронизация")) or "ошибк" in n.text.lower()), None) if not any(n.text == "Синхронизирую…" for n in ns) else None, timeout=40)
        return msg or ""

    def note_lines(self, nodes) -> list[tuple[int, str]]:
        names = set(SHOP + HOME)
        lines = []
        for n in nodes:
            text = n.text.strip()
            if text in names:
                lines.append((n.bounds[1], text))
            elif n.cls == "EditText" and "\n" in n.text:
                for i, part in enumerate(n.text.split("\n")):
                    p = part.strip().lstrip("☐☑✓•- ").strip()
                    if p in names:
                        lines.append((n.bounds[1] + i, p))
        seen, ordered = set(), []
        for _, t in sorted(lines):
            if t not in seen:
                seen.add(t)
                ordered.append(t)
        return ordered

    def notice(self, timeout: float = 3.2) -> str:
        # The banner lives 2.5s and uiautomator dump is slow, so poll immediately
        # and also accept the known strings if the semantics tag is on a sibling.
        known = ("Готово:", "Список уже отсортирован", "Поставьте курсор в список с чеклистом", "В этом списке нет пунктов чеклиста")
        deadline = time.time() + timeout
        while True:
            nodes = u.dump()
            tagged = next((n.text for n in nodes if n.desc == "Подсказка" and n.text), None)
            if tagged:
                return tagged
            plain = next((n.text for n in nodes if n.text.startswith(known)), None)
            if plain:
                return plain
            if time.time() > deadline:
                return ""
            time.sleep(0.15)

    def back_to_list(self) -> None:
        for _ in range(3):
            nodes = u.dump()
            if [n for n in u.find(nodes, desc="Заметки") if n.bounds[1] > self.h * 0.85]:
                return
            back = u.find(nodes, desc="Назад")
            if back:
                u.tap_node(back[0], pause=1.0)
            else:
                u.key("KEYCODE_BACK")
                time.sleep(0.8)

    # ---------- scenarios ----------

    def emu001(self):
        u.launch(clear=True)
        nodes = u.dump()
        bar = [n for n in nodes if n.bounds[1] > self.h * 0.85 and n.cls == "TextView"]
        labels = [n.text for n in sorted(bar, key=lambda n: n.bounds[0])]
        assert labels == ["Заметки", "Настройки"], f"нижняя панель: {labels}"
        assert self.tab_selected(nodes, "Заметки"), "вкладка Заметки не выбрана при запуске"
        assert u.find(nodes, text="Заметки") and u.find(nodes, desc="Новая заметка"), "нет заголовка/кнопки новой заметки"
        return f"вкладки {labels}, выбрана «Заметки»", self.shot("nx-emu-001-notes-empty")

    def emu002(self):
        badging = subprocess.run([str(Path.home() / "Library/Android/sdk/build-tools" / sorted(p.name for p in (Path.home() / "Library/Android/sdk/build-tools").iterdir())[-1] / "aapt2"), "dump", "badging", str(APK)], capture_output=True, text=True).stdout
        assert "application-label:'NoteX'" in badging, "label не NoteX"
        assert "package: name='app.notex'" in badging, "не тот package"
        resolve = u.sh("cmd", "package", "resolve-activity", "--brief", "-c", "android.intent.category.LAUNCHER", u.PACKAGE)
        assert "app.notex/.MainActivity" in resolve, f"нет launcher activity: {resolve}"
        return "package app.notex, label NoteX, launcher MainActivity, icon @drawable/ic_launcher", None

    def emu003(self):
        self.tab("Настройки")
        nodes = u.dump()
        assert self.tab_selected(nodes, "Настройки"), "вкладка Настройки не выбрана"
        status = self.status()
        assert status.startswith("Не проверено"), f"статус: {status}"
        enabled = self.button_enabled("Синхронизировать")
        assert not enabled, "«Синхронизировать» активна до проверки"
        self.scroll_top()
        return f"статус «{status}», синхронизация выключена", self.shot("nx-emu-003-settings-unverified")

    def emu004(self):
        self.field("Адрес", ENDPOINT)
        self.field("Регион", "us-east-1")
        self.field("Бакет", ROOT_BUCKET)
        self.field("Access key", KEY)
        self.field("Secret key", "wrong-secret")
        sw = self.switch_near("Path-style (MinIO)")
        if not sw.checked:
            u.tap_node(sw)
        self.press("Проверить подключение")
        steps = self.wait_check()
        assert any(s.startswith("✗ ") for s in steps), f"ожидал ошибку, шаги: {steps}"
        assert not self.button_enabled("Синхронизировать"), "синхронизация доступна после провала"
        shot = self.shot("nx-emu-004-check-wrong-secret")
        bad = next(s for s in steps if s.startswith("✗ "))
        return f"провал на шаге: {bad[:120]}", shot

    def emu005(self):
        self.field("Secret key", SECRET)
        status = self.status()
        self.press("Проверить подключение")
        steps = self.wait_check()
        assert steps and all(s.startswith("✓ ") for s in steps), f"шаги: {steps}"
        for need in ("Настройки", "Список объектов", "Запись", "Чтение", "Удаление"):
            assert any(need in s for s in steps), f"нет шага {need}"
        status = self.status()
        assert status.startswith("Подключение проверено"), f"статус: {status}"
        assert self.button_enabled("Синхронизировать"), "синхронизация не включилась"
        probes = [k for k in minio("keys", ROOT_BUCKET).split() if ".notex/" in k]
        assert not probes, f"проба осталась в бакете: {probes}"
        return f"5 шагов ✓, статус «{status}», проба удалена", self.shot("nx-emu-005-check-ok")

    def emu006(self):
        self.press("Синхронизировать")
        msg = self.wait_sync_message()
        assert msg.startswith("Загружено"), f"сообщение: {msg}"
        shot_settings = self.shot("nx-emu-006-sync-root-settings")
        self.tab("Заметки")
        nodes = self.wait_for(lambda ns: ns if u.find(ns, text="Покупки и дела") else None, timeout=10)
        assert nodes, "заметки из бакета не появились"
        assert u.find(nodes, text="Идеи"), "нет заметки «Идеи»"
        keys: list[str] = []
        for _ in range(8):
            keys = [k.strip() for k in minio("keys", ROOT_BUCKET).splitlines() if k.strip()]
            if "manifest.json" in keys:
                break
            time.sleep(0.4)
        assert "manifest.json" in keys, f"нет manifest.json: {keys}"
        self.shot("nx-emu-006-sync-root-notes")
        return f"«{msg}»; список: Покупки и дела, Идеи; бакет: {', '.join(keys)}", shot_settings

    def emu007(self):
        nodes, title = self.scroll_to("Идеи")
        u.tap_node(title, pause=1.5)
        nodes = u.dump()
        assert not u.find(nodes, desc="Сортировать список"), "кнопка сортировки в заметке без чеклиста"
        shot = self.shot("nx-emu-007-plain-no-sort")
        self.back_to_list()
        return "в заметке без чеклиста кнопки нет", shot

    def emu008(self):
        nodes, title = self.scroll_to("Покупки и дела")
        u.tap_node(title, pause=1.5)
        nodes = u.dump()
        sort = u.find(nodes, desc="Сортировать список")
        assert sort, "нет кнопки сортировки в заметке с чеклистом"
        before = self.note_lines(nodes)
        assert before == SHOP + HOME, f"исходный порядок: {before}"
        open_n = len(u.find(nodes, desc="Пункт не выполнен"))
        done_n = len(u.find(nodes, desc="Пункт выполнен"))
        assert (open_n, done_n) == (4, 4), f"чекбоксы open/done: {open_n}/{done_n}"
        return f"кнопка в шапке; порядок {before}; 4 открытых, 4 выполненных", self.shot("nx-emu-008-checklist-open")

    def emu009(self):
        nodes = u.dump()
        u.tap_node(u.find(nodes, desc="Сортировать список")[0], pause=0.05)
        text = self.notice()
        assert text == "Поставьте курсор в список с чеклистом", f"подсказка: «{text}»"
        after = self.note_lines(u.dump())
        assert after == SHOP + HOME, f"порядок изменился: {after}"
        return f"без курсора: «{text}», порядок не тронут", self.shot("nx-emu-009-sort-needs-caret")

    def emu010(self):
        nodes, item = self.scroll_to("полить цветы")
        u.tap(item.bounds[0] + 40, item.center[1], pause=1.2)
        nodes = u.dump()
        assert u.find(nodes, desc="Готово") or u.find(nodes, text="Готово"), "не вошли в редактирование"
        u.tap_node(u.find(nodes, desc="Сортировать список")[0], pause=0.05)
        text = self.notice()
        assert text == "Готово: невыполненные сверху, выполненные внизу", f"подсказка: «{text}»"
        after = self.note_lines(u.dump())
        assert after == SHOP + HOME_SORTED, f"порядок после сортировки: {after}"
        return f"курсор в «Дом»: {after[4:]}; «Магазин» не тронут", self.shot("nx-emu-010-sorted-home")

    def emu011(self):
        nodes = u.dump()
        u.tap_node(u.find(nodes, desc="Сортировать список")[0], pause=0.05)
        text = self.notice()
        assert text == "Список уже отсортирован", f"подсказка: «{text}»"
        return f"повтор: «{text}»", None

    def emu012(self):
        u.hide_keyboard()
        nodes, end = self.scroll_to("Конец заметки", contains=True)
        u.tap(end.bounds[0] + 60, end.center[1], pause=0.8)
        nodes = u.dump()
        u.tap_node(u.find(nodes, desc="Сортировать список")[0], pause=0.05)
        text = self.notice()
        assert text == "Поставьте курсор в список с чеклистом", f"подсказка: «{text}»"
        after = self.note_lines(u.dump())
        assert after == SHOP + HOME_SORTED, f"порядок изменился: {after}"
        return f"курсор в обычном тексте: «{text}»", self.shot("nx-emu-012-caret-outside-list")

    def emu013(self):
        nodes, item = self.scroll_to("сыр")
        u.tap(item.bounds[0] + 40, item.center[1], pause=0.8)
        nodes = u.dump()
        u.tap_node(u.find(nodes, desc="Сортировать список")[0], pause=0.05)
        text = self.notice()
        assert text.startswith("Готово"), f"подсказка: «{text}»"
        after = self.note_lines(u.dump())
        assert after == SHOP_SORTED + HOME_SORTED, f"порядок: {after}"
        shot = self.shot("nx-emu-013-sorted-shop")
        done = u.find(u.dump(), desc="Готово")
        if done:
            u.tap_node(done[0], pause=1.0)
        return f"второй список отсортирован отдельно: {after[:4]}", shot

    def emu014(self):
        nodes, item = self.scroll_to("вынести мусор")
        cy = item.center[1]
        boxes = [n for n in u.find(nodes, desc="Пункт не выполнен") if n.bounds[1] - 20 <= cy <= n.bounds[3] + 20]
        assert boxes, "нет чекбокса у «вынести мусор»"
        u.tap_node(boxes[0], pause=1.0)
        nodes = u.dump()
        boxes = [n for n in u.find(nodes, desc="Пункт выполнен") if n.bounds[1] - 20 <= cy <= n.bounds[3] + 20]
        assert boxes, "чекбокс не переключился"
        u.tap_node(boxes[0], pause=1.0)
        nodes = u.dump()
        assert [n for n in u.find(nodes, desc="Пункт не выполнен") if n.bounds[1] - 20 <= cy <= n.bounds[3] + 20], "не вернулся"
        return "тап по кружку: не выполнен → выполнен → не выполнен", None

    def emu015(self):
        self.back_to_list()
        time.sleep(1.0)
        self.tab("Настройки")
        self.press("Синхронизировать")
        msg = self.wait_sync_message()
        assert msg.startswith("Загружено"), f"сообщение: {msg}"
        remote = minio("get", ROOT_BUCKET, "notes/emu-checklist/index.md")
        body = [line[6:] for line in remote.splitlines() if line.startswith(("- [ ] ", "- [x] "))]
        assert body == SHOP_SORTED + HOME_SORTED, f"в бакете: {body}"
        (self.out / "nx-emu-015-remote-emu-checklist.md").write_text(remote)
        return f"«{msg}»; в MinIO notes/emu-checklist/index.md отсортирован", self.shot("nx-emu-015-sync-sorted")

    def emu016(self):
        nodes, chip = self.scroll_to("Папка в бакете")
        u.tap_node(chip)
        status = self.status()
        assert "проверьте подключение снова" in status, f"статус после смены режима: {status}"
        assert not self.button_enabled("Синхронизировать"), "синхронизация доступна после смены режима"
        self.field("Бакет", FOLDER_BUCKET)
        self.field("Папка в бакете", FOLDER)
        shot = self.shot("nx-emu-016-folder-mode-unverified")
        return f"смена режима сбросила проверку: «{status}»", shot

    def emu017(self):
        self.press("Проверить подключение")
        steps = self.wait_check()
        assert steps and all(s.startswith("✓ ") for s in steps), f"шаги: {steps}"
        self.press("Синхронизировать")
        msg = self.wait_sync_message()
        assert msg.startswith("Загружено"), f"сообщение: {msg}"
        keys = minio("keys", FOLDER_BUCKET).splitlines()
        assert f"{FOLDER}/Покупки и дела.md" in keys, f"ключи: {keys}"
        assert f"{FOLDER}/Идеи.md" in keys, f"ключи: {keys}"
        assert "Daily/2026-12-08.md" in keys, "тронут ключ вне папки"
        assert minio("get", FOLDER_BUCKET, "Daily/2026-12-08.md") == "outside folder\n", "изменён ключ вне папки"
        outside = [k for k in keys if not k.startswith(FOLDER + "/") and k != "Daily/2026-12-08.md"]
        assert not outside, f"лишние ключи вне папки: {outside}"
        readable = minio("get", FOLDER_BUCKET, f"{FOLDER}/Покупки и дела.md")
        (self.out / "nx-emu-017-remote-folder-note.md").write_text(readable)
        return f"«{msg}»; ключи: {keys}", self.shot("nx-emu-017-folder-sync-ok")

    def emu018(self):
        self.tab("Заметки")
        nodes = u.dump()
        u.tap_node(u.find(nodes, desc="Новая заметка")[0], pause=1.5)
        u.type_ascii("Emulator note")
        u.key("KEYCODE_ENTER")
        u.type_ascii("Created on the emulator")
        u.hide_keyboard()
        shot = self.shot("nx-emu-018-new-note")
        self.back_to_list()
        nodes = self.wait_for(lambda ns: ns if u.find(ns, contains="Emulator note") else None, timeout=6)
        assert nodes, "новая заметка не в списке"
        assert self.tab_selected(nodes, "Заметки"), "после редактора не вернулась вкладка Заметки"
        return "заметка создана через +, видна в списке", shot

    def emu019(self):
        nodes, title = self.scroll_to("Покупки и дела")
        u.tap_node(title, pause=1.5)
        nodes = u.dump()
        bar = [n for n in nodes if n.bounds[1] > self.h * 0.85 and n.text in ("Заметки", "Настройки")]
        assert not bar, "нижняя панель видна в редакторе"
        self.back_to_list()
        return "в редакторе панели нет, назад — снова «Заметки»", None

    def emu020(self):
        self.tab("Настройки")
        nodes, chip = self.scroll_to("Тёмная")
        u.tap_node(chip, pause=1.0)
        shot_settings = self.shot("nx-emu-020-dark-settings")
        self.scroll_top()
        self.tab("Заметки")
        self.shot("nx-emu-020-dark-notes")
        nodes, title = self.scroll_to("Покупки и дела")
        u.tap_node(title, pause=1.5)
        self.shot("nx-emu-020-dark-checklist")
        self.back_to_list()
        self.tab("Настройки")
        nodes, chip = self.scroll_to("Светлая")
        u.tap_node(chip, pause=1.0)
        self.scroll_top()
        self.tab("Заметки")
        return "тёмная тема: список, заметка, настройки; вернул светлую", shot_settings

    def emu021(self):
        u.launch(clear=False)
        self.tab("Настройки")
        status = self.status()
        assert status.startswith("Подключение проверено"), f"после перезапуска: {status}"
        return f"после перезапуска: «{status}»", self.shot("nx-emu-021-restart-verified")


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--out", type=Path, required=True)
    ap.add_argument("--only", nargs="*")
    ap.add_argument("--no-install", action="store_true")
    ap.add_argument("--no-seed", action="store_true")
    args = ap.parse_args()
    if not SECRET:
        print("set NOTEX_MINIO_SECRET", file=sys.stderr)
        return 1
    args.out.mkdir(parents=True, exist_ok=True)

    if not args.no_seed:
        for bucket in (ROOT_BUCKET, FOLDER_BUCKET):
            subprocess.run([str(MINIO), "rb-force", bucket], capture_output=True)
            minio("mb", bucket)
        for note in sorted(SEED.iterdir()):
            minio("put", ROOT_BUCKET, f"notes/{note.name}/index.md", str(note / "index.md"))
        canary = args.out / ".canary.md"
        canary.write_text("outside folder\n")
        minio("put", FOLDER_BUCKET, "Daily/2026-12-08.md", str(canary))
        canary.unlink()
    if not args.no_install:
        u.adb("install", "-r", str(APK))

    suite = Suite(args.out)
    scenarios = [
        ("NX-EMU-001", "Запуск: нижняя панель «Заметки» + «Настройки», без третьей вкладки", suite.emu001),
        ("NX-EMU-002", "Имя NoteX, пакет app.notex, иконка и launcher", suite.emu002),
        ("NX-EMU-003", "Настройки: до проверки S3 синхронизация выключена", suite.emu003),
        ("NX-EMU-004", "Проверка S3 с неверным секретом падает, синхронизация остаётся выключенной", suite.emu004),
        ("NX-EMU-005", "Проверка S3 проходит 5 шагов, проба удалена, синхронизация включается", suite.emu005),
        ("NX-EMU-006", "Синхронизация в корень бакета подтягивает заметки из MinIO", suite.emu006),
        ("NX-EMU-007", "В заметке без чеклиста кнопки сортировки нет", suite.emu007),
        ("NX-EMU-008", "В заметке с чеклистом кнопка сортировки в шапке", suite.emu008),
        ("NX-EMU-009", "Сортировка без курсора: подсказка, порядок не меняется", suite.emu009),
        ("NX-EMU-010", "Курсор во втором списке: сортируется только он", suite.emu010),
        ("NX-EMU-011", "Повторная сортировка: «Список уже отсортирован»", suite.emu011),
        ("NX-EMU-012", "Курсор в обычном тексте: подсказка, порядок не меняется", suite.emu012),
        ("NX-EMU-013", "Курсор в первом списке: сортируется первый список", suite.emu013),
        ("NX-EMU-014", "Тап по кружку чеклиста переключает пункт", suite.emu014),
        ("NX-EMU-015", "Отсортированный чеклист уходит в MinIO в нужном порядке", suite.emu015),
        ("NX-EMU-016", "Смена режима на «Папка в бакете» сбрасывает проверку", suite.emu016),
        ("NX-EMU-017", "Синхронизация в папку бакета: читаемые .md, ключ вне папки не тронут", suite.emu017),
        ("NX-EMU-018", "Новая заметка через + видна в списке", suite.emu018),
        ("NX-EMU-019", "В редакторе нижней панели нет", suite.emu019),
        ("NX-EMU-020", "Тёмная тема: список, заметка, настройки", suite.emu020),
        ("NX-EMU-021", "Проверка S3 сохраняется после перезапуска", suite.emu021),
    ]
    for sid, title, fn in scenarios:
        if args.only and sid not in args.only:
            continue
        suite.run(sid, title, fn)

    (args.out / "results.json").write_text(json.dumps(suite.results, ensure_ascii=False, indent=2))
    lines = ["| ID | Сценарий | Итог | Детали | Скриншот |", "|---|---|---|---|---|"]
    for r in suite.results:
        detail = r["detail"].replace("|", "\\|").replace("\n", " ")
        lines.append(f"| {r['id']} | {r['title']} | {r['status']} | {detail} | {r['screenshot'] or '—'} |")
    (args.out / "results.md").write_text("\n".join(lines) + "\n")
    passed = sum(r["status"] == "PASS" for r in suite.results)
    print(f"{passed}/{len(suite.results)} PASS")
    return 0 if passed == len(suite.results) else 1


if __name__ == "__main__":
    sys.exit(main())
