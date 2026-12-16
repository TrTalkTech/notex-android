package app.notex.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.FormatIndentDecrease
import androidx.compose.material.icons.automirrored.filled.FormatIndentIncrease
import androidx.compose.material.icons.automirrored.filled.FormatListBulleted
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Checklist
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatListNumbered
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.FormatUnderlined
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.TableChart
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteStyle
import androidx.compose.ui.text.TextRange

internal enum class NoteEditBar { Insert, Format, Marks, Lists }

internal val DoneYellow = Color(0xFFFFCC00)

internal const val NOTE_SORT_LABEL = "Сортировать список"
internal const val NOTE_SORT_NEED_CARET = "Поставьте курсор в список с чеклистом"
internal const val NOTE_SORT_NO_CHECKS = "В этом списке нет пунктов чеклиста"
internal const val NOTE_SORT_ALREADY = "Список уже отсортирован"
internal const val NOTE_SORT_DONE = "Готово: невыполненные сверху, выполненные внизу"
internal const val NOTE_NOTICE_TAG = "Подсказка"
internal const val NOTE_CHECK_OPEN = "Пункт не выполнен"
internal const val NOTE_CHECK_DONE = "Пункт выполнен"
internal const val NOTE_NOTICE_MS = 2500L

/** Same timestamp line as the note editor heading (creation / last update). */
internal fun noteHeadingDate(millis: Long): String {
    val zoned = Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault())
    return DateTimeFormatter.ofPattern("d MMMM yyyy, HH:mm", Locale("ru")).format(zoned)
}

@Composable
internal fun NoteTopBar(
    editing: Boolean,
    canUndo: Boolean,
    canRedo: Boolean,
    pinned: Boolean,
    inTrash: Boolean,
    hasNote: Boolean,
    hasChecklist: Boolean,
    onBack: () -> Unit,
    onUndo: () -> Unit,
    onRedo: () -> Unit,
    onShare: () -> Unit,
    onSort: () -> Unit,
    onDone: () -> Unit,
    onPin: () -> Unit,
    onTrash: () -> Unit,
    onRestore: () -> Unit = {},
) {
    var more by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        NoteCircleButton(Icons.AutoMirrored.Filled.ArrowBack, "Назад", onClick = onBack)
        Spacer(Modifier.weight(1f))
        NoteCircleButton(
            Icons.AutoMirrored.Filled.Undo,
            "Отменить",
            enabled = canUndo,
            onClick = onUndo,
        )
        if (hasChecklist) {
            NoteCircleButton(Icons.AutoMirrored.Filled.Sort, NOTE_SORT_LABEL, onClick = onSort)
        }
        NoteCircleButton(Icons.Filled.Share, "Поделиться", onClick = onShare)
        Box {
            NoteCircleButton(Icons.Filled.MoreHoriz, "Ещё", onClick = { more = true })
            DropdownMenu(expanded = more, onDismissRequest = { more = false }) {
                DropdownMenuItem(
                    text = { Text(if (pinned) "Открепить" else "Закрепить") },
                    leadingIcon = {
                        Icon(
                            if (pinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                            contentDescription = null,
                        )
                    },
                    onClick = { more = false; onPin() },
                )
                if (canRedo) {
                    DropdownMenuItem(
                        text = { Text("Повторить") },
                        leadingIcon = { Icon(Icons.AutoMirrored.Filled.Redo, contentDescription = null) },
                        onClick = { more = false; onRedo() },
                    )
                }
                if (hasNote && inTrash) {
                    DropdownMenuItem(
                        text = { Text("Восстановить") },
                        leadingIcon = { Icon(Icons.Filled.Restore, contentDescription = null) },
                        onClick = { more = false; onRestore() },
                    )
                }
                if (hasNote) {
                    DropdownMenuItem(
                        text = { Text(if (inTrash) "Удалить навсегда" else "В корзину") },
                        leadingIcon = { Icon(Icons.Filled.Delete, contentDescription = null) },
                        onClick = { more = false; onTrash() },
                    )
                }
            }
        }
        if (editing) {
            NoteCircleButton(
                Icons.Filled.Check,
                "Готово",
                container = DoneYellow,
                content = Color.Black,
                onClick = onDone,
            )
        }
    }
}

@Composable
internal fun NoteViewDock(
    onChecklist: () -> Unit,
    onAttach: () -> Unit,
    onNewNote: () -> Unit,
    showNew: Boolean = true,
) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 20.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(22.dp), verticalAlignment = Alignment.CenterVertically) {
            NoteCircleButton(
                Icons.Filled.Checklist,
                "Чеклист",
                container = Color.Transparent,
                onClick = onChecklist,
            )
            NoteCircleButton(
                Icons.Filled.AttachFile,
                "Вложение",
                container = Color.Transparent,
                onClick = onAttach,
            )
        }
        Spacer(Modifier.weight(1f))
        if (showNew) {
            NoteCircleButton(
                Icons.Filled.Add,
                "Новая заметка",
                onClick = onNewNote,
            )
        }
    }
}

