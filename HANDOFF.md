# NoteX — HANDOFF

NoteX is the "Заметки" section of MindSpace (`/Users/oleglaktyushin/Archive/AI/dev/android-llm-app-mindspace`), moved into its own Android app. It keeps the MindSpace styling and icon and has two tabs, «Заметки» and «Настройки» (Calendar 2.0 bottom bar geometry).

- Package `app.notex`, launcher `app.notex/.MainActivity`, label NoteX, version 1.0.1 (release tip cursor/notex-start-note-101-f622).
- Path: `/Users/oleglaktyushin/Archive/AI/dev/notex-android`, a symlink to `/Users/oleglaktyushin/Archive/AI/02-Разработка/notex-android`.
- Git: remote exists; do not push unless asked.
- Store docs: `docs/notex/` in the Cursor project store, which holds the test registry, the Apple Notes gap analysis and the reports.

## Build and test

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew --no-daemon assembleDebug assembleDebugAndroidTest
export NOTEX_MINIO_SECRET="$(security find-generic-password -s notex-minio-test -a notex -w)"
./gradlew --no-daemon testDebugUnitTest      # 343 tests; live MinIO tests skip without the secret or MinIO
```

APK: `app/build/outputs/apk/debug/app-debug.apk`. Install it only on an emulator with `adb -s emulator-XXXX install -r …`. Never install on the attached OnePlus.

The Mac emulator is shared between agents. Before any AVD or adb use, take `/tmp/cursor-mac-emulator.lock` (noclobber, agent id + ISO time), and release it afterwards.

## Layout

| Path | What |
|---|---|
| `notes/` | `NoteMarkup` (document model, markdown), `NoteListGrouping`, `NoteSync`, `NoteChecklistSort` (new) |
| `vault/` | `Vault`: `filesDir/notes/{id}/index.md` is the source of truth; `VaultMarkdown` |
| `data/NoteStore.kt` | Room index (`notex.db`, table `notes`) |
| `sync/` | Own SigV4 S3 client, ARCHIVE and VAULT_FOLDER sync (copied from MindSpace), `S3Check` (new) |
| `ui/NoteXApp.kt` | Tabs, bottom bar, notes list (search, trash, pull-to-refresh, swipe) |
| `ui/NoteEditor.kt`, `ui/NoteChrome.kt` | Editor (copied 1:1 without the assistant, quotes and memories), sort button |
| `ui/SettingsScreen.kt` | S3 (check is mandatory), theme, text size |
| `NoteViewModel.kt` | State and sync gate |

## Decisions

- **Mandatory S3 check.**
  - «Проверить подключение» runs five steps: settings → list objects → put → get (byte compare) → delete + head.
  - The probe is `<prefix>/.notex/probe-<token>.txt`.
  - On success, a sha256 fingerprint of the config is stored. Sync, pull-to-refresh and auto-sync run only while the fingerprint matches, so changing any field resets it.
- **Two S3 modes.**
  - «Бакет» (ARCHIVE): `notes/{id}/index.md` plus `manifest.json`, at the bucket root or under an optional prefix.
  - «Папка в бакете» (VAULT_FOLDER): Remotely Save style, readable `Title.md` files inside the folder, with three-way deletes fenced to the prefix.
  - The hidden settings directory is `.notex/`, renamed from `.mindspace/`.
- **Checklist sort button** («Сортировать список» in the top bar). It is shown only when the note has a checklist line.
  - It works on the list under the caret only. A list is a run of adjacent bullet, number or check lines.
  - Open items go first and done items last, with a stable order inside each group; children move with their parent.
  - The result goes through undo history.
  - If the caret is outside a list, or the list has no checks, a notice is shown instead.
  - Line fields take the reordered text through `rebuildEpoch`, which bypasses the IME-composition rescue that keys on `styleEpoch`.
- `manifest.json` has no timestamp, so a repeat sync uploads nothing.
- The MinIO test secret lives in the macOS Keychain (service `notex-minio-test`, account `notex`), never in the repo.

## Local S3 (real MinIO in Docker)

```bash
tools/minio/notex-minio.sh up        # notex-minio, cgr.dev/chainguard/minio, API 127.0.0.1:19100, console 19101
tools/minio/notex-minio.sh ls BUCKET [PREFIX]
tools/minio/notex-minio.sh get BUCKET KEY
```

From the emulator use `http://10.0.2.2:19100`, region `us-east-1`, path-style on, access key `notex`. Cleartext HTTP is allowed only for 10.0.2.2, localhost and 127.0.0.1. `minio-minio-1` on port 19000 is MindSpace's fake S3; do not touch it.

## Emulator suite

`tools/emulator/run_notex_suite.py --out DIR` uses adb + uiautomator. Espresso crashes on API 37, so the suite does not use it. It seeds `notex-emu` and `notex-emu-vault` from `tools/emulator/seed/` and runs NX-EMU-001…021. `tools/emulator/notex_ui.py` prints the live UI tree.

## Known gaps

- After the sort fix, NX-EMU-010…021 still have to pass on the emulator. A separate tester owns that work.
- The Compose instrumented test (`NoteListImeInstrumentedTest`) cannot run on the API 37 AVDs.
- Product gaps compared with Apple Notes are listed in `docs/notex/apple-notes-gap-analysis.md` in the store. They include auto-sort on check, «Снять все отметки», drag reorder, folders, lock, 30-day trash purge and sorting the note list.
- The share-intent target ("Поделиться в NoteX") was not carried over.
- MindSpace still has its own notes section. Removing it from MindSpace is out of scope.
