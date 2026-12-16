@file:OptIn(ExperimentalLayoutApi::class)

package app.notex.ui

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.notex.BuildConfig
import app.notex.NoteViewModel
import app.notex.notes.NoteMarkup
import app.notex.sync.S3Check
import app.notex.sync.S3Config
import app.notex.sync.S3Mode
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

internal const val S3_STATUS_TAG = "Статус S3"

private val OkGreen = Color(0xFF2E7D32)

@Composable
internal fun SettingsScreen(model: NoteViewModel) {
    val theme by model.themeMode.collectAsState()
    val textSize by model.noteTextSize.collectAsState()
    LazyColumn(
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item { TabTitleBar(title = "Настройки") {} }
        item {
            SettingsCard {
                Text("Оформление", fontWeight = FontWeight.SemiBold)
                Text("Тема", fontWeight = FontWeight.Medium)
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    ThemeMode.entries.forEach { mode ->
                        ChoiceChip(mode.label, theme == mode) { model.setThemeMode(mode) }
                    }
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Размер текста", fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text("$textSize", color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelLarge)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("А", fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Slider(
                        value = textSize.toFloat(),
                        onValueChange = { model.setNoteTextSize(it.toInt()) },
                        valueRange = NoteMarkup.NOTE_TEXT_SIZE_MIN.toFloat()..NoteMarkup.NOTE_TEXT_SIZE_MAX.toFloat(),
                        steps = NoteMarkup.NOTE_TEXT_SIZE_MAX - NoteMarkup.NOTE_TEXT_SIZE_MIN - 1,
                        modifier = Modifier.weight(1f),
                    )
                    Text("А", fontSize = 22.sp, fontWeight = FontWeight.SemiBold)
                }
                Text(
                    "Так выглядит основной текст.",
                    fontSize = textSize.sp,
                    lineHeight = (textSize * NoteMarkup.BODY_LINE_HEIGHT_SP / 17f).sp,
                )
            }
        }
        item { ArchiveSection(model) }
        item { S3Section(model) }
        item { AboutSection() }
    }
}

