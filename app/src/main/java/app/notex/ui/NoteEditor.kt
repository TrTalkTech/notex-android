package app.notex.ui

import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts.PickVisualMedia
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewResponder
import androidx.compose.foundation.relocation.bringIntoViewResponder
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Image
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.filled.Title
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.zIndex
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.ParagraphStyle
import androidx.compose.ui.text.PlatformParagraphStyle
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextIndent
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import app.notex.NoteViewModel
import app.notex.attachments.DocumentKinds
import app.notex.attachments.NoteAttachments
import app.notex.notes.ChecklistSortResult
import app.notex.notes.NoteChecklistSort
import app.notex.notes.LineCaret
import app.notex.notes.NoteBlock
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMark
import app.notex.notes.NoteMarkup
import app.notex.notes.NotePdf
import app.notex.notes.NoteSync
import app.notex.notes.NotePage
import app.notex.notes.NoteRun
import app.notex.notes.NoteStyle
import app.notex.notes.plain
import coil.compose.AsyncImage
import java.io.File
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.UUID
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

@OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    ExperimentalLayoutApi::class,
)
@Composable
internal fun NoteScreen(
    model: NoteViewModel,
    id: String,
    onBack: () -> Unit,
    onNewNote: () -> Unit,
) {
    val notes by model.notes.collectAsState()
    val existing = notes.firstOrNull { it.id == id }
    val stableId = remember(id) { if (id == "new") UUID.randomUUID().toString() else id }
    var title by remember(id) { mutableStateOf(existing?.title.orEmpty()) }
    var page by remember(id) { mutableStateOf(NoteMarkup.parse(existing?.body.orEmpty())) }
    var filled by remember(id) { mutableStateOf(existing != null || id == "new") }
    var appliedUpdatedAt by remember(id) { mutableLongStateOf(0L) }
    var pinned by remember(id) { mutableStateOf(existing?.pinned == true) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var sortRequest by remember(id) { mutableIntStateOf(0) }
    var linkDraft by remember { mutableStateOf<LinkDraft?>(null) }
    var confirmDropTable by remember { mutableStateOf<Int?>(null) }
    var activeBlock by remember { mutableIntStateOf(0) }
    var viewingFile by remember { mutableStateOf<File?>(null) }
    var mediaEpoch by remember(id) { mutableIntStateOf(0) }
    val undo = remember(id) { mutableStateListOf<NotePage>() }
    val redo = remember(id) { mutableStateListOf<NotePage>() }
    var skipPersist by remember(id) { mutableStateOf(false) }
    val moment = existing?.updatedAt ?: remember(id) { System.currentTimeMillis() }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val documentFiles = remember(stableId, existing?.updatedAt, mediaEpoch, page) {
        NoteAttachments.listDocumentFiles(model.listNoteMedia(stableId))
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            model.saveNote(stableId, title, NoteMarkup.serialize(page), pinned)
            model.attachNoteImage(
                stableId,
                uri,
                onReady = { name ->
                    val block = page.blocks.getOrNull(activeBlock)
                    val visual = if (block is NoteBlock.Text) NoteMarkup.visual(block.doc).length else 0
                    pushUndo(undo, redo, page)
                    page = NoteMarkup.insertBlock(page, activeBlock, visual, NoteBlock.Image(name))
                    mediaEpoch += 1
                },
                onError = { error = it },
            )
        }
    }
    fun openAttachment(file: File) {
        if (!file.isFile) {
            error = context.getString(app.notex.R.string.attachment_open_failed)
            return
        }
        if (DocumentKinds.canPreviewInApp(file.name)) {
            viewingFile = file
        } else if (!NoteAttachments.openExternally(context, file)) {
            error = context.getString(app.notex.R.string.attachment_open_failed)
        }
    }
    fun openHref(raw: String) {
        val local = model.resolveNoteAttachment(stableId, raw)
        if (local != null) {
            openAttachment(local)
            return
        }
        runCatching { uriHandler.openUri(raw) }
    }
    LaunchedEffect(id, existing?.updatedAt) {
        val note = existing ?: return@LaunchedEffect
        if (!NoteSync.shouldReload(appliedUpdatedAt, note.updatedAt)) return@LaunchedEffect
        if (NoteSync.shouldReplaceEditor(
                appliedUpdatedAt = appliedUpdatedAt,
                storedUpdatedAt = note.updatedAt,
                localTitle = title,
                localBody = NoteMarkup.serialize(page),
                storedTitle = note.title,
                storedBody = note.body,
            )
        ) {
            title = note.title
            page = NoteMarkup.parse(note.body)
            pinned = note.pinned
        }
        appliedUpdatedAt = note.updatedAt
        filled = true
    }
    fun persist() {
        model.saveNote(stableId, title, NoteMarkup.serialize(page), pinned)
    }
    fun commit(next: NotePage) {
        pushUndo(undo, redo, page)
        page = next
    }
    LaunchedEffect(title, page, pinned) {
        delay(500)
        if (!skipPersist) persist()
    }
    val lifecycle = LocalLifecycleOwner.current
    DisposableEffect(lifecycle, stableId) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && !skipPersist) persist()
        }
        lifecycle.lifecycle.addObserver(observer)
        onDispose {
            lifecycle.lifecycle.removeObserver(observer)
            if (!skipPersist) persist()
        }
    }
    BackHandler {
        persist()
        onBack()
    }
    val density = LocalDensity.current
    val composeIme = WindowInsets.ime.getBottom(density)
    val composeTarget = WindowInsets.imeAnimationTarget.getBottom(density)
    val imeVisible = composeIme >= NoteImeSession.OPEN_PX || composeTarget >= NoteImeSession.OPEN_PX
    var imeState by remember { mutableStateOf(NoteImeState()) }
    LaunchedEffect(composeIme, composeTarget, imeVisible) {
        imeState = NoteImeSession.reduce(
            imeState,
            composeIme,
            composeTarget,
            imeVisible,
            SystemClock.uptimeMillis(),
        )
    }
    LaunchedEffect(imeState.phase) {
        if (imeState.phase != NoteImePhase.Closing) return@LaunchedEffect
        delay(NoteImeSession.CLOSE_HOLD_MS)
        imeState = NoteImeSession.reduce(
            imeState,
            composeIme,
            composeTarget,
            imeVisible,
            SystemClock.uptimeMillis(),
        )
    }
    val imeBottom = imeState.reservePx
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    var editing by remember(id) { mutableStateOf(id == "new") }
    var sealingEdit by remember(id) { mutableStateOf(false) }
    fun requestEditing(want: Boolean) {
        if (want && !NoteDoneGate.allowEnterEdit(sealingEdit)) return
        editing = want
        if (want) sealingEdit = false
    }
    LaunchedEffect(sealingEdit) {
        if (!sealingEdit) return@LaunchedEffect
        delay(NoteDoneGate.SEAL_MS)
        sealingEdit = false
    }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(NOTE_NOTICE_MS)
        notice = null
    }
    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(bottom = with(density) {
                NoteImeSession.columnBottomPad(imeBottom).toDp()
            }),
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .zIndex(1f)
                .background(MaterialTheme.colorScheme.background),
        ) {
        NoteTopBar(
            editing = editing,
            canUndo = undo.size > 0,
            canRedo = redo.size > 0,
            pinned = pinned,
            inTrash = notes.any { it.id == stableId && it.trashed },
            hasNote = notes.any { it.id == stableId },
            hasChecklist = NoteChecklistSort.hasChecklist(page),
            onBack = {
                persist()
                onBack()
            },
            onUndo = {
                if (undo.isNotEmpty()) {
                    redo.add(page)
                    page = undo.removeAt(undo.lastIndex)
                }
            },
            onRedo = {
                if (redo.isNotEmpty()) {
                    undo.add(page)
                    page = redo.removeAt(redo.lastIndex)
                }
            },
            onShare = {
                persist()
                runCatching {
                    NotePdf.share(context, title, NoteMarkup.serialize(page))
                }.onFailure { error = it.message ?: "Не удалось создать PDF" }
            },
            onSort = { sortRequest += 1 },
            onDone = {
                persist()
                sealingEdit = true
                editing = false
                focusManager.clearFocus(force = true)
                keyboard?.hide()
            },
            onPin = { pinned = !pinned },
            onTrash = {
                skipPersist = true
                val inTrash = notes.any { it.id == stableId && it.trashed }
                if (inTrash) model.deleteNote(stableId) else model.trashNote(stableId)
                onBack()
            },
            onRestore = {
                skipPersist = true
                model.restoreNote(stableId)
                onBack()
            },
        )
        }
        val shownError = error
        if (!shownError.isNullOrBlank()) {
            Text(
                shownError,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val shownNotice = notice
        if (!shownNotice.isNullOrBlank()) {
            Text(
                shownNotice,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .padding(horizontal = 20.dp, vertical = 2.dp)
                    .semantics { contentDescription = NOTE_NOTICE_TAG },
                style = MaterialTheme.typography.bodySmall,
            )
        }
        NoteDocument(
            title = title,
            page = page,
            date = noteDate(moment),
            onOpenHref = { raw -> openHref(raw) },
            sortRequest = sortRequest,
            onSortNotice = { notice = it },
            fresh = id == "new",
            noteId = stableId,
            model = model,
            activeBlock = activeBlock,
            onTitle = { title = it },
            onPage = { commit(it) },
            onActive = { activeBlock = it },
            onLink = { draft -> linkDraft = draft },
            onPickImage = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            documentFiles = documentFiles,
            onOpenAttachment = { openAttachment(it) },
            onDropTable = { index ->
                val table = page.blocks.getOrNull(index) as? NoteBlock.Table
                val filledCells = table != null && (table.header + table.rows.flatten()).any { it.plain().isNotBlank() }
                if (filledCells) confirmDropTable = index
                else commit(NoteMarkup.removeBlock(page, index))
            },
            imeOpen = imeState.isOpen,
            editing = editing,
            onEditing = { requestEditing(it) },
            onNewNote = {
                persist()
                onNewNote()
            },
            modifier = Modifier.weight(1f).clipToBounds(),
        )
    }
    val pendingLink = linkDraft
    if (pendingLink != null) {
        LinkDialog(
            draft = pendingLink,
            onDismiss = { linkDraft = null },
            onSave = { href, label ->
                val block = page.blocks.getOrNull(pendingLink.block) as? NoteBlock.Text
                if (block != null) {
                    val edited = NoteMarkup.applyLink(block.doc, pendingLink.start, pendingLink.end, href, label)
                    commit(NoteMarkup.replaceText(page, pendingLink.block, edited.doc))
                }
                linkDraft = null
            },
        )
    }
    val dropIndex = confirmDropTable
    if (dropIndex != null) {
        AlertDialog(
            onDismissRequest = { confirmDropTable = null },
            title = { Text("Убрать таблицу?") },
            text = { Text("Текст в ячейках пропадёт.") },
            confirmButton = {
                TextButton(onClick = {
                    commit(NoteMarkup.removeBlock(page, dropIndex))
                    confirmDropTable = null
                }) { Text("Убрать") }
            },
            dismissButton = { TextButton(onClick = { confirmDropTable = null }) { Text("Отмена") } },
        )
    }
    viewingFile?.takeIf { it.isFile }?.let { file ->
        FileViewerDialog(
            file = file,
            fileName = file.name,
            onBack = { viewingFile = null },
            onOpenExternal = {
                if (!NoteAttachments.openExternally(context, file)) {
                    error = context.getString(app.notex.R.string.attachment_open_failed)
                }
            },
        )
    }
}

