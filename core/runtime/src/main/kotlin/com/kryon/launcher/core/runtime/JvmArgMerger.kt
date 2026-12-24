package com.kryon.launcher.core.runtime

/**
 * Kryon 1.0 wave 2 — JVM argument deduplication.
 *
 * JVM flags are last-wins for keyed options (`-Dname=value`, `-XX:Name=value`,
 * `-javaagent:...`, `-Xlog:...`), but a launch assembled from a preset, a
 * CDS block, an authlib agent and user custom args can easily carry the
 * same key twice — e.g. two `-Djava.io.tmpdir` values or a repeated
 * `-XX:+UseG1GC`. The JVM silently takes the last one, which makes the
 * *effective* configuration invisible in the launch log and a classic
 * source of "I changed my settings but nothing happened" reports.
 *
 * [dedupe] keeps exactly one occurrence of every keyed option (the last,
 * matching JVM semantics) and every unkeyed flag, preserving the relative
 * order of first appearance. Non-keyed flags such as `-XX:+UseG1GC` are
 * deduplicated by exact string; `-XX:+/-` toggles keep only the last
 * polarity for the same name.
 */
object JvmArgMerger {

    /** Key under which an arg is deduplicated, or null for "always keep". */
    private fun keyOf(arg: String): String? = when {
        arg.startsWith("-D") -> arg.substringBefore('=')
        arg.startsWith("-XX:") -> {
            val body = arg.removePrefix("-XX:")
            val name = body.dropWhile { it == '+' || it == '-' }
            "-XX:$name"
        }
        arg.startsWith("-javaagent:") -> "-javaagent:${arg.substringAfter(':').substringBefore('=')}"
        arg.startsWith("-Xlog:") -> "-Xlog"
        arg.startsWith("-Xbootclasspath") -> "-Xbootclasspath"
        arg.startsWith("-Xloggc:") -> "-Xloggc"
        else -> null
    }

    fun dedupe(args: List<String>): List<String> {
        // Last index per key (or per exact string for unkeyed flags).
        val lastSeenAt = LinkedHashMap<String, Int>()
        args.forEachIndexed { index, arg ->
            lastSeenAt[keyOf(arg) ?: "unkeyed:$arg"] = index
        }
        return args.filterIndexed { index, arg ->
            lastSeenAt[keyOf(arg) ?: "unkeyed:$arg"] == index
        }
    }

    /**
     * Merge plan args with already-sanitized custom args: custom args win
     * for keyed options, everything else appends in order, then the result
     * is deduplicated. [LaunchArgsBuilder] uses [dedupe] directly on the
     * final list; this helper exists for callers assembling args by hand.
     */
    fun merge(planArgs: List<String>, customArgs: List<String>): List<String> =
        dedupe(planArgs + customArgs)
}
