package com.kryon.launcher

import android.content.Context
import android.os.Build
import android.os.Debug
import com.kryon.launcher.core.runtime.AbiUtils
import com.kryon.launcher.core.runtime.DiagnosticsArchive
import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import com.kryon.launcher.core.runtime.LaunchDiagnosticsReport
import com.kryon.launcher.core.runtime.LaunchEventTimeline
import com.kryon.launcher.core.runtime.LibraryDiagnostics
import java.io.File

/**
 * Gathers everything the diagnostic ZIP contains.
 *
 * All the redaction and formatting rules live in core:runtime ([DiagnosticsArchive],
 * [LaunchDiagnosticsReport]) where they are unit-tested; this class only reads Android state and
 * decides which files to hand over.
 */
/** Renderer shared-object names, matching RendererPackManager.findRendererLib. */
/**
 * The game runs in its own process (`android:process=":game"`), and Android tracks exit reasons
 * per process name. Without the suffix the lookup would read the launcher's own exits and quietly
 * answer the wrong question.
 */
private const val GAME_PROCESS_SUFFIX = ":game"

private val RENDERER_LIB_NAMES = listOf(
    "libmobileglues.so", "libMG.so", "libgl4es_114.so", "libgl4es.so"
)

/** The two halves of one launch argv, named so the report call reads unambiguously. */
private data class ArgvSplit(val jvmArgs: List<String>, val gameArgs: List<String>)