@Composable
private fun ArchiveSection(model: NoteViewModel) {
    val archive by model.archiveExport.collectAsState()
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    SettingsCard {
        Text("Экспорт архива", fontWeight = FontWeight.SemiBold)
        Text(
            "Полный zip: Notes, Tasks, Trash и вложения. Без выбора содержимого.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        Button(
            onClick = { model.exportArchive(context) },
            enabled = !archive.busy,
        ) {
            Text(if (archive.busy) "Собираю…" else "Экспортировать всё")
        }
        archive.message?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        archive.error?.takeIf { it.isNotBlank() }?.let {
            Text(it, color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun AboutSection() {
    val context = LocalContext.current
    val colors = MaterialTheme.colorScheme
    SettingsCard {
        Text("О приложении", fontWeight = FontWeight.SemiBold)
        Text("NoteX", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
        Text(
            "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
        Text("Заметки и задачи", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://laktapp.ru")))
        }) { Text("Сайт — laktapp.ru") }
        TextButton(onClick = {
            context.startActivity(Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:support@laktapp.ru")))
        }) { Text("Email — support@laktapp.ru") }
    }
}

@Composable
private fun S3Section(model: NoteViewModel) {
    val state by model.s3Status.collectAsState()
    var endpoint by remember { mutableStateOf(state.config.endpoint) }
    var region by remember { mutableStateOf(state.config.region.ifBlank { "ru-msk" }) }
    var bucket by remember { mutableStateOf(state.config.bucket) }
    var accessKey by remember { mutableStateOf(state.config.accessKey) }
    var secretKey by remember { mutableStateOf(state.config.secretKey) }
    var prefix by remember { mutableStateOf(state.config.prefix) }
    var pathStyle by remember { mutableStateOf(state.config.pathStyle) }
    var mode by remember { mutableStateOf(state.config.mode) }
    var syncDeletions by remember { mutableStateOf(state.config.syncDeletions) }
    fun current() = S3Config(
        endpoint = endpoint,
        region = region,
        bucket = bucket,
        accessKey = accessKey,
        secretKey = secretKey,
        pathStyle = pathStyle,
        prefix = prefix,
        mode = mode,
        syncDeletions = syncDeletions,
    )
    val verifiedNow = S3Check.isVerified(current(), state.verifiedFingerprint)
    val colors = MaterialTheme.colorScheme
    SettingsCard {
        Text("Синхронизация S3", fontWeight = FontWeight.SemiBold)
        val status = when {
            state.checking -> "Проверяю подключение…"
            verifiedNow -> "Подключение проверено ${stamp(state.verifiedAt)}"
            state.verifiedFingerprint.isNotBlank() -> "Настройки изменились — проверьте подключение снова"
            else -> "Не проверено. Синхронизация включится после проверки."
        }
        Text(
            status,
            color = if (verifiedNow) OkGreen else colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.semantics { contentDescription = S3_STATUS_TAG },
        )
        Text(
            "Бакет — архив заметок в бакете или в префиксе внутри него. Папка — как Remotely Save: правки и удаления только в выбранной папке бакета.",
            color = colors.onSurfaceVariant,
            style = MaterialTheme.typography.bodySmall,
        )
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            ChoiceChip("Бакет", mode == S3Mode.ARCHIVE) { mode = S3Mode.ARCHIVE }
            ChoiceChip("Папка в бакете", mode == S3Mode.VAULT_FOLDER) { mode = S3Mode.VAULT_FOLDER }
        }
        S3Field(endpoint, { endpoint = it }, "Адрес", "http://10.0.2.2:19100")
        S3Field(region, { region = it }, "Регион")
        S3Field(bucket, { bucket = it }, "Бакет")
        S3Field(accessKey, { accessKey = it }, "Access key")
        S3Field(secretKey, { secretKey = it }, "Secret key", secret = true)
        S3Field(
            prefix,
            { prefix = it },
            if (mode == S3Mode.VAULT_FOLDER) "Папка в бакете" else "Префикс (необязательно)",
            "00 - Mobile",
        )
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Path-style (MinIO)", modifier = Modifier.weight(1f))
            Switch(checked = pathStyle, onCheckedChange = { pathStyle = it })
        }
        if (mode == S3Mode.VAULT_FOLDER) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Переносить удаления", modifier = Modifier.weight(1f))
                Switch(checked = syncDeletions, onCheckedChange = { syncDeletions = it })
            }
        }
        state.check?.takeIf { !state.checking }?.steps?.forEach { step ->
            val detail = step.detail.removePrefix("${step.label}:").trim()
            Text(
                (if (step.ok) "✓ " else "✗ ") + step.label + if (detail.isNotBlank() && !step.ok) " — $detail" else "",
                color = if (step.ok) OkGreen else colors.error,
                style = MaterialTheme.typography.bodySmall,
            )
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = { model.checkS3(current()) },
                enabled = !state.checking && !state.busy,
            ) { Text(if (state.checking) "Проверяю…" else "Проверить подключение") }
            OutlinedButton(
                onClick = {
                    model.saveS3(current())
                    model.syncS3()
                },
                enabled = verifiedNow && !state.busy && !state.checking,
            ) { Text(if (state.busy) "Синхронизирую…" else "Синхронизировать") }
        }
        if (state.config.accessKey.isNotBlank()) {
            TextButton(onClick = {
                model.clearS3Secrets()
                accessKey = ""
                secretKey = ""
            }) { Text("Забыть ключи") }
        }
        val message = state.message
        if (!message.isNullOrBlank()) {
            Text(message, color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        if (state.lastSync > 0) {
            Text("Последняя синхронизация ${stamp(state.lastSync)}", color = colors.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        }
        val error = state.error
        if (!error.isNullOrBlank()) {
            Text(error, color = colors.error, style = MaterialTheme.typography.bodySmall)
        }
        if (mode == S3Mode.VAULT_FOLDER) {
            Text(
                "Задачи и корзина в этой папке: Tasks/ и Trash/",
                color = colors.onSurfaceVariant,
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

@Composable
private fun S3Field(
    value: String,
    onValue: (String) -> Unit,
    label: String,
    placeholder: String? = null,
    secret: Boolean = false,
) {
    OutlinedTextField(
        value,
        onValue,
        label = { Text(label) },
        placeholder = placeholder?.let { { Text(it) } },
        modifier = Modifier.fillMaxWidth(),
        singleLine = true,
        visualTransformation = if (secret) PasswordVisualTransformation() else androidx.compose.ui.text.input.VisualTransformation.None,
    )
}

@Composable
private fun SettingsCard(content: @Composable () -> Unit) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            content()
        }
    }
}

private fun stamp(millis: Long): String =
    DateTimeFormatter.ofPattern("d MMM, HH:mm", Locale("ru"))
        .format(Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()))