private data class LinkDraft(val block: Int, val start: Int, val end: Int, val selected: String)

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun rememberNoteIme(): NoteImeState {
    val density = LocalDensity.current
    val composeIme = WindowInsets.ime.getBottom(density)
    val composeTarget = WindowInsets.imeAnimationTarget.getBottom(density)
    val imeVisible = composeIme >= NoteImeSession.OPEN_PX || composeTarget >= NoteImeSession.OPEN_PX
    var imeState by remember { mutableStateOf(NoteImeState()) }
    LaunchedEffect(composeIme, composeTarget, imeVisible) {
        imeState = NoteImeSession.reduce(
            imeState,
            composeIme,
            composeTarget,
            imeVisible,
            SystemClock.uptimeMillis(),
        )
    }
    LaunchedEffect(imeState.phase) {
        if (imeState.phase != NoteImePhase.Closing) return@LaunchedEffect
        delay(NoteImeSession.CLOSE_HOLD_MS)
        imeState = NoteImeSession.reduce(
            imeState,
            composeIme,
            composeTarget,
            imeVisible,
            SystemClock.uptimeMillis(),
        )
    }
    return imeState
}

/** Notes body editor: checklists, marks, lists, tables, and photos. No note title. */
@Composable
internal fun NoteBodyEditor(
    model: NoteViewModel,
    noteId: String,
    body: String,
    onBody: (String) -> Unit,
    fresh: Boolean,
    imeOpen: Boolean,
    modifier: Modifier = Modifier,
    taskLayout: Boolean = false,
    topContent: (@Composable () -> Unit)? = null,
    bottomContent: (@Composable () -> Unit)? = null,
) {
    var page by remember(noteId) { mutableStateOf(NoteMarkup.parse(body)) }
    var held by remember(noteId) { mutableStateOf(NoteMarkup.canonical(body)) }
    var error by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }
    var linkDraft by remember { mutableStateOf<LinkDraft?>(null) }
    var confirmDropTable by remember { mutableStateOf<Int?>(null) }
    var activeBlock by remember(noteId) { mutableIntStateOf(0) }
    var viewingFile by remember { mutableStateOf<File?>(null) }
    var mediaEpoch by remember(noteId) { mutableIntStateOf(0) }
    val uriHandler = LocalUriHandler.current
    val context = LocalContext.current
    val documentFiles = remember(noteId, mediaEpoch, page) {
        NoteAttachments.listDocumentFiles(model.listNoteMedia(noteId))
    }
    fun commit(next: NotePage) {
        page = next
        val serialized = NoteMarkup.serialize(next)
        held = NoteMarkup.canonical(serialized)
        onBody(serialized)
    }
    fun openAttachment(file: File) {
        if (!file.isFile) {
            error = context.getString(app.notex.R.string.attachment_open_failed)
            return
        }
        if (DocumentKinds.canPreviewInApp(file.name)) {
            viewingFile = file
        } else if (!NoteAttachments.openExternally(context, file)) {
            error = context.getString(app.notex.R.string.attachment_open_failed)
        }
    }
    fun openHref(raw: String) {
        val local = model.resolveNoteAttachment(noteId, raw)
        if (local != null) {
            openAttachment(local)
            return
        }
        runCatching { uriHandler.openUri(raw) }
    }
    val picker = rememberLauncherForActivityResult(PickVisualMedia()) { uri ->
        if (uri != null) {
            model.attachNoteImage(
                noteId,
                uri,
                onReady = { name ->
                    val block = page.blocks.getOrNull(activeBlock)
                    val visual = if (block is NoteBlock.Text) NoteMarkup.visual(block.doc).length else 0
                    commit(NoteMarkup.insertBlock(page, activeBlock, visual, NoteBlock.Image(name)))
                    mediaEpoch += 1
                },
                onError = { error = it },
            )
        }
    }
    LaunchedEffect(body) {
        val incoming = NoteMarkup.canonical(body)
        if (incoming == held) return@LaunchedEffect
        if (incoming != NoteMarkup.canonical(NoteMarkup.serialize(page))) {
            page = NoteMarkup.parse(body)
        }
        held = incoming
    }
    LaunchedEffect(notice) {
        if (notice == null) return@LaunchedEffect
        delay(NOTE_NOTICE_MS)
        notice = null
    }
    Column(modifier) {
        val shownError = error
        if (!shownError.isNullOrBlank()) {
            Text(
                shownError,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 20.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        val shownNotice = notice
        if (!shownNotice.isNullOrBlank()) {
            Text(
                shownNotice,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 2.dp),
                style = MaterialTheme.typography.bodySmall,
            )
        }
        NoteDocument(
            title = "",
            page = page,
            date = "",
            onOpenHref = { raw -> openHref(raw) },
            onSortNotice = { notice = it },
            fresh = fresh,
            noteId = noteId,
            model = model,
            activeBlock = activeBlock,
            onTitle = {},
            onPage = { commit(it) },
            onActive = { activeBlock = it },
            onLink = { linkDraft = it },
            onPickImage = { picker.launch(PickVisualMediaRequest(PickVisualMedia.ImageOnly)) },
            documentFiles = documentFiles,
            onOpenAttachment = { openAttachment(it) },
            onDropTable = { index ->
                val table = page.blocks.getOrNull(index) as? NoteBlock.Table
                val filledCells = table != null && (table.header + table.rows.flatten()).any { it.plain().isNotBlank() }
                if (filledCells) confirmDropTable = index
                else commit(NoteMarkup.removeBlock(page, index))
            },
            imeOpen = imeOpen,
            editing = true,
            onEditing = { _ -> },
            onNewNote = {},
            showHeading = false,
            showNewNote = false,
            taskLayout = taskLayout,
            topContent = topContent,
            bottomContent = bottomContent,
            modifier = if (taskLayout) {
                Modifier.fillMaxSize().clipToBounds()
            } else {
                Modifier.weight(1f).clipToBounds()
            },
        )
    }
    val pendingLink = linkDraft
    if (pendingLink != null) {
        LinkDialog(
            draft = pendingLink,
            onDismiss = { linkDraft = null },
            onSave = { href, label ->
                val block = page.blocks.getOrNull(pendingLink.block) as? NoteBlock.Text
                if (block != null) {
                    val edited = NoteMarkup.applyLink(block.doc, pendingLink.start, pendingLink.end, href, label)
                    commit(NoteMarkup.replaceText(page, pendingLink.block, edited.doc))
                }
                linkDraft = null
            },
        )
    }
    val dropIndex = confirmDropTable
    if (dropIndex != null) {
        AlertDialog(
            onDismissRequest = { confirmDropTable = null },
            title = { Text("Убрать таблицу?") },
            text = { Text("Текст в ячейках пропадёт.") },
            confirmButton = {
                TextButton(onClick = {
                    commit(NoteMarkup.removeBlock(page, dropIndex))
                    confirmDropTable = null
                }) { Text("Убрать") }
            },
            dismissButton = { TextButton(onClick = { confirmDropTable = null }) { Text("Отмена") } },
        )
    }
    viewingFile?.takeIf { it.isFile }?.let { file ->
        FileViewerDialog(
            file = file,
            fileName = file.name,
            onBack = { viewingFile = null },
            onOpenExternal = {
                if (!NoteAttachments.openExternally(context, file)) {
                    error = context.getString(app.notex.R.string.attachment_open_failed)
                }
            },
        )
    }
}

