package app.notex.notes

import app.notex.data.NoteEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteMarkupTest {
    @Test
    fun numberedListWritesRealNumbers() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("раз"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("два"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("три"))),
            ),
        )
        val md = NoteMarkup.serialize(doc)
        assertEquals("1. раз\n2. два\n3. три", md)
        val page = NoteMarkup.parse(md)
        val again = NoteMarkup.serialize(page).trim()
        assertEquals(md, again)
    }

    @Test
    fun nestedListUsesTwoSpaces() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("вне")), indent = 0),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("внутри")), indent = 1),
            ),
        )
        assertEquals("- вне\n  - внутри", NoteMarkup.serialize(doc))
    }

    @Test
    fun autocompleteReplacesTheComposingWord() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("Раз")))))
        val edited = NoteMarkup.edit(doc, 0, 3, "Развитие", null)
        assertEquals("Развитие", NoteMarkup.visual(edited.doc))
        val typed = NoteMarkup.edit(doc, 3, 3, "Разв", null)
        assertEquals("Разв", NoteMarkup.visual(typed.doc))
    }

    @Test
    fun autocompleteReplacesConcatenatedSuggestion() {
        val doc = NoteDoc(
            listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("Проверяем что с буквами")))),
        )
        val old = NoteMarkup.visual(doc)
        val concatenated = old + "буквам"
        val edited = NoteMarkup.edit(doc, old.length, old.length, concatenated, null)
        assertEquals(
            old.removeSuffix("буквами") + "буквам",
            NoteMarkup.visual(edited.doc),
        )
    }

    @Test
    fun noteIme068SuggestionAutocompleteReplacePriVet() {
        val empty = NoteDoc(listOf(NoteLine()))
        val wide = NoteMarkup.edit(empty, 0, 3, "привет", null)
        assertEquals("привет", NoteMarkup.visual(wide.doc))
        val stem = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("при")))))
        val fromStem = NoteMarkup.edit(stem, 0, 3, "привет", null)
        assertEquals("привет", NoteMarkup.visual(fromStem.doc))
        val duplicatedIncoming = NoteMarkup.edit(stem, 0, 3, "припривет", null)
        assertEquals(
            "припривет",
            NoteMarkup.visual(duplicatedIncoming.doc),
        )
    }

    @Test
    fun autocompleteCompletesPartialWordWithoutDuplicatingPrefix() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("букв")))))
        val edited = NoteMarkup.edit(doc, 4, 4, "буквбуквами", null)
        assertEquals("буквами", NoteMarkup.visual(edited.doc))
    }

    @Test
    fun ordinaryLetterIsNotTreatedAsAutocomplete() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("кот")))))
        val edited = NoteMarkup.edit(doc, 3, 3, "коты", null)
        assertEquals("коты", NoteMarkup.visual(edited.doc))
        val nextWord = NoteMarkup.edit(
            NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("кот "))))),
            4,
            4,
            "кот пёс",
            null,
        )
        assertEquals("кот пёс", NoteMarkup.visual(nextWord.doc))
    }

    @Test
    fun emptyCheckboxSurvivesTrimAndReload() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("купить"))),
                NoteLine(NoteLineKind.Check),
                NoteLine(NoteLineKind.Check, checked = true),
            ),
        )
        val saved = NoteMarkup.canonical(NoteMarkup.serialize(doc).trim())
        val parsed = (NoteMarkup.parse(saved).blocks.single() as NoteBlock.Text).doc
        assertEquals(3, parsed.lines.size)
        assertEquals(NoteLineKind.Check, parsed.lines[0].kind)
        assertEquals(NoteLineKind.Check, parsed.lines[1].kind)
        assertEquals(NoteLineKind.Check, parsed.lines[2].kind)
        assertEquals("купить", parsed.lines[0].plain())
        assertEquals("", parsed.lines[1].plain())
        assertTrue(parsed.lines[2].checked)
        assertFalse(parsed.lines.any { it.plain().contains("[") })
    }

    @Test
    fun checklistRoundtrip() {
        val md = "- [ ] открыть\n- [x] закрыть"
        val page = NoteMarkup.parse(md)
        assertEquals(
            "- [ ] открыть\n- [x] закрыть",
            NoteMarkup.serialize(page).trim(),
        )
    }

    @Test
    fun headingLinkAndCodeRoundtrip() {
        val md = "## Раздел\nЭто **важно** и [сайт](https://example.com) плюс `код`."
        val page = NoteMarkup.parse(md)
        val text = (page.blocks[0] as NoteBlock.Text).doc
        assertEquals(NoteLineKind.Heading2, text.lines[0].kind)
        val link = text.lines[1].runs.first { it.style.href.isNotBlank() }
        assertEquals("https://example.com", link.style.href)
        assertEquals("сайт", link.text)
        assertTrue(text.lines[1].runs.any { it.style.code && it.text == "код" })
        assertEquals(md, NoteMarkup.serialize(page).trim())
    }

    @Test
    fun tableRoundtripEscapesPipe() {
        val md = """
            | Продукт | Цена |
            | --- | --- |
            | Хлеб \| белый | 60 |
        """.trimIndent()
        val page = NoteMarkup.parse(md)
        val table = page.blocks.single() as NoteBlock.Table
        assertEquals("Продукт", table.header[0].plain())
        assertEquals("Хлеб | белый", table.rows[0][0].plain())
        val out = NoteMarkup.serialize(page).trim()
        assertTrue(out.contains("| --- | --- |"))
        assertTrue(out.contains("Хлеб \\| белый"))
        val again = NoteMarkup.parse(out).blocks.single() as NoteBlock.Table
        assertEquals("Хлеб | белый", again.rows[0][0].plain())
    }

    @Test
    fun raggedTableFitsHeaderWidth() {
        val md = """
            | A | B | C |
            | --- | --- | --- |
            | only |
        """.trimIndent()
        val table = NoteMarkup.parse(md).blocks.single() as NoteBlock.Table
        assertEquals(3, table.header.size)
        assertEquals(3, table.rows[0].size)
    }

    @Test
    fun localImageBecomesBlock() {
        val page = NoteMarkup.parse("абзац\n\n![кухня](0.jpg)\n")
        assertEquals(2, page.blocks.size)
        val image = page.blocks[1] as NoteBlock.Image
        assertEquals("0.jpg", image.name)
        assertEquals("кухня", image.alt)
        assertTrue(NoteMarkup.serialize(page).contains("![кухня](0.jpg)"))
    }

    @Test
    fun remoteImageStaysText() {
        val page = NoteMarkup.parse("![x](https://cdn.example/a.jpg)")
        assertTrue(page.blocks.single() is NoteBlock.Text)
    }

    @Test
    fun emptyEnterReducesIndentThenExitsList() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Bullet, indent = 1)))
        val visual = NoteMarkup.visual(doc)
        val first = NoteMarkup.edit(doc, visual.length, visual.length, "$visual\n", null).doc
        assertEquals(0, first.lines.single().indent)
        assertEquals(NoteLineKind.Bullet, first.lines.single().kind)
        val vis2 = NoteMarkup.visual(first)
        val second = NoteMarkup.edit(first, vis2.length, vis2.length, "$vis2\n", null).doc
        assertEquals(NoteLineKind.Body, second.lines.single().kind)
    }

    @Test
    fun toggleCheckAtFlipsMarker() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = false, runs = listOf(NoteRun("задача")))))
        val flipped = NoteMarkup.toggleCheckAt(doc, 0)!!
        assertTrue(flipped.lines.single().checked)
        assertEquals("- [x] задача", NoteMarkup.serialize(flipped))
    }

    @Test
    fun quoteNote010HrefAtFindsMindspaceLink() {
        val md = "> «мысль»\n\n[К цитате](mindspace://memory/m1?h=h1)\n"
        val doc = (NoteMarkup.parse(md).blocks.filterIsInstance<NoteBlock.Text>().first()).doc
        val visual = NoteMarkup.visual(doc)
        val linkAt = visual.indexOf("К цитате")
        assertTrue(linkAt >= 0)
        assertEquals("mindspace://memory/m1?h=h1", NoteMarkup.hrefAt(doc, linkAt + 1))
        assertNull(NoteMarkup.hrefAt(doc, visual.indexOf("мысль")))
    }

    @Test
    fun quoteNote011EditorDoesNotClobberNewerQuoteNote() {
        assertTrue(NoteSync.shouldReload(0, 200))
        assertFalse(NoteSync.shouldReload(200, 200))
        assertFalse(NoteSync.shouldReload(200, 100))
        val one = "> «первая»\n\n[К цитате](mindspace://memory/m1?h=h1)\n"
        val two = "$one\n> «вторая»\n\n[К цитате](mindspace://memory/m1?h=h2)\n"
        assertFalse(NoteSync.shouldOverwrite(100, 200, one, two))
        assertTrue(NoteSync.shouldOverwrite(200, 200, one, two))
        assertTrue(NoteSync.shouldOverwrite(100, 200, "набрано на телефоне", ""))
        val stored = NoteEntity("keep-1", 1, 2, "Живая", "НА ТЕЛЕФОНЕ", false)
        val wiped = stored.copy(body = "", updatedAt = 9_000)
        assertEquals("НА ТЕЛЕФОНЕ", NoteSync.keepStoredIfIncomingEmpty(wiped, stored).body)
        assertEquals("НА ТЕЛЕФОНЕ", NoteSync.mergeAfterSync(listOf(wiped), listOf(stored)).first().body)
        assertTrue(
            NoteSync.shouldReplaceEditor(0, 10, "", "", "Заголовок", "тело"),
        )
        assertFalse(
            NoteSync.shouldReplaceEditor(0, 10, "", "уже печатаю", "Заголовок", ""),
        )
        assertFalse(
            NoteSync.shouldReplaceEditor(5, 10, "Заголовок", "тело", "Заголовок", "тело"),
        )
        assertFalse(
            NoteSync.shouldReplaceEditor(5, 10, "Заголовок", "тело+", "Заголовок", "тело"),
        )
    }

    @Test
    fun stylesRoundtrip() {
        val md = "Текст <u>подчерк</u> и ~~зачерк~~ и *курсив*."
        assertEquals(md, NoteMarkup.serialize(NoteMarkup.parse(md)).trim())
    }

    @Test
    fun threeDashesBecomeRule() {
        val page = NoteMarkup.parse("сверху\n\n---\n\nснизу")
        assertTrue(page.blocks.any { it is NoteBlock.Rule })
        assertEquals("сверху\n\n---\n\nснизу", NoteMarkup.serialize(page).trim())
        val typed = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("---")))))
        val lifted = NoteMarkup.replaceText(NoteMarkup.blankPage(), 0, typed)
        assertTrue(lifted.blocks.first() is NoteBlock.Rule)
        assertTrue(lifted.blocks.last() is NoteBlock.Text)
    }

    @Test
    fun checkPrefixIsRound() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("пункт")))))
        assertEquals(NoteMarkup.LIST_INSET.length + NoteMarkup.LIST_GUTTER.length, NoteMarkup.prefixLength(doc, 0))
        val on = NoteMarkup.toggleCheckAt(doc, 0)!!
        assertTrue(on.lines.single().checked)
        assertEquals("- [x] пункт", NoteMarkup.serialize(on).trim())
    }

    @Test
    fun noteCaret001TapBodyGoesToLineEnd() {
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("первая строка"))),
                NoteLine(runs = listOf(NoteRun("вторая строка"))),
            ),
        )
        val visual = NoteMarkup.visual(doc)
        val midFirst = visual.indexOf("строка")
        assertEquals(NoteMarkup.caretAtLineEnd(doc, 0), NoteMarkup.caretAtTappedLineEnd(doc, midFirst))
        val midSecond = visual.lastIndexOf("строка")
        assertEquals(NoteMarkup.caretAtLineEnd(doc, 1), NoteMarkup.caretAtTappedLineEnd(doc, midSecond))
        assertEquals(visual.indexOf('\n'), NoteMarkup.caretAtTappedLineEnd(doc, midFirst))
        assertEquals(visual.length, NoteMarkup.caretAtTappedLineEnd(doc, midSecond))
    }

    @Test
    fun noteCaret002TapListPrefixGoesToLineEnd() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("задача"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пункт"))),
            ),
        )
        assertEquals(NoteMarkup.caretAtLineEnd(doc, 0), NoteMarkup.caretAtTappedLineEnd(doc, 0))
        val prefix0 = NoteMarkup.prefixLength(doc, 0)
        assertEquals(NoteMarkup.caretAtLineEnd(doc, 0), NoteMarkup.caretAtTappedLineEnd(doc, prefix0 / 2))
        val line1 = NoteMarkup.visual(NoteDoc(doc.lines.take(1))).length + 1
        assertEquals(NoteMarkup.caretAtLineEnd(doc, 1), NoteMarkup.caretAtTappedLineEnd(doc, line1))
        assertTrue(NoteMarkup.caretAtTappedLineEnd(doc, 0) > prefix0)
    }

    @Test
    fun noteCaret003TapBelowGoesToLastLineEnd() {
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("первая"))),
                NoteLine(runs = listOf(NoteRun("нижняя строка"))),
            ),
        )
        val visual = NoteMarkup.visual(doc)
        assertEquals(visual.length, NoteMarkup.caretAtLastLineEnd(doc))
        assertEquals(NoteMarkup.caretAtLineEnd(doc, 1), NoteMarkup.caretAtLastLineEnd(doc))
        assertEquals(NoteMarkup.caretAtLastLineEnd(doc), NoteMarkup.caretAtTappedLineEnd(doc, visual.length))
        assertEquals(NoteMarkup.caretAtLastLineEnd(doc), NoteMarkup.caretAtTappedLineEnd(doc, visual.length + 8))
        val midLast = visual.lastIndexOf("строка")
        assertEquals(NoteMarkup.caretAtLastLineEnd(doc), NoteMarkup.caretAtTappedLineEnd(doc, midLast))
    }

    @Test
    fun noteCaret004EmptyLastLineStillGetsTheCaret() {
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("текст"))),
                NoteLine(),
            ),
        )
        val visual = NoteMarkup.visual(doc)
        assertEquals(visual.length, NoteMarkup.caretAtLastLineEnd(doc))
        assertTrue(NoteMarkup.caretAtLastLineEnd(doc) > NoteMarkup.caretAtLineEnd(doc, 0))
        assertEquals(NoteMarkup.caretAtLastLineEnd(doc), NoteMarkup.caretAtTappedLineEnd(doc, visual.length))
    }

    @Test
    fun noteChrome005ChecklistFromViewAppendsEmptyItem() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("текст")))))
        val (next, caret) = NoteMarkup.insertChecklistAtEnd(doc)
        assertEquals(2, next.lines.size)
        assertEquals(NoteLineKind.Check, next.lines.last().kind)
        assertEquals("", next.lines.last().plain())
        assertEquals(NoteMarkup.caretAtLastLineEnd(next), caret)
        val again = NoteMarkup.insertChecklistAtEnd(next).first
        assertEquals(2, again.lines.size)
        val empty = NoteMarkup.insertChecklistAtEnd(NoteDoc(listOf(NoteLine()))).first
        assertEquals(1, empty.lines.size)
        assertEquals(NoteLineKind.Check, empty.lines.single().kind)
    }

    @Test
    fun noteChrome014SetParagraphKindHeadingAndBody() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("заголовок")))))
        val h2 = NoteMarkup.setParagraphKind(doc, 0, 0, NoteLineKind.Heading2).first
        assertEquals(NoteLineKind.Heading2, h2.lines.single().kind)
        val h3 = NoteMarkup.setParagraphKind(h2, 0, 0, NoteLineKind.Heading3).first
        assertEquals(NoteLineKind.Heading3, h3.lines.single().kind)
        val body = NoteMarkup.setParagraphKind(h3, 0, 0, NoteLineKind.Body).first
        assertEquals(NoteLineKind.Body, body.lines.single().kind)
        assertEquals(NoteLineKind.Heading2, NoteMarkup.headingOn(h2, 0, 0))
        assertEquals(null, NoteMarkup.headingOn(body, 0, 0))
    }

    @Test
    fun listCaretSitsAfterMarker() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("текст")))))
        val (bullets, caret) = NoteMarkup.toggleList(doc, 0, 0, NoteLineKind.Bullet)
        val gutter = NoteMarkup.prefixLength(bullets, 0)
        assertEquals(gutter, caret)
        assertEquals(gutter, NoteMarkup.snapCaret(bullets, 0))
        assertTrue(NoteMarkup.visual(bullets).endsWith("текст"))
        val (numbers, numberCaret) = NoteMarkup.toggleList(doc, 0, 0, NoteLineKind.Number)
        assertEquals(NoteMarkup.prefixLength(numbers, 0), numberCaret)
        assertEquals(gutter, NoteMarkup.prefixLength(numbers, 0))
    }

    @Test
    fun noteEnter001BodyAfterListGoesToNextLine() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пункт"))),
                NoteLine(runs = listOf(NoteRun("просто текст"))),
            ),
        )
        val visual = NoteMarkup.visual(doc)
        val at = visual.length
        val edit = NoteMarkup.edit(doc, at, at, "$visual\n", null)
        assertEquals(3, edit.doc.lines.size)
        assertEquals(NoteLineKind.Bullet, edit.doc.lines[0].kind)
        assertEquals("пункт", edit.doc.lines[0].plain())
        assertEquals(NoteLineKind.Body, edit.doc.lines[1].kind)
        assertEquals("просто текст", edit.doc.lines[1].plain())
        assertEquals(NoteLineKind.Body, edit.doc.lines[2].kind)
        assertTrue(edit.doc.lines[2].plain().isEmpty())
        val newLineStart = NoteMarkup.visual(NoteDoc(edit.doc.lines.take(2))).length + 1
        assertEquals(newLineStart, edit.cursor)
        assertTrue(edit.cursor > at)
        val oldLineStart = NoteMarkup.visual(NoteDoc(edit.doc.lines.take(1))).length + 1
        assertTrue(edit.cursor != oldLineStart)
    }

    @Test
    fun checkEnter001EmptyUncheckedExitsToBody() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = false)))
        val next = enterAtEnd(doc).doc
        assertEquals(1, next.lines.size)
        assertEquals(NoteLineKind.Body, next.lines.single().kind)
        assertFalse(next.lines.single().checked)
        assertEquals(0, next.lines.single().indent)
        assertTrue(next.lines.single().runs.isEmpty())
    }

    @Test
    fun checkEnter002EmptyUncheckedOutdents() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = false, indent = 1)))
        val first = enterAtEnd(doc).doc
        assertEquals(1, first.lines.size)
        assertEquals(NoteLineKind.Check, first.lines.single().kind)
        assertFalse(first.lines.single().checked)
        assertEquals(0, first.lines.single().indent)
        val second = enterAtEnd(first).doc
        assertEquals(1, second.lines.size)
        assertEquals(NoteLineKind.Body, second.lines.single().kind)
    }

    @Test
    fun checkEnter003EmptyCheckedAddsUncheckedBelow() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = true)))
        val edit = enterAtEnd(doc)
        val next = edit.doc
        assertEquals(2, next.lines.size)
        assertEquals(NoteLineKind.Check, next.lines[0].kind)
        assertTrue(next.lines[0].checked)
        assertEquals(0, next.lines[0].indent)
        assertTrue(next.lines[0].runs.isEmpty())
        assertEquals(NoteLineKind.Check, next.lines[1].kind)
        assertFalse(next.lines[1].checked)
        assertEquals(0, next.lines[1].indent)
        assertTrue(next.lines[1].runs.isEmpty())
        val first = NoteMarkup.visual(NoteDoc(listOf(next.lines[0])))
        assertEquals(first.length + 1 + NoteMarkup.prefixLength(next, 1), edit.cursor)
        val md = NoteMarkup.serialize(next)
        assertTrue(md.contains("- [x]"))
        assertTrue(md.contains("- [ ]"))
        assertFalse(next.lines.any { it.kind == NoteLineKind.Body })
    }

    @Test
    fun checkEnter004EmptyCheckedKeepsIndent() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = true, indent = 2)))
        val edit = enterAtEnd(doc)
        val next = edit.doc
        assertEquals(2, next.lines.size)
        assertTrue(next.lines.all { it.kind == NoteLineKind.Check && it.indent == 2 })
        assertTrue(next.lines[0].checked)
        assertFalse(next.lines[1].checked)
        val first = NoteMarkup.visual(NoteDoc(listOf(next.lines[0])))
        assertEquals(first.length + 1 + NoteMarkup.prefixLength(next, 1), edit.cursor)
    }

    @Test
    fun checkEnter005CheckedWithTextKeepsLineAndAddsCheckbox() {
        val doc = NoteDoc(
            listOf(
                NoteLine(
                    NoteLineKind.Check,
                    checked = true,
                    indent = 1,
                    runs = listOf(NoteRun("купить хлеб")),
                ),
            ),
        )
        val visual = NoteMarkup.visual(doc)
        val at = visual.indexOf("купить") + "купить".length
        val edit = NoteMarkup.edit(doc, at, at, visual.substring(0, at) + "\n" + visual.substring(at), null)
        assertEquals(2, edit.doc.lines.size)
        assertEquals(NoteLineKind.Check, edit.doc.lines[0].kind)
        assertTrue(edit.doc.lines[0].checked)
        assertEquals(1, edit.doc.lines[0].indent)
        assertEquals("купить хлеб", edit.doc.lines[0].plain())
        assertEquals(NoteLineKind.Check, edit.doc.lines[1].kind)
        assertFalse(edit.doc.lines[1].checked)
        assertEquals(1, edit.doc.lines[1].indent)
        assertTrue(edit.doc.lines[1].plain().isEmpty())
        val first = NoteMarkup.visual(NoteDoc(listOf(edit.doc.lines[0])))
        assertEquals(first.length + 1 + NoteMarkup.prefixLength(edit.doc, 1), edit.cursor)
    }

    @Test
    fun checkEnter007LastCheckedWithTextAddsEmptyCheckbox() {
        val first = NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("молоко")))
        val last = NoteLine(NoteLineKind.Check, checked = true, runs = listOf(NoteRun("хлеб")))
        val doc = NoteDoc(listOf(first, last))
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, visual.length, visual.length, "$visual\n", null)
        assertEquals(3, edit.doc.lines.size)
        assertEquals("молоко", edit.doc.lines[0].plain())
        assertFalse(edit.doc.lines[0].checked)
        assertEquals("хлеб", edit.doc.lines[1].plain())
        assertTrue(edit.doc.lines[1].checked)
        assertEquals(NoteLineKind.Check, edit.doc.lines[2].kind)
        assertFalse(edit.doc.lines[2].checked)
        assertTrue(edit.doc.lines[2].plain().isEmpty())
        assertFalse(edit.doc.lines.any { it.kind == NoteLineKind.Body })
    }

    @Test
    fun checkEnter008CheckedEnterAtStartDoesNotMoveText() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = true, runs = listOf(NoteRun("готово")))))
        val at = NoteMarkup.prefixLength(doc, 0)
        val visual = NoteMarkup.visual(doc)
        val edit = NoteMarkup.edit(doc, at, at, visual.substring(0, at) + "\n" + visual.substring(at), null)
        assertEquals(2, edit.doc.lines.size)
        assertEquals("готово", edit.doc.lines[0].plain())
        assertTrue(edit.doc.lines[0].checked)
        assertEquals(NoteLineKind.Check, edit.doc.lines[1].kind)
        assertFalse(edit.doc.lines[1].checked)
        assertTrue(edit.doc.lines[1].plain().isEmpty())
    }

    @Test
    fun checkEnter009NewlineWithGutterStillContinuesChecked() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check, checked = true, runs = listOf(NoteRun("готово")))))
        val visual = NoteMarkup.visual(doc)
        val gutter = NoteMarkup.LIST_INSET + NoteMarkup.LIST_GUTTER
        val edit = NoteMarkup.edit(doc, visual.length, visual.length, visual + "\n" + gutter, null)
        assertEquals(2, edit.doc.lines.size)
        assertEquals(NoteLineKind.Check, edit.doc.lines[1].kind)
        assertFalse(edit.doc.lines[1].checked)
        assertFalse(edit.doc.lines.any { it.kind == NoteLineKind.Body })
        assertEquals("готово", edit.doc.lines[0].plain())
    }

    @Test
    fun checkEnter010CaretAfterToggleSitsOnThatLine() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("один"))),
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("два"))),
            ),
        )
        val flipped = NoteMarkup.toggleCheckLine(doc, 1)!!
        val caret = NoteMarkup.caretAtLineEnd(flipped, 1)
        val first = NoteMarkup.visual(NoteDoc(listOf(flipped.lines[0])))
        assertTrue(flipped.lines[1].checked)
        assertEquals(first.length + 1 + NoteMarkup.prefixLength(flipped, 1) + "два".length, caret)
        assertTrue(caret > NoteMarkup.prefixLength(flipped, 1))
    }

    @Test
    fun checkEnter006EmptyBulletStillOutdents() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Bullet, indent = 1)))
        val first = enterAtEnd(doc).doc
        assertEquals(1, first.lines.size)
        assertEquals(NoteLineKind.Bullet, first.lines.single().kind)
        assertEquals(0, first.lines.single().indent)
        val second = enterAtEnd(first).doc
        assertEquals(1, second.lines.size)
        assertEquals(NoteLineKind.Body, second.lines.single().kind)
        assertFalse(second.lines.any { it.kind == NoteLineKind.Check })
    }

    private fun enterAtEnd(doc: NoteDoc): NoteEdit {
        val visual = NoteMarkup.visual(doc)
        return NoteMarkup.edit(doc, visual.length, visual.length, "$visual\n", null)
    }

    private fun backspaceAtEnd(doc: NoteDoc): NoteEdit {
        val visual = NoteMarkup.visual(doc)
        check(visual.isNotEmpty())
        return NoteMarkup.edit(doc, visual.length, visual.length, visual.dropLast(1), null)
    }

    @Test
    fun listDel001BackspaceRemovesEmptyCheckboxAfterEnter() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Check, checked = true, runs = listOf(NoteRun("хлеб"))),
                NoteLine(NoteLineKind.Check),
            ),
        )
        val edit = backspaceAtEnd(doc)
        assertEquals(1, edit.doc.lines.size)
        assertEquals(NoteLineKind.Check, edit.doc.lines.single().kind)
        assertTrue(edit.doc.lines.single().checked)
        assertEquals("хлеб", edit.doc.lines.single().plain())
        assertEquals(NoteMarkup.caretAtLineEnd(edit.doc, 0), edit.cursor)
    }

    @Test
    fun listDel002BackspaceRemovesEmptyBullet() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пункт"))),
                NoteLine(NoteLineKind.Bullet),
            ),
        )
        val edit = backspaceAtEnd(doc)
        assertEquals(1, edit.doc.lines.size)
        assertEquals("пункт", edit.doc.lines.single().plain())
        assertEquals(NoteLineKind.Bullet, edit.doc.lines.single().kind)
    }

    @Test
    fun listDel003BackspaceOnSoleEmptyCheckBecomesBody() {
        val doc = NoteDoc(listOf(NoteLine(NoteLineKind.Check)))
        val edit = backspaceAtEnd(doc)
        assertEquals(1, edit.doc.lines.size)
        assertEquals(NoteLineKind.Body, edit.doc.lines.single().kind)
        assertTrue(edit.doc.lines.single().plain().isEmpty())
    }

    @Test
    fun listWrap001HangMatchesGutterForCheckAndBullet() {
        val check = NoteDoc(listOf(NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("длинный текст")))))
        val bullet = NoteDoc(listOf(NoteLine(NoteLineKind.Bullet, indent = 1, runs = listOf(NoteRun("вложенный")))))
        val body = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("абзац")))))
        assertEquals(NoteMarkup.prefixLength(check, 0), NoteMarkup.listHangEm(check, 0))
        assertTrue(NoteMarkup.listHangEm(check, 0) > 0)
        assertEquals(NoteMarkup.prefixLength(bullet, 0), NoteMarkup.listHangEm(bullet, 0))
        assertTrue(NoteMarkup.listHangEm(bullet, 0) > NoteMarkup.listHangEm(check, 0))
        assertEquals(0, NoteMarkup.listHangEm(body, 0))
    }

    @Test
    fun noteFmt022LargeDocumentKeepsAllLineKinds() {
        val md = """
            ## Раздел прозы
            Абзац с **жирным**, *курсивом*, ~~зачёркнутым~~ и `кодом`.
            ### Подзаголовок
            Ещё один абзац после подзаголовка, длиннее одной строки.
            - Первый буллет
            - Второй буллет с продолжением той же мысли без новой логической строки
              - Вложенный буллет
            1. Первый номер
            2. Второй номер
            - [ ] Открытая задача
            - [x] Закрытая задача
            > Цитата с отступом
            ```
            const val a = 1
            const val b = 2
            ```
            | Колонка | Значение |
            | --- | --- |
            | альфа | 1 |
            | бета | 2 |
            ---
            Хвост после линейки.
        """.trimIndent()
        val page = NoteMarkup.parse(md)
        val again = NoteMarkup.parse(NoteMarkup.serialize(page))
        val kinds = page.blocks.filterIsInstance<NoteBlock.Text>()
            .flatMap { it.doc.lines.map { line -> line.kind } }
        assertTrue(NoteLineKind.Heading2 in kinds)
        assertTrue(NoteLineKind.Heading3 in kinds)
        assertTrue(NoteLineKind.Body in kinds)
        assertTrue(NoteLineKind.Bullet in kinds)
        assertTrue(NoteLineKind.Number in kinds)
        assertTrue(NoteLineKind.Check in kinds)
        assertTrue(NoteLineKind.Quote in kinds)
        assertTrue(NoteLineKind.Mono in kinds)
        assertTrue(page.blocks.any { it is NoteBlock.Table })
        assertTrue(page.blocks.any { it is NoteBlock.Rule })
        assertEquals(NoteMarkup.canonical(md), NoteMarkup.canonical(NoteMarkup.serialize(again)))
        // Blank markdown lines between text sections become empty Body separators (LIST-SPLIT-001).
        val nested = page.blocks.filterIsInstance<NoteBlock.Text>()
            .flatMap { it.doc.lines }
            .first { it.kind == NoteLineKind.Bullet && it.indent == 1 }
        assertEquals("Вложенный буллет", nested.plain())
        val checks = page.blocks.filterIsInstance<NoteBlock.Text>().flatMap { it.doc.lines }
            .filter { it.kind == NoteLineKind.Check }
        assertEquals(2, checks.size)
        assertFalse(checks[0].checked)
        assertTrue(checks[1].checked)
    }

    @Test
    fun headingSurvivesTyping() {
        val empty = NoteDoc(listOf(NoteLine()))
        val (headed, _) = NoteMarkup.cycleHeading(empty, 0, 0)
        assertEquals(NoteLineKind.Heading2, headed.lines.single().kind)
        val typed = NoteMarkup.edit(headed, 0, 0, "Заголовок", null)
        assertEquals(NoteLineKind.Heading2, typed.doc.lines.single().kind)
        assertEquals("Заголовок", NoteMarkup.visual(typed.doc))
    }

    @Test
    fun noteIme036BodyEnterLeavesNeighborParagraphPad() {
        val md = """
            Пробуем сделать заметку чтобы посмотреть как работает обычный редактор в заметках.
            Он пупупу
            И тутуту
            Но все еще есть прыжки экрана
        """.trimIndent()
        var doc = (NoteMarkup.parse(md).blocks.first() as NoteBlock.Text).doc
        fun pads(from: NoteDoc) = from.lines.indices.map { NoteMarkup.paragraphPad(from, it) }
        val before = pads(doc)
        before.forEach { pad ->
            assertFalse(pad.any)
            assertEquals(NoteMarkup.LIST_LINE_HEIGHT_SP, NoteMarkup.paragraphPadHeightSp(pad))
        }
        repeat(3) {
            val visual = NoteMarkup.visual(doc)
            val at = NoteMarkup.caretAtLastLineEnd(doc)
            val edited = NoteMarkup.edit(doc, at, at, visual.substring(0, at) + "\n" + visual.substring(at), null)
            val kept = pads(edited.doc).take(before.size)
            assertEquals(before, kept)
            kept.forEach { pad ->
                assertFalse(pad.any)
                assertEquals(24, NoteMarkup.paragraphPadHeightSp(pad))
            }
            val blank = edited.doc.lines.last()
            assertEquals(NoteLineKind.Body, blank.kind)
            assertTrue(blank.plain().isEmpty())
            assertFalse(NoteMarkup.paragraphPad(edited.doc, edited.doc.lines.lastIndex).any)
            doc = edited.doc
        }
        val mixed = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("абзац"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пункт"))),
                NoteLine(runs = listOf(NoteRun("хвост"))),
            ),
        )
        val listPad = NoteMarkup.paragraphPad(mixed, 0)
        assertTrue(listPad.extraBelow)
        val atBody = NoteMarkup.caretAtLineEnd(mixed, 0)
        val mixedVisual = NoteMarkup.visual(mixed)
        val afterBodyEnter = NoteMarkup.edit(
            mixed,
            atBody,
            atBody,
            mixedVisual.substring(0, atBody) + "\n" + mixedVisual.substring(atBody),
            null,
        )
        assertEquals(listPad, NoteMarkup.paragraphPad(afterBodyEnter.doc, 0))
        assertFalse(NoteMarkup.paragraphPad(afterBodyEnter.doc, 1).any)
        assertEquals(NoteMarkup.paragraphPad(mixed, 2), NoteMarkup.paragraphPad(afterBodyEnter.doc, 3))
    }

    @Test
    fun noteIme042BlankBodyLineHasNoOwnParagraphChrome() {
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("И"))),
                NoteLine(),
                NoteLine(runs = listOf(NoteRun("тутуту"))),
            ),
        )
        assertEquals(null, NoteMarkup.paragraphChromeRange(doc, 1))
        val visual = NoteMarkup.visual(doc)
        assertEquals("И\n\nтутуту", visual)
        val emptyBreak = NoteMarkup.lineRange(doc, 1)
        assertEquals(emptyBreak.contentEnd, emptyBreak.start)
        assertTrue(emptyBreak.styleEnd > emptyBreak.start)
        assertEquals('\n', visual[emptyBreak.start])
    }

    @Test
    fun noteIme043PlainBodyHasNoParagraphChrome() {
        val doc = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("И"))),
                NoteLine(),
                NoteLine(runs = listOf(NoteRun("тутуту"))),
            ),
        )
        doc.lines.indices.forEach { index ->
            assertEquals(null, NoteMarkup.paragraphChromeRange(doc, index))
        }
        val visual = NoteMarkup.visual(doc)
        val at = 1
        val edited = NoteMarkup.edit(
            doc,
            at,
            at,
            visual.substring(0, at) + "\n" + visual.substring(at),
            null,
        )
        edited.doc.lines.indices.forEach { index ->
            assertEquals(null, NoteMarkup.paragraphChromeRange(edited.doc, index))
            assertFalse(NoteMarkup.paragraphPad(edited.doc, index).any)
        }
        val mixed = NoteDoc(
            listOf(
                NoteLine(runs = listOf(NoteRun("абзац"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("пункт"))),
                NoteLine(runs = listOf(NoteRun("хвост"))),
            ),
        )
        assertNull(NoteMarkup.paragraphChromeRange(mixed, 0))
        assertNotNull(NoteMarkup.junctionBreakRange(mixed, 0))
        assertTrue(NoteMarkup.paragraphChromeRange(mixed, 1) != null)
        assertNotNull(NoteMarkup.junctionBreakRange(mixed, 1))
        assertNull(NoteMarkup.paragraphChromeRange(mixed, 2))
    }

    @Test
    fun checkConvert001NonemptyBodyGetsCheckGutterAndColumn() {
        val phrase = "Да, наконец-то все работает как надо"
        val body = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun(phrase)))))
        val at = phrase.indexOf('н').coerceAtLeast(1)
        val (converted, caret) = NoteMarkup.cycleCheck(body, at, at)
        assertEquals(1, converted.lines.size)
        assertEquals(NoteLineKind.Check, converted.lines[0].kind)
        assertFalse(converted.lines[0].checked)
        assertEquals(phrase, converted.lines[0].plain())
        val visual = NoteMarkup.visual(converted)
        val prefix = NoteMarkup.prefixLength(converted, 0)
        assertEquals(NoteMarkup.LIST_INSET.length + NoteMarkup.LIST_GUTTER.length, prefix)
        assertTrue(visual.startsWith(NoteMarkup.LIST_INSET))
        assertEquals('Д', visual[prefix])
        val spec = NoteMarkup.listParagraphSpec(converted, 0)
        assertTrue(spec != null)
        assertEquals(0, spec!!.firstLineEm)
        assertEquals(prefix, spec.restLineEm)
        assertEquals(prefix, spec.hangEm)
        assertFalse(NoteMarkup.paragraphPad(converted, 0).any)
        assertTrue(caret >= prefix)
        val neighbor = NoteDoc(
            listOf(
                converted.lines[0],
                NoteLine(NoteLineKind.Check, runs = listOf(NoteRun("короткий"))),
            ),
        )
        val lines = NoteMarkup.visual(neighbor).split('\n')
        val firstLetter: (String) -> Int = { row ->
            row.indexOfFirst { ch -> !NoteMarkup.isGutterChar(ch) }
        }
        assertEquals(firstLetter(lines[0]), firstLetter(lines[1]))
    }

    @Test
    fun noteLink001BareYoutubeUrlBesideLabel() {
        val line = NoteLine(runs = listOf(NoteRun("Extreme Rise https://youtu.be/L8JrTym8JDo?si=abc")))
        val links = NoteMarkup.lineLinks(line)
        assertEquals(1, links.size)
        assertEquals("https://youtu.be/L8JrTym8JDo?si=abc", links.single().style.href)
        assertEquals("https://youtu.be/L8JrTym8JDo?si=abc", line.plain().substring(links.single().start, links.single().end))
        assertEquals(
            "https://youtu.be/L8JrTym8JDo?si=abc",
            NoteMarkup.hrefInLine(line, links.single().start + 3),
        )
        assertNull(NoteMarkup.hrefInLine(line, 0))
    }

    @Test
    fun noteLink002TrailingPunctuationNotInHref() {
        val line = NoteLine(runs = listOf(NoteRun("https://youtu.be/JZERSd25WQ8?si=x. Дорийский лад")))
        val links = NoteMarkup.lineLinks(line)
        assertEquals(1, links.size)
        assertEquals("https://youtu.be/JZERSd25WQ8?si=x", links.single().style.href)
        assertFalse(links.single().style.href.endsWith("."))
    }

    @Test
    fun noteLink003MarkdownLinkUnchangedAndPreferred() {
        val page = NoteMarkup.parse("[YouTube](https://youtu.be/FBHcunWaSjo?si=label)")
        val line = (page.blocks.single() as NoteBlock.Text).doc.lines.single()
        val links = NoteMarkup.lineLinks(line)
        assertEquals(1, links.size)
        assertEquals("YouTube", line.plain())
        assertEquals("https://youtu.be/FBHcunWaSjo?si=label", links.single().style.href)
        assertEquals(0, links.single().start)
        assertEquals(line.plain().length, links.single().end)
    }

    @Test
    fun noteLink004SerializeKeepsBareUrl() {
        val md = "Урок https://youtu.be/n26TGOjkS6E?si=raw\n"
        val page = NoteMarkup.parse(md)
        assertEquals(md.trim(), NoteMarkup.serialize(page).trim())
        val line = (page.blocks.single() as NoteBlock.Text).doc.lines.single()
        assertEquals(1, NoteMarkup.lineLinks(line).size)
        assertTrue(line.runs.none { it.style.href.isNotBlank() })
    }

    @Test
    fun noteLink005MultipleBareUrlsAndMarkdownOnOneLine() {
        val page = NoteMarkup.parse(
            "см [сайт](https://example.com) и https://youtu.be/aaaa плюс http://a.co/x",
        )
        val line = (page.blocks.single() as NoteBlock.Text).doc.lines.single()
        val hrefs = NoteMarkup.lineLinks(line).map { it.style.href }
        assertEquals(
            listOf("https://example.com", "https://youtu.be/aaaa", "http://a.co/x"),
            hrefs,
        )
    }

    @Test
    fun noteLink006SpansCoverBareUrlInVisual() {
        val doc = NoteDoc(listOf(NoteLine(runs = listOf(NoteRun("ссылка https://youtu.be/test123")))))
        val visual = NoteMarkup.visual(doc)
        val at = visual.indexOf("https://")
        assertTrue(at >= 0)
        assertEquals("https://youtu.be/test123", NoteMarkup.hrefAt(doc, at + 4))
        val span = NoteMarkup.spans(doc).single { it.style.href.isNotBlank() }
        assertEquals("https://youtu.be/test123", visual.substring(span.start, span.end))
    }

    @Test
    fun listSplit001BlankLineKeepsTwoListsApart() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("один"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("два"))),
                NoteLine(),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("три"))),
                NoteLine(NoteLineKind.Bullet, runs = listOf(NoteRun("четыре"))),
            ),
        )
        val md = NoteMarkup.serialize(doc)
        assertEquals("- один\n- два\n\n- три\n- четыре", md)
        val parsed = (NoteMarkup.parse(md).blocks.single() as NoteBlock.Text).doc
        assertEquals(5, parsed.lines.size)
        assertEquals(NoteLineKind.Bullet, parsed.lines[0].kind)
        assertEquals(NoteLineKind.Bullet, parsed.lines[1].kind)
        assertEquals(NoteLineKind.Body, parsed.lines[2].kind)
        assertTrue(parsed.lines[2].plain().isEmpty())
        assertEquals(NoteLineKind.Bullet, parsed.lines[3].kind)
        assertEquals(NoteLineKind.Bullet, parsed.lines[4].kind)
        assertEquals(listOf("один", "два", "", "три", "четыре"), parsed.lines.map { it.plain() })
        val again = NoteMarkup.serialize(parsed)
        assertEquals(md, again)
    }

    @Test
    fun listSplit002NumberListRestartsAfterBlank() {
        val doc = NoteDoc(
            listOf(
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("а"))),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("б"))),
                NoteLine(),
                NoteLine(NoteLineKind.Number, runs = listOf(NoteRun("в"))),
            ),
        )
        val md = NoteMarkup.serialize(doc)
        assertEquals("1. а\n2. б\n\n1. в", md)
        val parsed = (NoteMarkup.parse(md).blocks.single() as NoteBlock.Text).doc
        assertEquals("1. а\n2. б\n\n1. в", NoteMarkup.serialize(parsed))
        assertEquals(NoteLineKind.Body, parsed.lines[2].kind)
        assertTrue(parsed.lines[2].plain().isEmpty())
        assertEquals(NoteLineKind.Number, parsed.lines[3].kind)
        assertEquals("в", parsed.lines[3].plain())
    }
}
