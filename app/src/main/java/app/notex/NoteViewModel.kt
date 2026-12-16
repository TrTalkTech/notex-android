package app.notex

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.notex.data.Note
import app.notex.data.NoteDatabase
import app.notex.data.NoteEntity
import app.notex.data.NoteKinds
import app.notex.data.toNote
import app.notex.notes.NoteArchiveExport
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteSync
import app.notex.notes.StartNote
import app.notex.notes.TaskMeta
import app.notex.sync.AppSettingsSync
import app.notex.sync.S3AutoSync
import app.notex.sync.S3Check
import app.notex.sync.S3CheckResult
import app.notex.sync.S3Client
import app.notex.sync.S3Config
import app.notex.sync.S3Mode
import app.notex.sync.S3Prefs
import app.notex.sync.S3PushPayload
import app.notex.sync.S3Sync
import app.notex.sync.TrashPurge
import app.notex.ui.ThemeMode
import app.notex.vault.Vault
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

data class S3State(
    val config: S3Config = S3Config(),
    val busy: Boolean = false,
    val checking: Boolean = false,
    val verifiedFingerprint: String = "",
    val verifiedAt: Long = 0L,
    val check: S3CheckResult? = null,
    val message: String? = null,
    val error: String? = null,
    val lastSync: Long = 0L,
) {
    val verified: Boolean get() = S3Check.isVerified(config, verifiedFingerprint)
}

data class ArchiveExportState(
    val busy: Boolean = false,
    val message: String? = null,
    val error: String? = null,
)

class NoteViewModel(app: Application) : AndroidViewModel(app) {
    private val dao = NoteDatabase.create(app).dao()
    private val vault = Vault(app.filesDir)
    private val s3Prefs = S3Prefs(app)
    private val s3Running = AtomicBoolean(false)
    private val pendingNotePersists = AtomicInteger(0)
    private val uiPrefs = app.getSharedPreferences("ui", Context.MODE_PRIVATE)
    private val themeState = MutableStateFlow(ThemeMode.from(uiPrefs.getString("theme", "system")))
    val themeMode: StateFlow<ThemeMode> = themeState
    private val textSizeState = MutableStateFlow(
        uiPrefs.getInt("text_size", NoteMarkup.NOTE_TEXT_SIZE_DEFAULT)
            .coerceIn(NoteMarkup.NOTE_TEXT_SIZE_MIN, NoteMarkup.NOTE_TEXT_SIZE_MAX),
    )
    val noteTextSize: StateFlow<Int> = textSizeState
    private val s3State = MutableStateFlow(
        S3State(
            config = s3Prefs.load(),
            lastSync = s3Prefs.lastSync(),
            verifiedFingerprint = s3Prefs.verifiedFingerprint(),
            verifiedAt = s3Prefs.verifiedAt(),
        ),
    )
    val s3Status: StateFlow<S3State> = s3State

    private val archiveState = MutableStateFlow(ArchiveExportState())
    val archiveExport: StateFlow<ArchiveExportState> = archiveState

    val notes: StateFlow<List<Note>> = dao.observeNotes()
        .map { rows -> rows.map { it.toNote() } }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    init {
        viewModelScope.launch(Dispatchers.IO) {
            seedStartNote()
            while (isActive) {
                maybeAutoS3()
                val state = s3State.value
                delay(S3AutoSync.nextDelayMs(state.verified, state.lastSync, System.currentTimeMillis()))
            }
        }
    }

    private suspend fun seedStartNote() {
        if (uiPrefs.getBoolean(START_NOTE_SEEDED, false)) return
        if (dao.allNotes().isEmpty()) {
            persistNote(StartNote.entity(System.currentTimeMillis()))
        }
        uiPrefs.edit().putBoolean(START_NOTE_SEEDED, true).apply()
    }

    fun setThemeMode(mode: ThemeMode) {
        uiPrefs.edit().putString("theme", mode.key).apply()
        themeState.value = mode
    }