private fun pushUndo(
    undo: androidx.compose.runtime.snapshots.SnapshotStateList<NotePage>,
    redo: androidx.compose.runtime.snapshots.SnapshotStateList<NotePage>,
    current: NotePage,
) {
    undo.add(current)
    while (undo.size > 50) undo.removeAt(0)
    redo.clear()
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NoteDocument(
    title: String,
    page: NotePage,
    date: String,
    onOpenHref: (String) -> Unit = {},
    sortRequest: Int = 0,
    onSortNotice: (String) -> Unit = {},
    fresh: Boolean,
    noteId: String,
    model: NoteViewModel,
    activeBlock: Int,
    onTitle: (String) -> Unit,
    onPage: (NotePage) -> Unit,
    onActive: (Int) -> Unit,
    onLink: (LinkDraft) -> Unit,
    onPickImage: () -> Unit,
    documentFiles: List<File> = emptyList(),
    onOpenAttachment: (File) -> Unit = {},
    onDropTable: (Int) -> Unit,
    imeOpen: Boolean = false,
    editing: Boolean,
    onEditing: (Boolean) -> Unit,
    onNewNote: () -> Unit,
    showHeading: Boolean = true,
    showNewNote: Boolean = true,
    taskLayout: Boolean = false,
    topContent: (@Composable () -> Unit)? = null,
    bottomContent: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val titleFocus = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
    val focusManager = LocalFocusManager.current
    val scroll = rememberScrollState()
    val reveal = remember(scroll) { NoteRevealHost(scroll) }
    var titleField by remember(noteId) { mutableStateOf(TextFieldValue(title)) }
    var titleGate by remember(noteId) { mutableStateOf(NoteTitleTyping.State()) }
    var bodyFocused by remember { mutableStateOf(false) }
    var tableFocused by remember { mutableStateOf(false) }
    var grabFocus by remember { mutableIntStateOf(-1) }
    var grabAtEnd by remember { mutableStateOf(false) }
    var grabLine by remember { mutableIntStateOf(0) }
    var selection by remember { mutableStateOf(TextRange.Zero) }
    var styleEpoch by remember { mutableIntStateOf(0) }
    var rebuildEpoch by remember { mutableIntStateOf(0) }
    var typing by remember { mutableStateOf<NoteStyle?>(null) }
    var chromeBar by remember { mutableStateOf(NoteEditBar.Insert) }
    // Same UX for notes and tasks: format chrome collapsed until Aa / insert actions.
    var formatExpanded by remember(noteId) { mutableStateOf(false) }
    LaunchedEffect(title) {
        if (titleField.composition != null) return@LaunchedEffect
        if (titleField.text != title) {
            titleField = TextFieldValue(title, TextRange(title.length))
        }
    }
    LaunchedEffect(fresh) {
        if (fresh) {
            onEditing(true)
            if (showHeading) {
                titleFocus.requestFocus()
                keyboard?.show()
            } else {
                grabFocus = 0
                grabLine = 0
                grabAtEnd = false
                keyboard?.show()
            }
        }
    }
    LaunchedEffect(editing) {
        if (!editing) {
            chromeBar = NoteEditBar.Insert
            formatExpanded = false
            bodyFocused = false
            tableFocused = false
        }
    }
    val titleStyle = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = colors.onSurface,
    )
    val active = page.blocks.getOrNull(activeBlock)
    val activeDoc = (active as? NoteBlock.Text)?.doc
    val compactChrome = editing && !tableFocused && chromeBar != NoteEditBar.Format
    Column(modifier.fillMaxSize().clipToBounds()) {
        @Composable
        fun DocumentBlocks() {
            page.blocks.forEachIndexed { index, block ->
                when (block) {
                    is NoteBlock.Text -> NoteTextBlock(
                        doc = block.doc,
                        selection = if (index == activeBlock) selection else TextRange.Zero,
                        typing = if (index == activeBlock) typing else null,
                        onDoc = { next, range ->
                            val nextPage = NoteMarkup.replaceText(page, index, next)
                            val focus = focusAfterEdit(page, nextPage, index)
                            onActive(focus)
                            val vis = (nextPage.blocks.getOrNull(focus) as? NoteBlock.Text)?.doc
                                ?.let { NoteMarkup.visual(it) }.orEmpty()
                            selection = range.clamp(vis.length)
                            typing = null
                            val focusedDoc = (nextPage.blocks.getOrNull(focus) as? NoteBlock.Text)?.doc
                            if (focusedDoc != null) {
                                grabLine = NoteMarkup.lineIndexAt(focusedDoc, range.end.coerceIn(0, vis.length))
                            }
                            if (focus != index) grabFocus = focus
                            onPage(nextPage)
                        },
                        onSelection = { range, style ->
                            onActive(index)
                            selection = TextRange(
                                NoteMarkup.snapCaret(block.doc, range.start),
                                NoteMarkup.snapCaret(block.doc, range.end),
                            )
                            typing = style
                        },
                        onFocus = {
                            onActive(index)
                            bodyFocused = true
                            tableFocused = false
                            onEditing(true)
                        },
                        editing = editing,
                        grabFocus = grabFocus == index,
                        grabAtEnd = grabFocus == index && grabAtEnd,
                        grabLine = if (grabFocus == index) grabLine else 0,
                        onGrabbed = { grabFocus = -1; grabAtEnd = false },
                        styleEpoch = if (index == activeBlock) styleEpoch else 0,
                        rebuildEpoch = if (index == activeBlock) rebuildEpoch else 0,
                        reveal = reveal,
                        imeOpen = imeOpen,
                        isLast = false,
                        onOpenHref = onOpenHref,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    is NoteBlock.Image -> {
                        val file = model.noteMediaFile(noteId, block.name)
                        AsyncImage(
                            model = file,
                            contentDescription = block.alt.ifBlank { "Фото" },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp)
                                .heightIn(max = 280.dp)
                                .combinedClickable(
                                    onClick = {
                                        onActive(index)
                                        if (file.isFile) onOpenAttachment(file)
                                    },
                                    onLongClick = { onPage(NoteMarkup.removeBlock(page, index)) },
                                ),
                        )
                        if (block.alt.isNotBlank()) {
                            Text(
                                block.alt,
                                color = colors.onSurfaceVariant,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(bottom = 8.dp),
                            )
                        }
                    }
                    is NoteBlock.Table -> NoteTableBlock(
                        table = block,
                        onTable = { onPage(NoteMarkup.replaceBlock(page, index, it)) },
                        onFocus = {
                            onActive(index)
                            tableFocused = true
                            bodyFocused = false
                        },
                        onLeave = {
                            val ensured = NoteMarkup.ensureTrailingText(page)
                            val focus = textIndexAtOrAfter(ensured, index + 1)
                            if (ensured != page) onPage(ensured)
                            onActive(focus)
                            grabFocus = focus
                            bodyFocused = true
                            tableFocused = false
                        },
                    )
                    is NoteBlock.Rule -> NoteRuleBlock(
                        onRemove = { onPage(NoteMarkup.removeBlock(page, index)) },
                    )
                }
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .heightIn(min = if (taskLayout) 48.dp else 280.dp)
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = null,
                        onClick = {
                            val ensured = NoteMarkup.ensureTrailingText(page)
                            val last = ensured.blocks.indexOfLast { it is NoteBlock.Text }
                            if (ensured != page) onPage(ensured)
                            val at = if (last >= 0) last else 0
                            val doc = (ensured.blocks.getOrNull(at) as? NoteBlock.Text)?.doc
                            if (doc != null) {
                                selection = TextRange(NoteMarkup.caretAtLastLineEnd(doc))
                                grabLine = doc.lines.lastIndex
                            }
                            onActive(at)
                            grabFocus = at
                            grabAtEnd = true
                            bodyFocused = true
                            tableFocused = false
                            onEditing(true)
                        },
                    ),
            )
        }
        fun pushFormatted(next: NoteDoc, range: TextRange) {
            val vis = NoteMarkup.visual(next)
            selection = TextRange(
                NoteMarkup.snapCaret(next, range.start),
                NoteMarkup.snapCaret(next, range.end),
            ).clamp(vis.length)
            typing = null
            styleEpoch += 1
            onPage(NoteMarkup.replaceText(page, activeBlock, next))
        }
        fun lineFmt(compact: Boolean = true, transform: (NoteDoc, TextRange) -> Pair<NoteDoc, Int>) {
            val doc = activeDoc ?: return
            applyLineFormat(doc, selection, { next, range ->
                pushFormatted(next, range)
                if (compact) {
                    chromeBar = NoteEditBar.Marks
                    keyboard?.show()
                }
            }, transform)
        }
        fun markFmt(mark: NoteMark, compact: Boolean = true) {
            val doc = activeDoc ?: return
            applyMark(doc, selection, typing, mark, { typing = it }, { next, range ->
                pushFormatted(next, range)
            })
            if (compact) {
                chromeBar = NoteEditBar.Marks
                keyboard?.show()
            }
        }
        fun openLink() {
            val doc = activeDoc ?: return
            val vis = NoteMarkup.visual(doc)
            val from = selection.start.coerceIn(0, vis.length)
            val to = selection.end.coerceIn(0, vis.length)
            onLink(LinkDraft(activeBlock, from, to, vis.substring(minOf(from, to), maxOf(from, to))))
        }
        fun sortChecklist() {
            val doc = activeDoc
            if (!editing || !bodyFocused || doc == null) {
                onSortNotice(NOTE_SORT_NEED_CARET)
                return
            }
            when (val result = NoteChecklistSort.sort(doc, selection.end)) {
                is ChecklistSortResult.Sorted -> {
                    rebuildEpoch += 1
                    pushFormatted(result.doc, TextRange(result.caret))
                    grabLine = NoteMarkup.lineIndexAt(result.doc, result.caret)
                    grabAtEnd = false
                    grabFocus = activeBlock
                    onSortNotice(NOTE_SORT_DONE)
                }
                is ChecklistSortResult.AlreadySorted -> onSortNotice(NOTE_SORT_ALREADY)
                is ChecklistSortResult.NoChecklist -> onSortNotice(NOTE_SORT_NO_CHECKS)
                ChecklistSortResult.NotInList -> onSortNotice(NOTE_SORT_NEED_CARET)
            }
        }
        LaunchedEffect(sortRequest) {
            if (sortRequest > 0) sortChecklist()
        }
        fun insertTable() {
            val next = NoteMarkup.insertBlock(page, activeBlock, selection.start, NoteMarkup.blankTable())
            onPage(next)
            val tableAt = next.blocks.indexOfFirst { it is NoteBlock.Table }
            onActive(if (tableAt >= 0) tableAt else activeBlock)
            tableFocused = true
            bodyFocused = false
        }
        Column(
            Modifier
                .weight(1f)
                .onGloballyPositioned { coords ->
                    reveal.viewportHeight = coords.size.height
                    reveal.viewportWindowY = coords.positionInWindow().y
                }
                .clipToBounds()
                .graphicsLayer { clip = true }
                .verticalScroll(scroll)
                .bringIntoViewResponder(
                    remember(scroll) {
                        object : BringIntoViewResponder {
                            override fun calculateRectForParent(localRect: Rect): Rect {
                                val y = scroll.value.toFloat()
                                return Rect(0f, y, 1f, y + 1f)
                            }
                            override suspend fun bringChildIntoView(localRect: () -> Rect?) = Unit
                        }
                    },
                )
                .padding(horizontal = if (taskLayout) 16.dp else 20.dp),
        ) {
            if (taskLayout) {
                topContent?.invoke()
                NoteAttachmentChips(
                    files = documentFiles,
                    onOpen = onOpenAttachment,
                )
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 160.dp)
                        .border(1.dp, noteChromeStroke(), RoundedCornerShape(16.dp))
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                ) {
                    DocumentBlocks()
                }
                bottomContent?.invoke()
            } else {
                if (showHeading) BasicTextField(
                    value = titleField,
                    onValueChange = { value ->
                        val step = NoteTitleTyping.reduce(titleGate, title, value.text)
                        val composing = value.composition?.takeIf { it.length > 0 } != null
                        if (!step.focusBody && NoteFieldEcho.shouldDeferDocCommit(composing)) {
                            titleField = value
                            return@BasicTextField
                        }
                        titleGate = step.state
                        titleField = TextFieldValue(step.field, TextRange(step.field.length))
                        val tail = step.insert
                        if (tail != null) {
                            val firstIndex = page.blocks.indexOfFirst { it is NoteBlock.Text }
                            val first = page.blocks.getOrNull(firstIndex) as? NoteBlock.Text
                            if (first != null) {
                                val placed = NoteTitleTyping.insertTail(first.doc, tail)
                                onPage(NoteMarkup.replaceText(page, firstIndex, placed.doc))
                                val row = placed.line.coerceIn(0, placed.doc.lines.lastIndex)
                                val local = placed.offset.coerceIn(0, placed.doc.lines[row].plain().length)
                                selection = TextRange(NoteMarkup.visualOffset(placed.doc, row, local))
                                grabLine = row
                                grabAtEnd = local >= placed.doc.lines[row].plain().length
                            }
                        }
                        if (step.title != null && step.title != title) onTitle(step.title)
                        if (step.focusBody) {
                            onActive(0)
                            if (tail == null) {
                                grabLine = 0
                                grabAtEnd = false
                                selection = TextRange(0)
                            }
                            grabFocus = 0
                            focusManager.clearFocus(force = true)
                            keyboard?.show()
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp)
                        .focusRequester(titleFocus)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown || event.key != Key.Enter) {
                                return@onPreviewKeyEvent false
                            }
                            val step = NoteTitleTyping.reduce(titleGate, title, titleField.text + "\n")
                            titleGate = step.state
                            titleField = TextFieldValue(step.field, TextRange(step.field.length))
                            if (step.title != null && step.title != title) onTitle(step.title)
                            onActive(0)
                            grabLine = 0
                            grabAtEnd = false
                            selection = TextRange(0)
                            grabFocus = 0
                            focusManager.clearFocus(force = true)
                            keyboard?.show()
                            true
                        }
                        .onFocusChanged {
                            if (it.isFocused && !titleGate.leaving) onEditing(true)
                            if (it.isFocused && titleGate.leaving) titleGate = NoteTitleTyping.State()
                        },
                    textStyle = titleStyle,
                    singleLine = false,
                    readOnly = !editing,
                    cursorBrush = SolidColor(if (editing) colors.onSurface else Color.Transparent),
                    keyboardOptions = KeyboardOptions(
                        capitalization = KeyboardCapitalization.Sentences,
                        imeAction = ImeAction.Next,
                    ),
                    keyboardActions = KeyboardActions(
                        onNext = {
                            onActive(0)
                            grabFocus = 0
                            grabLine = 0
                            grabAtEnd = false
                            keyboard?.show()
                        },
                    ),
                    decorationBox = { inner ->
                        Box(Modifier.fillMaxWidth()) {
                            if (titleField.text.isEmpty()) {
                                Text("Заголовок", style = titleStyle, color = colors.onSurfaceVariant)
                            }
                            inner()
                        }
                    },
                )
                if (showHeading) Text(
                    date,
                    color = colors.onSurfaceVariant,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                    modifier = Modifier.padding(top = 6.dp, bottom = 16.dp),
                )
                NoteAttachmentChips(
                    files = documentFiles,
                    onOpen = onOpenAttachment,
                )
                DocumentBlocks()
            }
        }
        if (compactChrome) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .background(colors.background),
            ) {
                when {
                    !formatExpanded -> {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 8.dp),
                            horizontalArrangement = Arrangement.End,
                        ) {
                            CapsuleAa(onClick = {
                                formatExpanded = true
                                chromeBar = NoteEditBar.Insert
                            })
                        }
                    }
                    chromeBar == NoteEditBar.Marks && activeDoc != null -> NoteMarksCapsule(
                        doc = activeDoc,
                        selection = selection.clamp(NoteMarkup.visual(activeDoc).length),
                        typing = typing,
                        onBold = { markFmt(NoteMark.Bold, compact = false) },
                        onItalic = { markFmt(NoteMark.Italic, compact = false) },
                        onUnderline = { markFmt(NoteMark.Underline, compact = false) },
                        onStrike = { markFmt(NoteMark.Strike, compact = false) },
                        onLink = { openLink() },
                        onLists = { chromeBar = NoteEditBar.Lists },
                    )
                    chromeBar == NoteEditBar.Lists && activeDoc != null -> NoteListsCapsule(
                        doc = activeDoc,
                        selection = selection.clamp(NoteMarkup.visual(activeDoc).length),
                        onOutdent = { lineFmt(compact = false) { from, range -> NoteMarkup.changeIndent(from, range.start, range.end, -1) } },
                        onIndent = { lineFmt(compact = false) { from, range -> NoteMarkup.changeIndent(from, range.start, range.end, 1) } },
                        onChecklist = { lineFmt(compact = false) { from, range -> NoteMarkup.cycleCheck(from, range.start, range.end) } },
                        onMarks = { chromeBar = NoteEditBar.Marks },
                    )
                    else -> NoteInsertCapsule(
                        onAa = {
                            chromeBar = NoteEditBar.Format
                            keyboard?.hide()
                        },
                        onChecklist = { lineFmt(compact = false) { from, range -> NoteMarkup.cycleCheck(from, range.start, range.end) } },
                        onTable = { insertTable() },
                        onAttach = onPickImage,
                        onCollapse = {
                            formatExpanded = false
                            chromeBar = NoteEditBar.Insert
                        },
                    )
                }
            }
        }
        when {
            !editing && !tableFocused -> NoteViewDock(
                showNew = showNewNote,
                onChecklist = {
                    val (next, index) = NoteMarkup.insertChecklistAtEnd(page)
                    onPage(next)
                    val doc = (next.blocks.getOrNull(index) as? NoteBlock.Text)?.doc
                    if (doc != null) {
                        selection = TextRange(NoteMarkup.caretAtLastLineEnd(doc))
                        grabLine = doc.lines.lastIndex
                    }
                    onActive(index)
                    grabFocus = index
                    grabAtEnd = true
                    onEditing(true)
                    chromeBar = NoteEditBar.Insert
                    formatExpanded = true
                    keyboard?.show()
                },
                onAttach = {
                    onEditing(true)
                    chromeBar = NoteEditBar.Insert
                    formatExpanded = true
                    onPickImage()
                },
                onNewNote = onNewNote,
            )
            tableFocused && active is NoteBlock.Table -> { }
            editing && chromeBar == NoteEditBar.Format && activeDoc != null -> NoteFormatSheet(
                doc = activeDoc,
                selection = selection.clamp(NoteMarkup.visual(activeDoc).length),
                typing = typing,
                onClose = {
                    chromeBar = NoteEditBar.Insert
                    formatExpanded = false
                    keyboard?.show()
                },
                onKind = { kind -> lineFmt(compact = false) { from, range -> NoteMarkup.setParagraphKind(from, range.start, range.end, kind) } },
                onBold = { markFmt(NoteMark.Bold, compact = false) },
                onItalic = { markFmt(NoteMark.Italic, compact = false) },
                onUnderline = { markFmt(NoteMark.Underline, compact = false) },
                onStrike = { markFmt(NoteMark.Strike, compact = false) },
                onMono = { lineFmt(compact = false) { from, range -> NoteMarkup.toggleMono(from, range.start, range.end) } },
                onBullet = { lineFmt(compact = false) { from, range -> NoteMarkup.toggleList(from, range.start, range.end, NoteLineKind.Bullet) } },
                onNumber = { lineFmt(compact = false) { from, range -> NoteMarkup.toggleList(from, range.start, range.end, NoteLineKind.Number) } },
                onOutdent = { lineFmt(compact = false) { from, range -> NoteMarkup.changeIndent(from, range.start, range.end, -1) } },
                onIndent = { lineFmt(compact = false) { from, range -> NoteMarkup.changeIndent(from, range.start, range.end, 1) } },
                onChecklist = { lineFmt(compact = false) { from, range -> NoteMarkup.cycleCheck(from, range.start, range.end) } },
            )
        }
        if (tableFocused && active is NoteBlock.Table) {
            TableBar(
                table = active,
                onTable = { onPage(NoteMarkup.replaceBlock(page, activeBlock, it)) },
                onRemove = { onDropTable(activeBlock) },
            )
        }
    }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun NoteTextBlock(
    doc: NoteDoc,
    selection: TextRange,
    typing: NoteStyle?,
    onDoc: (NoteDoc, TextRange) -> Unit,
    onSelection: (TextRange, NoteStyle?) -> Unit,
    onFocus: () -> Unit,
    grabFocus: Boolean = false,
    grabAtEnd: Boolean = false,
    grabLine: Int = 0,
    onGrabbed: () -> Unit = {},
    styleEpoch: Int = 0,
    rebuildEpoch: Int = 0,
    reveal: NoteRevealHost? = null,
    imeOpen: Boolean = false,
    isLast: Boolean = false,
    editing: Boolean = true,
    onOpenHref: (String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val textSp = LocalNoteTextSizeSp.current
    var localGrab by remember { mutableIntStateOf(-1) }
    LaunchedEffect(grabFocus, grabLine, grabAtEnd, doc.lines.size) {
        if (!grabFocus) return@LaunchedEffect
        val last = doc.lines.lastIndex.coerceAtLeast(0)
        localGrab = if (grabAtEnd) last else grabLine.coerceIn(0, last)
        delay(1)
        onGrabbed()
    }
    fun emit(caret: LineCaret, grabFocus: Boolean = true) {
        val vis = NoteMarkup.visualOffset(caret.doc, caret.line, caret.offset)
        // Checkbox taps must flip state without stealing focus / entering edit mode.
        if (grabFocus && caret.line != localGrab) localGrab = caret.line
        onDoc(caret.doc, TextRange(vis))
    }
    Column(modifier) {
        val lines = doc.lines.ifEmpty { listOf(NoteLine()) }
        lines.forEachIndexed { index, line ->
            val padTop = when {
                index == 0 -> 0.dp
                NoteMarkup.isListKind(line.kind) && NoteMarkup.isListKind(lines[index - 1].kind) -> 4.dp
                NoteMarkup.isListKind(line.kind) != NoteMarkup.isListKind(lines[index - 1].kind) -> 10.dp
                else -> 6.dp
            }
            key(index) {
                NoteLineEditor(
                    doc = if (doc.lines.isEmpty()) NoteDoc(lines) else doc,
                    index = index,
                    line = line,
                    textSp = textSp,
                    linkColor = noteLinkColor(),
                    editing = editing,
                    typing = typing,
                    styleEpoch = styleEpoch,
                    rebuildEpoch = rebuildEpoch,
                    grab = localGrab == index,
                    grabOffset = if (grabAtEnd && index == lines.lastIndex) {
                        line.plain().length
                    } else {
                        NoteMarkup.localOffsetAt(doc, selection.end)
                            .takeIf { NoteMarkup.lineIndexAt(doc, selection.end) == index }
                            ?: line.plain().length
                    },
                    onGrabbed = { if (localGrab == index) localGrab = -1 },
                    onFocusLine = {
                        onFocus()
                        val vis = NoteMarkup.visualOffset(doc, index, 0)
                        onSelection(TextRange(vis), typing)
                    },
                    onCaret = { local ->
                        onFocus()
                        val vis = NoteMarkup.visualOffset(doc, index, local)
                        onSelection(TextRange(vis), typing)
                    },
                    onCommit = { caret, grabFocus -> emit(caret, grabFocus) },
                    onOpenHref = onOpenHref,
                    reveal = reveal,
                    imeOpen = imeOpen,
                    modifier = Modifier.fillMaxWidth().padding(top = padTop),
                )
            }
        }
    }
}

@Composable
private fun NoteLineEditor(
    doc: NoteDoc,
    index: Int,
    line: NoteLine,
    textSp: Int,
    linkColor: Color,
    editing: Boolean,
    typing: NoteStyle?,
    styleEpoch: Int,
    rebuildEpoch: Int,
    grab: Boolean,
    grabOffset: Int,
    onGrabbed: () -> Unit,
    onFocusLine: () -> Unit,
    onCaret: (Int) -> Unit,
    onCommit: (LineCaret, grabFocus: Boolean) -> Unit,
    onOpenHref: (String) -> Unit,
    reveal: NoteRevealHost? = null,
    imeOpen: Boolean = false,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    val focus = remember { FocusRequester() }
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val revealScope = rememberCoroutineScope()
    var fieldWindowY by remember { mutableFloatStateOf(0f) }
    var laidOut by remember { mutableStateOf<TextLayoutResult?>(null) }
    var consumeLinkTap by remember { mutableStateOf(false) }
    val annotated = remember(line, textSp, linkColor, colors.onSurface) {
        noteLineAnnotated(line, textSp, linkColor, colors.onSurface)
    }
    var field by remember { mutableStateOf(TextFieldValue(annotated)) }
    var seenEpoch by remember { mutableIntStateOf(styleEpoch) }
    var seenRebuild by remember { mutableIntStateOf(rebuildEpoch) }
    val plain = line.plain()
    LaunchedEffect(plain, annotated, grab, styleEpoch, rebuildEpoch) {
        if (rebuildEpoch != seenRebuild) {
            // Lines were reordered (checklist sort): the field's text belongs to whatever
            // line used to sit at this index, so it must not be rescued as an IME buffer.
            seenRebuild = rebuildEpoch
            seenEpoch = styleEpoch
            val at = if (grab) grabOffset else field.selection.end
            field = TextFieldValue(annotated, TextRange(at.coerceIn(0, annotated.length)))
            return@LaunchedEffect
        }
        // Keep Yandex composition only while this line still matches the IME buffer.
        // After Enter the document line is already split — stale composition must not
        // pin the old string (and duplicate the tail onto the new item).
        if (field.composition != null && styleEpoch == seenEpoch && field.text == plain) {
            return@LaunchedEffect
        }
        if (styleEpoch != seenEpoch) {
            val incoming = NoteMarkup.normalizeBreaks(field.text).replace("\n", "")
            if (incoming != plain) {
                // Format (Aa / чеклист) applied while Yandex still composing:
                // commit the IME buffer onto the already-formatted line so the
                // last word is not dropped (TYPE-FMT-010 / PH-TYPE-FMT-CHECK-SAME-LINE).
                val caret = NoteMarkup.editLineText(doc, index, incoming, typing)
                val painted = noteLineAnnotated(
                    caret.doc.lines.getOrNull(caret.line) ?: line,
                    textSp,
                    linkColor,
                    colors.onSurface,
                )
                field = TextFieldValue(painted, TextRange(caret.offset.coerceIn(0, painted.length)))
                seenEpoch = styleEpoch
                onCommit(caret, true)
                return@LaunchedEffect
            }
        }
        val at = if (grab) grabOffset.coerceIn(0, annotated.length) else field.selection.end.coerceIn(0, annotated.length)
        if (field.text != plain || field.annotatedString !== annotated || grab) {
            field = TextFieldValue(annotated, TextRange(at))
        }
        seenEpoch = styleEpoch
    }
    LaunchedEffect(focused) { if (focused) onFocusLine() }
    LaunchedEffect(grab) {
        if (!grab) return@LaunchedEffect
        delay(1)
        runCatching { focus.requestFocus() }
        onGrabbed()
    }
    val bodyStyle = TextStyle(
        fontFamily = if (line.kind == NoteLineKind.Mono) FontFamily.Monospace else FontFamily.Default,
        fontWeight = when (line.kind) {
            NoteLineKind.Heading2 -> FontWeight.Bold
            NoteLineKind.Heading3 -> FontWeight.SemiBold
            else -> FontWeight.Normal
        },
        fontSize = when (line.kind) {
            NoteLineKind.Heading2 -> noteLineHeight(textSp, 22)
            NoteLineKind.Heading3 -> noteLineHeight(textSp, 20)
            NoteLineKind.Mono -> noteLineHeight(textSp, 15)
            else -> textSp.sp
        },
        fontStyle = if (line.kind == NoteLineKind.Quote) FontStyle.Italic else FontStyle.Normal,
        lineHeight = noteLineHeight(textSp, NoteMarkup.BODY_LINE_HEIGHT_SP),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        color = colors.onSurface,
    )
    val indentPad = when {
        NoteMarkup.isListKind(line.kind) -> (line.indent * 16).dp
        line.kind == NoteLineKind.Quote -> 16.dp
        line.kind == NoteLineKind.Body && line.indent > 0 -> (line.indent * 16).dp
        else -> 0.dp
    }
    Row(
        modifier.padding(start = indentPad),
        verticalAlignment = Alignment.Top,
    ) {
        if (NoteMarkup.isListKind(line.kind)) {
            NoteLineMarker(
                doc = doc,
                index = index,
                line = line,
                onToggleCheck = {
                    val flipped = NoteMarkup.toggleCheckLine(doc, index) ?: return@NoteLineMarker
                    onCommit(
                        LineCaret(
                            flipped,
                            index,
                            field.selection.end.coerceIn(0, flipped.lines[index].plain().length),
                        ),
                        NoteCheckboxEditGate.shouldGrabFocusOnCommit(fromCheckboxToggle = true),
                    )
                },
            )
        }
        BasicTextField(
            value = field,
            onValueChange = { next ->
                val composingNow = next.composition?.takeIf { it.length > 0 } != null
                if (next.text == plain) {
                    field = next
                    if (!composingNow) onCaret(next.selection.end.coerceIn(0, next.text.length))
                    return@BasicTextField
                }
                if (NoteFieldEcho.shouldDeferDocCommit(composingNow) &&
                    !NoteFieldEcho.isImeSuggestionCommit(field, next)
                ) {
                    field = next
                    return@BasicTextField
                }
                val incoming = NoteMarkup.normalizeBreaks(NoteFieldEcho.imeIncomingText(field, next))
                if ('\n' in incoming) {
                    val at = incoming.indexOf('\n')
                    val before = incoming.substring(0, at)
                    val after = incoming.substring(at + 1).replace("\n", "")
                    var caret = NoteMarkup.editLineText(doc, index, before, typing)
                    caret = NoteMarkup.splitLine(caret.doc, caret.line, before.length)
                    if (after.isNotEmpty()) {
                        caret = NoteMarkup.editLineText(caret.doc, caret.line, after, typing)
                    }
                    val kept = caret.doc.lines.getOrNull(index) ?: line.copy(runs = emptyList())
                    val painted = noteLineAnnotated(kept, textSp, linkColor, colors.onSurface)
                    field = TextFieldValue(painted, TextRange(before.length.coerceIn(0, painted.length)))
                    onCommit(caret, true)
                    return@BasicTextField
                }
                val caret = NoteMarkup.editLineText(doc, index, incoming, typing)
                field = TextFieldValue(
                    noteLineAnnotated(caret.doc.lines[caret.line], textSp, linkColor, colors.onSurface),
                    TextRange(caret.offset),
                )
                onCommit(caret, true)
            },
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .heightIn(min = 28.dp)
                .focusRequester(focus)
                .onGloballyPositioned { coords ->
                    fieldWindowY = coords.positionInWindow().y
                }
                .pointerInput(editing, line) {
                    detectTapGestures { tap ->
                        if (editing) return@detectTapGestures
                        val result = laidOut ?: return@detectTapGestures
                        val at = result.getOffsetForPosition(tap)
                        val href = NoteMarkup.hrefInLine(line, at) ?: return@detectTapGestures
                        consumeLinkTap = true
                        onOpenHref(href)
                    }
                }
                .onFocusChanged {
                    if (!it.isFocused) return@onFocusChanged
                    if (consumeLinkTap) {
                        consumeLinkTap = false
                    } else {
                        onFocusLine()
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.type != KeyEventType.KeyDown || event.key != Key.Backspace) return@onPreviewKeyEvent false
                    if (field.composition != null) return@onPreviewKeyEvent false
                    if (!field.selection.collapsed || field.selection.start != 0) return@onPreviewKeyEvent false
                    onCommit(NoteMarkup.backspaceAtLineStart(doc, index), true)
                    true
                },
            textStyle = bodyStyle,
            readOnly = !editing,
            cursorBrush = SolidColor(if (editing) colors.onSurface else Color.Transparent),
            interactionSource = interaction,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
            onTextLayout = { result ->
                laidOut = result
                if (editing) {
                    revealLineCaret(result, field, focused, fieldWindowY, reveal, revealScope)
                }
            },
        )
    }
    LaunchedEffect(imeOpen, focused, editing, fieldWindowY, laidOut, reveal?.viewportHeight) {
        val result = laidOut ?: return@LaunchedEffect
        if (editing && focused) {
            revealLineCaret(result, field, focused, fieldWindowY, reveal, revealScope)
        }
    }
}

private fun revealLineCaret(
    result: TextLayoutResult,
    field: TextFieldValue,
    focused: Boolean,
    fieldWindowY: Float,
    reveal: NoteRevealHost?,
    scope: kotlinx.coroutines.CoroutineScope,
) {
    val host = reveal ?: return
    if (!focused) return
    if (!NoteImeSession.layoutReadyForReveal(field.text, result.layoutInput.text.toString())) return
    val placed = NoteImeSession.fieldPlaced(fieldWindowY, host.viewportWindowY)
    val caretIndex = field.selection.end.coerceIn(0, result.layoutInput.text.length)
    val rect = result.getCursorRect(caretIndex)
    val (caretTop, caretBottom) = NoteImeSession.caretInScroll(
        fieldWindowY = fieldWindowY,
        viewportWindowY = host.viewportWindowY,
        caretTop = rect.top,
        caretBottom = rect.bottom,
        scrollValue = host.scroll.value,
    )
    val visibleTop = host.scroll.value
    val visibleBottom = host.scroll.value + host.viewportHeight
    val delta = NoteImeSession.scrollDelta(caretTop, caretBottom, visibleTop, visibleBottom, pad = 16)
    if (!NoteImeSession.shouldReveal(delta, host.viewportHeight, placed)) return
    val target = (host.scroll.value + delta).coerceAtLeast(0)
    scope.launch { host.scroll.scrollTo(target) }
}

@Composable
private fun NoteLineMarker(
    doc: NoteDoc,
    index: Int,
    line: NoteLine,
    onToggleCheck: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val textSp = LocalNoteTextSizeSp.current
    val density = LocalDensity.current
    // Keep the marker on the first text line only — never stretch/center against wraps.
    val firstLineHeight = with(density) {
        noteLineHeight(textSp, NoteMarkup.BODY_LINE_HEIGHT_SP).toDp()
    }
    Box(
        Modifier
            .width(CheckHit)
            .height(firstLineHeight)
            .clickable(
                enabled = line.kind == NoteLineKind.Check,
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onToggleCheck,
            )
            .then(
                if (line.kind == NoteLineKind.Check) {
                    Modifier.semantics {
                        contentDescription = if (line.checked) NOTE_CHECK_DONE else NOTE_CHECK_OPEN
                    }
                } else {
                    Modifier
                },
            ),
        contentAlignment = Alignment.CenterStart,
    ) {
        when (line.kind) {
            NoteLineKind.Check -> {
                Box(
                    Modifier
                        .padding(start = 2.dp)
                        .size(CheckVisual)
                        .drawBehind {
                            val radius = size.minDimension / 2f
                            val center = Offset(radius, radius)
                            if (line.checked) {
                                drawCircle(color = colors.onSurface, radius = radius, center = center)
                            } else {
                                drawCircle(
                                    color = colors.onSurface,
                                    radius = radius,
                                    center = center,
                                    style = Stroke(width = 1.4.dp.toPx()),
                                )
                            }
                        },
                )
            }
            NoteLineKind.Bullet -> {
                Box(
                    Modifier
                        .padding(start = 8.dp)
                        .size(NoteMarkup.BULLET_DIAMETER_DP.dp)
                        .drawBehind {
                            drawCircle(color = colors.onSurface, radius = size.minDimension / 2f)
                        },
                )
            }
            NoteLineKind.Number -> {
                val label = NoteMarkup.listLabel(doc, index).orEmpty()
                Text(
                    label,
                    color = colors.onSurface,
                    fontSize = textSp.sp,
                    lineHeight = noteLineHeight(textSp, NoteMarkup.BODY_LINE_HEIGHT_SP),
                    modifier = Modifier.padding(start = 2.dp),
                )
            }
            else -> {}
        }
    }
}

internal fun noteListMarkerHeightDp(textSp: Int, density: Density): Dp =
    with(density) { noteLineHeight(textSp, NoteMarkup.BODY_LINE_HEIGHT_SP).toDp() }

private fun noteLineAnnotated(
    line: NoteLine,
    textSp: Int,
    linkColor: Color,
    textColor: Color = Color.Unspecified,
): AnnotatedString {
    val text = line.plain()
    val builder = AnnotatedString.Builder(text)
    if (text.isNotEmpty()) {
        builder.addStyle(
            SpanStyle(fontSize = textSp.sp, color = textColor),
            0,
            text.length,
        )
    }
    var pos = 0
    for (run in line.runs) {
        val style = spanStyle(run.style, linkColor)
        if (style != null && run.text.isNotEmpty()) {
            builder.addStyle(style, pos, (pos + run.text.length).coerceAtMost(text.length))
        }
        pos += run.text.length
    }
    NoteMarkup.lineLinks(line).forEach { link ->
        val style = spanStyle(NoteStyle(href = link.style.href), linkColor) ?: return@forEach
        val from = link.start.coerceIn(0, text.length)
        val to = link.end.coerceIn(from, text.length)
        if (to > from) builder.addStyle(style, from, to)
    }
    return builder.toAnnotatedString()
}

private val CheckVisual = 20.dp
private val CheckHit = 36.dp

@Composable
private fun NoteTableBlock(
    table: NoteBlock.Table,
    onTable: (NoteBlock.Table) -> Unit,
    onFocus: () -> Unit,
    onLeave: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val stroke = colors.onSurface
    val cols = table.header.size.coerceAtLeast(1)
    val rows = listOf(table.header) + table.rows
    val lastRow = rows.lastIndex
    val lastCol = cols - 1
    Column(
        Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(vertical = 8.dp)
            .border(1.dp, stroke),
    ) {
        rows.forEachIndexed { row, cells ->
            Row {
                repeat(cols) { col ->
                    val runs = cells.getOrElse(col) { emptyList() }
                    val lastCell = row == lastRow && col == lastCol
                    BasicTextField(
                        value = runs.plain(),
                        onValueChange = { value ->
                            val nextRuns = if (value.isEmpty()) emptyList() else listOf(NoteRun(value))
                            onTable(NoteMarkup.updateTableCell(table, row, col, nextRuns))
                        },
                        modifier = Modifier
                            .widthIn(min = 96.dp)
                            .width(128.dp)
                            .border(1.dp, stroke)
                            .background(if (row == 0) colors.surfaceVariant else colors.surface)
                            .padding(8.dp)
                            .onFocusChanged { if (it.isFocused) onFocus() },
                        textStyle = TextStyle(
                            fontSize = if (row == 0) 15.sp else 14.sp,
                            fontWeight = if (row == 0) FontWeight.SemiBold else FontWeight.Normal,
                            color = colors.onSurface,
                        ),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = if (lastCell) ImeAction.Next else ImeAction.Next,
                        ),
                        keyboardActions = KeyboardActions(
                            onNext = { if (lastCell) onLeave() },
                        ),
                        cursorBrush = SolidColor(colors.onSurface),
                    )
                }
            }
        }
    }
}

