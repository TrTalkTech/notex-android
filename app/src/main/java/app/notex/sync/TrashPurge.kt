package app.notex.sync

import java.io.File

object TrashPurge {
    private const val ALL = "sync/purge-trash"
    private const val IDS = "sync/purge-ids.txt"

    data class Pending(val all: Boolean, val ids: Set<String>)

    fun read(filesDir: File): Pending {
        val all = File(filesDir, ALL).isFile
        val ids = File(filesDir, IDS)
            .takeIf { it.isFile }
            ?.readLines()
            .orEmpty()
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        return Pending(all, ids)
    }

    fun markAll(filesDir: File) {
        val file = File(filesDir, ALL)
        file.parentFile?.mkdirs()
        file.writeText("1")
    }

    fun markId(filesDir: File, id: String) {
        if (id.isBlank()) return
        val file = File(filesDir, IDS)
        file.parentFile?.mkdirs()
        val have = if (file.isFile) file.readLines().map { it.trim() }.filter { it.isNotEmpty() }.toMutableSet() else mutableSetOf()
        if (have.add(id)) file.writeText(have.joinToString("\n") + "\n")
    }

    fun clear(filesDir: File) {
        File(filesDir, ALL).delete()
        File(filesDir, IDS).delete()
    }
}
