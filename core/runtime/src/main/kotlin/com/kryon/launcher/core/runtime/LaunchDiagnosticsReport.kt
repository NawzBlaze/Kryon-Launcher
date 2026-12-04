package com.kryon.launcher.core.runtime

import java.io.File

/**
 * Assembles the human-readable diagnostics report that ships inside the shareable ZIP.
 *
 * Rules enforced here, because a diagnostics file is worthless if the user has to redact it by hand
 * before sending it:
 *  - JVM arguments are redacted through [LaunchArgsBuilder.redactSensitiveArgs] before they are
 *    written, and the whole report is passed through [LaunchArgsBuilder.redactCrashReport] as a
 *    second pass (that one also catches JWT-shaped strings and secret-named -D properties).
 *  - The account username is never written; only whether a session was required.
 *  - Timestamps and the launch id are the only identifiers.
 *
 * Pure JVM so it is unit-tested rather than eyeballed.
 */
object LaunchDiagnosticsReport {

    data class Input(
        val launchId: String,
        val generatedAtMs: Long,
        val packageName: String,
        val appVersionName: String,
        val appVersionCode: Long,
        val androidApi: Int,
        val targetSdk: Int,
        val deviceModel: String,
        val activeAbi: String,
        val instanceName: String,
        val instanceId: String,
        val minecraftVersion: String,
        val javaMajor: Int,
        val jreRelease: JreReleaseInfo?,
        val rendererId: String,
        val glesVersion: String,
        val gpuRenderer: String,
        val maxHeapMb: Int,
        val xmxArg: String?,
        val availableRamBytes: Long,
        val totalRamBytes: Long,
        val heapUsedBytes: Long,
        val heapMaxBytes: Long,
        val jvmArgs: List<String>,
        val gameArgs: List<String>,
        val environment: Map<String, String>,
        val jliBlockers: List<String>,
        val timeline: LaunchEventTimeline,
        val attribution: LaunchEventTimeline.Attribution,
        /** True when MioLaunchWrapper.jar is on the classpath and `mio.Wrapper` is the main class. */
        val usesMioWrapper: Boolean = false,
        val libraryReport: String,
        val extraNotes: List<String>
    )

