package com.kryon.launcher.core.runtime

/**
 * Player-initiated bug reports and suggestions for the `/api/feedback` endpoint.
 *
 * This module is deliberately pure Kotlin: the UI and Android networking code only
 * supply values, while validation and JSON escaping stay testable on a JVM. The
 * payload contains the fields supplied by the launcher API contract—no account,
 * world, server, file-path or install identifier is added by this object.
 */
object UserFeedback {

    const val MAX_TITLE_CHARS = 200
    const val MAX_DESCRIPTION_CHARS = 3_000

    /** The two kinds of player request exposed by the launcher. */
    enum class Kind(val wireValue: String) {
        BUG("bug"),
        SUGGESTION("suggestion")
    }

    data class Device(
        val model: String = "",
        val android: String = "",
        val ramMb: Int = 0,
        val abi: String = ""
    )

    data class Instance(
        val minecraftVersion: String = "",
        val loader: String = "",
        val renderer: String = ""
    )

    data class Submission(
        val kind: Kind,
        val title: String,
        val description: String,
        val appVersion: String,
        val contact: String = "",
        val device: Device = Device(),
        val instance: Instance = Instance()
    )

    /** Returns a player-readable error, or null when the submission can be sent. */
    fun validationError(submission: Submission): String? {
        val title = submission.title.trim()
        val description = submission.description.trim()
        return when {
            title.isEmpty() -> "Add a short title."
            title.length > MAX_TITLE_CHARS ->
                "Keep the title to $MAX_TITLE_CHARS characters or fewer."
            description.isEmpty() ->
                "Describe the bug or suggestion so the Kryon team can act on it."
            description.length > MAX_DESCRIPTION_CHARS ->
                "Keep the description to $MAX_DESCRIPTION_CHARS characters or fewer."
            else -> null
        }
    }

    /**
     * Serialize exactly the public feedback contract. Optional contact is omitted when
     * blank; device and instance remain structured objects for the website dashboard.
     */
    fun toJson(submission: Submission): String {
        val error = validationError(submission)
        require(error == null) { error ?: "Invalid feedback" }
        return buildString {
            append('{')
            field("type", submission.kind.wireValue)
            field("title", submission.title.trim())
            field("description", submission.description.trim())
            field("appVersion", submission.appVersion.trim())
            if (submission.contact.isNotBlank()) {
                field("contact", submission.contact.trim())
            }
            append(",\"device\":{")
            field("model", submission.device.model.trim())
            field("android", submission.device.android.trim())
            number("ramMb", submission.device.ramMb.toLong())
            field("abi", submission.device.abi.trim())
            append('}')
            append(",\"instance\":{")
            field("minecraftVersion", submission.instance.minecraftVersion.trim())
            field("loader", submission.instance.loader.trim())
            field("renderer", submission.instance.renderer.trim())
            append("}}")
        }
    }

    private fun StringBuilder.field(key: String, value: String) {
        separator()
        append('"').append(escape(key)).append("\":\"").append(escape(value)).append('"')
    }

    private fun StringBuilder.number(key: String, value: Long) {
        separator()
        append('"').append(escape(key)).append("\":").append(value)
    }

    private fun StringBuilder.separator() {
        if (length > 1 && last() != '{') append(',')
    }

    /** JSON string escaping, including control characters that are illegal raw in JSON. */
    private fun escape(value: String): String = buildString {
        value.forEach { ch ->
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                in '\u0000'..'\u001f' -> append(String.format("\\u%04x", ch.code))
                else -> append(ch)
            }
        }
    }
}
