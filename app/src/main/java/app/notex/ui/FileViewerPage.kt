package app.notex.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.compose.foundation.Image
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import app.notex.R
import app.notex.attachments.DocumentKinds
import app.notex.attachments.OfficePage
import app.notex.attachments.OfficePreview
import app.notex.attachments.SpreadsheetPreview
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun FileViewerDialog(
    file: File,
    fileName: String,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
) {
    val colors = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onBack,
        properties = DialogProperties(
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        Surface(
            modifier = Modifier.fillMaxSize(),
            color = colors.background,
        ) {
            FileViewerPage(
                file = file,
                fileName = fileName,
                onBack = onBack,
                onOpenExternal = onOpenExternal,
            )
        }
    }
}

@Composable
fun FileViewerPage(
    file: File,
    fileName: String,
    onBack: () -> Unit,
    onOpenExternal: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = MaterialTheme.colorScheme
    Column(
        modifier = modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                onClick = onBack,
                shape = CircleShape,
                color = colors.surfaceVariant,
            ) {
                Text(
                    text = "‹",
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface,
                )
            }
            Text(
                text = fileName,
                modifier = Modifier
                    .weight(1f)
                    .padding(horizontal = 12.dp),
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Surface(
                onClick = onOpenExternal,
                shape = CircleShape,
                color = colors.surfaceVariant,
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Outlined.OpenInNew,
                    contentDescription = stringResource(R.string.attachment_open_external),
                    tint = colors.onSurface,
                    modifier = Modifier
                        .padding(10.dp)
                        .size(20.dp),
                )
            }
        }
        when {
            DocumentKinds.isPdf(fileName) -> PdfView(file, Modifier.weight(1f).fillMaxWidth())
            DocumentKinds.isSpreadsheet(fileName) -> SpreadsheetDocumentView(file, Modifier.weight(1f).fillMaxWidth())
            DocumentKinds.isOffice(fileName) -> OfficeDocumentView(file, Modifier.weight(1f).fillMaxWidth())
            DocumentKinds.isImage(fileName) -> ImageFileView(file, Modifier.weight(1f).fillMaxWidth())
            DocumentKinds.isText(fileName) -> TextFileView(file, Modifier.weight(1f).fillMaxWidth())
            else -> {
                Text(
                    text = stringResource(R.string.file_viewer_unsupported),
                    color = colors.onSurfaceVariant,
                    modifier = Modifier.padding(20.dp),
                )
            }
        }
    }
}

@Composable
private fun SpreadsheetDocumentView(file: File, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val key = file.absolutePath + ":" + file.length()
    var rows by remember(key) { mutableStateOf<List<List<String>>>(emptyList()) }
    var loading by remember(key) { mutableStateOf(true) }
    LaunchedEffect(key) {
        loading = true
        rows = withContext(Dispatchers.IO) {
            runCatching { SpreadsheetPreview.parse(file) }.getOrDefault(emptyList())
        }
        loading = false
    }
    when {
        loading -> LoadingLabel(modifier)
        rows.isNotEmpty() -> SpreadsheetTable(rows, modifier)
        else -> {
            Text(
                text = stringResource(R.string.file_viewer_office_failed),
                color = colors.onSurfaceVariant,
                modifier = modifier.padding(20.dp),
            )
        }
    }
}

