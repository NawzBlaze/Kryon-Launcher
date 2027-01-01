package com.kryon.launcher.core.runtime

/**
 * Prepares a crash report for display, copy, share and upload.
 *
 * A raw HotSpot `hs_err.log` has no Kryon identity: it contains the JVM command
 * line and device CPU information, but not the launcher version or the profile
 * that produced it. [format] adds a small, caller-supplied context header when
 * that identity is missing. It also routes JVM fatal logs through
 * [CrashCauseClassifier.fatalLogExcerpt], so a long log cannot hide the faulting
 * native frames behind hundreds of memory-statistics lines.
 *
 * This class deliberately does not redact or invent device data. Callers pass
 * the context they actually know and apply [LaunchArgsBuilder.redactCrashReport]
 * before formatting; existing reports keep their original header unchanged.
 */
object CrashReportFormatter {

    private const val CONTEXT_HEADING = "=== Kryon crash context ==="

    /**
     * Return [raw] with diagnostic context, without duplicating an existing
     * `Kryon:` identity line. [contextLines] are appended in the supplied order.
     * [additionalSections] are complete, already formatted report sections; they are
     * inserted before a raw body, or appended to an already identified report.
     */
    fun format(
        raw: String,
        contextLines: List<String> = emptyList(),
        additionalSections: List<String> = emptyList()
    ): String {
        val body = if (isJvmFatalLog(raw)) {
            CrashCauseClassifier.fatalLogExcerpt(raw)
        } else {
            raw
        }.trim()
        if (body.isEmpty()) return body
        val sections = additionalSections.map { it.trim() }.filter { it.isNotEmpty() }
        val identified = hasIdentity(body)
        if (sections.isEmpty() && (contextLines.isEmpty() || identified)) return body

        return buildString {
            if (identified) {
                append(body)
                sections.forEach {
                    appendLine()
                    appendLine(it)
                }
            } else {
                if (contextLines.isNotEmpty()) {
                    appendLine(CONTEXT_HEADING)
                    contextLines
                        .map { it.trim().replace('\n', ' ').replace('\r', ' ') }
                        .filter { it.isNotEmpty() }
                        .distinct()
                        .forEach { appendLine(it) }
                    appendLine()
                }
                sections.forEach {
                    appendLine(it)
                    appendLine()
                }
                append(body)
            }
        }
    }

    private fun hasIdentity(text: String): Boolean =
        text.lineSequence().any { it.trim().startsWith("Kryon:") }

    private fun isJvmFatalLog(text: String): Boolean {
        if (CrashCauseClassifier.isAssembledReport(text)) return false
        val lower = text.lowercase()
        return "# a fatal error" in lower ||
            "problematic frame" in lower ||
            "native frames:" in lower ||
            ("hs_err" in lower && "sigsegv" in lower)
    }
}
