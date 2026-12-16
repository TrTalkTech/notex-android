@file:OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)

package app.notex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notex.NoteViewModel
import app.notex.data.Note
import app.notex.data.NoteKinds
import app.notex.data.isTask
import app.notex.notes.NoteMarkup
import app.notex.notes.TaskChip
import app.notex.notes.TaskListGrouping
import app.notex.notes.TaskMeta
import java.time.LocalDate
import java.time.ZoneOffset
import java.util.UUID
import kotlinx.coroutines.delay

private enum class TasksViewMode { List, Kanban, Tags }

@Composable
internal fun TasksScreen(model: NoteViewModel, onOpen: (String) -> Unit) {
    val notes by model.notes.collectAsState()
    val s3 by model.s3Status.collectAsState()
    var trash by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var confirmEmpty by remember { mutableStateOf(false) }
    var showCompleted by remember { mutableStateOf(false) }
    var mode by remember { mutableStateOf(TasksViewMode.List) }
    var kanbanStatus by remember { mutableStateOf(TaskMeta.OPEN) }
    var tagFilter by remember { mutableStateOf<String?>(null) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val searchFocus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val today = LocalDate.now()
    val tasks = notes.filter { it.isTask() && !it.trashed }
    val trashPool = notes.filter { it.trashed }
    val needle = query.trim()
    val visibleTasks = tasks
        .filter { task ->
            needle.isEmpty() ||
                task.title.contains(needle, ignoreCase = true) ||
                NoteMarkup.plain(task.body).contains(needle, ignoreCase = true)
        }
        .let { list -> if (showCompleted) list else list.filter { it.status != TaskMeta.DONE } }
    val visibleTrash = trashPool.filter { note ->
        needle.isEmpty() ||
            note.title.contains(needle, ignoreCase = true) ||
            NoteMarkup.plain(note.body).contains(needle, ignoreCase = true)
    }
    val sections = TaskListGrouping.sections(visibleTasks, today, includeDone = showCompleted)
    val tagRows = TaskListGrouping.tagRows(tasks)
    if (trash) {
        BackHandler { trash = false; query = ""; searching = false }
    }
    if (tagFilter != null && mode == TasksViewMode.Tags) {
        BackHandler { tagFilter = null }
    }
    LaunchedEffect(searching) {
        if (searching) searchFocus.requestFocus()
    }
    LaunchedEffect(showCompleted) {
        if (!showCompleted && kanbanStatus == TaskMeta.DONE) kanbanStatus = TaskMeta.OPEN
    }
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            TabTitleBar(
                title = when {
                    trash -> "Корзина"
                    tagFilter != null && mode == TasksViewMode.Tags -> {
                        if (tagFilter.isNullOrEmpty()) "Без тега" else tagFilter.orEmpty()
                    }
                    else -> "Задачи"
                },
                leading = when {
                    trash -> {
                        {
                            NoteCircleButton(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                "К задачам",
                                onClick = { trash = false; query = ""; searching = false },
                            )
                        }
                    }
                    tagFilter != null && mode == TasksViewMode.Tags -> {
                        {
                            NoteCircleButton(
                                Icons.AutoMirrored.Filled.ArrowBack,
                                "К тегам",
                                onClick = { tagFilter = null },
                            )
                        }
                    }
                    else -> null
                },
            ) {
                NoteCircleButton(
                    if (searching) Icons.Filled.Close else Icons.Filled.Search,
                    if (searching) "Закрыть поиск" else "Поиск",
                    onClick = {
                        searching = !searching
                        if (!searching) query = ""
                    },
                )
                if (trash && trashPool.isNotEmpty()) {
                    TextButton(onClick = { confirmEmpty = true }) { Text("Очистить") }
                }
                if (!trash) {
                    Box {
                        NoteCircleButton(Icons.Filled.MoreHoriz, "Ещё", onClick = { more = true })
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            DropdownMenuItem(
                                text = {
                                    Text(if (showCompleted) "Скрыть выполненные" else "Показать выполненные")
                                },
                                onClick = { more = false; showCompleted = !showCompleted },
                            )
                            DropdownMenuItem(
                                text = { Text("Корзина") },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                onClick = { more = false; trash = true; query = ""; searching = false },
                            )
                        }
                    }
                }
            }
            if (!trash && tagFilter == null) {
                Row(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    TasksViewMode.entries.forEach { item ->
                        val label = when (item) {
                            TasksViewMode.List -> "Список"
                            TasksViewMode.Kanban -> "Канбан"
                            TasksViewMode.Tags -> "Теги"
                        }
                        ChoiceChip(label, mode == item) {
                            mode = item
                            tagFilter = null
                        }
                    }
                }
            }
            if (searching) {
                Box(Modifier.padding(start = 20.dp, end = 16.dp, bottom = 8.dp)) {
                    SearchQueryField(query = query, onQuery = { query = it }, focus = searchFocus)
                }
            }
            PullToRefreshBox(
                isRefreshing = s3.busy,
                onRefresh = { model.pullS3() },
                modifier = Modifier.weight(1f).fillMaxWidth(),
            ) {
                when {
                    trash -> TaskTrashList(
                        visibleTrash = visibleTrash,
                        model = model,
                        colors = colors,
                    )
                    mode == TasksViewMode.Tags && tagFilter == null -> TagsRootList(
                        rows = tagRows,
                        empty = tasks.isEmpty(),
                        colors = colors,
                        onOpenTag = { tagFilter = it },
                    )
                    mode == TasksViewMode.Kanban -> KanbanPane(
                        tasks = visibleTasks.filter {
                            showCompleted || it.status != TaskMeta.DONE || kanbanStatus == TaskMeta.DONE
                        },
                        status = kanbanStatus,
                        showCompleted = showCompleted,
                        today = today,
                        colors = colors,
                        onStatus = { kanbanStatus = it },
                        onCycle = { model.cycleTaskStatus(it) },
                        onOpen = onOpen,
                        onTrash = { model.trashNote(it) },
                    )
                    else -> {
                        val filtered = if (mode == TasksViewMode.Tags) {
                            visibleTasks.filter { TaskListGrouping.acceptsTagFilter(it, tagFilter) }
                        } else {
                            visibleTasks
                        }
                        val listSections = if (mode == TasksViewMode.Tags) {
                            TaskListGrouping.sections(filtered, today, includeDone = showCompleted)
                        } else {
                            sections
                        }
                        DueDateTaskList(
                            sections = listSections,
                            emptyHint = when {
                                needle.isNotEmpty() || tagFilter != null -> "Ничего не найдено."
                                else -> "Пока нет задач. Нажмите кнопку новой задачи."
                            },
                            today = today,
                            colors = colors,
                            bottomPad = if (trash) 12.dp else 72.dp,
                            onCycle = { model.cycleTaskStatus(it) },
                            onOpen = onOpen,
                            onTrash = { model.trashNote(it) },
                        )
                    }
                }
            }
        }
        if (!trash) {
            Box(Modifier.align(Alignment.BottomEnd).padding(end = 16.dp, bottom = 10.dp)) {
                NoteCircleButton(
                    Icons.Filled.Add,
                    "Новая задача",
                    container = colors.primary,
                    content = colors.onPrimary,
                    onClick = { onOpen("new") },
                )
            }
        }
        if (confirmEmpty) {
            AlertDialog(
                onDismissRequest = { confirmEmpty = false },
                title = { Text("Очистить корзину?") },
                text = { Text("Все заметки и задачи в корзине будут удалены навсегда.") },
                confirmButton = {
                    TextButton(onClick = {
                        confirmEmpty = false
                        model.emptyTrash()
                    }) { Text("Очистить") }
                },
                dismissButton = {
                    TextButton(onClick = { confirmEmpty = false }) { Text("Отмена") }
                },
            )
        }
    }
}