@Composable
private fun NoteRuleBlock(onRemove: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 12.dp)
            .clickable(onClick = onRemove)
            .padding(vertical = 8.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.onSurface),
        )
    }
}

@Composable
private fun TableBar(
    table: NoteBlock.Table,
    onTable: (NoteBlock.Table) -> Unit,
    onRemove: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val cols = table.header.size
    val rows = table.rows.size
    Column(Modifier.fillMaxWidth().background(colors.surface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(colors.outline))
        Row(
            Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState())
                .padding(horizontal = 8.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            TextButton(onClick = { onTable(NoteMarkup.resizeTable(table, cols, (rows + 1).coerceAtMost(30))) }) {
                Text("Строка")
            }
            TextButton(
                onClick = { onTable(NoteMarkup.resizeTable(table, (cols + 1).coerceAtMost(8), rows.coerceAtLeast(1))) },
            ) { Text("Колонка") }
            TextButton(
                enabled = rows > 1,
                onClick = { onTable(NoteMarkup.resizeTable(table, cols, (rows - 1).coerceAtLeast(1))) },
            ) { Text("Удалить строку") }
            TextButton(
                enabled = cols > 1,
                onClick = { onTable(NoteMarkup.resizeTable(table, (cols - 1).coerceAtLeast(1), rows.coerceAtLeast(1))) },
            ) { Text("Удалить колонку") }
            TextButton(onClick = onRemove) { Text("Убрать таблицу") }
        }
    }
}

