@file:OptIn(ExperimentalMaterial3Api::class)

package app.notex.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.snap
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.StickyNote2
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.Checklist
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import app.notex.NoteViewModel
import app.notex.data.Note
import app.notex.data.NoteKinds
import app.notex.data.showsInNoteList
import app.notex.notes.NoteBlock
import app.notex.notes.NoteListGrouping
import app.notex.notes.NoteMarkup
import coil.compose.AsyncImage
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

internal enum class NoteXTab(val route: String, val label: String) {
    Notes("notes", "Заметки"),
    Tasks("tasks", "Задачи"),
    Settings("settings", "Настройки"),
}

@Composable
fun NoteXApp(model: NoteViewModel) {
    val nav = rememberNavController()
    val entry by nav.currentBackStackEntryAsState()
    val route = entry?.destination?.route
    val roots = NoteXTab.entries.map { it.route }.toSet()
    val textSize by model.noteTextSize.collectAsState()
    CompositionLocalProvider(LocalNoteTextSizeSp provides textSize) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.systemBars.union(WindowInsets.displayCutout),
            bottomBar = {
                if (route == null || route in roots) {
                    NoteXBottomBar(
                        selected = NoteXTab.entries.firstOrNull { it.route == route } ?: NoteXTab.Notes,
                        onSelect = { nav.openTab(it.route) },
                    )
                }
            },
        ) { padding ->
            NavHost(
                navController = nav,
                startDestination = NoteXTab.Notes.route,
                modifier = Modifier.padding(padding),
                enterTransition = { EnterTransition.None },
                exitTransition = { fadeOut(snap()) },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { fadeOut(snap()) },
            ) {
                composable(NoteXTab.Notes.route) { NavPane { NotesScreen(model, nav) } }
                composable(NoteXTab.Tasks.route) { NavPane { TasksScreen(model) { id -> nav.navigate("task/$id") } } }
                composable(NoteXTab.Settings.route) { NavPane { SettingsScreen(model) } }
                composable(
                    "task/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { back ->
                    NavPane {
                        TaskScreen(
                            model = model,
                            id = back.arguments?.getString("id").orEmpty(),
                            onBack = { nav.popBackStack() },
                        )
                    }
                }
                composable(
                    "note/{id}",
                    arguments = listOf(navArgument("id") { type = NavType.StringType }),
                ) { back ->
                    NavPane {
                        NoteScreen(
                            model = model,
                            id = back.arguments?.getString("id").orEmpty(),
                            onBack = { nav.popBackStack() },
                            onNewNote = { nav.navigate("note/new") },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun NavPane(content: @Composable () -> Unit) {
    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        content = content,
    )
}

private fun NavHostController.openTab(route: String) {
    navigate(route) {
        popUpTo(graph.findStartDestination().id) {
            saveState = true
        }
        launchSingleTop = true
        restoreState = true
    }
}

/** Floating capsule bar, same geometry as Calendar 2.0 `JournalBottomBar`. */
@Composable
internal fun NoteXBottomBar(
    selected: NoteXTab,
    onSelect: (NoteXTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier
            .navigationBarsPadding()
            .padding(horizontal = 28.dp, vertical = 10.dp)
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(MaterialTheme.colorScheme.surface)
            .padding(vertical = 8.dp, horizontal = 8.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        NoteXNavItem(
            icon = Icons.AutoMirrored.Outlined.StickyNote2,
            label = NoteXTab.Notes.label,
            selected = selected == NoteXTab.Notes,
            onClick = { onSelect(NoteXTab.Notes) },
        )
        NoteXNavItem(
            icon = Icons.Outlined.Checklist,
            label = NoteXTab.Tasks.label,
            selected = selected == NoteXTab.Tasks,
            onClick = { onSelect(NoteXTab.Tasks) },
        )
        NoteXNavItem(
            icon = Icons.Outlined.Settings,
            label = NoteXTab.Settings.label,
            selected = selected == NoteXTab.Settings,
            onClick = { onSelect(NoteXTab.Settings) },
        )
    }
}

@Composable
private fun NoteXNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val tint = if (selected) colors.primary else colors.onSurfaceVariant
    Column(
        modifier = Modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .semantics { this.selected = selected }
            .padding(horizontal = 10.dp, vertical = 4.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(imageVector = icon, contentDescription = label, tint = tint, modifier = Modifier.size(25.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = tint,
            maxLines = 1,
        )
    }
}

internal object SwipeRowPolicy {
    fun stayDismissedAfterAction(): Boolean = true
}

@Composable
internal fun SwipeRow(
    startEnabled: Boolean,
    startLabel: String,
    startIcon: ImageVector,
    startColor: Color,
    onStart: () -> Unit,
    endLabel: String,
    onEnd: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val state = rememberSwipeToDismissBoxState(
        confirmValueChange = { value ->
            when (value) {
                SwipeToDismissBoxValue.StartToEnd -> startEnabled
                SwipeToDismissBoxValue.EndToStart -> SwipeRowPolicy.stayDismissedAfterAction()
                SwipeToDismissBoxValue.Settled -> true
            }
        },
    )
    LaunchedEffect(state.currentValue) {
        when (state.currentValue) {
            SwipeToDismissBoxValue.StartToEnd -> onStart()
            SwipeToDismissBoxValue.EndToStart -> onEnd()
            SwipeToDismissBoxValue.Settled -> Unit
        }
    }
    SwipeToDismissBox(
        modifier = modifier,
        state = state,
        enableDismissFromStartToEnd = startEnabled,
        backgroundContent = {
            val start = state.targetValue == SwipeToDismissBoxValue.StartToEnd
            val end = state.targetValue == SwipeToDismissBoxValue.EndToStart
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(16.dp))
                    .background(
                        when {
                            end -> Color(0xFFC62828)
                            start -> startColor
                            else -> Color.Transparent
                        },
                    )
                    .padding(horizontal = 20.dp),
            ) {
                if (start) {
                    Row(Modifier.align(Alignment.CenterStart), verticalAlignment = Alignment.CenterVertically) {
                        Icon(startIcon, contentDescription = null, tint = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Text(startLabel, color = Color.White)
                    }
                }
                if (end) {
                    Row(Modifier.align(Alignment.CenterEnd), verticalAlignment = Alignment.CenterVertically) {
                        Text(endLabel, color = Color.White)
                        Spacer(Modifier.width(8.dp))
                        Icon(Icons.Filled.Delete, contentDescription = null, tint = Color.White)
                    }
                }
            }
        },
    ) {
        Box(Modifier.weight(1f)) { content() }
    }
}

@Composable
internal fun TabTitleBar(
    title: String,
    subtitle: String? = null,
    leading: @Composable (() -> Unit)? = null,
    actions: @Composable RowScope.() -> Unit,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 20.dp, end = 16.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.Top,
    ) {
        if (leading != null) {
            Box(Modifier.padding(end = 12.dp)) { leading() }
        }
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Bold,
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.Top,
            content = actions,
        )
    }
}

@Composable
internal fun SearchQueryField(
    query: String,
    onQuery: (String) -> Unit,
    focus: FocusRequester,
) {
    val colors = MaterialTheme.colorScheme
    val keyboard = LocalSoftwareKeyboardController.current
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.surface)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Filled.Search, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
        Spacer(Modifier.width(8.dp))
        BasicTextField(
            value = query,
            onValueChange = onQuery,
            modifier = Modifier.weight(1f).focusRequester(focus),
            singleLine = true,
            textStyle = TextStyle(color = colors.onSurface, fontSize = 16.sp),
            cursorBrush = SolidColor(colors.onSurface),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { keyboard?.hide() }),
            decorationBox = { inner ->
                Box {
                    if (query.isEmpty()) {
                        Text("Поиск", color = colors.onSurfaceVariant, fontSize = 16.sp)
                    }
                    inner()
                }
            },
        )
        if (query.isNotEmpty()) {
            IconButton(onClick = { onQuery("") }, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Filled.Close, contentDescription = "Очистить", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NotesScreen(model: NoteViewModel, nav: NavHostController) {
    val notes by model.notes.collectAsState()
    val s3 by model.s3Status.collectAsState()
    var trash by remember { mutableStateOf(false) }
    var more by remember { mutableStateOf(false) }
    var searching by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var confirmEmpty by remember { mutableStateOf(false) }
    val searchFocus = remember { FocusRequester() }
    val colors = MaterialTheme.colorScheme
    val needle = query.trim()
    val pool = if (trash) notes.filter { it.trashed } else notes.filter { it.showsInNoteList() }
    val visible = pool.filter { note ->
        if (needle.isEmpty()) true
        else note.title.contains(needle, ignoreCase = true) ||
            NoteMarkup.plain(note.body).contains(needle, ignoreCase = true)
    }
    val sections = if (trash) emptyList() else NoteListGrouping.sections(visible, System.currentTimeMillis())
    val total = pool.size
    if (trash) {
        BackHandler { trash = false; query = ""; searching = false }
    }
    LaunchedEffect(searching) {
        if (searching) searchFocus.requestFocus()
    }
    Box(Modifier.fillMaxSize().background(colors.background)) {
        Column(Modifier.fillMaxSize()) {
            TabTitleBar(
                title = if (trash) "Корзина" else "Заметки",
                subtitle = if (trash) null else NoteListGrouping.countLabel(total),
                leading = if (trash) {
                    {
                        NoteCircleButton(
                            Icons.AutoMirrored.Filled.ArrowBack,
                            "К заметкам",
                            onClick = { trash = false; query = ""; searching = false },
                        )
                    }
                } else {
                    null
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
                if (trash && pool.isNotEmpty()) {
                    TextButton(onClick = { confirmEmpty = true }) { Text("Очистить") }
                }
                if (!trash) {
                    Box {
                        NoteCircleButton(Icons.Filled.MoreHoriz, "Ещё", onClick = { more = true })
                        DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                            DropdownMenuItem(
                                text = { Text("Корзина") },
                                leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                                onClick = { more = false; trash = true; query = ""; searching = false },
                            )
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
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = if (trash) 12.dp else 72.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    val syncError = s3.error
                    if (!syncError.isNullOrBlank()) {
                        item(key = "s3-sync-error") {
                            Text(
                                syncError,
                                color = colors.error,
                                style = MaterialTheme.typography.bodySmall,
                                modifier = Modifier.padding(4.dp),
                            )
                        }
                    }
                    if (visible.isEmpty()) {
                        item {
                            Text(
                                when {
                                    trash -> "Корзина пуста"
                                    needle.isNotEmpty() -> "Ничего не найдено."
                                    else -> "Пока нет заметок. Нажмите кнопку новой заметки."
                                },
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(top = 12.dp),
                            )
                        }
                    }
                    if (trash) {
                        items(visible, key = { it.id }) { note ->
                            SwipeRow(
                                startEnabled = true,
                                startLabel = "Вернуть",
                                startIcon = Icons.Filled.Restore,
                                startColor = Color(0xFF1565C0),
                                onStart = { model.restoreNote(note.id) },
                                endLabel = "Навсегда",
                                onEnd = { model.deleteNote(note.id) },
                                modifier = Modifier.animateItem(),
                            ) {
                                TrashCard(note, onRestore = { model.restoreNote(note.id) })
                            }
                        }
                    }
                    sections.forEachIndexed { sIndex, section ->
                        item(key = "note-h-${section.title}") {
                            Text(
                                section.title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.padding(
                                    start = 4.dp,
                                    end = 4.dp,
                                    top = if (sIndex == 0) 0.dp else 4.dp,
                                ),
                            )
                        }
                        items(section.notes, key = { it.id }) { note ->
                            SwipeRow(
                                startEnabled = trash,
                                startLabel = "Вернуть",
                                startIcon = Icons.Filled.Restore,
                                startColor = Color(0xFF1565C0),
                                onStart = { model.restoreNote(note.id) },
                                endLabel = if (trash) "Навсегда" else "Удалить",
                                onEnd = {
                                    if (trash) model.deleteNote(note.id) else model.trashNote(note.id)
                                },
                                modifier = Modifier.animateItem(),
                            ) {
                                NoteCard(model, note, onClick = { nav.navigate("note/${note.id}") })
                            }
                        }
                    }
                }
            }
        }
        if (!trash) {
            Box(
                Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 16.dp, bottom = 10.dp),
            ) {
                NoteCircleButton(
                    Icons.Filled.Add,
                    "Новая заметка",
                    container = colors.primary,
                    content = colors.onPrimary,
                    onClick = { nav.navigate("note/new") },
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
internal fun TrashCard(note: Note, onRestore: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val kind = if (note.kind == NoteKinds.TASK) "задача" else "заметка"
    val whenText = trashDate(note.trashedAt.takeIf { it > 0L } ?: note.updatedAt)
    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Column(
                Modifier.weight(1f).padding(vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Text(
                    note.title.ifBlank { if (note.kind == NoteKinds.TASK) "Задача" else "Заметка" },
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    if (whenText.isBlank()) kind else "$kind · $whenText",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                )
            }
            IconButton(onClick = onRestore) {
                Icon(Icons.Filled.Restore, contentDescription = "Восстановить", tint = Color(0xFF1565C0))
            }
        }
    }
}

private fun trashDate(millis: Long): String {
    if (millis <= 0L) return ""
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
}

@Composable
private fun NoteCard(model: NoteViewModel, note: Note, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val now = remember { System.currentTimeMillis() }
    Card(
        onClick = onClick,
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = colors.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            val image = remember(note.body) {
                NoteMarkup.parse(note.body).blocks.filterIsInstance<NoteBlock.Image>().firstOrNull()
            }
            if (image != null) {
                AsyncImage(
                    model = model.noteMediaFile(note.id, image.name),
                    contentDescription = null,
                    modifier = Modifier
                        .size(44.dp)
                        .clip(RoundedCornerShape(8.dp)),
                    contentScale = ContentScale.Crop,
                )
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (note.pinned) {
                        Icon(
                            Icons.Filled.PushPin,
                            contentDescription = null,
                            modifier = Modifier.size(14.dp),
                            tint = colors.onSurfaceVariant,
                        )
                    }
                    Text(
                        NoteListGrouping.cardTitle(note),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                }
                Text(
                    "${NoteListGrouping.metaPrefix(note.updatedAt, now)}  ${NoteListGrouping.cardPreview(note)}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}

@Composable
internal fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
        modifier = Modifier.semantics { this.selected = selected },
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
            style = MaterialTheme.typography.labelLarge,
        )
    }
}