@Composable
internal fun NoteInsertCapsule(
    onAa: () -> Unit,
    onChecklist: () -> Unit,
    onTable: () -> Unit,
    onAttach: () -> Unit,
    onCollapse: (() -> Unit)? = null,
) {
    NoteCapsule {
        CapsuleAa(onClick = onAa)
        CapsuleIcon(Icons.Filled.Checklist, "Чеклист", onClick = onChecklist)
        CapsuleIcon(Icons.Filled.TableChart, "Таблица", onClick = onTable)
        CapsuleIcon(Icons.Filled.AttachFile, "Вложение", onClick = onAttach)
        if (onCollapse != null) {
            CapsuleIcon(Icons.Filled.Close, "Свернуть", onClick = onCollapse)
        }
    }
}

@Composable
internal fun NoteMarksCapsule(
    doc: NoteDoc,
    selection: TextRange,
    typing: NoteStyle?,
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onUnderline: () -> Unit,
    onStrike: () -> Unit,
    onLink: () -> Unit,
    onLists: () -> Unit,
) {
    val active = NoteMarkup.buttonStyle(doc, selection.start, selection.end, typing)
    NoteCapsule {
        CapsuleIcon(Icons.Filled.FormatBold, "Жирный", active.bold, onBold)
        CapsuleIcon(Icons.Filled.FormatItalic, "Курсив", active.italic, onItalic)
        CapsuleIcon(Icons.Filled.FormatUnderlined, "Подчёркивание", active.underline, onUnderline)
        CapsuleIcon(Icons.Filled.FormatStrikethrough, "Зачёркивание", active.strike, onStrike)
        CapsuleIcon(Icons.Filled.Link, "Ссылка", onClick = onLink)
        CapsuleIcon(Icons.AutoMirrored.Filled.List, "Списки", onClick = onLists)
    }
}

@Composable
internal fun NoteListsCapsule(
    doc: NoteDoc,
    selection: TextRange,
    onOutdent: () -> Unit,
    onIndent: () -> Unit,
    onChecklist: () -> Unit,
    onMarks: () -> Unit,
) {
    val canIndent = NoteMarkup.canChangeIndent(doc, selection.start, selection.end, 1)
    val canOutdent = NoteMarkup.canChangeIndent(doc, selection.start, selection.end, -1)
    NoteCapsule {
        CapsuleIcon(
            Icons.AutoMirrored.Filled.FormatIndentDecrease,
            "Убрать отступ",
            canOutdent,
            onClick = onOutdent,
        )
        CapsuleIcon(
            Icons.AutoMirrored.Filled.FormatIndentIncrease,
            "Отступ",
            canIndent,
            onClick = onIndent,
        )
        CapsuleIcon(
            Icons.Filled.Checklist,
            "Чеклист",
            NoteMarkup.checksOn(doc, selection.start, selection.end),
            onChecklist,
        )
        CapsuleIcon(Icons.AutoMirrored.Filled.List, "Стили", active = true, onClick = onMarks)
    }
}

