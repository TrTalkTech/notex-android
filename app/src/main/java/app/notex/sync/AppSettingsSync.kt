package app.notex.sync

data class AppSettingsSnapshot(
    val theme: String = "system",
    val textSize: Int = 17,
)

object AppSettingsSync {
    const val RELATIVE = ".notex/settings.json"

    private val secretHints = listOf(
        "accesskey", "secretkey", "password", "passwd", "cookie", "token",
        "sponsr", "sess", "authorization", "endpoint",
    )

    fun encode(theme: String, textSize: Int): ByteArray {
        val safeTheme = theme.replace("\\", "\\\\").replace("\"", "\\\"")
        val size = textSize.coerceIn(14, 22)
        return """{"format":1,"app":"notex","theme":"$safeTheme","textSize":$size}""".toByteArray(Charsets.UTF_8)
    }

    fun decode(bytes: ByteArray): AppSettingsSnapshot? {
        val text = bytes.toString(Charsets.UTF_8)
        if (containsSecrets(bytes)) return null
        val theme = stringField(text, "theme") ?: return null
        val size = intField(text, "textSize") ?: return null
        return AppSettingsSnapshot(theme = theme, textSize = size)
    }

    fun containsSecrets(bytes: ByteArray): Boolean {
        val lower = bytes.toString(Charsets.UTF_8).lowercase()
        return secretHints.any { hint -> lower.contains(hint) }
    }

    private fun stringField(json: String, name: String): String? {
        val match = Regex(""""$name"\s*:\s*"([^"]*)"""").find(json) ?: return null
        return match.groupValues[1]
    }

    private fun intField(json: String, name: String): Int? {
        val match = Regex(""""$name"\s*:\s*(-?\d+)""").find(json) ?: return null
        return match.groupValues[1].toIntOrNull()
    }
}