    fun setNoteTextSize(size: Int) {
        val next = size.coerceIn(NoteMarkup.NOTE_TEXT_SIZE_MIN, NoteMarkup.NOTE_TEXT_SIZE_MAX)
        uiPrefs.edit().putInt("text_size", next).apply()
        textSizeState.value = next
    }

    fun exportArchive(context: Context) {
        if (archiveState.value.busy) return
        viewModelScope.launch(Dispatchers.IO) {
            archiveState.value = ArchiveExportState(busy = true)
            try {
                val app = getApplication<Application>()
                val result = NoteArchiveExport.build(app.filesDir, app.cacheDir, dao.allNotes())
                withContext(Dispatchers.Main) {
                    NoteArchiveExport.share(context, result.file)
                }
                archiveState.value = ArchiveExportState(
                    message = "Архив: заметок ${result.noteCount}, задач ${result.taskCount}, корзина ${result.trashCount}",
                )
            } catch (error: Exception) {
                archiveState.value = ArchiveExportState(error = error.message ?: "Не удалось собрать архив")
            }
        }
    }

    private suspend fun persistNote(entity: NoteEntity) {
        val written = entity.copy(body = NoteMarkup.canonical(entity.body))
        dao.upsertNote(written)
        vault.writeNote(written)
    }

