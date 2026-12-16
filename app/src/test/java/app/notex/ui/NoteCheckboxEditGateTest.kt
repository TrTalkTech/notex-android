package app.notex.ui

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Checklist checkbox taps must update checked state without requesting line focus
 * (which would enter note edit mode). Typing / Enter / backspace still grab focus.
 */
class NoteCheckboxEditGateTest {
    @Test
    fun checkboxToggleDoesNotRequestGrab() {
        assertFalse(NoteCheckboxEditGate.shouldGrabFocusOnCommit(fromCheckboxToggle = true))
    }

    @Test
    fun typingCommitStillRequestsGrab() {
        assertTrue(NoteCheckboxEditGate.shouldGrabFocusOnCommit(fromCheckboxToggle = false))
    }
}
