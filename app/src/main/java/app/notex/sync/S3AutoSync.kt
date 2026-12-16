package app.notex.sync

object S3AutoSync {
    const val INTERVAL_MS = 30L * 60_000L
    const val IDLE_POLL_MS = 60_000L

    fun shouldRun(
        ready: Boolean,
        busy: Boolean,
        lastSync: Long,
        now: Long,
        force: Boolean,
    ): Boolean {
        if (!ready || busy) return false
        if (force) return true
        if (lastSync <= 0L) return true
        return now - lastSync >= INTERVAL_MS
    }

    fun nextDelayMs(ready: Boolean, lastSync: Long, now: Long): Long {
        if (!ready) return IDLE_POLL_MS
        if (lastSync <= 0L) return 1_000L
        return (lastSync + INTERVAL_MS - now).coerceIn(1_000L, INTERVAL_MS)
    }
}
