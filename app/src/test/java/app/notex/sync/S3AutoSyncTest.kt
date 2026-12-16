package app.notex.sync

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class S3AutoSyncTest {
    @Test
    fun s3Auto001PullForcesSyncWhenReady() {
        assertTrue(
            S3AutoSync.shouldRun(
                ready = true,
                busy = false,
                lastSync = 1_000L,
                now = 1_001L,
                force = true,
            ),
        )
    }

    @Test
    fun s3Auto002SkipIfNotConfiguredOrBusy() {
        assertFalse(
            S3AutoSync.shouldRun(ready = false, busy = false, lastSync = 0, now = 10, force = true),
        )
        assertFalse(
            S3AutoSync.shouldRun(ready = true, busy = true, lastSync = 0, now = 10, force = true),
        )
    }

    @Test
    fun s3Auto003IntervalIsThirtyMinutes() {
        val start = 1_700_000_000_000L
        assertFalse(
            S3AutoSync.shouldRun(true, false, start, start + S3AutoSync.INTERVAL_MS - 1, force = false),
        )
        assertTrue(
            S3AutoSync.shouldRun(true, false, start, start + S3AutoSync.INTERVAL_MS, force = false),
        )
        assertEquals(30L * 60_000L, S3AutoSync.INTERVAL_MS)
    }

    @Test
    fun s3Auto004NeverSyncedRunsOnceReady() {
        assertTrue(S3AutoSync.shouldRun(true, false, lastSync = 0, now = 50, force = false))
        assertEquals(1_000L, S3AutoSync.nextDelayMs(ready = true, lastSync = 0, now = 50))
        assertEquals(S3AutoSync.IDLE_POLL_MS, S3AutoSync.nextDelayMs(ready = false, lastSync = 0, now = 50))
    }
}
