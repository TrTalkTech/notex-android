package app.notex.sync

import java.util.concurrent.ConcurrentHashMap

class MemoryObjectStore : ObjectStore {
    private val objects = ConcurrentHashMap<String, RemoteBytes>()
    private val writes = ConcurrentHashMap.newKeySet<String>()
    private val methods = ConcurrentHashMap.newKeySet<String>()
    private val gets = ConcurrentHashMap.newKeySet<String>()

    override fun list(prefix: String): List<RemoteObject> {
        methods += "LIST"
        val head = S3Paths.normalizePrefix(prefix).ifEmpty { prefix }
        return objects.values
            .map { it.meta }
            .filter { key ->
                val k = key.key
                head.isEmpty() || k.startsWith(head) || (prefix.isNotEmpty() && k.startsWith(prefix))
            }
            .sortedBy { it.key }
    }

    override fun get(key: String): RemoteBytes? {
        methods += "GET"
        gets += key
        return objects[key]
    }

    override fun put(
        key: String,
        bytes: ByteArray,
        mtimeSeconds: Long,
        contentType: String,
    ): RemoteObject {
        val etag = S3Signer.sha256Hex(bytes)
        val meta = RemoteObject(
            key = key,
            size = bytes.size.toLong(),
            etag = etag,
            lastModifiedMillis = mtimeSeconds * 1000L,
            mtimeSeconds = mtimeSeconds,
            contentType = contentType,
        )
        methods += "PUT"
        writes += key
        objects[key] = RemoteBytes(meta, bytes.copyOf())
        return meta
    }

    fun resetTracking() {
        writes.clear()
        methods.clear()
        gets.clear()
    }

    fun gotKeys(): Set<String> = gets.toSet()

    fun writtenKeys(): Set<String> = writes.toSet()

    fun methodsUsed(): Set<String> = methods.toSet()

    fun sha256(key: String): String? = objects[key]?.let { S3Signer.sha256Hex(it.bytes) }

    override fun head(key: String): RemoteObject? = objects[key]?.meta

    override fun delete(key: String) {
        methods += "DELETE"
        objects.remove(key)
    }

    fun keys(): Set<String> = objects.keys.toSet()

    fun snapshot(): Map<String, ByteArray> = objects.mapValues { it.value.bytes.copyOf() }

    fun retag(key: String, etag: String) {
        val cur = objects[key] ?: return
        objects[key] = RemoteBytes(
            cur.meta.copy(etag = etag, lastModifiedMillis = cur.meta.lastModifiedMillis + 1),
            cur.bytes.copyOf(),
        )
    }
}
