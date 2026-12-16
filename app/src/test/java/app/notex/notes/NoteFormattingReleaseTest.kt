package app.notex.notes

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Релизный набор на всё форматирование заметок.
 *
 * Прогон:
 * ./gradlew testDebugUnitTest --tests app.notex.notes.NoteFormattingReleaseTest
 */
class NoteFormattingReleaseTest {

    @Test
    fun boldItalicUnderlineStrikeAndCodeRoundtrip() {
        val source = doc("фрагмент")
        val end = vis(source).length
        val bold = NoteMarkup.toggleMark(source, 0, end, NoteMark.Bold)
        val italic = NoteMarkup.toggleMark(bold, 0, end, NoteMark.Italic)
        val under = NoteMarkup.toggleMark(italic, 0, end, NoteMark.Underline)
        val strike = NoteMarkup.toggleMark(under, 0, end, NoteMark.Strike)
        val code = NoteMarkup.toggleMark(strike, 0, end, NoteMark.Code)
        val style = code.lines.single().runs.single().style
        assertTrue(style.bold)
        assertTrue(style.italic)
        assertTrue(style.underline)
        assertTrue(style.strike)
        assertTrue(style.code)
        val md = NoteMarkup.serialize(code)
        assertTrue(md.contains("**"))
        assertTrue(md.contains("*"))
        assertTrue(md.contains("<u>"))
        assertTrue(md.contains("~~"))
        assertTrue(md.contains("`"))
        val parsed = text(NoteMarkup.parse(md))
        val again = parsed.lines.single().runs.single().style
        assertTrue(again.bold && again.italic && again.underline && again.strike && again.code)
        assertEquals(md.trim(), NoteMarkup.serialize(parsed).trim())
    }

    @Test
    fun toggleMarkTurnsOffTheSameRange() {
        val source = doc("слово")
        val end = vis(source).length
        val on = NoteMarkup.toggleMark(source, 0, end, NoteMark.Bold)
        assertTrue(on.lines.single().runs.single().style.bold)
        val off = NoteMarkup.toggleMark(on, 0, end, NoteMark.Bold)
        assertFalse(off.lines.single().runs.any { it.style.bold })
    }

    @Test
    fun formatKeepsTheSameVisualRange() {
        val source = doc("выделение")
        val end = vis(source).length
        val marked = NoteMarkup.toggleMark(source, 0, end, NoteMark.Italic)
        assertEquals(vis(source), vis(marked))
        assertEquals(0, NoteMarkup.mapCaret(source, marked, 0))
        assertEquals(end, NoteMarkup.mapCaret(source, marked, end))
    }

    @Test
    fun headingCyclesAndWritesMarkdown() {
        val source = doc("Раздел")
        val (h2, _) = NoteMarkup.cycleHeading(source, 0, 0)
        assertEquals(NoteLineKind.Heading2, h2.lines.single().kind)
        assertEquals("## Раздел", NoteMarkup.serialize(h2).trim())
        val (h3, _) = NoteMarkup.cycleHeading(h2, 0, vis(h2).length)
        assertEquals(NoteLineKind.Heading3, h3.lines.single().kind)
        assertEquals("### Раздел", NoteMarkup.serialize(h3).trim())
        val (body, _) = NoteMarkup.cycleHeading(h3, 0, 0)
        assertEquals(NoteLineKind.Body, body.lines.single().kind)
        assertEquals("Раздел", NoteMarkup.serialize(body).trim())
    }

    @Test
    fun headingSurvivesTyping() {
        val empty = NoteDoc(listOf(NoteLine()))
        val (headed, _) = NoteMarkup.cycleHeading(empty, 0, 0)
        val typed = NoteMarkup.edit(headed, 0, 0, "Заголовок", null)
        assertEquals(NoteLineKind.Heading2, typed.doc.lines.single().kind)
        assertEquals("## Заголовок", NoteMarkup.serialize(typed.doc).trim())
    }

    @Test
    fun bulletPlacesCaretAfterMarker() {
        val source = doc("пункт")
        val (next, caret) = NoteMarkup.toggleList(source, 0, 0, NoteLineKind.Bullet)
        val gutter = NoteMarkup.prefixLength(next, 0)
        assertEquals(gutter, caret)
        assertEquals(gutter, NoteMarkup.snapCaret(next, 0))
        assertEquals("пункт", vis(next).drop(gutter))
        assertEquals("- пункт", NoteMarkup.serialize(next).trim())
        val (off, _) = NoteMarkup.toggleList(next, caret, caret, NoteLineKind.Bullet)
        assertEquals(NoteLineKind.Body, off.lines.single().kind)
        assertEquals("пункт", vis(off))
    }