@Composable
private fun LinkDialog(
    draft: LinkDraft,
    onDismiss: () -> Unit,
    onSave: (String, String?) -> Unit,
) {
    var href by remember { mutableStateOf(if (draft.selected.startsWith("http")) draft.selected else "") }
    var label by remember { mutableStateOf(draft.selected.takeUnless { it.startsWith("http") }.orEmpty()) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Ссылка") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Текст") },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = href,
                    onValueChange = { href = it },
                    modifier = Modifier.fillMaxWidth(),
                    label = { Text("Адрес") },
                    singleLine = true,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onSave(href, label.ifBlank { null }) },
                enabled = href.isNotBlank(),
            ) { Text("Вставить") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Отмена") } },
    )
}

private fun applyLineFormat(
    doc: NoteDoc,
    selection: TextRange,
    onDoc: (NoteDoc, TextRange) -> Unit,
    transform: (NoteDoc, TextRange) -> Pair<NoteDoc, Int>,
) {
    val (next, caret) = transform(doc, selection)
    val mapped = if (selection.collapsed) {
        TextRange(NoteMarkup.snapCaret(next, caret))
    } else {
        TextRange(
            NoteMarkup.snapCaret(next, NoteMarkup.mapCaret(doc, next, selection.start)),
            NoteMarkup.snapCaret(next, NoteMarkup.mapCaret(doc, next, selection.end)),
        )
    }
    onDoc(next, mapped)
}

