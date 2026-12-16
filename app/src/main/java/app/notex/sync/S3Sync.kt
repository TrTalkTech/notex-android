package app.notex.sync

import app.notex.data.NoteEntity
import app.notex.data.NoteKinds
import app.notex.notes.TaskMeta
import app.notex.vault.Vault
import app.notex.vault.VaultMarkdown
import java.io.File
import java.util.UUID

class S3Sync(
    private val store: ObjectStore,
    private val filesDir: File,
    private val nowMillis: () -> Long = { System.currentTimeMillis() },
) {
    private val vault = Vault(filesDir)
    private val index = SyncIndex(File(filesDir, "sync/s3-index.tsv"))
    private var boundPrefix: String = ""

    fun ping(config: S3Config): Int = store.list(config.normalizedPrefix()).count { !S3Paths.skipHidden(it.key) }

    fun sync(config: S3Config, payload: S3PushPayload): SyncReport {
        require(config.ready()) { "Заполните адрес, бакет и ключи S3" }
        payload.notes.forEach { note ->
            val disk = vault.readNote(note.id)
            if (disk != null && disk.updatedAt > note.updatedAt) return@forEach
            if (disk != null && disk.body.isNotBlank() && note.body.isBlank()) return@forEach
            vault.writeNote(note)
        }
        index.load()
        boundPrefix = config.normalizedPrefix()
        val report = when (config.mode) {
            S3Mode.ARCHIVE -> syncArchive(config, payload)
            S3Mode.VAULT_FOLDER -> syncVaultFolder(config, payload)
        }
        index.save()
        val notes = vault.readAllNotes()
        return report.copy(
            notes = notes,
            message = "Загружено ${report.uploaded}, скачано ${report.downloaded}, без изменений ${report.skipped}" +
                (if (report.conflicts > 0) ", конфликтов ${report.conflicts}" else "") +
                (if (report.deleted > 0) ", удалено ${report.deleted}" else ""),
        )
    }

    private fun syncArchive(config: S3Config, payload: S3PushPayload): SyncReport {
        val prefix = config.normalizedPrefix()
        val locals = localArchiveFiles()
        val extras = payload.extras.toMutableMap()
        val remote = listed(prefix)
        val remoteArchive = remote.values.any { S3Paths.inPrefix(it.key, prefix) && !S3Paths.skipHidden(it.key) }
        if (locals.isNotEmpty() || extras.isNotEmpty() || remoteArchive) {
            extras.putIfAbsent(
                "manifest.json",
                """{"format":1,"app":"notex","mode":"archive"}""".toByteArray(),
            )
        }
        extras.forEach { (name, bytes) ->
            val relative = if (name.startsWith("data/")) name else "data/$name".takeIf { name != "manifest.json" } ?: name
            if (skipMemoryArchive(relative)) return@forEach
            val file = File(filesDir, "sync/outgoing/$relative")
            file.parentFile?.mkdirs()
            file.writeBytes(bytes)
            locals[relative] = LocalFile(file, relative, S3Signer.sha256Hex(bytes), nowMillis() / 1000)
        }
        var uploaded = 0
        var downloaded = 0
        var skipped = 0
        var conflicts = 0
        val seen = mutableSetOf<String>()
        locals.forEach { (relative, local) ->
            val key = S3Paths.join(prefix, relative)
            seen += key
            when (transfer(key, local, remote[key], conflict = true)) {
                Action.UPLOAD, Action.CONFLICT_UPLOAD -> uploaded += 1
                Action.DOWNLOAD -> downloaded += 1
                Action.SKIP -> skipped += 1
                Action.CONFLICT -> {
                    conflicts += 1
                    uploaded += 1
                }
            }
        }
        remote.values.filter { it.key !in seen && S3Paths.inPrefix(it.key, prefix) && !S3Paths.skipHidden(it.key) }.forEach { obj ->
            val relative = S3Paths.relativeToPrefix(obj.key, prefix) ?: return@forEach
            if (skipMemoryArchive(relative)) return@forEach
            downloadTo(File(filesDir, archiveLocalPath(relative)), obj)
            downloaded += 1
        }
        return SyncReport(
            uploaded = uploaded,
            downloaded = downloaded,
            skipped = skipped,
            conflicts = conflicts,
            extras = pullExtras(prefix, remote),
        )
    }

    private fun syncVaultFolder(config: S3Config, payload: S3PushPayload): SyncReport {
        val notes = payload.notes
        val prefix = config.normalizedPrefix()
        require(prefix.isNotEmpty()) { "Для папки Obsidian укажите путь, например 00 - Mobile" }
        val remote = listed(prefix).toMutableMap()
        var uploaded = 0
        var downloaded = 0
        var skipped = 0
        var conflicts = 0
        var deleted = 0
        val handledKeys = mutableSetOf<String>()
        val handledNotes = mutableSetOf<String>()
        val dropDeletions = config.syncDeletions
        uploaded += ensureAreaMarkers(prefix)

        fun findNote(id: String): NoteEntity? {
            val fromPayload = notes.firstOrNull { it.id == id }
            val disk = vault.readNote(id)
            return when {
                disk != null && fromPayload != null && disk.updatedAt > fromPayload.updatedAt -> disk
                fromPayload != null -> fromPayload
                else -> disk
            }
        }

        notes.filter { !it.trashed }.forEach { note ->
            if (relocateIfTitleChanged(note, prefix, remote, handledKeys)) {
                uploaded += 1
                handledNotes += note.id
            }
        }
        val mdFiles = remote.values.filter {
            S3Paths.inPrefix(it.key, prefix) &&
                S3Paths.isMarkdown(it.key) &&
                !S3Paths.skipHidden(it.key)
        }

        mdFiles.forEach { obj ->
            if (obj.key in handledKeys) return@forEach
            val mapped = index.ofKey(obj.key)
            if (S3Paths.isConflictCopy(obj.key) && (mapped == null || mapped.noteId.isBlank())) {
                handledKeys += obj.key
                return@forEach
            }
            val relative = S3Paths.relativeToPrefix(obj.key, prefix).orEmpty()
            val route = S3Paths.route(relative)
            if (route == S3Paths.VaultRoute.SKIP) {
                handledKeys += obj.key
                return@forEach
            }
            if (route == S3Paths.VaultRoute.TRASH && dropDeletions) {
                val ownerId = mapped?.noteId?.takeIf { it.isNotBlank() }
                    ?: store.get(obj.key)?.bytes?.let { VaultMarkdown.parse(it.toString(Charsets.UTF_8)).meta["id"] }
                val owner = ownerId?.takeIf { it.isNotBlank() }?.let { findNote(it) }
                if (owner != null && !owner.trashed) {
                    if (restoreFromTrash(owner, obj.key, prefix, remote)) {
                        uploaded += 1
                        deleted += 1
                    }
                    handledKeys += obj.key
                    handledNotes += owner.id
                    return@forEach
                }
            }
            if (route == S3Paths.VaultRoute.TRASH && dropDeletions && payload.purgeTrash) {
                handledKeys += obj.key
                return@forEach
            }
            if (route == S3Paths.VaultRoute.TRASH && dropDeletions && mapped?.noteId.orEmpty() in payload.purgeNoteIds) {
                handledKeys += obj.key
                return@forEach
            }
            if (dropDeletions && mapped != null && mapped.tombstone && etagEq(mapped.etag, obj.etag)) {
                deleted += deleteNoteObjects(obj.key, prefix, remote, mapped.noteId)
                handledKeys += obj.key
                return@forEach
            }
            if (mapped != null && mapped.tombstone) {
                val live = mapped.noteId.takeIf { it.isNotBlank() }?.let { index.ofNote(it) }
                if (live != null && !live.tombstone && live.key != obj.key) {
                    val fetched = store.get(obj.key)?.bytes
                    val liveFile = vault.noteFile(live.noteId)
                    val leftover = fetched != null && (
                        remoteContentUnchanged(mapped, fetched) ||
                            (liveFile.isFile && contentFingerprint(fetched) == contentFingerprint(liveFile.readBytes()))
                    )
                    if (leftover) {
                        if (dropDeletions) {
                            deleted += deleteNoteObjects(obj.key, prefix, remote, mapped.noteId)
                        }
                        handledKeys += obj.key
                        return@forEach
                    }
                    if (dropDeletions && isUnderTrash(live.key, prefix)) {
                        deleted += discardTrashKey(live.key, prefix, remote)
                    }
                    if (importMarkdown(obj, prefix, remote, dropDeletions)) {
                        downloaded += 1
                    }
                    handledKeys += obj.key
                    return@forEach
                }
            }
            val localNote = mapped?.noteId?.takeIf { it.isNotBlank() }?.let { findNote(it) }
            val missingOrTrashed = localNote == null || localNote.trashed
            if (dropDeletions && mapped != null && !mapped.tombstone && missingOrTrashed && !isUnderTrash(obj.key, prefix)) {
                when (moveLiveToTrash(obj.key, prefix, remote, localNote, obj)) {
                    MoveResult.MOVED -> {
                        deleted += 1
                        localNote?.id?.let { handledNotes += it }
                    }
                    MoveResult.KEPT_LIVE -> {
                        if (importMarkdown(obj, prefix, remote, dropDeletions)) downloaded += 1
                        index.ofKey(obj.key)?.noteId?.let { handledNotes += it }
                    }
                    MoveResult.FAILED -> Unit
                }
                handledKeys += obj.key
                return@forEach
            }
            val hideLocal = dropDeletions && localNote?.trashed == true && !isUnderTrash(obj.key, prefix)
            val localFile = localNote?.takeUnless { hideLocal }?.let { vault.noteFile(it.id) }?.takeIf { it.isFile }
            val local = localFile?.let { toLocal(it, obj.key) }
            if (local == null) {
                if (importMarkdown(obj, prefix, remote, dropDeletions)) {
                    downloaded += 1
                }
                handledKeys += obj.key
                return@forEach
            }
            val alive = localNote ?: return@forEach
            handledNotes += alive.id
            handledKeys += obj.key
            when (val action = transfer(obj.key, local, obj, conflict = true, afterDownload = { bytes, meta ->
                absorbMarkdown(alive.id, bytes, meta, prefix, remote)
            })) {
                Action.UPLOAD, Action.CONFLICT_UPLOAD -> {
                    uploaded += 1
                    pushNoteMedia(alive, obj.key, prefix, remote)
                }
                Action.DOWNLOAD -> downloaded += 1
                Action.SKIP -> {
                    skipped += 1
                    pullNoteMedia(alive.id, obj.key, prefix, remote)
                }
                Action.CONFLICT -> {
                    conflicts += 1
                    uploaded += 1
                    pushNoteMedia(alive, obj.key, prefix, remote)
                }
            }
        }

        notes.filter { it.id !in handledNotes }.forEach { note ->
            val existing = index.ofNote(note.id)
            if (note.trashed) {
                if (dropDeletions && existing != null && !existing.tombstone) {
                    if (isUnderTrash(existing.key, prefix)) {
                        handledKeys += existing.key
                        handledNotes += note.id
                        return@forEach
                    }
                    val remoteObj = remote[existing.key]
                    if (remoteObj == null) {
                        index.tombstone(existing.key, note.id, nowMillis())
                        handledKeys += existing.key
                        handledNotes += note.id
                        deleted += 1
                        return@forEach
                    }
                    when (moveLiveToTrash(existing.key, prefix, remote, note, remoteObj)) {
                        MoveResult.MOVED -> deleted += 1
                        MoveResult.KEPT_LIVE -> {
                            val bytes = store.get(existing.key)?.bytes
                            if (bytes != null) {
                                absorbMarkdown(note.id, bytes, remoteObj, prefix, remote)
                                downloaded += 1
                            }
                        }
                        MoveResult.FAILED -> Unit
                    }
                    handledKeys += existing.key
                    handledNotes += note.id
                }
                return@forEach
            }
            val key = markdownKeyFor(note, prefix, remote.keys + handledKeys, existing)
            val local = toLocal(vault.noteFile(note.id), key) ?: return@forEach
            val remoteObj = remote[key]
            if (dropDeletions && remoteObj == null && existing != null && !existing.tombstone && local.sha256 == existing.sha256) {
                trashLocal(note)
                attachmentKeys(existing.key, prefix, remote).forEach { index.tombstone(it, "", nowMillis()) }
                index.tombstone(existing.key, note.id, nowMillis())
                deleted += 1
                handledKeys += existing.key
                handledNotes += note.id
                return@forEach
            }
            handledNotes += note.id
            handledKeys += key
            when (transfer(key, local, remoteObj, conflict = true, noteId = note.id, afterDownload = { bytes, meta ->
                absorbMarkdown(note.id, bytes, meta, prefix, remote)
            })) {
                Action.UPLOAD, Action.CONFLICT_UPLOAD -> {
                    uploaded += 1
                    pushNoteMedia(note, key, prefix, remote)
                }
                Action.DOWNLOAD -> downloaded += 1
                Action.SKIP -> skipped += 1
                Action.CONFLICT -> {
                    conflicts += 1
                    uploaded += 1
                    pushNoteMedia(note, key, prefix, remote)
                }
            }
        }

        if (dropDeletions) {
            index.entries().filter { !it.tombstone && S3Paths.isMarkdown(it.key) && it.key !in handledKeys }.forEach { entry ->
                if (remote.containsKey(entry.key)) return@forEach
                val note = entry.noteId.takeIf { it.isNotBlank() }?.let { findNote(it) }
                if (note == null || note.trashed) {
                    index.tombstone(entry.key, entry.noteId, nowMillis())
                    return@forEach
                }
                val local = toLocal(vault.noteFile(note.id), entry.key) ?: return@forEach
                if (local.sha256 == entry.sha256) {
                    trashLocal(note)
                    index.tombstone(entry.key, note.id, nowMillis())
                    deleted += 1
                }
            }
        }

        if (dropDeletions && payload.purgeTrash) {
            deleted += wipeTrash(prefix, remote)
            vault.readAllNotes().filter { it.trashed }.forEach { vault.deleteNote(it.id) }
            payload.purgeNoteIds.forEach { vault.deleteNote(it) }
        } else if (dropDeletions && payload.purgeNoteIds.isNotEmpty()) {
            payload.purgeNoteIds.forEach { id ->
                deleted += deleteTrashForNote(id, prefix, remote)
                vault.deleteNote(id)
            }
        }
        val extras = mutableMapOf<String, ByteArray>()
        when (val settings = syncSettings(prefix, payload.settings, remote, extras)) {
            Action.UPLOAD, Action.CONFLICT_UPLOAD -> uploaded += 1
            Action.DOWNLOAD -> downloaded += 1
            Action.SKIP -> skipped += 1
            Action.CONFLICT -> {
                conflicts += 1
                uploaded += 1
                downloaded += 1
            }
        }
        return SyncReport(
            uploaded = uploaded,
            downloaded = downloaded,
            skipped = skipped,
            conflicts = conflicts,
            deleted = deleted,
            extras = extras,
            purgeApplied = purgeSettled(prefix, payload, dropDeletions),
        )
    }

    private enum class Action { UPLOAD, DOWNLOAD, SKIP, CONFLICT, CONFLICT_UPLOAD }

    private enum class MoveResult { MOVED, KEPT_LIVE, FAILED }

    private fun transfer(
        key: String,
        local: LocalFile,
        remote: RemoteObject?,
        conflict: Boolean,
        noteId: String = "",
        afterDownload: ((ByteArray, RemoteObject) -> Unit)? = null,
    ): Action {
        val last = index.ofKey(key)
        if (remote == null) {
            val written = uploadFile(key, local, noteId)
            rememberPut(key, written, local.sha256, noteId.ifBlank { last?.noteId.orEmpty() }, local.file.readBytes())
            return Action.UPLOAD
        }
        val localChanged = last == null || last.sha256 != local.sha256
        var remoteChanged = last == null || !etagEq(last.etag, remote.etag)
        var remoteBytes: ByteArray? = null
        if (remoteChanged && last != null && last.remoteSha256.isNotBlank()) {
            remoteBytes = store.get(key)?.bytes
            if (remoteBytes != null && remoteContentUnchanged(last, remoteBytes)) {
                remoteChanged = false
                index.remember(last.copy(etag = remote.etag, deletedAt = 0L))
            }
        }
        if (last != null && !remoteChanged && !localChanged) return Action.SKIP
        if (last != null && localChanged && !remoteChanged) {
            val written = uploadFile(key, local, noteId.ifBlank { last.noteId })
            rememberPut(key, written, local.sha256, noteId.ifBlank { last.noteId }, local.file.readBytes())
            return Action.UPLOAD
        }
        if (last != null && !localChanged && remoteChanged) {
            val fetched = store.get(key)?.bytes
            remoteBytes = fetched
            val localBody = markdownBody(local.file.readBytes())
            val remoteBody = fetched?.let { markdownBody(it) }.orEmpty()
            if (localBody.isNotBlank() && remoteBody.isBlank()) {
                val written = uploadFile(key, local, noteId.ifBlank { last.noteId })
                rememberPut(key, written, local.sha256, noteId.ifBlank { last.noteId }, local.file.readBytes())
                return Action.UPLOAD
            }
            if (fetched != null && last.remoteSha256.isBlank() && S3Signer.sha256Hex(fetched) == last.sha256) {
                index.remember(last.copy(etag = remote.etag, deletedAt = 0L, remoteSha256 = last.sha256))
                return Action.SKIP
            }
            downloadKey(key, local.file, remote, noteId.ifBlank { last.noteId }, afterDownload)
            return Action.DOWNLOAD
        }
        if (last == null) {
            val fetched = remoteBytes ?: store.get(key)?.bytes
            if (fetched != null && S3Signer.sha256Hex(fetched) == local.sha256) {
                index.remember(
                    IndexEntry(key, remote.etag, local.sha256, noteId, remoteSha256 = S3Signer.sha256Hex(fetched)),
                )
                return Action.SKIP
            }
            return if (local.mtimeSeconds >= remote.stampMillis() / 1000L) {
                val written = uploadFile(key, local, noteId)
                rememberPut(key, written, local.sha256, noteId, local.file.readBytes())
                Action.UPLOAD
            } else {
                downloadKey(key, local.file, remote, noteId, afterDownload)
                Action.DOWNLOAD
            }
        }
        if (!conflict) {
            val written = uploadFile(key, local, noteId.ifBlank { last.noteId })
            rememberPut(key, written, local.sha256, noteId.ifBlank { last.noteId }, local.file.readBytes())
            return Action.UPLOAD
        }
        val fetched = remoteBytes ?: store.get(key)?.bytes
        if (fetched != null && remoteContentUnchanged(last, fetched)) {
            val written = uploadFile(key, local, noteId.ifBlank { last.noteId })
            rememberPut(key, written, local.sha256, noteId.ifBlank { last.noteId }, local.file.readBytes())
            return Action.UPLOAD
        }
        if (fetched != null) {
            val localBody = markdownBody(local.file.readBytes())
            val remoteBody = markdownBody(fetched)
            if (localBody == remoteBody || (localBody.isNotBlank() && remoteBody.isBlank())) {
                val written = uploadFile(key, local, noteId.ifBlank { last.noteId })
                rememberPut(key, written, local.sha256, noteId.ifBlank { last.noteId }, local.file.readBytes())
                return Action.UPLOAD
            }
            putBound(uniqueCopyKey(key, "obsidian"), fetched, remote.mtimeSeconds ?: remote.lastModifiedMillis / 1000)
        }
        val written = uploadFile(key, local, noteId.ifBlank { last.noteId })
        rememberPut(key, written, local.sha256, noteId.ifBlank { last.noteId }, local.file.readBytes())
        return Action.CONFLICT
    }

    private fun uploadFile(key: String, local: LocalFile, noteId: String): RemoteObject {
        val bytes = local.file.readBytes()
        return putBound(key, bytes, local.mtimeSeconds)
    }

    private fun rememberPut(
        key: String,
        written: RemoteObject,
        localSha: String,
        noteId: String,
        remoteBytes: ByteArray,
    ) {
        index.remember(
            IndexEntry(
                key = key,
                etag = written.etag,
                sha256 = localSha,
                noteId = noteId,
                remoteSha256 = contentFingerprint(remoteBytes),
            ),
        )
    }

    private fun putBound(key: String, bytes: ByteArray, mtimeSeconds: Long): RemoteObject {
        val canon = S3Paths.canonicalKey(key) ?: error("Отказ: недопустимый путь $key")
        require(S3Paths.inPrefix(canon, boundPrefix)) { "Отказ писать вне папки: $key" }
        return store.put(canon, bytes, mtimeSeconds)
    }

    private fun deleteBound(key: String) {
        val canon = S3Paths.canonicalKey(key) ?: error("Отказ: недопустимый путь $key")
        require(S3Paths.inPrefix(canon, boundPrefix)) { "Отказ удалять вне папки: $key" }
        store.delete(canon)
    }

    private fun attachmentKeys(mdKey: String, prefix: String, remote: Map<String, RemoteObject>): List<String> {
        val stem = S3Paths.stem(S3Paths.fileName(mdKey))
        val rel = S3Paths.relativeToPrefix(mdKey, prefix).orEmpty()
        val relativeFolder = buildString {
            if (S3Paths.underFolder(rel, S3Paths.TRASH_DIR)) append(S3Paths.TRASH_DIR).append('/')
            append(S3Paths.attachmentRelative(stem, "x"))
        }
        val folder = S3Paths.join(prefix, relativeFolder).substringBeforeLast('/') + "/"
        val fromRemote = remote.keys.filter { it.startsWith(folder) && !it.removePrefix(folder).contains('/') }
        val fromIndex = index.keys().filter { it.startsWith(folder) && !it.removePrefix(folder).contains('/') }
        return (fromRemote + fromIndex).distinct()
    }

    private fun deleteNoteObjects(
        mdKey: String,
        prefix: String,
        remote: MutableMap<String, RemoteObject>,
        noteId: String,
    ): Int {
        val keys = (listOf(mdKey) + attachmentKeys(mdKey, prefix, remote)).distinct()
        var removed = 0
        keys.forEach { key ->
            if (!S3Paths.inPrefix(key, prefix) || S3Paths.skipHidden(key)) return@forEach
            deleteBound(key)
            remote.remove(key)
            index.tombstone(key, if (key == mdKey) noteId else "", nowMillis())
            removed += 1
        }
        return removed.coerceAtLeast(1)
    }

    private fun trashLocal(note: NoteEntity) {
        val at = when {
            note.trashedAt > 0L -> note.trashedAt
            note.trashed && note.updatedAt > 0L -> note.updatedAt
            else -> nowMillis()
        }
        vault.writeNote(
            note.copy(
                trashed = true,
                trashedAt = at,
                updatedAt = if (note.trashed) note.updatedAt else nowMillis(),
            ),
        )
    }

    private fun syncSettings(
        prefix: String,
        localBytes: ByteArray?,
        remote: Map<String, RemoteObject>,
        extras: MutableMap<String, ByteArray>,
    ): Action {
        val key = S3Paths.join(prefix, AppSettingsSync.RELATIVE)
        if (localBytes != null && AppSettingsSync.containsSecrets(localBytes)) {
            error("Настройки не должны содержать секреты")
        }
        if (localBytes == null || localBytes.isEmpty()) {
            val got = store.get(key) ?: return Action.SKIP
            extras[AppSettingsSync.RELATIVE] = got.bytes
            index.remember(IndexEntry(key, got.meta.etag, S3Signer.sha256Hex(got.bytes)))
            return Action.DOWNLOAD
        }
        val sha = S3Signer.sha256Hex(localBytes)
        val existing = store.get(key)
        if (existing != null && S3Signer.sha256Hex(existing.bytes) == sha) {
            extras[AppSettingsSync.RELATIVE] = existing.bytes
            index.remember(IndexEntry(key, existing.meta.etag, sha))
            return Action.SKIP
        }
        val last = index.ofKey(key)
        val remoteObj = remote[key]
        val remoteChanged = last != null && remoteObj != null && !etagEq(last.etag, remoteObj.etag)
        val localChanged = last != null && last.sha256 != sha
        if (remoteChanged && localChanged) {
            putBound(uniqueCopyKey(key), localBytes, nowMillis() / 1000)
            extras[AppSettingsSync.RELATIVE] = existing?.bytes ?: localBytes
            if (existing != null) {
                index.remember(IndexEntry(key, existing.meta.etag, S3Signer.sha256Hex(existing.bytes)))
            }
            return Action.CONFLICT
        }
        val written = putBound(key, localBytes, nowMillis() / 1000)
        extras[AppSettingsSync.RELATIVE] = localBytes
        index.remember(IndexEntry(key, written.etag, sha))
        return Action.UPLOAD
    }

    private fun downloadKey(
        key: String,
        target: File,
        remote: RemoteObject,
        noteId: String,
        afterDownload: ((ByteArray, RemoteObject) -> Unit)?,
    ) {
        val got = store.get(key) ?: return
        if (afterDownload != null) {
            afterDownload(got.bytes, got.meta)
        } else {
            downloadTo(target, got.meta, got.bytes)
        }
        val localSha = when {
            target.isFile -> S3Signer.sha256Hex(target.readBytes())
            else -> S3Signer.sha256Hex(got.bytes)
        }
        index.remember(
            IndexEntry(
                key = key,
                etag = got.meta.etag.ifBlank { remote.etag },
                sha256 = localSha,
                noteId = noteId,
                remoteSha256 = if (S3Paths.isMarkdown(key)) contentFingerprint(got.bytes) else S3Signer.sha256Hex(got.bytes),
            ),
        )
    }

    private fun downloadTo(target: File, remote: RemoteObject, bytes: ByteArray? = null) {
        val payload = bytes ?: store.get(remote.key)?.bytes ?: return
        target.parentFile?.mkdirs()
        target.writeBytes(payload)
        val stamp = remote.stampMillis().takeIf { it > 0 } ?: nowMillis()
        target.setLastModified(stamp)
        index.remember(
            IndexEntry(
                key = remote.key,
                etag = remote.etag,
                sha256 = S3Signer.sha256Hex(payload),
                remoteSha256 = S3Signer.sha256Hex(payload),
            ),
        )
    }

    private fun importMarkdown(
        obj: RemoteObject,
        prefix: String,
        remote: MutableMap<String, RemoteObject>,
        dropDeletions: Boolean,
    ): Boolean {
        val got = store.get(obj.key) ?: return false
        val route = S3Paths.route(S3Paths.relativeToPrefix(obj.key, prefix).orEmpty())
        if (route == S3Paths.VaultRoute.SKIP) return false
        val name = S3Paths.stem(S3Paths.fileName(obj.key))
        val parsed = applyRoute(
            VaultMarkdown.noteFromMarkdown(
                raw = got.bytes.toString(Charsets.UTF_8),
                idHint = UUID.nameUUIDFromBytes(obj.key.toByteArray()).toString(),
                titleHint = name,
                updatedHint = obj.stampMillis().takeIf { it > 0 } ?: nowMillis(),
            ),
            route,
        )
        val duplicate = if (route == S3Paths.VaultRoute.NOTE) duplicateLiveNote(got.bytes, parsed) else null
        if (duplicate != null) {
            val yamlId = VaultMarkdown.parse(got.bytes.toString(Charsets.UTF_8)).meta["id"].orEmpty()
            val mapped = index.ofKey(obj.key)
            val leftoverRename = mapped?.tombstone == true && mapped.noteId == duplicate.id
            if (dropDeletions && (leftoverRename || yamlId == duplicate.id)) {
                deleteNoteObjects(obj.key, prefix, remote, duplicate.id)
            }
            return false
        }
        absorbMedia(parsed.id, obj.key, parsed.body, prefix, remote)
        val rewritten = rewriteBodyRefs(parsed.body) { ref -> File(ref).name }
        vault.writeNote(parsed.copy(body = rewritten))
        val localFile = vault.noteFile(parsed.id)
        index.remember(
            IndexEntry(
                key = obj.key,
                etag = got.meta.etag.ifBlank { obj.etag },
                sha256 = S3Signer.sha256Hex(localFile.readBytes()),
                noteId = parsed.id,
                remoteSha256 = contentFingerprint(got.bytes),
            ),
        )
        return true
    }

    private fun duplicateLiveNote(bytes: ByteArray, parsed: NoteEntity): NoteEntity? {
        val yamlId = VaultMarkdown.parse(bytes.toString(Charsets.UTF_8)).meta["id"].orEmpty()
        if (yamlId.isNotBlank()) {
            val byId = vault.readNote(yamlId)
            if (byId != null && !byId.trashed) return byId
        }
        val fp = contentFingerprint(bytes)
        vault.readAllNotes().filter { !it.trashed }.forEach { note ->
            if (note.id == parsed.id) return@forEach
            val file = vault.noteFile(note.id)
            if (!file.isFile) return@forEach
            if (contentFingerprint(file.readBytes()) != fp) return@forEach
            if (index.ofNote(note.id)?.key != null) return note
        }
        return null
    }

    private fun absorbMarkdown(
        noteId: String,
        bytes: ByteArray,
        meta: RemoteObject,
        prefix: String,
        remote: Map<String, RemoteObject>,
    ) {
        val name = S3Paths.stem(S3Paths.fileName(meta.key))
        val route = S3Paths.route(S3Paths.relativeToPrefix(meta.key, prefix).orEmpty())
        val parsed = applyRoute(
            VaultMarkdown.noteFromMarkdown(
                raw = bytes.toString(Charsets.UTF_8),
                idHint = noteId,
                titleHint = name,
                updatedHint = meta.stampMillis().takeIf { it > 0 } ?: nowMillis(),
            ).copy(id = noteId),
            route,
        )
        val current = vault.readNote(noteId)
        if (current != null && current.body.isNotBlank() && parsed.body.isBlank()) return
        val rewritten = rewriteBodyRefs(parsed.body) { ref -> File(ref).name }
        vault.writeNote(parsed.copy(body = rewritten))
        absorbMedia(noteId, meta.key, parsed.body, prefix, remote)
    }

    private fun absorbMedia(
        noteId: String,
        mdKey: String,
        body: String,
        prefix: String,
        remote: Map<String, RemoteObject>,
    ) {
        val saved = linkedSetOf<String>()
        VaultMarkdown.imageRefs(body).forEach { ref ->
            val key = resolveMediaKey(ref, mdKey, prefix, remote) ?: return@forEach
            val got = store.get(key) ?: return@forEach
            val name = S3Paths.fileName(key)
            val target = vault.noteMediaFile(noteId, name)
            target.parentFile?.mkdirs()
            target.writeBytes(got.bytes)
            saved += name
        }
        // Obsidian vault: every object under attachments/{stem}/ belongs to the note
        // (photos, PDF, office) — not only markdown image refs.
        attachmentKeys(mdKey, prefix, remote).forEach { key ->
            val name = S3Paths.fileName(key)
            if (name in saved) return@forEach
            val got = store.get(key) ?: return@forEach
            val target = vault.noteMediaFile(noteId, name)
            target.parentFile?.mkdirs()
            target.writeBytes(got.bytes)
            saved += name
        }
    }

    private fun pullNoteMedia(
        noteId: String,
        mdKey: String,
        prefix: String,
        remote: Map<String, RemoteObject>,
    ) {
        val note = vault.readNote(noteId) ?: return
        absorbMedia(noteId, mdKey, note.body, prefix, remote)
    }

    private fun pushNoteMedia(
        seed: NoteEntity,
        mdKey: String,
        prefix: String,
        remote: Map<String, RemoteObject>,
    ) {
        val note = vault.readNote(seed.id) ?: seed
        val dir = vault.noteDir(note.id)
        if (!dir.isDirectory) return
        val stem = S3Paths.stem(S3Paths.fileName(mdKey))
        dir.listFiles()?.filter { it.isFile && it.name != Vault.INDEX }?.forEach { file ->
            val key = S3Paths.join(prefix, S3Paths.attachmentRelative(stem, file.name))
            val bytes = file.readBytes()
            val sha = S3Signer.sha256Hex(bytes)
            val last = index.ofKey(key)
            val existing = remote[key]
            if (last != null && last.sha256 == sha && existing != null && etagEq(existing.etag, last.etag)) return@forEach
            val written = putBound(key, bytes, file.lastModified() / 1000)
            index.remember(IndexEntry(key, written.etag, sha))
        }
        val localMd = vault.noteFile(note.id)
        if (localMd.isFile) {
            val remoteBody = rewriteBodyRefs(note.body) { ref ->
                val name = File(ref).name
                S3Paths.attachmentRelative(stem, name)
            }
            val text = VaultMarkdown.noteMarkdown(note, remoteBody).toByteArray()
            val written = putBound(mdKey, text, localMd.lastModified() / 1000)
            index.remember(
                IndexEntry(
                    key = mdKey,
                    etag = written.etag,
                    sha256 = S3Signer.sha256Hex(localMd.readBytes()),
                    noteId = note.id,
                    remoteSha256 = contentFingerprint(text),
                ),
            )
        }
    }

    private fun etagEq(left: String, right: String): Boolean =
        S3Client.stripEtag(left) == S3Client.stripEtag(right)

    private fun keyAvailable(key: String, used: Set<String>, noteId: String, existingKey: String?): Boolean {
        if (existingKey != null && key == existingKey) return true
        if (key in used) return false
        val mapped = index.ofKey(key) ?: return true
        return mapped.tombstone || mapped.noteId == noteId
    }

    private fun titleOwnedMarkdown(key: String, note: NoteEntity): Boolean {
        val file = S3Paths.fileName(key)
        val base = S3Paths.safeFileName(note.title, note.id)
        if (note.trashed) return file.equals(S3Paths.trashFileName(note.title, note.id), ignoreCase = true)
        return file.equals("$base.md", ignoreCase = true) ||
            file.equals("$base-${note.id.take(8)}.md", ignoreCase = true)
    }

    private fun markdownKeyFor(
        note: NoteEntity,
        prefix: String,
        used: Set<String>,
        existing: IndexEntry?,
    ): String {
        if (existing != null && !existing.tombstone &&
            titleOwnedMarkdown(existing.key, note) &&
            sameArea(existing.key, note, prefix)
        ) {
            return existing.key
        }
        val dir = areaPrefix(note, prefix)
        val base = S3Paths.safeFileName(note.title, note.id)
        val primary = if (note.trashed) S3Paths.trashFileName(note.title, note.id) else "$base.md"
        val want = S3Paths.join(dir, primary)
        if (keyAvailable(want, used, note.id, existing?.key)) return want
        if (!note.trashed) {
            val suffixed = S3Paths.join(dir, "$base-${note.id.take(8)}.md")
            if (keyAvailable(suffixed, used, note.id, existing?.key)) return suffixed
        }
        return allocateKey(note, prefix, used)
    }

    private fun relocateIfTitleChanged(
        note: NoteEntity,
        prefix: String,
        remote: MutableMap<String, RemoteObject>,
        handledKeys: MutableSet<String>,
    ): Boolean {
        val existing = index.ofNote(note.id) ?: return false
        if (existing.tombstone) return false
        val target = markdownKeyFor(note, prefix, remote.keys, existing)
        if (target == existing.key) return false
        if (!vault.noteFile(note.id).isFile) return false
        val oldStem = S3Paths.stem(existing.key)
        val newStem = S3Paths.stem(target)
        if (oldStem != newStem) {
            attachmentKeys(existing.key, prefix, remote).forEach { oldAtt ->
                val name = S3Paths.fileName(oldAtt)
                val newAtt = S3Paths.join(prefix, S3Paths.attachmentRelative(newStem, name))
                val got = store.get(oldAtt) ?: return@forEach
                val stamp = got.meta.mtimeSeconds ?: (got.meta.lastModifiedMillis / 1000)
                val written = putBound(newAtt, got.bytes, stamp)
                index.remember(IndexEntry(newAtt, written.etag, S3Signer.sha256Hex(got.bytes)))
                remote[newAtt] = written
                deleteBound(oldAtt)
                remote.remove(oldAtt)
                index.tombstone(oldAtt, "", nowMillis())
            }
        }
        val previous = index.ofKey(existing.key)
        pushNoteMedia(note, target, prefix, remote)
        store.head(target)?.let { remote[target] = it }
        if (existing.key != target) {
            deleteBound(existing.key)
            remote.remove(existing.key)
            index.tombstone(existing.key, note.id, nowMillis(), previous)
        }
        handledKeys += target
        handledKeys += existing.key
        return true
    }

    private fun allocateKey(note: NoteEntity, prefix: String, used: Set<String>): String {
        val dir = areaPrefix(note, prefix)
        val base = S3Paths.safeFileName(note.title, note.id)
        var name = if (note.trashed) S3Paths.trashFileName(note.title, note.id) else "$base.md"
        var key = S3Paths.join(dir, name)
        if (key !in used && index.ofKey(key) == null) return key
        name = "$base-${note.id.take(8)}.md"
        key = S3Paths.join(dir, name)
        return key
    }

    private fun markdownBody(bytes: ByteArray): String =
        VaultMarkdown.noteFromMarkdown(
            raw = bytes.toString(Charsets.UTF_8),
            idHint = "x",
            titleHint = "x",
            updatedHint = 0L,
        ).body.trim()

    private fun contentFingerprint(bytes: ByteArray): String {
        val parsed = VaultMarkdown.noteFromMarkdown(
            raw = bytes.toString(Charsets.UTF_8),
            idHint = "x",
            titleHint = "x",
            updatedHint = 0L,
        )
        return S3Signer.sha256Hex(
            listOf(
                parsed.title.trim(),
                parsed.body.trim(),
                parsed.kind,
                parsed.status,
                parsed.due,
                parsed.tags,
                parsed.trashed.toString(),
            ).joinToString("\n").toByteArray(),
        )
    }

    private fun remoteContentUnchanged(last: IndexEntry, fetched: ByteArray): Boolean {
        if (last.remoteSha256.isBlank()) return false
        val full = S3Signer.sha256Hex(fetched)
        if (full == last.remoteSha256) return true
        return contentFingerprint(fetched) == last.remoteSha256
    }

    private fun uniqueCopyKey(key: String, label: String = "телефон"): String {
        var candidate = S3Paths.copyBeside(key, label)
        var n = 2
        while (store.head(candidate) != null && n < 50) {
            candidate = S3Paths.copyBeside(key, "$label $n")
            n += 1
        }
        require(store.head(candidate) == null) { "Не удалось подобрать имя копии для $key" }
        return candidate
    }

    private fun listed(prefix: String): Map<String, RemoteObject> =
        store.list(prefix)
            .filter { S3Paths.inPrefix(it.key, prefix) && !S3Paths.skipHidden(it.key) }
            .associateBy { it.key }

    private fun localArchiveFiles(): MutableMap<String, LocalFile> {
        val out = mutableMapOf<String, LocalFile>()
        val root = File(filesDir, "notes")
        if (!root.isDirectory) return out
        root.walkTopDown().filter { it.isFile }.forEach { file ->
            val relative = "notes/${file.relativeTo(root).invariantSeparatorsPath}"
            out[relative] = toLocal(file, relative) ?: return@forEach
        }
        return out
    }

    /** Статьи Памяти и их JSON пока не едут в S3 — только заметки. */
    private fun skipMemoryArchive(relative: String): Boolean {
        val path = relative.trimStart('/')
        return path == "memory" ||
            path.startsWith("memory/") ||
            path == "data/memories.json" ||
            path == "data/collections.json" ||
            path == "data/memberships.json" ||
            path == "memories.json" ||
            path == "collections.json" ||
            path == "memberships.json"
    }

    private fun archiveLocalPath(relative: String): String {
        return when {
            relative == "manifest.json" || relative.startsWith("data/") -> "sync/pull/$relative"
            relative.startsWith("notes/") || relative.startsWith("memory/") -> relative
            else -> "sync/pull/$relative"
        }
    }

    private fun pullExtras(prefix: String, remote: Map<String, RemoteObject>): Map<String, ByteArray> {
        val extras = mutableMapOf<String, ByteArray>()
        listOf("data/notes.json").forEach { name ->
            val key = S3Paths.join(prefix, name)
            val got = store.get(key) ?: return@forEach
            extras[name] = got.bytes
            val file = File(filesDir, "sync/pull/$name")
            file.parentFile?.mkdirs()
            file.writeBytes(got.bytes)
        }
        return extras
    }

    private fun toLocal(file: File, relative: String): LocalFile? {
        if (!file.isFile) return null
        val bytes = file.readBytes()
        return LocalFile(
            file = file,
            relative = relative,
            sha256 = S3Signer.sha256Hex(bytes),
            mtimeSeconds = (file.lastModified() / 1000).coerceAtLeast(1L),
        )
    }

    private fun resolveMediaKey(
        ref: String,
        mdKey: String,
        prefix: String,
        remote: Map<String, RemoteObject>,
    ): String? {
        val parent = S3Paths.parentKey(mdKey)
        val stem = S3Paths.stem(S3Paths.fileName(mdKey))
        val name = S3Paths.fileName(ref)
        val candidates = listOf(
            ref,
            parent + ref,
            S3Paths.join(prefix, ref),
            S3Paths.join(prefix, S3Paths.attachmentRelative(stem, name)),
            "$parent$stem/$name",
        )
        return candidates
            .mapNotNull { S3Paths.canonicalKey(it) }
            .firstOrNull { S3Paths.inPrefix(it, prefix) && remote.containsKey(it) }
    }

    private fun rewriteBodyRefs(body: String, transform: (String) -> String): String {
        return Regex("""(!\[[^\]]*]\()([^)]+)(\))""").replace(body) { match ->
            val inner = match.groupValues[2]
            val target = VaultMarkdown.linkDestination(inner)
            if (target.contains("://") || target.startsWith("mindspace://")) {
                match.value
            } else {
                match.groupValues[1] + inner.replaceFirst(target, transform(target)) + match.groupValues[3]
            }
        }
    }

    private data class StagedObject(
        val from: String,
        val to: String,
        val written: RemoteObject,
        val sha: String,
    )

    private fun ensureAreaMarkers(prefix: String): Int {
        var put = 0
        listOf(S3Paths.TASKS_DIR, S3Paths.TRASH_DIR).forEach { folder ->
            val head = S3Paths.normalizePrefix(S3Paths.join(prefix, folder))
            val present = store.list(head).any { obj ->
                S3Paths.relativeToPrefix(obj.key, prefix)?.startsWith("$folder/") == true
            }
            if (present) return@forEach
            putBound(S3Paths.join(prefix, "$folder/${S3Paths.KEEP_NAME}"), ByteArray(0), nowMillis() / 1000)
            put += 1
        }
        return put
    }

    private fun isUnderTrash(key: String, prefix: String): Boolean {
        val rel = S3Paths.relativeToPrefix(key, prefix) ?: return false
        return S3Paths.underFolder(rel, S3Paths.TRASH_DIR)
    }

    private fun sameArea(key: String, note: NoteEntity, prefix: String): Boolean {
        val rel = S3Paths.relativeToPrefix(key, prefix) ?: return false
        val route = S3Paths.route(rel)
        return when {
            note.trashed -> route == S3Paths.VaultRoute.TRASH
            note.kind == NoteKinds.TASK -> route == S3Paths.VaultRoute.TASK
            else -> route == S3Paths.VaultRoute.NOTE
        }
    }

    private fun areaPrefix(note: NoteEntity, prefix: String): String {
        val folder = when {
            note.trashed -> S3Paths.TRASH_DIR
            note.kind == NoteKinds.TASK -> S3Paths.TASKS_DIR
            else -> return prefix
        }
        return S3Paths.join(prefix, folder)
    }

    private fun applyRoute(parsed: NoteEntity, route: S3Paths.VaultRoute): NoteEntity = when (route) {
        S3Paths.VaultRoute.TASK -> parsed.copy(
            kind = NoteKinds.TASK,
            status = TaskMeta.normalizeStatus(parsed.status),
            due = TaskMeta.normalizeDue(parsed.due),
            tags = TaskMeta.store(TaskMeta.list(parsed.tags)),
            trashed = false,
            trashedAt = 0L,
            originKey = "",
        )
        S3Paths.VaultRoute.TRASH -> {
            val task = parsed.kind == NoteKinds.TASK
            parsed.copy(
                kind = if (task) NoteKinds.TASK else NoteKinds.NOTE,
                status = if (task) TaskMeta.normalizeStatus(parsed.status) else "",
                due = if (task) TaskMeta.normalizeDue(parsed.due) else "",
                tags = if (task) TaskMeta.store(TaskMeta.list(parsed.tags)) else "",
                trashed = true,
                trashedAt = parsed.trashedAt.takeIf { it > 0L } ?: parsed.updatedAt.takeIf { it > 0L } ?: nowMillis(),
            )
        }
        S3Paths.VaultRoute.NOTE -> parsed.copy(kind = NoteKinds.NOTE, status = "", due = "", tags = "")
        S3Paths.VaultRoute.SKIP -> parsed
    }

    private fun putVerified(key: String, bytes: ByteArray): RemoteObject? {
        val written = putBound(key, bytes, nowMillis() / 1000)
        val back = store.get(key)?.bytes ?: return null
        return if (back.contentEquals(bytes)) written else null
    }

    private fun attachmentDest(mdKey: String, prefix: String, fileName: String): String {
        val stem = S3Paths.stem(S3Paths.fileName(mdKey))
        val rel = S3Paths.relativeToPrefix(mdKey, prefix).orEmpty()
        val relative = buildString {
            if (S3Paths.underFolder(rel, S3Paths.TRASH_DIR)) append(S3Paths.TRASH_DIR).append('/')
            append(S3Paths.attachmentRelative(stem, fileName))
        }
        return S3Paths.join(prefix, relative)
    }

    private fun stageAttachments(
        fromMd: String,
        toMd: String,
        prefix: String,
        remote: Map<String, RemoteObject>,
    ): List<StagedObject>? {
        val staged = mutableListOf<StagedObject>()
        attachmentKeys(fromMd, prefix, remote).forEach { old ->
            val bytes = store.get(old)?.bytes ?: return@forEach
            val dest = attachmentDest(toMd, prefix, S3Paths.fileName(old))
            if (dest == old) return@forEach
            val written = putVerified(dest, bytes) ?: return null
            staged += StagedObject(old, dest, written, S3Signer.sha256Hex(bytes))
        }
        return staged
    }

    private fun commitStaged(
        staged: List<StagedObject>,
        remote: MutableMap<String, RemoteObject>,
    ) {
        staged.forEach { copy ->
            remote[copy.to] = copy.written
            index.remember(IndexEntry(copy.to, copy.written.etag, copy.sha))
            deleteBound(copy.from)
            remote.remove(copy.from)
            index.tombstone(copy.from, "", nowMillis())
        }
    }

    private fun matchingTrashKey(id: String, prefix: String): String? {
        if (id.isBlank()) return null
        val head = S3Paths.normalizePrefix(S3Paths.join(prefix, S3Paths.TRASH_DIR))
        return store.list(head).firstOrNull { obj ->
            if (!S3Paths.isMarkdown(obj.key) || !isUnderTrash(obj.key, prefix)) return@firstOrNull false
            val bytes = store.get(obj.key)?.bytes ?: return@firstOrNull false
            VaultMarkdown.parse(bytes.toString(Charsets.UTF_8)).meta["id"] == id
        }?.key
    }

    private fun discardTrashKey(key: String, prefix: String, remote: MutableMap<String, RemoteObject>): Int {
        if (!isUnderTrash(key, prefix) || S3Paths.fileName(key) == S3Paths.KEEP_NAME) return 0
        var removed = 0
        (attachmentKeys(key, prefix, remote) + key).distinct().forEach { item ->
            if (!isUnderTrash(item, prefix) || S3Paths.fileName(item) == S3Paths.KEEP_NAME) return@forEach
            deleteTrashOnly(item, prefix)
            remote.remove(item)
            index.tombstone(item, if (item == key) index.ofKey(key)?.noteId.orEmpty() else "", nowMillis())
            removed += 1
        }
        return removed
    }

    private fun deleteTrashOnly(key: String, prefix: String) {
        val canon = S3Paths.canonicalKey(key) ?: error("Отказ: недопустимый путь $key")
        val rel = S3Paths.relativeToPrefix(canon, prefix) ?: error("Отказ удалять вне корзины: $key")
        require(S3Paths.underFolder(rel, S3Paths.TRASH_DIR)) { "Отказ удалять вне корзины: $key" }
        if (S3Paths.fileName(canon) == S3Paths.KEEP_NAME) return
        deleteBound(canon)
    }

    private fun wipeTrash(prefix: String, remote: MutableMap<String, RemoteObject>): Int {
        val head = S3Paths.normalizePrefix(S3Paths.join(prefix, S3Paths.TRASH_DIR))
        val keys = store.list(head).map { it.key }.filter { key ->
            val rel = S3Paths.relativeToPrefix(key, prefix) ?: return@filter false
            S3Paths.underFolder(rel, S3Paths.TRASH_DIR) && S3Paths.fileName(key) != S3Paths.KEEP_NAME
        }
        var removed = 0
        keys.forEach { key ->
            deleteTrashOnly(key, prefix)
            remote.remove(key)
            index.tombstone(key, index.ofKey(key)?.noteId.orEmpty(), nowMillis())
            removed += 1
        }
        return removed
    }

    private fun deleteTrashForNote(id: String, prefix: String, remote: MutableMap<String, RemoteObject>): Int {
        val keys = linkedSetOf<String>()
        index.entries().filter { it.noteId == id && isUnderTrash(it.key, prefix) }.forEach { keys += it.key }
        matchingTrashKey(id, prefix)?.let { keys += it }
        var removed = 0
        keys.forEach { removed += discardTrashKey(it, prefix, remote) }
        return removed
    }

    private fun trashedCopy(base: NoteEntity, mdKey: String, prefix: String): NoteEntity {
        val rel = S3Paths.relativeToPrefix(mdKey, prefix).orEmpty()
        val task = S3Paths.route(rel) == S3Paths.VaultRoute.TASK || base.kind == NoteKinds.TASK
        val at = when {
            base.trashedAt > 0L -> base.trashedAt
            base.trashed && base.updatedAt > 0L -> base.updatedAt
            else -> nowMillis()
        }
        return base.copy(
            kind = if (task) NoteKinds.TASK else NoteKinds.NOTE,
            status = if (task) TaskMeta.normalizeStatus(base.status) else "",
            due = if (task) TaskMeta.normalizeDue(base.due) else "",
            tags = if (task) TaskMeta.store(TaskMeta.list(base.tags)) else "",
            trashed = true,
            trashedAt = at,
            originKey = mdKey,
        )
    }

    private fun moveLiveToTrash(
        mdKey: String,
        prefix: String,
        remote: MutableMap<String, RemoteObject>,
        note: NoteEntity?,
        remoteObj: RemoteObject,
    ): MoveResult {
        if (isUnderTrash(mdKey, prefix)) return MoveResult.FAILED
        val fetched = store.get(mdKey)?.bytes
        val base = note ?: fetched?.let { bytes ->
            VaultMarkdown.noteFromMarkdown(
                raw = bytes.toString(Charsets.UTF_8),
                idHint = index.ofKey(mdKey)?.noteId?.ifBlank { null }
                    ?: UUID.nameUUIDFromBytes(mdKey.toByteArray()).toString(),
                titleHint = S3Paths.stem(S3Paths.fileName(mdKey)),
                updatedHint = remoteObj.stampMillis().takeIf { it > 0 } ?: nowMillis(),
            )
        } ?: return MoveResult.FAILED
        val entity = trashedCopy(base, mdKey, prefix)
        val prior = index.ofKey(mdKey)
        val trashExisting = matchingTrashKey(entity.id, prefix)
        if (prior != null && !etagEq(prior.etag, remoteObj.etag)) {
            trashExisting?.let { discardTrashKey(it, prefix, remote) }
            return MoveResult.KEPT_LIVE
        }
        if (trashExisting != null && prior != null && etagEq(prior.etag, remoteObj.etag)) {
            val trashBytes = store.get(trashExisting)?.bytes ?: return MoveResult.FAILED
            attachmentKeys(mdKey, prefix, remote).forEach { old ->
                deleteBound(old)
                remote.remove(old)
                index.tombstone(old, "", nowMillis())
            }
            deleteBound(mdKey)
            remote.remove(mdKey)
            index.remember(
                IndexEntry(
                    key = trashExisting,
                    etag = store.head(trashExisting)?.etag.orEmpty(),
                    sha256 = S3Signer.sha256Hex(trashBytes),
                    noteId = entity.id,
                    remoteSha256 = contentFingerprint(trashBytes),
                ),
            )
            index.tombstone(mdKey, entity.id, nowMillis(), prior)
            vault.writeNote(entity)
            return MoveResult.MOVED
        }
        val trashKey = markdownKeyFor(entity, prefix, remote.keys, null)
        if (!isUnderTrash(trashKey, prefix)) return MoveResult.FAILED
        val staged = stageAttachments(mdKey, trashKey, prefix, remote) ?: return MoveResult.FAILED
        val text = VaultMarkdown.noteMarkdown(entity).toByteArray()
        val written = putVerified(trashKey, text) ?: return MoveResult.FAILED
        commitStaged(staged, remote)
        deleteBound(mdKey)
        remote.remove(mdKey)
        remote[trashKey] = written
        index.remember(
            IndexEntry(
                key = trashKey,
                etag = written.etag,
                sha256 = S3Signer.sha256Hex(text),
                noteId = entity.id,
                remoteSha256 = contentFingerprint(text),
            ),
        )
        index.tombstone(mdKey, entity.id, nowMillis(), prior)
        vault.writeNote(entity)
        return MoveResult.MOVED
    }

    private fun restoreFromTrash(
        note: NoteEntity,
        trashKey: String,
        prefix: String,
        remote: MutableMap<String, RemoteObject>,
    ): Boolean {
        val clean = note.copy(trashed = false, trashedAt = 0L, originKey = "")
        val existing = index.ofNote(clean.id)?.takeIf { !it.tombstone && sameArea(it.key, clean, prefix) }
        val dest = markdownKeyFor(clean, prefix, remote.keys, existing)
        if (isUnderTrash(dest, prefix)) return false
        val staged = stageAttachments(trashKey, dest, prefix, remote) ?: return false
        val text = VaultMarkdown.noteMarkdown(clean).toByteArray()
        val written = putVerified(dest, text) ?: return false
        commitStaged(staged, remote)
        val previous = index.ofKey(trashKey)
        deleteTrashOnly(trashKey, prefix)
        remote.remove(trashKey)
        remote[dest] = written
        index.remember(
            IndexEntry(
                key = dest,
                etag = written.etag,
                sha256 = S3Signer.sha256Hex(text),
                noteId = clean.id,
                remoteSha256 = contentFingerprint(text),
            ),
        )
        index.tombstone(trashKey, clean.id, nowMillis(), previous)
        vault.writeNote(clean)
        return true
    }

    private fun liveKeyRemains(id: String, prefix: String): Boolean {
        val entry = index.ofNote(id) ?: return false
        if (entry.tombstone || isUnderTrash(entry.key, prefix)) return false
        return store.head(entry.key) != null
    }

    private fun purgeSettled(prefix: String, payload: S3PushPayload, dropDeletions: Boolean): Boolean {
        if (!payload.purgeTrash && payload.purgeNoteIds.isEmpty()) return true
        if (!dropDeletions) return false
        if (payload.purgeTrash) {
            val head = S3Paths.normalizePrefix(S3Paths.join(prefix, S3Paths.TRASH_DIR))
            val left = store.list(head).any { obj ->
                val rel = S3Paths.relativeToPrefix(obj.key, prefix) ?: return@any false
                S3Paths.underFolder(rel, S3Paths.TRASH_DIR) && S3Paths.fileName(obj.key) != S3Paths.KEEP_NAME
            }
            return !left
        }
        return payload.purgeNoteIds.none { id ->
            matchingTrashKey(id, prefix) != null || liveKeyRemains(id, prefix)
        }
    }
}
