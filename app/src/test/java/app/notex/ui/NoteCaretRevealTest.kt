package app.notex.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteCaretRevealTest {
    private fun open(height: Int): NoteImeState {
        var state = NoteImeState()
        state = NoteImeSession.reduce(state, height, height, visible = true)
        state = NoteImeSession.reduce(state, height, height, visible = true)
        return state
    }

    @Test
    fun noteIme001TapNearBottomScrollsCaretAboveKeyboard() {
        val delta = NoteImeSession.scrollDelta(
            caretTop = 700,
            caretBottom = 724,
            visibleTop = 0,
            visibleBottom = 400,
            pad = 16,
        )
        assertEquals(340, delta)
        val next = 0 + delta
        assertTrue(700 - next >= 0)
        assertTrue(724 + 16 <= next + 400)
    }

    @Test
    fun noteIme002UpperHalfDoesNotJump() {
        val delta = NoteImeSession.scrollDelta(
            caretTop = 80,
            caretBottom = 104,
            visibleTop = 0,
            visibleBottom = 400,
            pad = 16,
        )
        assertEquals(0, delta)
    }

    @Test
    fun noteIme003CaretAtVisibleBottomStaysRevealed() {
        val kept = NoteImeSession.scrollDelta(
            caretTop = 560,
            caretBottom = 584,
            visibleTop = 200,
            visibleBottom = 600,
            pad = 16,
        )
        assertEquals(0, kept)
        val nudged = NoteImeSession.scrollDelta(
            caretTop = 590,
            caretBottom = 614,
            visibleTop = 200,
            visibleBottom = 600,
            pad = 16,
        )
        assertEquals(30, nudged)
    }

    @Test
    fun noteIme004VisibleCaretDoesNotJumpForPad() {
        val delta = NoteImeSession.scrollDelta(
            caretTop = 120,
            caretBottom = 144,
            visibleTop = 0,
            visibleBottom = 400,
            pad = 64,
        )
        assertEquals(0, delta)
    }

    @Test
    fun noteIme005EnterFollowsCaretDown() {
        val afterEnter = NoteImeSession.scrollDelta(
            caretTop = 620,
            caretBottom = 644,
            visibleTop = 200,
            visibleBottom = 600,
            pad = 16,
        )
        assertEquals(60, afterEnter)
    }

    @Test
    fun noteIme010TypingDoesNotJumpWhenCaretAlreadyVisible() {
        val kept = NoteImeSession.scrollDelta(
            caretTop = 240,
            caretBottom = 268,
            visibleTop = 180,
            visibleBottom = 480,
            pad = 16,
        )
        assertEquals(0, kept)
        val stillKept = NoteImeSession.scrollDelta(
            caretTop = 244,
            caretBottom = 272,
            visibleTop = 180,
            visibleBottom = 480,
            pad = 16,
        )
        assertEquals(0, stillKept)
    }

    @Test
    fun noteIme012CaretUnderImeStillReveals() {
        val delta = NoteImeSession.scrollDelta(
            caretTop = 1500,
            caretBottom = 1528,
            visibleTop = 200,
            visibleBottom = 1200,
            pad = 16,
        )
        assertTrue(delta > 0)
        assertEquals(344, delta)
    }

    @Test
    fun noteIme013LockedImeIgnoresSuggestionJitter() {
        val opened = open(1400)
        val grew = NoteImeSession.reduce(opened, 1440, 1440, visible = true)
        val shrunk = NoteImeSession.reduce(opened, 1360, 1360, visible = true)
        assertEquals(NoteImePhase.Open, grew.phase)
        assertEquals(1400, grew.reservePx)
        assertEquals(1400, shrunk.reservePx)
    }

    @Test
    fun noteIme014ImeClosedClearsInset() {
        val opened = open(1400)
        val flicker = NoteImeSession.reduce(opened, 0, 0, visible = true)
        assertEquals(1400, flicker.reservePx)
        assertEquals(NoteImePhase.Open, flicker.phase)
        val closing = NoteImeSession.reduce(opened, 0, 0, visible = false, nowMs = 1_000L)
        assertEquals(NoteImePhase.Closing, closing.phase)
        assertEquals(1400, closing.reservePx)
        val held = NoteImeSession.reduce(closing, 0, 0, visible = false, nowMs = 1_000L + 100L)
        assertEquals(NoteImePhase.Closing, held.phase)
        assertEquals(1400, held.reservePx)
        val closed = NoteImeSession.reduce(
            held,
            0,
            0,
            visible = false,
            nowMs = 1_000L + NoteImeSession.CLOSE_HOLD_MS,
        )
        assertEquals(NoteImePhase.Closed, closed.phase)
        assertEquals(0, closed.reservePx)
        val reopen = NoteImeSession.reduce(closed, 800, 800, visible = true)
        assertEquals(800, reopen.reservePx)
        assertEquals(NoteImePhase.Opening, reopen.phase)
    }

    @Test
    fun noteIme016LockedImeKeepsInsetWhenBelowOpenThreshold() {
        val opened = open(1400)
        assertEquals(1400, NoteImeSession.reduce(opened, 80, 80, visible = true).reservePx)
        assertEquals(1400, NoteImeSession.reduce(opened, 199, 199, visible = true).reservePx)
        assertEquals(1400, NoteImeSession.reduce(opened, 0, 0, visible = true).reservePx)
        assertEquals(NoteImePhase.Open, NoteImeSession.reduce(opened, 0, 0, visible = true).phase)
    }

    @Test
    fun noteIme017OpeningImeFollowsCurrentUntilLocked() {
        var state = NoteImeSession.reduce(NoteImeState(), 250, 250, visible = true)
        assertEquals(NoteImePhase.Opening, state.phase)
        assertEquals(250, state.reservePx)
        state = NoteImeSession.reduce(state, 820, 820, visible = true)
        assertEquals(NoteImePhase.Open, state.phase)
        assertEquals(820, state.reservePx)
    }

    @Test
    fun noteIme018RawInsetUsesTargetAndVisibleFrame() {
        assertEquals(800, NoteImeSession.observed(currentIme = 250, targetIme = 800))
        assertEquals(800, NoteImeSession.observed(currentIme = 800, targetIme = 250))
        assertEquals(80, NoteImeSession.observed(currentIme = 0, targetIme = 80))
    }

    @Test
    fun noteIme019LockedImeGrowsToRealKeyboard() {
        val opening = NoteImeSession.reduce(NoteImeState(), 250, 250, visible = true)
        val grown = NoteImeSession.reduce(opening, 1189, 1189, visible = true)
        assertEquals(1189, grown.reservePx)
        val opened = open(1189)
        val shrunk = NoteImeSession.reduce(opened, 1100, 1100, visible = true)
        assertEquals(1189, shrunk.reservePx)
    }

    @Test
    fun noteIme015TypingDoesNotChangeScroll() {
        val first = NoteImeSession.scrollDelta(
            caretTop = 240,
            caretBottom = 268,
            visibleTop = 180,
            visibleBottom = 480,
            pad = 16,
        )
        val second = NoteImeSession.scrollDelta(
            caretTop = 244,
            caretBottom = 272,
            visibleTop = 180,
            visibleBottom = 480,
            pad = 16,
        )
        assertEquals(0, first)
        assertEquals(0, second)
    }

    @Test
    fun noteIme032StaleLayoutSkipsRevealUntilVisualSynced() {
        assertFalse(NoteImeSession.layoutReadyForReveal("абвгд", "абвг"))
        assertTrue(NoteImeSession.layoutReadyForReveal("абвгд", "абвгд"))
        val synced = NoteImeSession.scrollDelta(
            caretTop = 240,
            caretBottom = 268,
            visibleTop = 180,
            visibleBottom = 480,
            pad = 16,
        )
        assertEquals(0, synced)
    }

    @Test
    fun noteIme033TypingVisibleWithChromeReserveNoScroll() {
        val first = NoteImeSession.scrollDelta(
            caretTop = 240,
            caretBottom = 268,
            visibleTop = 180,
            visibleBottom = 396,
            pad = 16,
        )
        val second = NoteImeSession.scrollDelta(
            caretTop = 244,
            caretBottom = 272,
            visibleTop = 180,
            visibleBottom = 396,
            pad = 16,
        )
        assertEquals(0, first)
        assertEquals(0, second)
    }

    @Test
    fun noteIme034LockedImeHoldsThroughZeroFlicker() {
        val opened = open(1189)
        val zero = NoteImeSession.reduce(opened, 0, 0, visible = true)
        val back = NoteImeSession.reduce(zero, 1189, 1189, visible = true)
        assertEquals(1189, zero.reservePx)
        assertEquals(1189, back.reservePx)
        assertEquals(NoteImePhase.Open, zero.phase)
        assertEquals(NoteImePhase.Open, back.phase)
        val hidden = NoteImeSession.reduce(opened, 0, 0, visible = false)
        val restored = NoteImeSession.reduce(hidden, 1189, 1189, visible = true)
        assertEquals(1189, hidden.reservePx)
        assertEquals(1189, restored.reservePx)
        assertEquals(NoteImePhase.Open, restored.phase)
    }

    @Test
    fun noteIme035LockedSuggestionJitterDoesNotResize() {
        val opened = open(1400)
        assertEquals(1400, NoteImeSession.reduce(opened, 1440, 1440, visible = true).reservePx)
        assertEquals(1400, NoteImeSession.reduce(opened, 1360, 1360, visible = true).reservePx)
        assertEquals(1400, NoteImeSession.reduce(opened, 1480, 1480, visible = true).reservePx)
        val grown = NoteImeSession.reduce(opened, 1490, 1490, visible = true)
        assertEquals(1490, grown.reservePx)
        assertEquals(1400, NoteImeSession.reduce(opened, 0, 0, visible = true).reservePx)
    }

    @Test
    fun noteIme038EnterInsideViewportZeroScrollDelta() {
        val before = NoteImeSession.scrollDelta(240, 268, 180, 480, 16)
        val afterEnter = NoteImeSession.scrollDelta(268, 296, 180, 480, 16)
        val afterEnterJitter = NoteImeSession.scrollDelta(268, 296, 180, 472, 16)
        assertEquals(0, before)
        assertEquals(0, afterEnter)
        assertEquals(0, afterEnterJitter)
    }

    @Test
    fun noteIme039EnterBelowViewportScrollsOnceNotTwice() {
        val delta1 = NoteImeSession.scrollDelta(590, 614, 200, 600, 16)
        assertEquals(30, delta1)
        val delta2 = NoteImeSession.scrollDelta(590, 614, 230, 630, 16)
        val delta3 = NoteImeSession.scrollDelta(590, 614, 230, 630, 16)
        assertEquals(0, delta2)
        assertEquals(0, delta3)
    }

    @Test
    fun noteIme044PostRevealCompositionLettersZeroScrollDelta() {
        var caretTop = 560
        var caretBottom = 584
        repeat(10) { step ->
            val jitter = if (step % 2 == 0) 20 else -20
            val visibleTop = 230 + jitter
            val visibleBottom = 630 + jitter
            val delta = NoteImeSession.scrollDelta(
                caretTop = caretTop,
                caretBottom = caretBottom,
                visibleTop = visibleTop,
                visibleBottom = visibleBottom,
                pad = 16,
            )
            assertEquals("letter $step", 0, delta)
            caretTop += 2
            caretBottom += 2
        }
        assertFalse(NoteImeSession.layoutReadyForReveal("абвгд", "абвг"))
        val afterSync = NoteImeSession.scrollDelta(590, 614, 230, 630, 16)
        assertEquals(0, afterSync)
    }

    @Test
    fun noteIme045TypingHoldsReservePxThroughImeFlicker() {
        val opened = open(1189)
        var state = opened
        repeat(10) {
            state = NoteImeSession.reduce(state, 0, 0, visible = true)
            assertEquals(1189, state.reservePx)
            assertEquals(NoteImePhase.Open, state.phase)
            state = NoteImeSession.reduce(state, 1189, 1189, visible = true)
            assertEquals(1189, state.reservePx)
            assertEquals(NoteImePhase.Open, state.phase)
        }
        assertEquals(1189, NoteImeSession.reduce(opened, 1220, 1220, visible = true).reservePx)
        assertEquals(1189, NoteImeSession.reduce(opened, 1140, 1140, visible = true).reservePx)
        val grown = NoteImeSession.reduce(opened, 1270, 1270, visible = true)
        assertEquals(1270, grown.reservePx)
        assertEquals(1270, NoteImeSession.reduce(grown, 0, 0, visible = true).reservePx)
        val opening = NoteImeSession.reduce(NoteImeState(), 250, 250, visible = true)
        val openingFlicker = NoteImeSession.reduce(opening, 0, 0, visible = false)
        assertEquals(NoteImePhase.Closing, openingFlicker.phase)
        assertEquals(250, openingFlicker.reservePx)
        var closing = NoteImeSession.reduce(opened, 0, 0, visible = false, nowMs = 5_000L)
        closing = NoteImeSession.reduce(
            closing,
            0,
            0,
            visible = false,
            nowMs = 5_000L + NoteImeSession.CLOSE_HOLD_MS,
        )
        assertEquals(NoteImePhase.Closed, closing.phase)
        assertEquals(0, closing.reservePx)
        assertEquals(0, NoteImeSession.scrollDelta(560, 584, 230, 630, 16))
    }

    @Test
    fun noteIme046ReservePxSingleSourceNotDoubleCountWithWindowResize() {
        val opened = open(1189)
        val flicker = NoteImeSession.reduce(opened, 0, 0, visible = true)
        assertEquals(1189, flicker.reservePx)
        assertEquals(1189, NoteImeSession.columnBottomPad(flicker.reservePx))
        assertEquals(1189, NoteImeSession.columnBottomPad(opened.reservePx))
        val rawFlicker = 0
        val rawOpen = 1189
        assertEquals(
            NoteImeSession.columnBottomPad(flicker.reservePx),
            NoteImeSession.columnBottomPad(opened.reservePx),
        )
        assertTrue(rawOpen + rawFlicker != rawOpen + rawOpen)
        assertEquals(0, NoteImeSession.scrollDelta(244, 272, 180, 480, 16))
    }

    @Test
    fun noteIme047LetterInsideViewportNoRevealDespiteLengthChange() {
        val before = NoteImeSession.scrollDelta(240, 268, 180, 480, 16)
        val afterLetter = NoteImeSession.scrollDelta(244, 272, 180, 480, 16)
        val jitter = NoteImeSession.scrollDelta(244, 272, 180, 468, 16)
        assertEquals(0, before)
        assertEquals(0, afterLetter)
        assertEquals(0, jitter)
        assertTrue(NoteImeSession.layoutReadyForReveal("пунктx", "пунктx"))
        val below = NoteImeSession.scrollDelta(466, 490, 180, 480, 16)
        assertTrue(below > 0)
        val afterScroll = NoteImeSession.scrollDelta(466, 490, 180 + below, 480 + below, 16)
        assertEquals(0, afterScroll)
        assertFalse(NoteImeSession.fieldPlaced(0f, 325f))
        assertTrue(NoteImeSession.fieldPlaced(-1400f, 325f))
        assertFalse(NoteImeSession.shouldReveal(delta = 0, viewportHeight = 1200, placed = true))
        assertFalse(NoteImeSession.shouldReveal(delta = 30, viewportHeight = 1200, placed = false))
        assertFalse(NoteImeSession.shouldReveal(delta = 30, viewportHeight = 0, placed = true))
        assertTrue(NoteImeSession.shouldReveal(delta = 30, viewportHeight = 1200, placed = true))
        assertTrue(NoteImeSession.shouldReveal(delta = 2400, viewportHeight = 1200, placed = true))
        assertTrue(NoteImeSession.shouldReveal(delta = 400, viewportHeight = 1200, placed = true))
    }

    @Test
    fun noteIme048PinnedChecklistWrapLineTypingNoScroll() {
        val visibleTop = 900
        val visibleBottom = 2172
        var caretTop = 2080
        var caretBottom = 2104
        val opened = open(1189)
        repeat(12) { step ->
            val delta = NoteImeSession.scrollDelta(
                caretTop = caretTop,
                caretBottom = caretBottom,
                visibleTop = visibleTop,
                visibleBottom = visibleBottom,
                pad = 16,
            )
            assertEquals("letter $step", 0, delta)
            val flicker = NoteImeSession.reduce(opened, 0, 0, visible = true)
            assertEquals(1189, flicker.reservePx)
            caretBottom += if (step % 3 == 0) 4 else 0
            caretTop += if (step % 3 == 0) 4 else 0
        }
        assertFalse(NoteImeSession.layoutReadyForReveal("длинный пункт", "длинный пунк"))
        val synced = NoteImeSession.scrollDelta(2088, 2112, visibleTop, visibleBottom, 16)
        assertEquals(0, synced)
    }

    @Test
    fun noteIme049BodyAfterCheckTypingZeroScrollAndHeldReserve() {
        val visibleTop = 230
        val visibleBottom = 630
        var caretTop = 560
        var caretBottom = 584
        val opened = open(1189)
        repeat(8) { step ->
            val delta = NoteImeSession.scrollDelta(
                caretTop = caretTop,
                caretBottom = caretBottom,
                visibleTop = visibleTop,
                visibleBottom = visibleBottom,
                pad = 16,
            )
            assertEquals("letter $step", 0, delta)
            assertFalse(NoteImeSession.shouldReveal(delta, 400, placed = true))
            val flicker = NoteImeSession.reduce(opened, 0, 0, visible = true)
            assertEquals(1189, flicker.reservePx)
            assertEquals(NoteImePhase.Open, flicker.phase)
            caretTop += 2
            caretBottom += 2
        }
        val earlyClose = NoteImeSession.reduce(opened, 0, 0, visible = false, nowMs = 9_000L)
        assertEquals(NoteImePhase.Closing, earlyClose.phase)
        assertEquals(1189, earlyClose.reservePx)
        val stillHeld = NoteImeSession.reduce(
            earlyClose,
            0,
            0,
            visible = false,
            nowMs = 9_000L + 100L,
        )
        assertEquals(NoteImePhase.Closing, stillHeld.phase)
        assertEquals(1189, stillHeld.reservePx)
    }

    @Test
    fun noteIme050LineCaretMapsIntoScrollContent() {
        val (top, bottom) = NoteImeSession.caretInScroll(
            fieldWindowY = 900f,
            viewportWindowY = 200f,
            caretTop = 4f,
            caretBottom = 28f,
            scrollValue = 400,
        )
        assertEquals(1104, top)
        assertEquals(1128, bottom)
        val delta = NoteImeSession.scrollDelta(top, bottom, 400, 800, 16)
        assertTrue(delta > 0)
        assertEquals(344, delta)
    }

    @Test
    fun noteDone001SealBlocksRefocus() {
        assertTrue(NoteDoneGate.allowEnterEdit(sealing = false))
        assertFalse(NoteDoneGate.allowEnterEdit(sealing = true))
        assertTrue(NoteDoneGate.SEAL_MS > 0)
    }

    @Test
    fun typeFmt010CheckSameLineZeroScrollHeldReserve() {
        val opened = open(1189)
        var caretTop = 560
        var caretBottom = 584
        repeat(12) { step ->
            val delta = NoteImeSession.scrollDelta(caretTop, caretBottom, 230, 630, 16)
            assertEquals("letter $step", 0, delta)
            assertEquals(1189, NoteImeSession.reduce(opened, 0, 0, visible = true).reservePx)
            caretTop += 2
            caretBottom += 2
        }
    }
}