@Composable
private fun TaskTrashList(
    visibleTrash: List<Note>,
    model: NoteViewModel,
    colors: androidx.compose.material3.ColorScheme,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 12.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (visibleTrash.isEmpty()) {
            item {
                Text(
                    "Корзина пуста",
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        items(visibleTrash, key = { it.id }) { note ->
            SwipeRow(
                startEnabled = true,
                startLabel = "Вернуть",
                startIcon = Icons.Filled.Restore,
                startColor = Color(0xFF1565C0),
                onStart = { model.restoreNote(note.id) },
                endLabel = "Навсегда",
                onEnd = { model.deleteNote(note.id) },
            ) {
                TrashCard(note, onRestore = { model.restoreNote(note.id) })
            }
        }
    }
}

@Composable
private fun TagsRootList(
    rows: List<TaskChip>,
    empty: Boolean,
    colors: androidx.compose.material3.ColorScheme,
    onOpenTag: (String) -> Unit,
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 72.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (empty || rows.isEmpty()) {
            item {
                Text(
                    if (empty) "Пока нет задач. Нажмите кнопку новой задачи." else "Нет тегов у активных задач.",
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        items(rows, key = { it.tag ?: "all" }) { row ->
            Card(
                onClick = { onOpenTag(row.tag.orEmpty()) },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Row(
                    Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        row.label,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.weight(1f),
                    )
                    Text(
                        row.count.toString(),
                        color = colors.onSurfaceVariant,
                        style = MaterialTheme.typography.titleMedium,
                    )
                }
            }
        }
    }
}

@Composable
private fun KanbanPane(
    tasks: List<Note>,
    status: String,
    showCompleted: Boolean,
    today: LocalDate,
    colors: androidx.compose.material3.ColorScheme,
    onStatus: (String) -> Unit,
    onCycle: (String) -> Unit,
    onOpen: (String) -> Unit,
    onTrash: (String) -> Unit,
) {
    val tabs = buildList {
        add(TaskMeta.OPEN)
        add(TaskMeta.DOING)
        if (showCompleted) add(TaskMeta.DONE)
    }
    val selected = tabs.indexOf(status).coerceAtLeast(0)
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = selected, edgePadding = 16.dp) {
            tabs.forEach { key ->
                Tab(
                    selected = status == key,
                    onClick = { onStatus(key) },
                    text = { Text(TaskMeta.label(key)) },
                )
            }
        }
        val columnTasks = TaskListGrouping.byStatus(tasks, tabs[selected], today)
        DueDateTaskList(
            sections = if (columnTasks.isEmpty()) {
                emptyList()
            } else {
                listOf(app.notex.notes.TaskSection(TaskMeta.label(tabs[selected]), columnTasks))
            },
            emptyHint = if (!showCompleted && tabs[selected] == TaskMeta.DONE) {
                "Выполненные скрыты. Откройте меню «Ещё»."
            } else {
                "В этой колонке пусто."
            },
            today = today,
            colors = colors,
            bottomPad = 72.dp,
            hideSectionTitles = true,
            onCycle = onCycle,
            onOpen = onOpen,
            onTrash = onTrash,
        )
    }
}

@Composable
private fun DueDateTaskList(
    sections: List<app.notex.notes.TaskSection>,
    emptyHint: String,
    today: LocalDate,
    colors: androidx.compose.material3.ColorScheme,
    bottomPad: androidx.compose.ui.unit.Dp,
    hideSectionTitles: Boolean = false,
    onCycle: (String) -> Unit,
    onOpen: (String) -> Unit,
    onTrash: (String) -> Unit,
) {
    val edgeH = if (hideSectionTitles) 20.dp else 16.dp
    val edgeTop = if (hideSectionTitles) 12.dp else 0.dp
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = edgeH,
            end = edgeH,
            top = edgeTop,
            bottom = bottomPad,
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (sections.isEmpty()) {
            item {
                Text(
                    emptyHint,
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }
        }
        sections.forEachIndexed { index, section ->
            if (!hideSectionTitles) {
                item(key = "task-h-${section.title}") {
                    Text(
                        section.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 4.dp, top = if (index == 0) 0.dp else 4.dp),
                    )
                }
            }
            items(section.tasks, key = { it.id }) { task ->
                SwipeRow(
                    startEnabled = false,
                    startLabel = "",
                    startIcon = Icons.Filled.Delete,
                    startColor = colors.primary,
                    onStart = {},
                    endLabel = "Удалить",
                    onEnd = { onTrash(task.id) },
                ) {
                    TaskCard(
                        task = task,
                        today = today,
                        onCycle = { onCycle(task.id) },
                        onOpen = { onOpen(task.id) },
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskCard(task: Note, today: LocalDate, onCycle: () -> Unit, onOpen: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val status = task.status.ifBlank { TaskMeta.OPEN }
    val icon = statusIcon(status)
    val due = TaskListGrouping.formatDue(task.due)
    val late = TaskListGrouping.overdue(task, today)
    Card(
        onClick = onOpen,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onCycle) {
                Icon(icon, contentDescription = TaskMeta.label(status), tint = colors.primary)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    task.title.ifBlank { "Задача" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (due.isNotBlank()) {
                    Text(
                        due,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (late) colors.error else colors.onSurfaceVariant,
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun statusIcon(status: String): ImageVector = when (status) {
    TaskMeta.DOING -> Icons.Outlined.RadioButtonChecked
    TaskMeta.DONE -> Icons.Outlined.CheckCircle
    else -> Icons.Outlined.RadioButtonUnchecked
}

@Composable
internal fun TaskScreen(model: NoteViewModel, id: String, onBack: () -> Unit) {
    val notes by model.notes.collectAsState()
    val isNew = id == "new"
    val stableId = remember(id) { if (isNew) UUID.randomUUID().toString() else id }
    val task = notes.firstOrNull { it.id == stableId }
    var titleField by remember {
        mutableStateOf(TextFieldValue(text = "", selection = TextRange.Zero))
    }
    var body by remember { mutableStateOf("") }
    var status by remember { mutableStateOf(TaskMeta.OPEN) }
    var due by remember { mutableStateOf("") }
    var tags by remember { mutableStateOf(listOf<String>()) }
    var draft by remember { mutableStateOf("") }
    var ready by remember { mutableStateOf(isNew) }
    var showDate by remember { mutableStateOf(false) }
    val titleFocus = remember { FocusRequester() }
    val ime = rememberNoteIme()
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboard = LocalSoftwareKeyboardController.current
    val colors = MaterialTheme.colorScheme
    val taskMoment = task?.updatedAt ?: remember(stableId) { System.currentTimeMillis() }
    val titleStyle = TextStyle(
        fontFamily = FontFamily.Default,
        fontWeight = FontWeight.SemiBold,
        fontSize = 28.sp,
        lineHeight = 34.sp,
        color = colors.onSurface,
    )
    LaunchedEffect(stableId) { model.ensureTask(stableId) }
    LaunchedEffect(isNew, ready) {
        if (isNew && ready) {
            delay(1)
            runCatching { titleFocus.requestFocus() }
        }
    }
    LaunchedEffect(task?.updatedAt, task?.id) {
        if (task != null && task.kind == NoteKinds.TASK && !ready) {
            titleField = TextFieldValue(task.title, TextRange(task.title.length))
            body = task.body
            status = TaskMeta.normalizeStatus(task.status)
            due = task.due
            tags = TaskMeta.list(task.tags)
            ready = true
        }
    }
    LaunchedEffect(ready, titleField.text, body, status, due, tags) {
        if (!ready) return@LaunchedEffect
        delay(500)
        model.saveTask(stableId, titleField.text, body, status, due, tags)
    }
    BackHandler(onBack = onBack)
    Column(
        Modifier
            .fillMaxSize()
            .padding(bottom = with(density) { NoteImeSession.columnBottomPad(ime.reservePx).toDp() }),
    ) {
        if (ready) {
            NoteBodyEditor(
                model = model,
                noteId = stableId,
                body = body,
                onBody = { body = it },
                fresh = isNew,
                imeOpen = ime.isOpen,
                taskLayout = true,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                topContent = {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .padding(start = 4.dp, end = 0.dp, top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            NoteCircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Назад", onClick = onBack)
                            Spacer(Modifier.weight(1f))
                            NoteCircleButton(
                                Icons.Filled.Check,
                                "Готово",
                                container = DoneYellow,
                                content = Color.Black,
                                onClick = {
                                    model.saveTask(stableId, titleField.text, body, status, due, tags)
                                    focusManager.clearFocus(force = true)
                                    keyboard?.hide()
                                    onBack()
                                },
                            )
                        }
                        BasicTextField(
                            value = titleField,
                            onValueChange = { titleField = it },
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 4.dp)
                                .focusRequester(titleFocus),
                            textStyle = titleStyle,
                            keyboardOptions = KeyboardOptions(
                                capitalization = KeyboardCapitalization.Sentences,
                                imeAction = ImeAction.Next,
                            ),
                            cursorBrush = SolidColor(colors.onSurface),
                            decorationBox = { inner ->
                                Box {
                                    if (titleField.text.isEmpty()) {
                                        Text("Заголовок", style = titleStyle, color = colors.onSurfaceVariant)
                                    }
                                    inner()
                                }
                            },
                        )
                        Text(
                            noteHeadingDate(taskMoment),
                            color = colors.onSurfaceVariant,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            modifier = Modifier.padding(top = 6.dp, bottom = 4.dp),
                        )
                        TaskMetaCards(
                            status = status,
                            onStatus = { status = it },
                            due = due,
                            onPickDue = { showDate = true },
                            onClearDue = { due = "" },
                            tags = tags,
                            onRemoveTag = { tag -> tags = tags.filterNot { it == tag } },
                            draft = draft,
                            onDraft = { draft = it },
                            onAddTag = {
                                val next = TaskMeta.list((tags + draft).joinToString("\n"))
                                if (next != tags) tags = next
                                draft = ""
                            },
                        )
                        Spacer(Modifier.size(4.dp))
                    }
                },
            )
        } else {
            Box(Modifier.weight(1f).heightIn(min = 160.dp))
        }
    }
    if (showDate) {
        TaskDateDialog(
            due = due,
            onDismiss = { showDate = false },
            onPick = {
                due = it
                showDate = false
            },
        )
    }
}

private enum class TaskMetaCard { Status, Due, Tags }

/**
 * Fixed pager/card height so status → due → tags does not jump the layout.
 * At density 3.5, status/due measure 148dp and tags measure 188dp.
 */
internal const val TASK_META_CARD_HEIGHT_DP = 188
internal val TaskMetaCardFixedHeight = TASK_META_CARD_HEIGHT_DP.dp

@Composable
private fun TaskMetaCards(
    status: String,
    onStatus: (String) -> Unit,
    due: String,
    onPickDue: () -> Unit,
    onClearDue: () -> Unit,
    tags: List<String>,
    onRemoveTag: (String) -> Unit,
    draft: String,
    onDraft: (String) -> Unit,
    onAddTag: () -> Unit,
) {
    val pages = TaskMetaCard.entries
    val pager = rememberPagerState(pageCount = { pages.size })
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Карточки задачи" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        HorizontalPager(
            state = pager,
            modifier = Modifier
                .fillMaxWidth()
                .height(TaskMetaCardFixedHeight),
            beyondViewportPageCount = 1,
            pageSpacing = 10.dp,
        ) { page ->
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .fillMaxHeight()
                    .semantics {
                        contentDescription = when (pages[page]) {
                            TaskMetaCard.Status -> "Карточка статуса"
                            TaskMetaCard.Due -> "Карточка срока"
                            TaskMetaCard.Tags -> "Карточка тегов"
                        }
                    },
                shape = RoundedCornerShape(16.dp),
                colors = CardDefaults.cardColors(containerColor = colors.surfaceVariant.copy(alpha = 0.55f)),
                elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .fillMaxHeight()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (pages[page]) {
                        TaskMetaCard.Status -> {
                            Text("Статус", fontWeight = FontWeight.SemiBold)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                listOf(TaskMeta.OPEN, TaskMeta.DOING, TaskMeta.DONE).forEach { key ->
                                    ChoiceChip(TaskMeta.label(key), status == key) { onStatus(key) }
                                }
                            }
                        }
                        TaskMetaCard.Due -> {
                            Text("Срок", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Свайпните сюда, чтобы быстро поставить дату.",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant,
                            )
                            TaskDueChip(due = due, onPick = onPickDue, onClear = onClearDue)
                        }
                        TaskMetaCard.Tags -> {
                            Text("Теги", fontWeight = FontWeight.SemiBold)
                            if (tags.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    tags.forEach { tag ->
                                        ChoiceChip(tag, true) { onRemoveTag(tag) }
                                    }
                                }
                            }
                            OutlinedTextField(
                                value = draft,
                                onValueChange = onDraft,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 40.dp, max = 44.dp),
                                label = {
                                    Text("Новый тег", style = MaterialTheme.typography.bodySmall)
                                },
                                textStyle = MaterialTheme.typography.bodyMedium.copy(fontSize = 14.sp),
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                                keyboardActions = KeyboardActions(onDone = { onAddTag() }),
                            )
                        }
                    }
                }
            }
        }
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically,
        ) {
            pages.forEachIndexed { index, card ->
                val selected = pager.currentPage == index
                Box(
                    Modifier
                        .padding(horizontal = 3.dp)
                        .size(if (selected) 8.dp else 6.dp)
                        .clip(CircleShape)
                        .background(
                            if (selected) colors.primary else colors.onSurfaceVariant.copy(alpha = 0.35f),
                        )
                        .semantics {
                            contentDescription = when (card) {
                                TaskMetaCard.Status -> if (selected) "Статус, выбрано" else "Статус"
                                TaskMetaCard.Due -> if (selected) "Срок, выбрано" else "Срок"
                                TaskMetaCard.Tags -> if (selected) "Теги, выбрано" else "Теги"
                            }
                        },
                )
            }
        }
        Text(
            when (pages[pager.currentPage]) {
                TaskMetaCard.Status -> "Статус · свайп к сроку и тегам"
                TaskMetaCard.Due -> "Срок · свайп к статусу и тегам"
                TaskMetaCard.Tags -> "Теги · свайп к статусу и сроку"
            },
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun TaskDueChip(due: String, onPick: () -> Unit, onClear: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = if (due.isBlank()) "Добавить срок" else TaskListGrouping.formatDue(due)
    Row(
        Modifier
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onPick)
            .semantics { contentDescription = "Срок" }
            .padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(
            label,
            color = if (due.isBlank()) colors.primary else colors.onSurface,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
        )
        if (due.isNotBlank()) {
            Box(
                Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onClear)
                    .semantics { contentDescription = "Убрать срок" },
                contentAlignment = Alignment.Center,
            ) {
                Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            }
        }
    }
}

@Composable
private fun TaskDateDialog(due: String, onDismiss: () -> Unit, onPick: (String) -> Unit) {
    val initial = due.takeIf { it.isNotBlank() }?.let {
        TaskListGrouping.parseDue(it)?.atStartOfDay(ZoneOffset.UTC)?.toInstant()?.toEpochMilli()
    }
    val picker = rememberDatePickerState(initialSelectedDateMillis = initial)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = {
            TextButton(onClick = {
                val picked = picker.selectedDateMillis?.let { TaskMeta.dueFromUtcMillis(it) }
                if (picked != null) onPick(picked) else onDismiss()
            }) { Text("Готово") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Отмена") }
        },
    ) {
        DatePicker(state = picker)
    }
}
