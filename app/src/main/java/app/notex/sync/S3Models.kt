package app.notex.sync

import app.notex.data.NoteEntity

enum class S3Mode {
    ARCHIVE,
    VAULT_FOLDER,
}

data class S3Config(
    val endpoint: String = "",
    val region: String = "ru-msk",
    val bucket: String = "",
    val accessKey: String = "",
    val secretKey: String = "",
    val pathStyle: Boolean = false,
    val prefix: String = "",
    val mode: S3Mode = S3Mode.ARCHIVE,
    val syncDeletions: Boolean = true,
) {
    fun ready(): Boolean =
        endpoint.isNotBlank() &&
            region.isNotBlank() &&
            bucket.isNotBlank() &&
            accessKey.isNotBlank() &&
            secretKey.isNotBlank()

    fun normalizedPrefix(): String = S3Paths.normalizePrefix(prefix)
}

data class RemoteObject(
    val key: String,
    val size: Long,
    val etag: String,
    val lastModifiedMillis: Long,
    val mtimeSeconds: Long? = null,
    val contentType: String = "application/octet-stream",
) {
    fun stampMillis(): Long = (mtimeSeconds?.times(1000L)) ?: lastModifiedMillis
}

data class RemoteBytes(
    val meta: RemoteObject,
    val bytes: ByteArray,
)

data class LocalFile(
    val file: java.io.File,
    val relative: String,
    val sha256: String,
    val mtimeSeconds: Long,
)

data class SyncReport(
    val uploaded: Int = 0,
    val downloaded: Int = 0,
    val skipped: Int = 0,
    val conflicts: Int = 0,
    val deleted: Int = 0,
    val notes: List<NoteEntity> = emptyList(),
    val extras: Map<String, ByteArray> = emptyMap(),
    val message: String = "",
    val purgeApplied: Boolean = true,
)

interface ObjectStore {
    fun list(prefix: String): List<RemoteObject>
    fun get(key: String): RemoteBytes?
    fun put(
        key: String,
        bytes: ByteArray,
        mtimeSeconds: Long,
        contentType: String = "application/octet-stream",
    ): RemoteObject

    fun head(key: String): RemoteObject? = get(key)?.meta

    fun delete(key: String)
}

data class S3PushPayload(
    val notes: List<NoteEntity>,
    val extras: Map<String, ByteArray> = emptyMap(),
    val settings: ByteArray? = null,
    val purgeTrash: Boolean = false,
    val purgeNoteIds: Set<String> = emptySet(),
)