@Composable
internal fun NoteFormatSheet(
    doc: NoteDoc,
    selection: TextRange,
    typing: NoteStyle?,
    onClose: () -> Unit,
    onKind: (NoteLineKind) -> Unit,
    onBold: () -> Unit,
    onItalic: () -> Unit,
    onUnderline: () -> Unit,
    onStrike: () -> Unit,
    onMono: () -> Unit,
    onBullet: () -> Unit,
    onNumber: () -> Unit,
    onOutdent: () -> Unit,
    onIndent: () -> Unit,
    onChecklist: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    val heading = NoteMarkup.headingOn(doc, selection.start, selection.end)
    val bodyOn = heading == null && !NoteMarkup.monoOn(doc, selection.start, selection.end)
    val active = NoteMarkup.buttonStyle(doc, selection.start, selection.end, typing)
    val canIndent = NoteMarkup.canChangeIndent(doc, selection.start, selection.end, 1)
    val canOutdent = NoteMarkup.canChangeIndent(doc, selection.start, selection.end, -1)
    Column(
        Modifier
            .fillMaxWidth()
            .background(colors.surface, RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp))
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Форматирование", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.weight(1f))
            NoteCircleButton(Icons.Filled.Close, "Закрыть", container = colors.surfaceVariant, onClick = onClose)
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(colors.surfaceVariant)
                .padding(4.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            StyleChip("Заголовок", heading == NoteLineKind.Heading2) { onKind(NoteLineKind.Heading2) }
            StyleChip("Подзаголовок", heading == NoteLineKind.Heading3) { onKind(NoteLineKind.Heading3) }
            StyleChip("Основной текст", bodyOn) { onKind(NoteLineKind.Body) }
        }
        Spacer(Modifier.height(10.dp))
        SheetGroup {
            CapsuleIcon(Icons.Filled.FormatBold, "Жирный", active.bold, onBold)
            CapsuleIcon(Icons.Filled.FormatItalic, "Курсив", active.italic, onItalic)
            CapsuleIcon(Icons.Filled.FormatUnderlined, "Подчёркивание", active.underline, onUnderline)
            CapsuleIcon(Icons.Filled.FormatStrikethrough, "Зачёркивание", active.strike, onStrike)
            CapsuleIcon(
                Icons.Filled.Code,
                "Моноширинный",
                NoteMarkup.monoOn(doc, selection.start, selection.end) || active.code,
                onMono,
            )
        }
        Spacer(Modifier.height(10.dp))
        SheetGroup {
            CapsuleIcon(
                Icons.AutoMirrored.Filled.FormatListBulleted,
                "Список",
                NoteMarkup.listOn(doc, selection.start, selection.end, NoteLineKind.Bullet),
                onBullet,
            )
            CapsuleIcon(
                Icons.Filled.FormatListNumbered,
                "Нумерованный список",
                NoteMarkup.listOn(doc, selection.start, selection.end, NoteLineKind.Number),
                onNumber,
            )
            CapsuleIcon(
                Icons.AutoMirrored.Filled.FormatIndentDecrease,
                "Убрать отступ",
                canOutdent,
                onClick = onOutdent,
            )
            CapsuleIcon(
                Icons.AutoMirrored.Filled.FormatIndentIncrease,
                "Отступ",
                canIndent,
                onClick = onIndent,
            )
            CapsuleIcon(
                Icons.Filled.Checklist,
                "Чеклист",
                NoteMarkup.checksOn(doc, selection.start, selection.end),
                onChecklist,
            )
        }
    }
}

@Composable
private fun androidx.compose.foundation.layout.RowScope.StyleChip(label: String, active: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .weight(1f)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) DoneYellow else Color.Transparent)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = onClick,
            )
            .padding(vertical = 8.dp)
            .semantics { contentDescription = label },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            color = if (active) Color.Black else colors.onSurface,
            fontSize = 12.sp,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
        )
    }
}

@Composable
private fun NoteCapsule(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(22.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 8.dp)
            .border(1.dp, noteChromeStroke(), shape)
            .clip(shape)
            .background(noteChromeFill())
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
private fun SheetGroup(content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(16.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .border(1.dp, noteChromeStroke(), shape)
            .clip(shape)
            .background(noteChromeFill())
            .padding(horizontal = 4.dp, vertical = 2.dp),
        horizontalArrangement = Arrangement.SpaceEvenly,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        content()
    }
}

@Composable
internal fun CapsuleAa(onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .focusProperties { canFocus = false }
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .semantics { contentDescription = "Форматирование" },
        contentAlignment = Alignment.Center,
    ) {
        Text("Aa", color = colors.onSurface, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
    }
}

@Composable
private fun CapsuleIcon(
    icon: ImageVector,
    description: String,
    active: Boolean = false,
    onClick: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Box(
        Modifier
            .size(40.dp)
            .focusProperties { canFocus = false }
            .clip(RoundedCornerShape(10.dp))
            .background(if (active) colors.surfaceVariant else Color.Transparent)
            .clickable(onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, contentDescription = description, modifier = Modifier.size(22.dp), tint = colors.onSurface)
    }
}

@Composable
internal fun NoteCircleButton(
    icon: ImageVector,
    description: String,
    enabled: Boolean = true,
    container: Color = Color.Unspecified,
    content: Color = MaterialTheme.colorScheme.onSurface,
    onClick: () -> Unit,
) {
    val ghost = container == Color.Transparent
    val fill = when {
        ghost -> Color.Transparent
        container != Color.Unspecified -> container
        else -> noteChromeFill()
    }
    val showStroke = !ghost && container == Color.Unspecified
    Box(
        Modifier
            .size(40.dp)
            .focusProperties { canFocus = false }
            .then(if (showStroke) Modifier.border(1.dp, noteChromeStroke(), CircleShape) else Modifier)
            .clip(CircleShape)
            .background(fill)
            .clickable(enabled = enabled, onClick = onClick)
            .semantics { contentDescription = description },
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            icon,
            contentDescription = description,
            modifier = Modifier.size(22.dp),
            tint = if (enabled) content else content.copy(alpha = 0.38f),
        )
    }
}

@Composable
internal fun noteChromeFill(): Color {
    return if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        Color(0xFF2C2C2E)
    } else {
        Color.White
    }
}

@Composable
internal fun noteChromeStroke(): Color {
    return if (MaterialTheme.colorScheme.background.luminance() < 0.5f) {
        Color(0xFF5A5A60)
    } else {
        Color(0xFFC6C6CB)
    }
}