@Composable
private fun SpreadsheetTable(rows: List<List<String>>, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val vertical = rememberScrollState()
    val horizontal = rememberScrollState()
    Column(
        modifier = modifier
            .horizontalScroll(horizontal)
            .verticalScroll(vertical)
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        rows.forEachIndexed { index, row ->
            if (index > 0) {
                HorizontalDivider(color = colors.outline)
            }
            Row {
                row.forEach { cell ->
                    Text(
                        text = cell.ifBlank { " " },
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (index == 0) colors.onSurface else colors.onSurfaceVariant,
                        modifier = Modifier
                            .widthIn(min = 88.dp, max = 220.dp)
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun OfficeDocumentView(file: File, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val key = file.absolutePath + ":" + file.length()
    var pages by remember(key) { mutableStateOf<List<OfficePage>>(emptyList()) }
    var loading by remember(key) { mutableStateOf(true) }
    LaunchedEffect(key) {
        loading = true
        pages = withContext(Dispatchers.IO) {
            runCatching { OfficePreview.render(file) }.getOrDefault(emptyList())
        }
        loading = false
    }
    when {
        loading -> LoadingLabel(modifier)
        pages.isEmpty() -> {
            Text(
                text = stringResource(R.string.file_viewer_office_failed),
                color = colors.onSurfaceVariant,
                modifier = modifier.padding(20.dp),
            )
        }
        else -> OfficeTextPages(pages, modifier)
    }
}

@Composable
private fun OfficeTextPages(pages: List<OfficePage>, modifier: Modifier = Modifier) {
    if (pages.isEmpty()) return
    val colors = MaterialTheme.colorScheme
    var index by remember(pages) { mutableIntStateOf(0) }
    val page = pages[index.coerceIn(0, pages.lastIndex)]
    Column(modifier) {
        if (pages.size > 1) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { if (index > 0) index -= 1 },
                    enabled = index > 0,
                ) {
                    Text(stringResource(R.string.file_viewer_prev), color = noteLinkColor())
                }
                Text(
                    text = stringResource(R.string.file_viewer_page, index + 1, pages.size),
                    modifier = Modifier.weight(1f),
                    color = colors.onSurfaceVariant,
                )
                TextButton(
                    onClick = { if (index < pages.lastIndex) index += 1 },
                    enabled = index < pages.lastIndex,
                ) {
                    Text(stringResource(R.string.file_viewer_next), color = noteLinkColor())
                }
            }
        }
        Column(
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 8.dp),
        ) {
            if (pages.size > 1) {
                Text(
                    text = page.title,
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    modifier = Modifier.padding(bottom = 8.dp),
                )
            }
            Text(
                text = page.text,
                color = colors.onSurface,
                style = MaterialTheme.typography.bodyMedium,
            )
        }
    }
}

@Composable
private fun PdfView(file: File, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val key = file.absolutePath + ":" + file.length()
    var pages by remember(key) {
        mutableStateOf(if (PdfPageCache.key == key) PdfPageCache.pages else emptyList())
    }
    LaunchedEffect(key) {
        if (PdfPageCache.key == key && PdfPageCache.pages.isNotEmpty()) {
            pages = PdfPageCache.pages
            return@LaunchedEffect
        }
        val rendered = mutableListOf<Bitmap>()
        withContext(Dispatchers.IO) {
            renderPdf(file) { bitmap ->
                rendered += bitmap
                val snapshot = rendered.toList()
                withContext(Dispatchers.Main) {
                    PdfPageCache.key = key
                    PdfPageCache.pages = snapshot
                    pages = snapshot
                }
            }
        }
    }
    Column(
        modifier = modifier.verticalScroll(rememberScrollState()),
    ) {
        if (pages.isEmpty()) {
            Text(
                text = stringResource(R.string.file_viewer_opening),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(20.dp),
            )
        }
        pages.forEach { bitmap ->
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(8.dp),
                contentScale = ContentScale.FillWidth,
            )
        }
    }
}

@Composable
private fun ImageFileView(file: File, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val bitmap = remember(file.absolutePath, file.length()) {
        BitmapFactory.decodeFile(file.absolutePath)
    }
    if (bitmap == null) {
        Text(
            text = stringResource(R.string.file_viewer_office_failed),
            color = colors.onSurfaceVariant,
            modifier = modifier.padding(20.dp),
        )
        return
    }
    Box(
        modifier = modifier.verticalScroll(rememberScrollState()),
        contentAlignment = Alignment.TopCenter,
    ) {
        Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = file.name,
            modifier = Modifier
                .fillMaxWidth()
                .padding(8.dp),
            contentScale = ContentScale.FillWidth,
        )
    }
}

@Composable
private fun TextFileView(file: File, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val text = remember(file.absolutePath, file.length()) {
        runCatching { file.readText().take(200_000) }.getOrDefault("")
    }
    Column(
        modifier = modifier
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
    ) {
        Text(
            text = text.ifBlank { stringResource(R.string.file_viewer_office_failed) },
            color = colors.onSurface,
            style = MaterialTheme.typography.bodyMedium,
        )
    }
}

@Composable
private fun LoadingLabel(modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            CircularProgressIndicator(color = colors.onSurface)
            Text(
                text = stringResource(R.string.file_viewer_opening),
                color = colors.onSurfaceVariant,
                modifier = Modifier.padding(top = 12.dp),
            )
        }
    }
}

private object PdfPageCache {
    var key: String? = null
    var pages: List<Bitmap> = emptyList()
}

private suspend fun renderPdf(file: File, onPage: suspend (Bitmap) -> Unit) {
    val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    PdfRenderer(descriptor).use { renderer ->
        val count = minOf(renderer.pageCount, 30)
        for (index in 0 until count) {
            val bitmap = renderer.openPage(index).use { page ->
                val width = 1080
                val height = (width.toFloat() / page.width * page.height).toInt().coerceAtLeast(1)
                Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888).also { bitmap ->
                    bitmap.eraseColor(android.graphics.Color.WHITE)
                    page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                }
            }
            onPage(bitmap)
        }
    }
}
