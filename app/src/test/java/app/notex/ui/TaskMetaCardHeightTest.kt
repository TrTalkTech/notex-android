package app.notex.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskMetaCardHeightTest {
    @Test
    fun fixedHeightMatchesTallestMeasuredCardDp() {
        // Tags card at density 3.5 is 188dp.
        assertEquals(188, TASK_META_CARD_HEIGHT_DP)
    }
}