private fun applyMark(
    doc: NoteDoc,
    selection: TextRange,
    typing: NoteStyle?,
    mark: NoteMark,
    onTyping: (NoteStyle?) -> Unit,
    onDoc: (NoteDoc, TextRange) -> Unit,
) {
    if (selection.collapsed) {
        val base = typing ?: NoteMarkup.buttonStyle(doc, selection.start, selection.end, null)
        onTyping(NoteMarkup.flip(base, mark))
    } else {
        onDoc(NoteMarkup.toggleMark(doc, selection.start, selection.end, mark), selection)
    }
}

private fun textIndexAtOrAfter(page: NotePage, index: Int): Int {
    val found = page.blocks.indices.firstOrNull { it >= index && page.blocks[it] is NoteBlock.Text }
    return found ?: page.blocks.indexOfLast { it is NoteBlock.Text }.coerceAtLeast(0)
}

private fun focusAfterEdit(old: NotePage, next: NotePage, index: Int): Int {
    val ruleAt = next.blocks.indices.lastOrNull { i ->
        i >= index && next.blocks[i] is NoteBlock.Rule && old.blocks.getOrNull(i) !is NoteBlock.Rule
    }
    if (ruleAt != null) return textIndexAtOrAfter(next, ruleAt + 1)
    return if (next.blocks.getOrNull(index) is NoteBlock.Text) index else textIndexAtOrAfter(next, index)
}

