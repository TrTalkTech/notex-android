package app.notex.notes

import app.notex.data.NoteEntity

object NoteSync {
    fun shouldReload(appliedUpdatedAt: Long, remoteUpdatedAt: Long): Boolean =
        remoteUpdatedAt > appliedUpdatedAt

    /**
     * Replace editor state from Room only on the first hydrate of an empty
     * field. Persist echo (new updatedAt, same or older body) must not
     * rebuild the page — that drops Yandex IME composition (NOTE-IME-050).
     */
    fun shouldReplaceEditor(
        appliedUpdatedAt: Long,
        storedUpdatedAt: Long,
        localTitle: String,
        localBody: String,
        storedTitle: String,
        storedBody: String,
    ): Boolean {
        if (storedUpdatedAt <= appliedUpdatedAt) return false
        if (appliedUpdatedAt != 0L) return false
        return localTitle.isBlank() && localBody.isBlank()
    }

    fun shouldOverwrite(
        knownUpdatedAt: Long,
        storedUpdatedAt: Long,
        incomingBody: String,
        storedBody: String,
    ): Boolean {
        if (incomingBody.trim().isNotEmpty() && storedBody.trim().isEmpty()) return true
        if (storedUpdatedAt > knownUpdatedAt && storedBody.trim() != incomingBody.trim()) return false
        return true
    }

    fun keepStoredIfIncomingEmpty(incoming: NoteEntity, stored: NoteEntity?): NoteEntity {
        if (stored == null) return incoming
        if (incoming.body.isBlank() && stored.body.isNotBlank()) return stored
        return incoming
    }

    fun mergeAfterSync(incoming: List<NoteEntity>, stored: List<NoteEntity>): List<NoteEntity> {
        val byId = stored.associateBy { it.id }
        return incoming.map { keepStoredIfIncomingEmpty(it, byId[it.id]) }
    }
}