    fun render(input: Input): String {
        val sb = StringBuilder()
        sb.appendLine("=== Kryon Launcher diagnostics ===")
        sb.appendLine("Launch id: ${input.launchId}")
        sb.appendLine("Generated: ${java.util.Date(input.generatedAtMs)} (epochMs=${input.generatedAtMs})")
        sb.appendLine()
        sb.appendLine("## App")
        sb.appendLine("  package: ${input.packageName}")
        sb.appendLine("  version: ${input.appVersionName} (${input.appVersionCode})")
        sb.appendLine("  Android API: ${input.androidApi} | targetSdk: ${input.targetSdk}")
        sb.appendLine("  device: ${input.deviceModel}")
        sb.appendLine("  process ABI: ${input.activeAbi}")
        sb.appendLine()
        sb.appendLine("## Instance")
        sb.appendLine("  name: ${input.instanceName}")
        sb.appendLine("  id: ${input.instanceId.ifBlank { "preview" }}")
        sb.appendLine("  Minecraft: ${input.minecraftVersion.ifBlank { "unknown" }}")
        sb.appendLine("  Java: ${input.javaMajor}")
        input.jreRelease?.let {
            sb.appendLine("  JRE release: JAVA_VERSION=${it.javaVersion} OS_ARCH=${it.osArch} OS_NAME=${it.osName}")
        } ?: sb.appendLine("  JRE release: release file not readable")
        sb.appendLine("  renderer: ${input.rendererId}")
        sb.appendLine("  GLES: ${input.glesVersion.ifBlank { "unknown" }}")
        sb.appendLine("  GPU: ${input.gpuRenderer.ifBlank { "unknown" }}")
        sb.appendLine()
        sb.appendLine("## Memory")
        sb.appendLine("  -Xmx requested (effective): ${input.xmxArg ?: "not present"}")
        sb.appendLine("  heap cap used by the plan: ${input.maxHeapMb} MB")
        sb.appendLine("  process available RAM: ${mb(input.availableRamBytes)} MB of ${mb(input.totalRamBytes)} MB")
        sb.appendLine("  JVM heap in use: ${mb(input.heapUsedBytes)} MB of ${mb(input.heapMaxBytes)} MB")
        sb.appendLine()
        sb.appendLine("## Exit")
        sb.appendLine("  code: ${input.attribution.exitCode ?: "none recorded"}")
        sb.appendLine("  isSignal: ${input.attribution.isSignal}")
        sb.appendLine("  attributed origin: ${input.attribution.origin}")
        sb.appendLine("  implies LoadJavaVM() failure: ${input.attribution.impliesLoadJavaVmFailure}")
        if (input.usesMioWrapper) {
            sb.appendLine(
                "  wrapper: launch goes through mio.Wrapper, so the real main class is loaded by " +
                    "the wrapper; a failure there surfaces as a wrapper-level exit, not a JLI " +
                    "LoadJavaVM failure."
            )
        }
        sb.appendLine()
        sb.appendLine(input.timeline.render())
        if (input.jliBlockers.isNotEmpty()) {
            sb.appendLine("## JLI pre-launch adjustments")
            input.jliBlockers.forEach { sb.appendLine("  - $it") }
            sb.appendLine()
        }
        sb.appendLine("## JVM arguments (redacted)")
        // The classpath is one argument holding every jar path. Printing it would bloat the report
        // (hundreds of paths) and leak the user's directory layout, so it is replaced by a summary
        // *in place* - the index-based skip is deliberate: a length threshold would print short
        // classpaths verbatim and hide long ones, which is both inconsistent and a leak.
        val classpathFlags = setOf("-cp", "-classpath", "--class-path")
        val cpIndex = input.jvmArgs.indexOfFirst { it in classpathFlags }
        val cpValue = if (cpIndex >= 0 && cpIndex + 1 < input.jvmArgs.size) input.jvmArgs[cpIndex + 1] else null

        LaunchArgsBuilder.redactSensitiveArgs(input.jvmArgs).forEachIndexed { index, arg ->
            when {
                index == cpIndex -> sb.appendLine("  $arg")
                cpValue != null && index == cpIndex + 1 -> {
                    val count = cpValue.split(File.pathSeparator.first()).count { it.isNotBlank() }
                    sb.appendLine("  [classpath elided; $count entries, ${cpValue.length} chars]")
                }
                else -> sb.appendLine("  $arg")
            }
        }
        sb.appendLine()
        sb.appendLine("## Game arguments (redacted)")
        LaunchArgsBuilder.redactSensitiveArgs(input.gameArgs).forEach { sb.appendLine("  $it") }
        sb.appendLine()
        sb.appendLine("## Environment (selected)")
        listOf(
            "POJAV_RENDERER", "LIBGL_ES", "LIBGL_EGL", "POJAVEXEC_EGL", "MG_DIR_PATH",
            "ALSOFT_DRIVERS", "JAVA_HOME", "TMPDIR", "HOME", "KRYON_RESOLUTION_SCALE"
        ).forEach { key ->
            input.environment[key]?.let { sb.appendLine("  $key=$it") }
        }
        sb.appendLine()
        sb.appendLine("## " + input.libraryReport.trimStart())
        sb.appendLine()
        if (input.extraNotes.isNotEmpty()) {
            sb.appendLine("## Notes")
            input.extraNotes.forEach { sb.appendLine("  - $it") }
            sb.appendLine()
        }
        sb.appendLine("Account username and session token are intentionally not included.")
        sb.appendLine("Only the launch id and timestamps identify this report.")

        // Second pass: catches JWT-shaped strings and secret-named properties inside log tails etc.
        return LaunchArgsBuilder.redactCrashReport(sb.toString())
    }

    private fun mb(bytes: Long): Long = if (bytes <= 0L) 0L else bytes / (1024L * 1024L)
}