internal fun noteLineHeight(textSp: Int, atDefault: Int) =
    (textSp * atDefault / 17f).sp

internal fun noteParagraphStyle(indent: TextIndent?, textSp: Int): ParagraphStyle {
    return ParagraphStyle(
        textIndent = indent ?: TextIndent.None,
        lineHeight = noteLineHeight(textSp, NoteMarkup.LIST_LINE_HEIGHT_SP),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
        platformStyle = PlatformParagraphStyle(includeFontPadding = false),
    )
}

internal fun noteJunctionParagraphStyle(textSp: Int): ParagraphStyle {
    return ParagraphStyle(
        lineHeight = noteLineHeight(textSp, NoteMarkup.LIST_JUNCTION_GAP_SP),
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.None,
        ),
        platformStyle = PlatformParagraphStyle(includeFontPadding = false),
    )
}

internal fun noteListItemBreakParagraphStyle(): ParagraphStyle {
    return ParagraphStyle(
        lineHeight = 0.sp,
        lineHeightStyle = LineHeightStyle(
            alignment = LineHeightStyle.Alignment.Center,
            trim = LineHeightStyle.Trim.Both,
        ),
        platformStyle = PlatformParagraphStyle(includeFontPadding = false),
    )
}

fun noteAnnotated(doc: NoteDoc, textSp: Int, linkColor: Color = Color.Unspecified): AnnotatedString {
    val text = NoteMarkup.visual(doc)
    val builder = AnnotatedString.Builder(text)
    if (text.isNotEmpty()) {
        var i = 0
        while (i < text.length) {
            if (text[i] == '\n') {
                i += 1
                continue
            }
            val end = text.indexOf('\n', i).let { at -> if (at < 0) text.length else at }
            builder.addStyle(SpanStyle(fontSize = textSp.sp), i, end)
            i = end
        }
    }
    NoteMarkup.spans(doc).forEach { span ->
        val style = spanStyle(span.style, linkColor) ?: return@forEach
        builder.addStyle(style, span.start, span.end.coerceAtMost(text.length))
    }
    var pos = 0
    doc.lines.forEachIndexed { index, line ->
        if (index > 0) pos += 1
        val prefix = NoteMarkup.prefixLength(doc, index)
        val start = pos.coerceAtMost(text.length)
        val contentEnd = (pos + prefix + line.plain().length).coerceAtMost(text.length)
        if (contentEnd > start) {
            when (line.kind) {
                NoteLineKind.Heading2 -> builder.addStyle(
                    SpanStyle(fontSize = noteLineHeight(textSp, 22), fontWeight = FontWeight.Bold),
                    start,
                    contentEnd,
                )
                NoteLineKind.Heading3 -> builder.addStyle(
                    SpanStyle(fontSize = noteLineHeight(textSp, 20), fontWeight = FontWeight.SemiBold),
                    start,
                    contentEnd,
                )
                NoteLineKind.Mono -> builder.addStyle(
                    SpanStyle(fontFamily = FontFamily.Monospace, fontSize = noteLineHeight(textSp, 15)),
                    start,
                    contentEnd,
                )
                NoteLineKind.Quote -> builder.addStyle(
                    SpanStyle(fontStyle = FontStyle.Italic),
                    start,
                    contentEnd,
                )
                NoteLineKind.Bullet, NoteLineKind.Number, NoteLineKind.Check -> {
                    val gutterEnd = (start + prefix).coerceAtMost(contentEnd)
                    if (gutterEnd > start) {
                        builder.addStyle(
                            SpanStyle(color = Color.Transparent),
                            start,
                            gutterEnd,
                        )
                    }
                }
                else -> {}
            }
        }
        val listSpec = NoteMarkup.listParagraphSpec(doc, index)
        val indent = when {
            listSpec != null -> TextIndent(
                firstLine = listSpec.firstLineEm.em,
                restLine = listSpec.restLineEm.em,
            )
            line.kind == NoteLineKind.Quote ->
                TextIndent(
                    firstLine = NoteMarkup.QUOTE_INDENT_EM.em,
                    restLine = NoteMarkup.QUOTE_INDENT_EM.em,
                )
            line.kind == NoteLineKind.Body && line.indent > 0 ->
                TextIndent(firstLine = (line.indent * 2).em, restLine = (line.indent * 2).em)
            else -> null
        }
        val chrome = NoteMarkup.paragraphChromeRange(doc, index)
        if (chrome != null) {
            val from = chrome.first.coerceIn(0, text.length)
            val to = (chrome.last + 1).coerceIn(from, text.length)
            if (to > from) {
                builder.addStyle(noteParagraphStyle(indent, textSp), from, to)
            }
        }
        val itemBreak = NoteMarkup.listItemBreakRange(doc, index)
        if (itemBreak != null) {
            val from = itemBreak.first.coerceIn(0, text.length)
            val to = (itemBreak.last + 1).coerceIn(from, text.length)
            if (to > from) {
                builder.addStyle(noteListItemBreakParagraphStyle(), from, to)
                builder.addStyle(SpanStyle(fontSize = 0.sp), from, to)
            }
        }
        val junction = NoteMarkup.junctionBreakRange(doc, index)
        if (junction != null) {
            val from = junction.first.coerceIn(0, text.length)
            val to = (junction.last + 1).coerceIn(from, text.length)
            if (to > from) {
                val gap = noteLineHeight(textSp, NoteMarkup.LIST_JUNCTION_GAP_SP)
                builder.addStyle(noteJunctionParagraphStyle(textSp), from, to)
                builder.addStyle(SpanStyle(fontSize = gap), from, to)
            }
        }
        pos = contentEnd
    }
    return builder.toAnnotatedString()
}

private fun spanStyle(style: NoteStyle, linkColor: Color = Color.Unspecified): SpanStyle? {
    if (!style.bold && !style.italic && !style.underline && !style.strike && !style.code && style.href.isBlank()) return null
    val decorations = buildList {
        if (style.underline) add(TextDecoration.Underline)
        if (style.strike) add(TextDecoration.LineThrough)
        if (style.href.isNotBlank()) add(TextDecoration.Underline)
    }
    return SpanStyle(
        color = if (style.href.isNotBlank() && linkColor != Color.Unspecified) linkColor else Color.Unspecified,
        fontWeight = if (style.bold) FontWeight.Bold else null,
        fontStyle = if (style.italic) FontStyle.Italic else null,
        fontFamily = if (style.code) FontFamily.Monospace else null,
        textDecoration = if (decorations.isEmpty()) null else TextDecoration.combine(decorations),
    )
}

private fun TextRange.clamp(length: Int): TextRange =
    TextRange(start.coerceIn(0, length), end.coerceIn(0, length))

private fun noteDate(millis: Long): String = noteHeadingDate(millis)