    @Test
    fun numberedListWritesRealNumbersAndCaretAfterMarker() {
        val one = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("раз")))))
        val (first, caret) = NoteMarkup.toggleList(one, 0, 0, NoteLineKind.Number)
        assertEquals(NoteMarkup.prefixLength(first, 0), caret)
        assertEquals("1. раз", NoteMarkup.serialize(first).trim())
        val visual = vis(first)
        val two = NoteMarkup.edit(first, visual.length, visual.length, "$visual\n", null).doc
        assertEquals(2, two.lines.size)
        assertEquals(NoteLineKind.Number, two.lines[1].kind)
        assertEquals("1. раз\n2. ", NoteMarkup.serialize(two))
        val md = NoteMarkup.serialize(
            NoteDoc(
                listOf(
                    NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("раз"))),
                    NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("два"))),
                    NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("три"))),
                ),
            ),
        )
        assertEquals("1. раз\n2. два\n3. три", md)
    }

    @Test
    fun listAndCheckShareTheSameGutter() {
        val source = doc("текст")
        val (bullets, _) = NoteMarkup.toggleList(source, 0, 0, NoteLineKind.Bullet)
        val (numbers, _) = NoteMarkup.toggleList(source, 0, 0, NoteLineKind.Number)
        val (checks, _) = NoteMarkup.cycleCheck(source, 0, 0)
        val bulletGutter = NoteMarkup.prefixLength(bullets, 0)
        assertEquals(bulletGutter, NoteMarkup.prefixLength(numbers, 0))
        assertEquals(bulletGutter, NoteMarkup.prefixLength(checks, 0))
        assertEquals(vis(bullets).indexOf('т'), vis(numbers).indexOf('т'))
        assertEquals(vis(bullets).indexOf('т'), vis(checks).indexOf('т'))
        val mixed = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("один"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("два"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("три"))),
            ),
        )
        val starts = mixed.lines.indices.map {
            vis(mixed).split('\n')[it].indexOfFirst { ch -> !NoteMarkup.isGutterChar(ch) }
        }
        assertEquals(1, starts.distinct().size)
    }

    @Test
    fun listIsInsetFromBodyAndKeepsSharedTextColumn() {
        val body = doc("текст")
        val (list, _) = NoteMarkup.toggleList(body, 0, 0, NoteLineKind.Bullet)
        val (check, _) = NoteMarkup.cycleCheck(body, 0, 0)
        assertEquals(0, NoteMarkup.prefixLength(body, 0))
        val expected = NoteMarkup.LIST_INSET.length + NoteMarkup.LIST_GUTTER.length
        assertEquals(expected, NoteMarkup.prefixLength(list, 0))
        assertEquals(expected, NoteMarkup.prefixLength(check, 0))
        assertTrue(vis(list).indexOf('т') > vis(body).indexOf('т'))
        assertEquals(vis(list).indexOf('т'), vis(check).indexOf('т'))
        val nested = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("вне"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("внутри")), indent = 1),
            ),
        )
        assertEquals(expected, NoteMarkup.prefixLength(nested, 0))
        assertEquals(expected + NoteMarkup.LIST_NEST.length, NoteMarkup.prefixLength(nested, 1))
    }

    @Test
    fun listBlockHasExtraSpaceAboveAndBelow() {
        assertEquals(NoteMarkup.BODY_LINE_HEIGHT_SP, NoteMarkup.LIST_LINE_HEIGHT_SP)
        assertTrue(NoteMarkup.LIST_BLOCK_LINE_HEIGHT_SP > NoteMarkup.BODY_LINE_HEIGHT_SP)
        assertTrue(NoteMarkup.BULLET_DIAMETER_DP > 5f)
        assertTrue(NoteMarkup.BULLET_DIAMETER_DP < 9f)
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("абзац"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("один"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("два"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("три"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("четыре"))),
                NoteLine(runs = listOf(NoteRun("после"))),
            ),
        )
        val before = NoteMarkup.paragraphPad(doc, 0)
        assertTrue(before.extraBelow && !before.extraAbove)
        listOf(1, 2, 3, 4).forEach { index ->
            val pad = NoteMarkup.paragraphPad(doc, index)
            assertFalse("строка списка $index не должна иметь свой межстрочный зазор", pad.any)
            assertEquals(NoteMarkup.BODY_LINE_HEIGHT_SP, NoteMarkup.paragraphPadHeightSp(pad))
        }
        val after = NoteMarkup.paragraphPad(doc, 5)
        assertTrue(after.extraAbove && !after.extraBelow)
        val start = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("один"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("два"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("три"))),
            ),
        )
        start.lines.indices.forEach { index ->
            val pad = NoteMarkup.paragraphPad(start, index)
            assertFalse("элемент списка $index не должен нести зазор блока", pad.any)
            assertEquals(NoteMarkup.LIST_LINE_HEIGHT_SP, NoteMarkup.paragraphPadHeightSp(pad))
        }
        val single = NoteDoc(listOf(NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("один")))))
        assertFalse(NoteMarkup.paragraphPad(single, 0).any)
    }

    @Test
    fun noteTextSizeRangeIsReadable() {
        assertTrue(NoteMarkup.NOTE_TEXT_SIZE_MIN < NoteMarkup.NOTE_TEXT_SIZE_DEFAULT)
        assertTrue(NoteMarkup.NOTE_TEXT_SIZE_DEFAULT < NoteMarkup.NOTE_TEXT_SIZE_MAX)
        assertEquals(17, NoteMarkup.NOTE_TEXT_SIZE_DEFAULT)
        assertEquals(17f, NoteMarkup.scaledSp(17, 17), 0.01f)
        assertEquals(24f, NoteMarkup.scaledSp(17, 24), 0.01f)
        assertEquals(14f, NoteMarkup.scaledSp(14, 17), 0.01f)
        assertEquals(22f, NoteMarkup.scaledSp(22, 17), 0.01f)
    }

    @Test
    fun nestedBulletUsesTwoSpaces() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("вне"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("внутри")), indent = 1),
            ),
        )
        assertEquals("- вне\n  - внутри", NoteMarkup.serialize(doc))
        val (deeper, _) = NoteMarkup.changeIndent(doc, vis(doc).length, vis(doc).length, 1)
        assertEquals(2, deeper.lines.last().indent)
        val (back, _) = NoteMarkup.changeIndent(deeper, vis(deeper).length, vis(deeper).length, -1)
        assertEquals(1, back.lines.last().indent)
    }

    @Test
    fun indentShiftsBodyTextAndRoundtrips() {
        val source = doc("абзац")
        assertFalse(NoteMarkup.canChangeIndent(source, 0, 0, -1))
        assertTrue(NoteMarkup.canChangeIndent(source, 0, 0, 1))
        val (indented, _) = NoteMarkup.changeIndent(source, 0, 0, 1)
        assertEquals(1, indented.lines.single().indent)
        assertEquals("абзац", vis(indented))
        assertEquals("  абзац", NoteMarkup.serialize(indented))
        val parsed = text(NoteMarkup.parse(NoteMarkup.serialize(indented)))
        assertEquals(1, parsed.lines.single().indent)
        assertEquals("абзац", parsed.lines.single().plain())
        val (maxed, _) = NoteMarkup.changeIndent(indented, 0, vis(indented).length, 1)
        val (capped, _) = NoteMarkup.changeIndent(maxed, 0, vis(maxed).length, 1)
        val (still, _) = NoteMarkup.changeIndent(capped, 0, vis(capped).length, 1)
        assertEquals(3, still.lines.single().indent)
        assertFalse(NoteMarkup.canChangeIndent(still, 0, 0, 1))
        val (back, _) = NoteMarkup.changeIndent(still, 0, 0, -1)
        assertEquals(2, back.lines.single().indent)
    }

    @Test
    fun indentDoesNotMoveHeadingOrMono() {
        val (heading, _) = NoteMarkup.cycleHeading(doc("Раздел"), 0, 0)
        val (sameHeading, _) = NoteMarkup.changeIndent(heading, 0, 0, 1)
        assertEquals(0, sameHeading.lines.single().indent)
        assertEquals(NoteLineKind.Heading2, sameHeading.lines.single().kind)
        val (mono, _) = NoteMarkup.toggleMono(doc("code"), 0, vis(doc("code")).length)
        val (sameMono, _) = NoteMarkup.changeIndent(mono, 0, 0, 1)
        assertEquals(0, sameMono.lines.single().indent)
    }

    @Test
    fun emptyEnterReducesBodyIndent() {
        val indented = NoteDoc(listOf(NoteLine(indent = 1)))
        val first = NoteMarkup.edit(indented, vis(indented).length, vis(indented).length, vis(indented) + "\n", null).doc
        assertEquals(0, first.lines.single().indent)
        assertEquals(NoteLineKind.Body, first.lines.single().kind)
    }

    @Test
    fun everyFormatControlHasExpectedMarkdown() {
        val source = doc("фрагмент")
        val end = vis(source).length
        data class Case(
            val name: String,
            val next: NoteDoc,
            val markdown: String,
            val kind: NoteLineKind? = null,
        )
        val bold = NoteMarkup.toggleMark(source, 0, end, NoteMark.Bold)
        val italic = NoteMarkup.toggleMark(source, 0, end, NoteMark.Italic)
        val under = NoteMarkup.toggleMark(source, 0, end, NoteMark.Underline)
        val strike = NoteMarkup.toggleMark(source, 0, end, NoteMark.Strike)
        val code = NoteMarkup.toggleMark(source, 0, end, NoteMark.Code)
        val heading = NoteMarkup.cycleHeading(source, 0, 0).first
        val heading3 = NoteMarkup.cycleHeading(heading, 0, 0).first
        val mono = NoteMarkup.toggleMono(source, 0, end).first
        val bullet = NoteMarkup.toggleList(source, 0, 0, NoteLineKind.Bullet).first
        val number = NoteMarkup.toggleList(source, 0, 0, NoteLineKind.Number).first
        val check = NoteMarkup.cycleCheck(source, 0, 0).first
        val indentedBody = NoteMarkup.changeIndent(source, 0, 0, 1).first
        val indentedList = NoteMarkup.changeIndent(bullet, 0, vis(bullet).length, 1).first
        val link = NoteMarkup.applyLink(source, 0, end, "https://example.com").doc
        val cases = listOf(
            Case("жирный", bold, "**фрагмент**"),
            Case("курсив", italic, "*фрагмент*"),
            Case("подчёркивание", under, "<u>фрагмент</u>"),
            Case("зачёркивание", strike, "~~фрагмент~~"),
            Case("код в строке", code, "`фрагмент`"),
            Case("заголовок 2", heading, "## фрагмент", NoteLineKind.Heading2),
            Case("заголовок 3", heading3, "### фрагмент", NoteLineKind.Heading3),
            Case("моноширинный блок", mono, "```\nфрагмент\n```", NoteLineKind.Mono),
            Case("маркированный список", bullet, "- фрагмент", NoteLineKind.Bullet),
            Case("нумерованный список", number, "1. фрагмент", NoteLineKind.Number),
            Case("чеклист", check, "- [ ] фрагмент", NoteLineKind.Check),
            Case("отступ абзаца", indentedBody, "  фрагмент"),
            Case("отступ списка", indentedList, "  - фрагмент", NoteLineKind.Bullet),
            Case("ссылка", link, "[фрагмент](https://example.com)"),
        )
        cases.forEach { case ->
            assertEquals(case.name, case.markdown, NoteMarkup.serialize(case.next).trimEnd())
            if (case.kind != null) {
                assertEquals(case.name, case.kind, case.next.lines.single().kind)
            }
            if (case.name != "код в строке") {
                assertEquals(
                    case.name,
                    case.markdown,
                    NoteMarkup.serialize(text(NoteMarkup.parse(case.markdown))).trimEnd(),
                )
            }
        }
        val table = NoteMarkup.parse("| A | B |\n| --- | --- |\n| 1 | 2 |")
        assertTrue("таблица", table.blocks.single() is NoteBlock.Table)
        val image = NoteMarkup.parse("![кухня](0.jpg)")
        assertTrue("фото", image.blocks.single() is NoteBlock.Image)
        val rule = NoteMarkup.parse("---")
        assertTrue("разделитель", rule.blocks.any { it is NoteBlock.Rule })
    }

    @Test
    fun emptyEnterReducesIndentThenLeavesList() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Bullet, indent = 1)))
        val first = NoteMarkup.edit(doc, vis(doc).length, vis(doc).length, vis(doc) + "\n", null).doc
        assertEquals(0, first.lines.single().indent)
        assertEquals(NoteLineKind.Bullet, first.lines.single().kind)
        val second = NoteMarkup.edit(first, vis(first).length, vis(first).length, vis(first) + "\n", null).doc
        assertEquals(NoteLineKind.Body, second.lines.single().kind)
    }

    @Test
    fun checklistVisualDiskAndTapOffsets() {
        val empty = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача")))))
        assertEquals("- [ ] задача", NoteMarkup.serialize(empty).trim())
        val gutter = NoteMarkup.prefixLength(empty, 0)
        assertEquals("задача", vis(empty).drop(gutter))
        val atMark = NoteMarkup.toggleCheckAt(empty, 0)
        assertNotNull(atMark)
        assertTrue(atMark!!.lines.single().checked)
        assertEquals("- [x] задача", NoteMarkup.serialize(atMark).trim())
        val atSpace = NoteMarkup.toggleCheckAt(empty, 1)
        assertNotNull(atSpace)
        assertTrue(atSpace!!.lines.single().checked)
        val atText = NoteMarkup.toggleCheckAt(empty, gutter)
        assertNull(atText)
        val byLine = NoteMarkup.toggleCheckLine(empty, 0)!!
        assertTrue(byLine.lines.single().checked)
        val off = NoteMarkup.toggleCheckLine(byLine, 0)!!
        assertFalse(off.lines.single().checked)
    }

    @Test
    fun checklistButtonCyclesUncheckedCheckedBody() {
        val source = doc("пункт")
        val (unchecked, caret) = NoteMarkup.cycleCheck(source, 0, 0)
        assertEquals(NoteLineKind.Check, unchecked.lines.single().kind)
        assertFalse(unchecked.lines.single().checked)
        assertEquals("пункт", vis(unchecked).drop(NoteMarkup.prefixLength(unchecked, 0)))
        assertEquals(NoteMarkup.prefixLength(unchecked, 0), caret)
        val (checked, _) = NoteMarkup.cycleCheck(unchecked, caret, caret)
        assertTrue(checked.lines.single().checked)
        val (body, _) = NoteMarkup.cycleCheck(checked, 0, vis(checked).length)
        assertEquals(NoteLineKind.Body, body.lines.single().kind)
        assertEquals("пункт", vis(body))
    }

    @Test
    fun monoLineRoundtrip() {
        val source = doc("print(1)")
        val (mono, _) = NoteMarkup.toggleMono(source, 0, vis(source).length)
        assertEquals(NoteLineKind.Mono, mono.lines.single().kind)
        val md = NoteMarkup.serialize(mono)
        assertTrue(md.contains("```"))
        val parsed = text(NoteMarkup.parse(md))
        assertEquals(NoteLineKind.Mono, parsed.lines.single().kind)
        assertEquals("print(1)", parsed.lines.single().plain())
    }

    @Test
    fun linkWrapsSelection() {
        val source = doc("сайт")
        val edited = NoteMarkup.applyLink(source, 0, vis(source).length, "https://example.com")
        val run = edited.doc.lines.single().runs.single()
        assertEquals("https://example.com", run.style.href)
        assertEquals("сайт", run.text)
        assertEquals("[сайт](https://example.com)", NoteMarkup.serialize(edited.doc).trim())
    }

    @Test
    fun tableRoundtripAndTrailingText() {
        val md = """
            | A | B |
            | --- | --- |
            | 1 | 2 |
        """.trimIndent()
        val page = NoteMarkup.parse(md)
        val table = page.blocks.first() as NoteBlock.Table
        assertEquals("A", table.header[0].plain())
        assertEquals("1", table.rows[0][0].plain())
        val withTail = NoteMarkup.ensureTrailingText(NotePage(listOf(table)))
        assertTrue(withTail.blocks.last() is NoteBlock.Text)
        val out = NoteMarkup.serialize(page).trim()
        assertTrue(out.contains("| --- | --- |"))
        val again = NoteMarkup.parse(out).blocks.filterIsInstance<NoteBlock.Table>().single()
        assertEquals("2", again.rows[0][1].plain())
    }

    @Test
    fun threeDashesBecomeRuleAndLeaveATextBlock() {
        val page = NoteMarkup.parse("сверху\n\n---\n\nснизу")
        assertTrue(page.blocks.any { it is NoteBlock.Rule })
        assertEquals("сверху\n\n---\n\nснизу", NoteMarkup.serialize(page).trim())
        val typed = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("---")))))
        val lifted = NoteMarkup.replaceText(NoteMarkup.blankPage(), 0, typed)
        assertTrue(lifted.blocks.first() is NoteBlock.Rule)
        assertTrue(lifted.blocks.last() is NoteBlock.Text)
    }

    @Test
    fun localImageIsBlockRemoteStaysText() {
        val local = NoteMarkup.parse("абзац\n\n![кухня](0.jpg)\n")
        assertEquals(2, local.blocks.size)
        assertEquals("0.jpg", (local.blocks[1] as NoteBlock.Image).name)
        val remote = NoteMarkup.parse("![x](https://cdn.example/a.jpg)")
        assertTrue(remote.blocks.single() is NoteBlock.Text)
    }

    private fun doc(text: String) = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun(text)))))

    private fun vis(doc: NoteDoc) = NoteMarkup.visual(doc)

    private fun text(page: NotePage) = (page.blocks.single() as NoteBlock.Text).doc
}