    fun saveNote(id: String, title: String, body: String, pinned: Boolean? = null) {
        val trimmedTitle = title.trim()
        val trimmedBody = NoteMarkup.canonical(body)
        val known = notes.value.firstOrNull { it.id == id }
        val pin = pinned ?: known?.pinned == true
        if (known == null && trimmedTitle.isEmpty() && trimmedBody.isEmpty()) return
        if (known != null && known.title == trimmedTitle && known.body.trim() == trimmedBody && known.pinned == pin) return
        val now = System.currentTimeMillis()
        val createdAt = known?.createdAt ?: now
        pendingNotePersists.incrementAndGet()
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val latest = dao.findNote(id)
                if (latest?.trashed == true) return@launch
                if (latest != null &&
                    !NoteSync.shouldOverwrite(
                        knownUpdatedAt = known?.updatedAt ?: 0L,
                        storedUpdatedAt = latest.updatedAt,
                        incomingBody = trimmedBody,
                        storedBody = latest.body,
                    )
                ) {
                    return@launch
                }
                val base = latest ?: NoteEntity(id, createdAt, now, trimmedTitle, trimmedBody, false, pin)
                persistNote(
                    base.copy(
                        createdAt = createdAt,
                        updatedAt = now,
                        title = trimmedTitle,
                        body = trimmedBody,
                        trashed = false,
                        pinned = pin,
                    ),
                )
            } finally {
                pendingNotePersists.decrementAndGet()
            }
        }
    }

    fun noteMediaFile(id: String, name: String): File = vault.noteMediaFile(id, name)

    fun listNoteMedia(id: String): List<File> = vault.listNoteMedia(id)

    fun resolveNoteAttachment(id: String, href: String): File? =
        app.notex.attachments.NoteAttachments.resolveLocal(vault, id, href)

    fun attachNoteImage(id: String, uri: Uri, onReady: (String) -> Unit, onError: (String) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            try {
                val app = getApplication<Application>()
                val type = app.contentResolver.getType(uri).orEmpty()
                val ext = when {
                    type.contains("png") -> "png"
                    type.contains("webp") -> "webp"
                    type.contains("gif") -> "gif"
                    else -> "jpg"
                }
                val tmp = File(app.cacheDir, "note-import.$ext")
                app.contentResolver.openInputStream(uri)?.use { input ->
                    tmp.outputStream().use { input.copyTo(it) }
                } ?: error("Не удалось прочитать файл")
                val name = vault.copyNoteMedia(id, tmp, ext) ?: error("Не удалось сохранить фото")
                tmp.delete()
                withContext(Dispatchers.Main) { onReady(name) }
            } catch (error: Exception) {
                withContext(Dispatchers.Main) { onError(error.message ?: "Фото не добавлено") }
            }
        }
    }

    fun trashNote(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = dao.findNote(id) ?: return@launch
            if (current.trashed) return@launch
            val now = System.currentTimeMillis()
            persistNote(current.copy(trashed = true, trashedAt = now, updatedAt = now))
        }
    }

    fun restoreNote(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = dao.findNote(id) ?: return@launch
            if (!current.trashed) return@launch
            persistNote(
                current.copy(
                    trashed = false,
                    trashedAt = 0L,
                    originKey = "",
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun deleteNote(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            dao.deleteNote(id)
            vault.deleteNote(id)
            TrashPurge.markId(getApplication<Application>().filesDir, id)
            syncIfVerified()
        }
    }

    fun emptyTrash() {
        viewModelScope.launch(Dispatchers.IO) {
            dao.allNotes().filter { it.trashed }.forEach { note ->
                dao.deleteNote(note.id)
                vault.deleteNote(note.id)
            }
            TrashPurge.markAll(getApplication<Application>().filesDir)
            syncIfVerified()
        }
    }

    fun ensureTask(id: String) {
        if (id.isBlank() || id == "new") return
        viewModelScope.launch(Dispatchers.IO) {
            if (dao.findNote(id) != null) return@launch
            val now = System.currentTimeMillis()
            persistNote(
                NoteEntity(
                    id = id,
                    createdAt = now,
                    updatedAt = now,
                    title = "",
                    body = "",
                    trashed = false,
                    kind = NoteKinds.TASK,
                    status = TaskMeta.OPEN,
                ),
            )
        }
    }

    fun saveTask(id: String, title: String, body: String, status: String, due: String, tags: List<String>) {
        val trimmedTitle = title.trim()
        val dueNorm = TaskMeta.normalizeDue(due)
        val statusNorm = TaskMeta.normalizeStatus(status)
        val tagsNorm = TaskMeta.store(tags)
        viewModelScope.launch(Dispatchers.IO) {
            val latest = dao.findNote(id)
            if (latest?.trashed == true) return@launch
            if (latest != null &&
                latest.title == trimmedTitle &&
                latest.body.trim() == body.trim() &&
                latest.status == statusNorm &&
                latest.due == dueNorm &&
                latest.tags == tagsNorm
            ) {
                return@launch
            }
            val now = System.currentTimeMillis()
            persistNote(
                NoteEntity(
                    id = id,
                    createdAt = latest?.createdAt ?: now,
                    updatedAt = now,
                    title = trimmedTitle,
                    body = body.trimEnd(),
                    trashed = false,
                    pinned = latest?.pinned == true,
                    kind = NoteKinds.TASK,
                    status = statusNorm,
                    due = dueNorm,
                    tags = tagsNorm,
                    originKey = latest?.originKey.orEmpty(),
                ),
            )
        }
    }

    fun cycleTaskStatus(id: String) {
        viewModelScope.launch(Dispatchers.IO) {
            val current = dao.findNote(id) ?: return@launch
            if (current.kind != NoteKinds.TASK || current.trashed) return@launch
            persistNote(
                current.copy(
                    status = TaskMeta.nextStatus(current.status),
                    updatedAt = System.currentTimeMillis(),
                ),
            )
        }
    }

    fun saveS3(config: S3Config) {
        s3Prefs.save(config)
        s3State.value = s3State.value.copy(config = s3Prefs.load(), error = null)
    }

    fun clearS3Secrets() {
        s3Prefs.clearSecrets()
        s3State.value = S3State(config = s3Prefs.load(), lastSync = s3Prefs.lastSync())
    }

    fun checkS3(config: S3Config = s3State.value.config) {
        viewModelScope.launch(Dispatchers.IO) {
            s3Prefs.save(config)
            val saved = s3Prefs.load()
            s3State.value = s3State.value.copy(config = saved, checking = true, error = null, message = null, check = null)
            val result = try {
                S3Check.run(
                    S3Client(saved),
                    saved,
                    token = UUID.randomUUID().toString().take(8),
                    nowSeconds = System.currentTimeMillis() / 1000,
                )
            } catch (error: Exception) {
                S3CheckResult(false, listOf(app.notex.sync.S3CheckStep("Подключение", false, error.message ?: "ошибка")))
            }
            val now = System.currentTimeMillis()
            if (result.ok) s3Prefs.setVerified(result.fingerprint, now) else s3Prefs.setVerified("", 0L)
            s3State.value = s3State.value.copy(
                checking = false,
                check = result,
                verifiedFingerprint = if (result.ok) result.fingerprint else "",
                verifiedAt = if (result.ok) now else 0L,
                message = if (result.ok) result.message else null,
                error = if (result.ok) null else "Проверка не пройдена — синхронизация выключена",
            )
        }
    }

    fun pullS3() {
        maybeAutoS3(force = true)
    }

    private fun maybeAutoS3(force: Boolean = false) {
        val state = s3State.value
        if (!S3AutoSync.shouldRun(state.verified, state.busy || s3Running.get(), state.lastSync, System.currentTimeMillis(), force)) {
            return
        }
        syncS3()
    }

    private fun syncIfVerified() {
        val state = s3State.value
        if (S3Check.isVerified(state.config, state.verifiedFingerprint)) syncS3()
    }

    fun syncS3() {
        val saved = s3State.value.config
        if (!S3Check.isVerified(saved, s3State.value.verifiedFingerprint)) {
            s3State.value = s3State.value.copy(error = "Сначала проверьте подключение S3 в Настройках")
            return
        }
        if (!s3Running.compareAndSet(false, true)) return
        viewModelScope.launch(Dispatchers.IO) {
            s3State.value = s3State.value.copy(busy = true, error = null, message = null)
            try {
                var waits = 0
                while (pendingNotePersists.get() > 0 && waits < 200) {
                    delay(25)
                    waits += 1
                }
                val settings = if (saved.mode == S3Mode.VAULT_FOLDER) {
                    AppSettingsSync.encode(themeState.value.key, textSizeState.value)
                } else {
                    null
                }
                val files = getApplication<Application>().filesDir
                val pending = TrashPurge.read(files)
                val report = S3Sync(S3Client(saved), files).sync(
                    saved,
                    S3PushPayload(
                        notes = dao.allNotes(),
                        settings = settings,
                        purgeTrash = pending.all,
                        purgeNoteIds = pending.ids,
                    ),
                )
                if (saved.mode != S3Mode.VAULT_FOLDER || (saved.syncDeletions && report.purgeApplied)) {
                    TrashPurge.clear(files)
                }
                if (report.notes.isNotEmpty()) {
                    dao.upsertNotes(NoteSync.mergeAfterSync(report.notes, dao.allNotes()))
                }
                if (saved.mode == S3Mode.VAULT_FOLDER) {
                    report.extras[AppSettingsSync.RELATIVE]?.let { bytes ->
                        AppSettingsSync.decode(bytes)?.let { snapshot ->
                            setThemeMode(ThemeMode.from(snapshot.theme))
                            setNoteTextSize(snapshot.textSize)
                        }
                    }
                }
                val done = System.currentTimeMillis()
                s3Prefs.setLastSync(done)
                s3State.value = s3State.value.copy(busy = false, lastSync = done, message = report.message)
            } catch (error: Exception) {
                s3State.value = s3State.value.copy(busy = false, error = error.message ?: "Синхронизация не выполнена")
            } finally {
                s3Running.set(false)
            }
        }
    }

    private companion object {
        const val START_NOTE_SEEDED = "start_note_seeded"
    }
}
