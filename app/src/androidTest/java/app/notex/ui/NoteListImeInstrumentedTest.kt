package app.notex.ui

import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.notex.notes.NoteDoc
import app.notex.notes.NoteLine
import app.notex.notes.NoteLineKind
import app.notex.notes.NoteMarkup
import app.notex.notes.NoteRun
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.delay
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NoteListImeInstrumentedTest {
    private fun listDoc() = NoteDoc(
        listOf(
            NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("пункт альфа"))),
            NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пункт бета"))),
            NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("пункт гамма"))),
        ),
    )

    @Test
    fun emuListMark001CompositionPaintKeepsHangAndGutters() {
        val gutters = CopyOnWriteArrayList<Int>()
        val hang = CopyOnWriteArrayList<Int>()
        val ready = CountDownLatch(1)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val measurer = rememberTextMeasurer()
                    val doc = listDoc()
                    val visual = NoteMarkup.visual(doc)
                    val styled = noteAnnotated(doc, 17, Color.Unspecified)
                    val at = NoteMarkup.caretAtLineEnd(doc, 1)
                    val base = measurer.measure(styled)
                    var prev = NoteListGutters.gutters(doc, base)
                    gutters += prev.size
                    hang += styled.paragraphStyles.size
                    repeat(12) { step ->
                        val grown = visual.substring(0, at) + "я".repeat(step + 1) + visual.substring(at)
                        val painted = NoteFieldEcho.paintChrome(styled, visual, grown)
                        assertNotNull(painted)
                        hang += painted!!.paragraphStyles.size
                        val layout = measurer.measure(painted)
                        val shown = NoteListGutters.shownGutters(doc, layout, prev)
                        prev = shown
                        gutters += shown.size
                    }
                    LaunchedEffect(Unit) { ready.countDown() }
                }
            }
            assertTrue(ready.await(8, TimeUnit.SECONDS))
        }
        assertEquals(13, gutters.size)
        gutters.forEach { count -> assertEquals(3, count) }
        hang.forEach { count -> assertTrue(count > 0) }
    }

    @Test
    fun emuIme072CompositionFramesDoNotEditAndKeepGutters() {
        val gutterCounts = CopyOnWriteArrayList<Int>()
        val hangCounts = CopyOnWriteArrayList<Int>()
        val edits = CopyOnWriteArrayList<Int>()
        val done = CountDownLatch(1)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val doc = listDoc()
                    val visual = NoteMarkup.visual(doc)
                    val annotated = noteAnnotated(doc, 17, Color.Unspecified)
                    var field by remember {
                        mutableStateOf(TextFieldValue(annotated, TextRange(visual.length)))
                    }
                    val lastGutters = remember { arrayOf(emptyList<ListGutter>()) }
                    var editCount = 0
                    LaunchedEffect(Unit) {
                        repeat(12) { step ->
                            val grown = visual + "а".repeat(step + 1)
                            val next = TextFieldValue(
                                grown,
                                TextRange(grown.length),
                                TextRange(visual.length, grown.length),
                            )
                            val composingNow = next.composition?.takeIf { it.length > 0 } != null
                            if (NoteFieldEcho.shouldDeferDocCommit(composingNow) &&
                                !NoteFieldEcho.isImeSuggestionCommit(field, next)
                            ) {
                                field = NoteFieldEcho.carryChrome(annotated, visual, next)
                            } else {
                                editCount += 1
                                field = next
                            }
                            delay(16)
                        }
                        edits += editCount
                        done.countDown()
                    }
                    Box {
                        BasicTextField(
                            value = field,
                            onValueChange = {},
                            onTextLayout = { result ->
                                hangCounts += result.layoutInput.text.paragraphStyles.size
                                val shown = NoteListGutters.shownGutters(doc, result, lastGutters[0])
                                if (shown.isNotEmpty()) lastGutters[0] = shown
                                gutterCounts += shown.size
                            },
                            modifier = Modifier.testTag("note-ime-field"),
                        )
                    }
                }
            }
            assertTrue(done.await(8, TimeUnit.SECONDS))
            Handler(Looper.getMainLooper()).let { handler ->
                val idle = CountDownLatch(1)
                handler.post { idle.countDown() }
                idle.await(2, TimeUnit.SECONDS)
            }
        }
        assertEquals(0, edits.single())
        assertTrue(gutterCounts.isNotEmpty())
        assertTrue(gutterCounts.all { it == 3 })
        assertTrue(hangCounts.any { it > 0 })
    }

    private fun wrapDoc() = NoteDoc(
        listOf(
            NoteLine(
                NoteLineKind.Check,
                runs = listOf(
                    NoteRun(
                        "Дозорные на Стене раз в час сверяют, все ли вороны долетели до замка",
                    ),
                ),
            ),
        ),
    )

    private val bodyStyle = TextStyle(fontSize = 17.sp, lineHeight = 24.sp)

    private fun wrapBox(result: TextLayoutResult): Float {
        if (result.lineCount < 2) return -1f
        val last = (result.layoutInput.text.length - 1).coerceAtLeast(0)
        val start = result.getLineStart(1).coerceIn(0, last)
        return result.getBoundingBox(start).left
    }

    @Test
    fun emuListJumpHang001WrapStaysInTextColumn() {
        val measured = CopyOnWriteArrayList<Float>()
        val fieldWrap = CopyOnWriteArrayList<Float>()
        val ready = CountDownLatch(1)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val measurer = rememberTextMeasurer()
                    val density = LocalDensity.current
                    val width = with(density) { 320.dp.roundToPx() }
                    val doc = wrapDoc()
                    val styled = noteAnnotated(doc, 17, Color.Unspecified)
                    val result = measurer.measure(
                        styled,
                        style = bodyStyle,
                        constraints = Constraints(maxWidth = width),
                    )
                    measured += wrapBox(result)
                    var field by remember { mutableStateOf(TextFieldValue(styled)) }
                    BasicTextField(
                        value = field,
                        onValueChange = { field = it },
                        textStyle = bodyStyle,
                        modifier = Modifier.width(320.dp).fillMaxWidth(),
                        onTextLayout = { layout ->
                            fieldWrap += wrapBox(layout)
                        },
                    )
                    LaunchedEffect(Unit) { ready.countDown() }
                }
            }
            assertTrue(ready.await(8, TimeUnit.SECONDS))
        }
        assertTrue("measured wrap=${measured.joinToString()}", measured.any { it > 12f })
        assertTrue("field wrap=${fieldWrap.joinToString()}", fieldWrap.any { it > 12f })
    }

    @Test
    fun emuListJumpHang002UnstyledImeBufferRestoresWrapHang() {
        val wrapLeft = CopyOnWriteArrayList<Float>()
        val ready = CountDownLatch(1)
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val measurer = rememberTextMeasurer()
                    val density = LocalDensity.current
                    val width = with(density) { 320.dp.roundToPx() }
                    val doc = wrapDoc()
                    val visual = NoteMarkup.visual(doc)
                    val styled = noteAnnotated(doc, 17, Color.Unspecified)
                    val grown = visual + "я"
                    val next = TextFieldValue(
                        grown,
                        TextRange(grown.length),
                        TextRange(visual.length, grown.length),
                    )
                    val raw = measurer.measure(
                        next.annotatedString,
                        style = bodyStyle,
                        constraints = Constraints(maxWidth = width),
                    )
                    val carried = NoteFieldEcho.carryChrome(styled, visual, next)
                    val restored = measurer.measure(
                        carried.annotatedString,
                        style = bodyStyle,
                        constraints = Constraints(maxWidth = width),
                    )
                    wrapLeft += wrapBox(raw)
                    wrapLeft += wrapBox(restored)
                    LaunchedEffect(Unit) { ready.countDown() }
                }
            }
            assertTrue(ready.await(8, TimeUnit.SECONDS))
        }
        assertTrue("wrap samples=${wrapLeft.joinToString()}", wrapLeft.size >= 2)
        val raw = wrapLeft[wrapLeft.lastIndex - 1]
        val carried = wrapLeft.last()
        assertTrue("raw wrap must sit under marker $raw", raw < 12f)
        assertTrue("carried wrap must hang $carried", carried > raw + 12f)
    }

    @Test
    fun emuListJumpHang003LongChecklistWrapsBesideMarkers() {
        val wrapBoxes = CopyOnWriteArrayList<Float>()
        val gutterCount = CopyOnWriteArrayList<Int>()
        val overlap = CopyOnWriteArrayList<String>()
        val ready = CountDownLatch(1)
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("Ночной дозор переносит в архив разъезды, которых нет в списке замков Севера"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("Поиск должен находить воронов и в открытой башне, и в архиве Цитадели сразу"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("Снять лишние знамёна"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("Дозорные на Стене раз в час сверяют, все ли вороны долетели до замка"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("Для письма выбирать ворона по последней вести. Туда же слать ответ"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("Сигнал на башне есть, а в замке его не видно."))),
            ),
        )
        val productionBody = TextStyle(
            fontFamily = FontFamily.Default,
            fontWeight = FontWeight.Normal,
            fontSize = 17.sp,
            lineHeight = noteLineHeight(17, NoteMarkup.BODY_LINE_HEIGHT_SP),
            lineHeightStyle = LineHeightStyle(
                alignment = LineHeightStyle.Alignment.Center,
                trim = LineHeightStyle.Trim.Both,
            ),
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    val styled = noteAnnotated(doc, 17, Color.Unspecified)
                    val lastGutters = remember { arrayOf(emptyList<ListGutter>()) }
                    var field by remember { mutableStateOf(TextFieldValue(styled)) }
                    val density = LocalDensity.current
                    BasicTextField(
                        value = field,
                        onValueChange = { field = it },
                        textStyle = productionBody,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 20.dp)
                            .drawWithContent {
                                drawContent()
                                val radius = with(density) { 10.dp.toPx() }
                                val markerLeft = with(density) { 2.dp.toPx() }
                                lastGutters[0].forEach { gutter ->
                                    val cy = (gutter.top + gutter.bottom) / 2f
                                    drawCircle(
                                        color = Color.Black,
                                        radius = radius,
                                        center = Offset(gutter.left + markerLeft + radius, cy),
                                        style = Stroke(width = with(density) { 1.4.dp.toPx() }),
                                    )
                                }
                            },
                        onTextLayout = { layout ->
                            val shown = NoteListGutters.shownGutters(doc, layout, lastGutters[0])
                            if (shown.isNotEmpty()) lastGutters[0] = shown
                            gutterCount += shown.size
                            val text = layout.layoutInput.text
                            var prevBottom = Float.NEGATIVE_INFINITY
                            for (i in 0 until layout.lineCount) {
                                val top = layout.getLineTop(i)
                                val bottom = layout.getLineBottom(i)
                                val height = bottom - top
                                if (height < 2f) continue
                                if (top + 0.5f < prevBottom) {
                                    overlap += "L$i top=$top prev=$prevBottom"
                                }
                                prevBottom = bottom
                                val start = layout.getLineStart(i)
                                if (start <= 0 || start >= text.length) continue
                                if (text[start] == '\n') continue
                                if (text[start - 1] == '\n') continue
                                wrapBoxes += wrapBoxLine(layout, i)
                            }
                        },
                    )
                    LaunchedEffect(Unit) {
                        delay(400)
                        ready.countDown()
                    }
                }
            }
            assertTrue(ready.await(8, TimeUnit.SECONDS))
            runCatching {
                val bmp = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
                val out = File(
                    InstrumentationRegistry.getInstrumentation().targetContext.cacheDir,
                    "hang003.png",
                )
                out.outputStream().use { stream ->
                    bmp.compress(Bitmap.CompressFormat.PNG, 100, stream)
                }
            }
        }
        assertTrue("gutters=${gutterCount.joinToString()}", gutterCount.any { it == 6 })
        assertTrue("wraps=${wrapBoxes.joinToString()}", wrapBoxes.isNotEmpty())
        assertTrue("wraps under marker ${wrapBoxes.joinToString()}", wrapBoxes.all { it > 12f })
        assertTrue("overlap ${overlap.joinToString()}", overlap.isEmpty())
    }

    private fun wrapBoxLine(result: TextLayoutResult, line: Int): Float {
        val last = (result.layoutInput.text.length - 1).coerceAtLeast(0)
        val start = result.getLineStart(line).coerceIn(0, last)
        return result.getBoundingBox(start).left
    }

    @Test
    fun emuListJumpHang004TypedCheckKeepsGutterOnFirstTextLine() {
        val info = CopyOnWriteArrayList<String>()
        val ready = CountDownLatch(1)
        val typed = "Дозорные на Стене раз в час сверяют, все ли вороны долетели до замка"
        ActivityScenario.launch(ComponentActivity::class.java).use { scenario ->
            scenario.onActivity { activity ->
                activity.setContent {
                    var doc by remember {
                        mutableStateOf(NoteDoc(listOf(NoteLine(NoteLineKind.Check))))
                    }
                    val visual = NoteMarkup.visual(doc)
                    val annotated = noteAnnotated(doc, 17, Color.Unspecified)
                    var field by remember { mutableStateOf(TextFieldValue(annotated)) }
                    var selection by remember { mutableStateOf(TextRange(visual.length)) }
                    field = NoteFieldEcho.bindDocument(field, visual, annotated, selection)
                    LaunchedEffect(Unit) {
                        val nextText = visual + typed
                        val next = TextFieldValue(nextText, TextRange(nextText.length))
                        val incoming = NoteMarkup.normalizeBreaks(
                            NoteFieldEcho.imeIncomingText(field, next),
                        )
                        val replace = NoteFieldEcho.imeEditSelection(
                            field,
                            next,
                            field.composition?.takeIf { it.length > 0 } ?: selection,
                        )
                        val edited = NoteMarkup.edit(doc, replace.start, replace.end, incoming, null)
                        val rendered = NoteMarkup.visual(edited.doc)
                        val cursor = NoteMarkup.snapCaret(edited.doc, edited.cursor)
                            .coerceIn(0, rendered.length)
                        doc = edited.doc
                        selection = TextRange(cursor)
                        field = NoteFieldEcho.afterEdit(
                            next,
                            rendered,
                            noteAnnotated(edited.doc, 17, Color.Unspecified),
                            cursor,
                        )
                        delay(300)
                        ready.countDown()
                    }
                    BasicTextField(
                        value = field,
                        onValueChange = {},
                        textStyle = TextStyle(
                            fontFamily = FontFamily.Default,
                            fontWeight = FontWeight.Normal,
                            fontSize = 17.sp,
                            lineHeight = noteLineHeight(17, NoteMarkup.BODY_LINE_HEIGHT_SP),
                            lineHeightStyle = LineHeightStyle(
                                alignment = LineHeightStyle.Alignment.Center,
                                trim = LineHeightStyle.Trim.Both,
                            ),
                            platformStyle = PlatformTextStyle(includeFontPadding = false),
                        ),
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                        onTextLayout = { layout ->
                            val text = layout.layoutInput.text
                            val gutter = 0
                            val firstPlain = NoteListGutters.firstPlainIndex(doc, 0) ?: 0
                            val gLine = layout.getLineForOffset(gutter.coerceIn(0, text.lastIndex.coerceAtLeast(0)))
                            val pLine = layout.getLineForOffset(firstPlain.coerceIn(0, text.lastIndex.coerceAtLeast(0)))
                            info += "gLine=$gLine pLine=$pLine lines=${layout.lineCount} " +
                                "styles=${text.paragraphStyles} text=${text.text.take(40)}"
                        },
                    )
                }
            }
            assertTrue(ready.await(8, TimeUnit.SECONDS))
        }
        val last = info.lastOrNull().orEmpty()
        assertTrue(info.joinToString(" | "), last.contains("Дозорные"))
        assertTrue("gutter and text split $last", last.contains("gLine=0 pLine=0"))
    }
}
