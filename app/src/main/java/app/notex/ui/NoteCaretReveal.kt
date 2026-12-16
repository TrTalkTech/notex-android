package app.notex.ui

import androidx.compose.foundation.ScrollState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import kotlin.math.abs

internal class NoteRevealHost(val scroll: ScrollState) {
    var viewportHeight by mutableIntStateOf(0)
    var viewportWindowY by mutableFloatStateOf(0f)
}

internal enum class NoteImePhase { Closed, Opening, Open, Closing }

internal data class NoteImeState(
    val phase: NoteImePhase = NoteImePhase.Closed,
    val stableBottom: Int = 0,
    val closeStartedMs: Long = 0L,
) {
    val reservePx: Int get() = if (phase == NoteImePhase.Closed) 0 else stableBottom.coerceAtLeast(0)
    val isOpen: Boolean get() = phase == NoteImePhase.Open || phase == NoteImePhase.Opening
}

/**
 * Task editor chrome vs IME.
 * Meta (status / due / tags) lives in swipeable cards above the body and stays
 * available while the keyboard is open. Legacy helpers kept for existing tests.
 */
internal object TaskImeLayout {
    fun showTagsFooter(imeOpen: Boolean, tagsFocused: Boolean): Boolean =
        !imeOpen || tagsFocused

    fun showMetaChrome(imeOpen: Boolean, tagsFocused: Boolean): Boolean = true
}

internal object NoteImeSession {
    const val OPEN_PX = 200
    const val CLOSE_PX = 48
    const val HOLD_SLOP = 80
    const val CLOSE_HOLD_MS = 180L

    fun observed(currentIme: Int, targetIme: Int): Int {
        return maxOf(currentIme, targetIme).coerceAtLeast(0)
    }

    fun reduce(
        state: NoteImeState,
        currentIme: Int,
        targetIme: Int,
        visible: Boolean,
        nowMs: Long = 0L,
    ): NoteImeState {
        val height = observed(currentIme, targetIme)
        val idle = abs(currentIme - targetIme) <= 4
        val fullyClosed = !visible && currentIme <= CLOSE_PX && targetIme <= CLOSE_PX
        val fullyOpen = visible && height >= OPEN_PX
        return when (state.phase) {
            NoteImePhase.Closed -> {
                if (height >= OPEN_PX || fullyOpen) {
                    NoteImeState(NoteImePhase.Opening, height)
                } else {
                    state
                }
            }
            NoteImePhase.Opening -> {
                val held = maxOf(state.stableBottom, height)
                when {
                    fullyClosed && idle -> NoteImeState(NoteImePhase.Closing, held, nowMs)
                    fullyOpen && idle -> NoteImeState(NoteImePhase.Open, held)
                    else -> NoteImeState(NoteImePhase.Opening, held)
                }
            }
            NoteImePhase.Open -> {
                when {
                    fullyClosed && idle -> NoteImeState(NoteImePhase.Closing, state.stableBottom, nowMs)
                    fullyOpen && height > state.stableBottom + HOLD_SLOP -> {
                        NoteImeState(NoteImePhase.Open, height)
                    }
                    else -> state
                }
            }
            NoteImePhase.Closing -> {
                when {
                    fullyClosed && idle -> {
                        val started = if (state.closeStartedMs == 0L) nowMs else state.closeStartedMs
                        if (nowMs - started >= CLOSE_HOLD_MS) NoteImeState()
                        else NoteImeState(NoteImePhase.Closing, state.stableBottom, started)
                    }
                    fullyOpen -> NoteImeState(NoteImePhase.Open, state.stableBottom)
                    else -> NoteImeState(NoteImePhase.Closing, state.stableBottom, 0L)
                }
            }
        }
    }

    fun layoutReadyForReveal(visual: String, layoutText: String): Boolean {
        return visual == layoutText
    }

    /**
     * Only the IME session reserve goes under the note column.
     * Scaffold / raw [WindowInsets.ime] must not stack on the same edge —
     * a composition flicker of raw IME to 0 then jumps the whole screen.
     */
    fun columnBottomPad(reservePx: Int): Int = reservePx.coerceAtLeast(0)

    fun fieldPlaced(fieldWindowY: Float, viewportWindowY: Float): Boolean {
        return !(fieldWindowY == 0f && viewportWindowY > 1f)
    }

    fun caretInScroll(
        fieldWindowY: Float,
        viewportWindowY: Float,
        caretTop: Float,
        caretBottom: Float,
        scrollValue: Int,
    ): Pair<Int, Int> {
        val top = (fieldWindowY - viewportWindowY + caretTop).toInt() + scrollValue
        val bottom = (fieldWindowY - viewportWindowY + caretBottom).toInt() + scrollValue
        return top to bottom
    }

    fun shouldReveal(
        delta: Int,
        viewportHeight: Int,
        placed: Boolean,
    ): Boolean {
        if (!placed || viewportHeight <= 0) return false
        return delta != 0
    }

    fun scrollDelta(
        caretTop: Int,
        caretBottom: Int,
        visibleTop: Int,
        visibleBottom: Int,
        pad: Int = 0,
    ): Int {
        if (visibleBottom <= visibleTop) return 0
        if (caretTop >= visibleTop && caretBottom <= visibleBottom) return 0
        if (caretBottom - caretTop > visibleBottom - visibleTop) {
            return caretTop - pad - visibleTop
        }
        if (caretTop < visibleTop) return caretTop - pad - visibleTop
        if (caretBottom > visibleBottom) return caretBottom + pad - visibleBottom
        return 0
    }
}

internal object NoteDoneGate {
    const val SEAL_MS = 450L

    fun allowEnterEdit(sealing: Boolean): Boolean = !sealing
}

/** Whether a line commit should steal focus / enter edit mode. */
internal object NoteCheckboxEditGate {
    fun shouldGrabFocusOnCommit(fromCheckboxToggle: Boolean): Boolean = !fromCheckboxToggle
}
