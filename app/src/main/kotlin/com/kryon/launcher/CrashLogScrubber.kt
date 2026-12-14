package com.kryon.launcher

import com.kryon.launcher.core.runtime.LaunchArgsBuilder
import java.io.File

/**
 * KRY-S6: HotSpot's `-XX:ErrorFile` (`hs_err.log`) records the full JVM command line
 * verbatim, including `--accessToken`. Crash *reports* are redacted at write time by
 * `GameActivity.writeCrashReport`, but the raw file persisted on disk with plaintext
 * session material.
 *
 * This scrubber rewrites every `hs_err*.log` it finds through
 * [LaunchArgsBuilder.redactCrashReport] - the same redaction used for crash reports -
 * so nothing readable survives on disk. It runs at every launcher start
 * (`MainActivity.onCreate`, on a background thread), which covers both a cold app open
 * and the relaunch-on-exit path back from the game.
 *
 * Best-effort and idempotent: I/O failures are swallowed, already-redacted files are
 * left untouched, and anything missed is retried on the next start.
 */
object CrashLogScrubber {

    fun scrub(vararg dirs: File) {
        for (dir in dirs) {
            runCatching {
                dir.listFiles { f -> f.isFile && f.name.startsWith("hs_err") && f.name.endsWith(".log") }
                    ?.forEach { file ->
                        val raw = file.readText()
                        val redacted = LaunchArgsBuilder.redactCrashReport(raw)
                        if (redacted != raw) file.writeText(redacted)
                    }
            }
        }
    }

    /**
     * Scrubs the app-private directories where JVM crash logs can appear: the filesDir
     * root plus every installed instance directory (`filesDir/instances/<id>`, where the
     * launch args pin `-XX:ErrorFile=<instanceDir>/hs_err.log`).
     */
    fun scrubAppStorage(filesDir: File) {
        val dirs = buildList {
            add(filesDir)
            File(filesDir, "instances").listFiles { f -> f.isDirectory }?.let { addAll(it) }
        }
        scrub(*dirs.toTypedArray())
    }
}
