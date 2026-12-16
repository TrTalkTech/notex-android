package app.notex.sync

data class S3CheckStep(val label: String, val ok: Boolean, val detail: String = "")

data class S3CheckResult(
    val ok: Boolean,
    val steps: List<S3CheckStep>,
    val objects: Int = 0,
    val fingerprint: String = "",
) {
    val message: String
        get() = if (ok) {
            "Подключение проверено: чтение, запись и удаление работают. Объектов в папке: $objects"
        } else {
            steps.lastOrNull { !it.ok }?.let { step ->
                if (step.detail.startsWith(step.label)) step.detail else "${step.label}: ${step.detail}"
            } ?: "Проверка не пройдена"
        }
}

/**
 * Sync is allowed only after this check passes for the exact settings in use.
 * The probe lives under `.notex/` inside the configured prefix and is removed
 * before the check reports success, so nothing outside the prefix is touched.
 */
object S3Check {
    const val PROBE_DIR = ".notex"

    fun fingerprint(config: S3Config): String = S3Signer.sha256Hex(
        listOf(
            config.endpoint.trim(),
            config.region.trim(),
            config.bucket.trim(),
            config.accessKey.trim(),
            config.secretKey,
            config.pathStyle.toString(),
            config.normalizedPrefix(),
            config.mode.name,
        ).joinToString("\u0000").toByteArray(Charsets.UTF_8),
    )

    fun isVerified(config: S3Config, verifiedFingerprint: String): Boolean =
        config.ready() && verifiedFingerprint.isNotBlank() && verifiedFingerprint == fingerprint(config)

    fun probeKey(config: S3Config, token: String): String =
        S3Paths.join(config.normalizedPrefix(), "$PROBE_DIR/probe-$token.txt")

    fun missingFields(config: S3Config): List<String> = buildList {
        if (config.endpoint.isBlank()) add("адрес")
        if (config.region.isBlank()) add("регион")
        if (config.bucket.isBlank()) add("бакет")
        if (config.accessKey.isBlank()) add("access key")
        if (config.secretKey.isBlank()) add("secret key")
        if (config.mode == S3Mode.VAULT_FOLDER && config.normalizedPrefix().isEmpty()) add("папка")
    }

    fun run(store: ObjectStore, config: S3Config, token: String, nowSeconds: Long): S3CheckResult {
        val steps = mutableListOf<S3CheckStep>()
        fun fail(label: String, error: Throwable): S3CheckResult {
            steps += S3CheckStep(label, false, error.message ?: error.javaClass.simpleName)
            return S3CheckResult(false, steps.toList())
        }
        val missing = missingFields(config)
        if (missing.isNotEmpty()) {
            steps += S3CheckStep("Настройки", false, "не заполнено: " + missing.joinToString(", "))
            return S3CheckResult(false, steps.toList())
        }
        steps += S3CheckStep("Настройки", true)
        val prefix = config.normalizedPrefix()
        val listed = try {
            store.list(prefix)
        } catch (error: Throwable) {
            return fail("Список объектов", error)
        }
        steps += S3CheckStep("Список объектов", true, "${listed.size}")
        val key = probeKey(config, token)
        val payload = "notex probe $token\n".toByteArray(Charsets.UTF_8)
        try {
            store.put(key, payload, nowSeconds, "text/plain")
        } catch (error: Throwable) {
            return fail("Запись", error)
        }
        steps += S3CheckStep("Запись", true, key)
        try {
            val got = store.get(key) ?: error("пробный файл не найден после записи")
            if (!got.bytes.contentEquals(payload)) error("прочитано не то, что записано")
        } catch (error: Throwable) {
            runCatching { store.delete(key) }
            return fail("Чтение", error)
        }
        steps += S3CheckStep("Чтение", true)
        try {
            store.delete(key)
            if (store.head(key) != null) error("пробный файл остался после удаления")
        } catch (error: Throwable) {
            return fail("Удаление", error)
        }
        steps += S3CheckStep("Удаление", true)
        val objects = listed.count { !it.key.contains("/$PROBE_DIR/") && !it.key.startsWith("$PROBE_DIR/") }
        return S3CheckResult(true, steps.toList(), objects, fingerprint(config))
    }
}