class DiagnosticsCollector(
    private val context: Context,
    private val config: PendingLaunchConfig,
    private val timeline: LaunchEventTimeline,
    private val jliBlockers: List<String>,
    private val activeAbi: String,
    private val rendererId: String,
    private val glesVersion: String,
    private val gpuRenderer: String,
    private val effectiveHeapMb: Int,
    private val availableRamBytes: Long,
    private val totalRamBytes: Long
) {

    sealed interface Outcome {
        data class Success(
            val zipFile: File,
            val summary: List<String>,
            val skipped: List<String>,
            val warnings: List<String>
        ) : Outcome

        data class Failure(val message: String) : Outcome
    }

    fun collect(): Outcome {
        // Errors are caught on purpose here: an OutOfMemoryError while reading an oversized log
        // would otherwise escape the export thread and crash the launcher that is trying to
        // explain a crash. Every failure path must end in an Outcome the UI can display.
        return try {
            collectInternal()
        } catch (error: Throwable) {
            Outcome.Failure(
                "Could not build the diagnostics archive: " +
                    (error.message ?: error::class.java.simpleName)
            )
        }
    }

    private fun collectInternal(): Outcome {
        return runCatching {
            val outDir = File(context.filesDir, "diagnostics").apply { mkdirs() }
            val now = System.currentTimeMillis()
            val zipFile = File(
                outDir,
                DiagnosticsArchive.archiveFileName(context.packageName, BuildConfig.VERSION_NAME, now)
            )

            // Keep the directory from growing forever: the newest 5 archives are enough.
            outDir.listFiles { f -> f.isFile && f.name.endsWith(".zip") }
                ?.sortedByDescending { it.lastModified() }
                ?.drop(4)
                ?.forEach { it.delete() }

            val timelineSnapshot = timeline
            val attribution = timelineSnapshot.attribute(
                exitCode = timelineSnapshot.lastExitCode,
                isSignal = timelineSnapshot.lastExitWasSignal,
                jliReturnCode = DiagnosticsCollector.jliReturnCode
            )

            // `KRYON_EGL_LIBRARY` is only present when a renderer .so was actually resolved, so
            // deriving the path from it alone makes the library report say "not set" whenever the
            // renderer was found by a different route. Fall back to the renderer's own directory so
            // the report describes the renderer that is really on disk.
            val effectiveRendererLibPath = config.rendererLibPath.ifBlank {
                runCatching {
                    File(config.nativeEngineDir).listFiles()
                        ?.firstOrNull { it.isFile && it.name in RENDERER_LIB_NAMES }
                        ?.absolutePath
                }.getOrNull().orEmpty()
            }

            val libraryLog = libraryLoadLog
            val libraryReport = LibraryDiagnostics.render(
                LibraryDiagnostics.collect(
                    jreRoot = config.jreRoot,
                    libJliPath = config.libJliPath,
                    jreArchSubdirs = AbiUtils.jreArchSubdirs(activeAbi),
                    engineDir = config.nativeEngineDir,
                    extraEngineLibs = LibraryDiagnostics.OPTIONAL_ENGINE_LIBS,
                    rendererLibPath = effectiveRendererLibPath,
                    activeAbi = activeAbi,
                    loadLog = libraryLog
                ),
                activeAbi
            )

            val jreRelease = if (config.jreRoot.isNotBlank()) {
                AbiUtils.parseReleaseFile(File(config.jreRoot, "release"))
            } else null

            val memoryInfo = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }
            val runtime = Runtime.getRuntime()

            // PendingLaunchConfig carries one combined argv. Split it at the main-class token using
            // the tested helper instead of guessing from the presence of a '.', which the previous
            // implementation did and which dumped the whole JVM argv under "Game arguments".
            val split = LaunchArgsBuilder.splitCombinedArgv(config.launchArgs)
                .let { (jvm, game) -> ArgvSplit(jvm, game) }

            // Best effort: on a release build Android may withhold the tombstone, so this is
            // allowed to return null and must not be confused with "the process did not crash".
            val nativeFault = NativeCrashCapture.capture(context, context.packageName + GAME_PROCESS_SUFFIX)

            val report = LaunchDiagnosticsReport.render(
                LaunchDiagnosticsReport.Input(
                    launchId = timelineSnapshot.launchId,
                    generatedAtMs = now,
                    packageName = context.packageName,
                    appVersionName = BuildConfig.VERSION_NAME,
                    appVersionCode = BuildConfig.VERSION_CODE.toLong(),
                    androidApi = Build.VERSION.SDK_INT,
                    targetSdk = context.applicationInfo.targetSdkVersion,
                    deviceModel = "${Build.MANUFACTURER} ${Build.MODEL}",
                    activeAbi = activeAbi,
                    instanceName = config.instanceName,
                    instanceId = config.instanceId,
                    minecraftVersion = config.minecraftVersion,
                    javaMajor = config.javaMajor,
                    jreRelease = jreRelease,
                    rendererId = rendererId,
                    glesVersion = glesVersion,
                    gpuRenderer = gpuRenderer,
                    maxHeapMb = effectiveHeapMb,
                    xmxArg = config.launchArgs.firstOrNull { it.startsWith("-Xmx") },
                    availableRamBytes = availableRamBytes,
                    totalRamBytes = totalRamBytes,
                    heapUsedBytes = runtime.totalMemory() - runtime.freeMemory(),
                    heapMaxBytes = runtime.maxMemory(),
                    jvmArgs = split.jvmArgs,
                    gameArgs = split.gameArgs,
                    environment = config.environment,
                    jliBlockers = jliBlockers,
                    timeline = timelineSnapshot,
                    attribution = attribution,
                    usesMioWrapper = config.launchArgs.any { it == "mio.Wrapper" },
                    libraryReport = libraryReport,
                    nativeHeapPointerTagging = NativeHeapTagging.state(context),
                    nativeFault = nativeFault?.let { captured ->
                        LaunchDiagnosticsReport.NativeFaultSection(
                            digest = captured.digest,
                            captured = captured.tombstone != null,
                            summary = NativeCrashCapture.describe(captured)
                        )
                    },
                    extraNotes = buildList {
                        add("native PSS: ${memoryInfo.totalPss} KB")
                        add(NativeHeapTagging.describe(context))
                        // The game runs in a separate :game process. The attribute is declared on
                        // <application>, so it is inherited by that process too — stated here so a
                        // reader does not have to assume it.
                        add("pointer-tagging attribute scope: application-level, inherited by the :game process")
                        add("renderer library: ${effectiveRendererLibPath.ifBlank { "not set" }}")
                        if (timelineSnapshot.lastExitCode == null) {
                            add("No JVM exit has been reported for this launch yet.")
                        }
                    }
                )
            )

            val sources = mutableListOf<DiagnosticsArchive.Source>()
            // The full game log. This is the file that was truncated to 60 lines before.
            if (config.workingDir.isNotBlank()) {
                val gameLog = File(config.workingDir, "latest_kryon.log")
                sources += DiagnosticsArchive.Source("logs/latest_kryon.log", gameLog, redact = true)
            }
            sources += DiagnosticsArchive.Source(
                "logs/latest_kryon_filesdir.log",
                File(context.filesDir, "latest_kryon.log"),
                redact = true
            )
            crashFiles().forEachIndexed { index, f ->
                sources += DiagnosticsArchive.Source("crashes/${index}-${f.name}", f, redact = true)
            }
            hsErrFiles().forEach { f ->
                sources += DiagnosticsArchive.Source("jvm/${f.name}", f, redact = true)
            }

            val result = DiagnosticsArchive.build(
                zipFile = zipFile,
                sources = sources,
                extraEntries = mutableMapOf("REPORT.txt" to report).apply {
                    // The live console buffer is the only place the launcher's own stage messages
                    // are kept; include it so the report and the log agree.
                    if (consoleSnapshot.isNotEmpty()) {
                        put("logs/launcher_console.txt", consoleSnapshot.joinToString("\n"))
                    }
                }
            )

            val warnings = DiagnosticsArchive.secretsPresentIn(zipFile)
            if (warnings.isNotEmpty()) {
                // Refuse to produce a shareable artifact that still leaks. Expressed as an
                // expression (not a `return` out of the runCatching lambda) so the control flow
                // stays local and exception-safe.
                zipFile.delete()
                Outcome.Failure(
                    "Export aborted: the archive still contained credential-shaped data (${warnings.first()}). " +
                        "Nothing was written outside the app."
                )
            } else {
                val summary = buildList {
                    result.entries.forEach { entry ->
                        add("${entry.entryName}: ${entry.linesKept} lines${if (entry.truncated) " (tail)" else ""}")
                    }
                }
                val skipped = result.skipped.map { "${it.entryName} — ${it.reason}" }
                Outcome.Success(zipFile, summary, skipped, warnings)
            }
        }.getOrElse { error ->
            Outcome.Failure("Could not build the diagnostics archive: ${error.message ?: error::class.java.simpleName}")
        }
        // `runCatching` only catches Throwable, and an OutOfMemoryError during a large read would
        // otherwise propagate out of the export thread and take the process down - the exact
        // opposite of what a diagnostics feature is for. This is the one place where swallowing an
        // Error is correct, so it is done deliberately and reported to the user.
    }

    /** Newest first, capped so the ZIP stays a reasonable size. */
    private fun crashFiles(): List<File> {
        val dir = File(context.filesDir, "crashes")
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?.sortedByDescending { it.lastModified() }
            ?.take(5)
            .orEmpty()
    }

    /** JVM fatal-error logs land in -XX:ErrorFile (= <instanceDir>/hs_err.log) or hs_err_pid*.log. */
    private fun hsErrFiles(): List<File> {
        val dir = File(config.workingDir.ifBlank { context.filesDir.absolutePath })
        val direct = File(dir, "hs_err.log")
        val extra = dir.listFiles { f ->
            f.isFile && f.name.startsWith("hs_err") && (f.name.endsWith(".log") || f.name.endsWith(".txt"))
        }?.sortedByDescending { it.lastModified() }?.take(2).orEmpty()
        return (listOf(direct) + extra).distinctBy { it.absolutePath }.filter { it.isFile }
    }

    companion object {
        /** Filled by GameActivity as native libraries load; null when nothing was recorded. */
        @Volatile
        var libraryLoadLog: LibraryDiagnostics.LoadLog? = null

        /** Filled by GameActivity; the launcher's stage messages that never reach a file. */
        @Volatile
        var consoleSnapshot: List<String> = emptyList()

        /** The value VMLauncher.launchJVM returned, when it returned at all. */
        @Volatile
        var jliReturnCode: Int? = null
    }
}
