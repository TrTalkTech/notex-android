package app.notex.sync

import android.content.Context

class S3Prefs(context: Context) {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun load(): S3Config = S3Config(
        endpoint = prefs.getString("endpoint", "").orEmpty(),
        region = prefs.getString("region", "ru-msk").orEmpty().ifBlank { "ru-msk" },
        bucket = prefs.getString("bucket", "").orEmpty(),
        accessKey = prefs.getString("accessKey", "").orEmpty(),
        secretKey = prefs.getString("secretKey", "").orEmpty(),
        pathStyle = prefs.getBoolean("pathStyle", false),
        prefix = prefs.getString("prefix", "").orEmpty(),
        mode = if (prefs.getString("mode", S3Mode.ARCHIVE.name) == S3Mode.VAULT_FOLDER.name) {
            S3Mode.VAULT_FOLDER
        } else {
            S3Mode.ARCHIVE
        },
        syncDeletions = prefs.getBoolean("syncDeletions", true),
    )

    fun save(config: S3Config) {
        prefs.edit()
            .putString("endpoint", config.endpoint.trim())
            .putString("region", config.region.trim().ifBlank { "ru-msk" })
            .putString("bucket", config.bucket.trim())
            .putString("accessKey", config.accessKey.trim())
            .putString("secretKey", config.secretKey)
            .putBoolean("pathStyle", config.pathStyle)
            .putString("prefix", config.prefix.trim())
            .putString("mode", config.mode.name)
            .putBoolean("syncDeletions", config.syncDeletions)
            .apply()
    }

    fun clearSecrets() {
        prefs.edit()
            .remove("accessKey")
            .remove("secretKey")
            .remove("verified")
            .apply()
    }

    fun verifiedFingerprint(): String = prefs.getString("verified", "").orEmpty()

    fun setVerified(fingerprint: String, atMillis: Long) {
        prefs.edit().putString("verified", fingerprint).putLong("verifiedAt", atMillis).apply()
    }

    fun verifiedAt(): Long = prefs.getLong("verifiedAt", 0L)

    fun lastSync(): Long = prefs.getLong("lastSync", 0L)

    fun setLastSync(value: Long) {
        prefs.edit().putLong("lastSync", value).apply()
    }

    companion object {
        const val PREFS = "s3"
    }
}
