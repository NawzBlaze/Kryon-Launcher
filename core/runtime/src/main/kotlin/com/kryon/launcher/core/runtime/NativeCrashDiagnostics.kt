package com.kryon.launcher.core.runtime

import java.io.File

/**
 * Non-secret native-library facts used by crash reports.
 *
 * A native crash can kill the game process before Kotlin gets a chance to write a
 * report. The launcher therefore records native paths and hand-off state in its
 * token-free launch checkpoint and can inspect the libraries again in the launcher
 * process. This class intentionally reports facts, not a diagnosis: a hash identifies
 * the bytes that were loaded, while the native frames identify the faulting code.
 */
object NativeCrashDiagnostics {

    const val SDL_LIBRARY_ARG = "-Dorg.lwjgl.sdl.libname="

    /** Launcher-owned engine libraries that are safe to resolve from the engine directory. */
    private val ENGINE_LIBRARY_NAMES = listOf(
        "libpojavexec.so",
        "libpojavexec_awt.so",
        "libbytehook.so",
        "libdriver_helper.so",
        "libexithook.so",
        "libc++_shared.so"
    )

    /** Whether a report is likely to involve Minecraft's SDL3 window path. */
    fun shouldIncludeSdl(minecraftVersion: String, javaMajor: Int = 0, reportText: String = ""): Boolean {
        val lower = reportText.lowercase()
        return javaMajor >= 25 ||
            Regex("^26(?:[.\\-]|$)").containsMatchIn(minecraftVersion.trim()) ||
            "libsdl3" in lower ||
            "sdl_main" in lower ||
            "unable to initialize sdl" in lower
    }

    /** Resolve the same SDL path that [LaunchArgsBuilder] passes to LWJGL. */
    fun resolveSdlLibraryPath(launchArgs: List<String>, nativeEngineDir: String): String? =
        launchArgs.firstOrNull { it.startsWith(SDL_LIBRARY_ARG) }
            ?.substringAfter(SDL_LIBRARY_ARG)
            ?.trim()
            ?.takeIf { it.isNotEmpty() }
            ?: nativeEngineDir.trim().takeIf { it.isNotEmpty() }
                ?.let { File(it, "libSDL3.so").absolutePath }

    /**
     * Return a report section for the SDL3 library, or an empty string when no path is
     * known. All inspection is best-effort; a missing or unreadable library must not
     * prevent the original crash report from being written.
     */
    fun sdlLibraryReport(
        libraryPath: String? = null,
        launchArgs: List<String> = emptyList(),
        nativeEngineDir: String = "",
        rendererId: String = "",
        mainReadyStatus: String = "",
        pageSize: Int? = null
    ): String {
        val path = libraryPath?.trim()?.takeIf { it.isNotEmpty() }
            ?: resolveSdlLibraryPath(launchArgs, nativeEngineDir)
            ?: return ""
        return libraryReport(
            heading = "=== SDL3 native library ===",
            path = path,
            rendererId = rendererId,
            pageSize = pageSize,
            statusLine = mainReadyStatus.trim().takeIf { it.isNotEmpty() }
                ?.let { "SDL_SetMainReady: $it" }
        )
    }

    /**
     * Return provenance for a launcher-owned engine library named by the report.
     * Only known engine names are resolved, and only below [nativeEngineDir]; a report
     * can never make this code read an arbitrary library path from the crash text.
     */
    fun nativeEngineLibraryReport(
        reportText: String,
        nativeEngineDir: String = "",
        rendererId: String = "",
        pageSize: Int? = null
    ): String {
        val problemWindow = reportText.substringAfter("Problematic frame:", "").take(500)
        val libraryName = ENGINE_LIBRARY_NAMES.firstOrNull { problemWindow.contains(it) }
            ?: ENGINE_LIBRARY_NAMES.firstOrNull { reportText.contains(it) }
            ?: return ""
        val directory = nativeEngineDir.trim().takeIf { it.isNotEmpty() } ?: return ""
        return libraryReport(
            heading = "=== Native engine library ===",
            path = File(directory, libraryName).absolutePath,
            libraryName = libraryName,
            rendererId = rendererId,
            pageSize = pageSize
        )
    }

    /** Shared best-effort ELF identity, hash and page-alignment reporting. */
    private fun libraryReport(
        heading: String,
        path: String,
        libraryName: String? = null,
        rendererId: String = "",
        pageSize: Int? = null,
        statusLine: String? = null
    ): String = runCatching {
        val file = File(path)
        val report = buildString {
            appendLine(heading)
            libraryName?.let { appendLine("Library: $it") }
            appendLine("Resolved library: $path")
            if (!file.isFile) {
                appendLine("File: missing or not readable")
                if (rendererId.isNotBlank()) appendLine("Renderer: $rendererId")
                statusLine?.let { appendLine(it) }
                return@buildString
            }

            appendLine("File size: ${file.length()} bytes")
            runCatching {
                appendLine("SHA-256: ${ArchiveSecurity.sha256Hex(file)}")
            }.onFailure {
                appendLine("SHA-256: unavailable")
            }
            val alignment = NativePageAlignment.inspect(file)
            appendLine(
                "ELF: class=${alignment.elfClass}, ABI=${alignment.abi ?: "unknown"}"
            )
            if (alignment.minLoadAlign != null) {
                if (pageSize != null) {
                    appendLine(alignment.describe(pageSize))
                } else {
                    appendLine(
                        "Load alignment: ${alignment.minLoadAlign}..${alignment.maxLoadAlign} bytes"
                    )
                }
            }
            if (rendererId.isNotBlank()) appendLine("Renderer: $rendererId")
            statusLine?.let { appendLine(it) }
        }
        report.trimEnd()
    }.getOrDefault("")
}
