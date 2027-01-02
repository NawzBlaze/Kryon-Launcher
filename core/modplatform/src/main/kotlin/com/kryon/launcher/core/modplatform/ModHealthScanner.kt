package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModLoader

/**
 * Static health check for an instance's mods folder — the "why does my game
 * crash on startup" question, answered before the crash.
 *
 * Every launch puzzle reported from the field falls into a handful of shapes:
 * two versions of the same mod, OptiFine next to Sodium, Iris without Sodium,
 * a Forge jar inside a Fabric profile, or Sodium sitting disabled while the
 * user wonders why FPS is 20. All of them are visible from the file names, and
 * all of them are cheap to detect — no jar parsing, no network.
 *
 * Deliberately conservative: it only reports what is unambiguous, and any
 * automatic fix touches only the duplicate files it can rank with confidence.
 */
object ModHealthScanner {

    enum class Severity {
        /** The game will not start, or will crash in a known way. */
        BLOCKER,

        /** It will start, but behaves badly (or eats FPS for no reason). */
        WARNING,

        /** Worth knowing; harmless on its own. */
        INFO
    }

    data class Issue(
        val severity: Severity,
        val title: String,
        val detail: String,
        /** Files the user may want to disable; empty when there is no safe fix. */
        val disableFileNames: List<String> = emptyList(),
        val actionLabel: String? = null,
        /**
         * Modrinth project slugs that make this issue go away by *installing*
         * something — the other half of "there is a safe fix". The Play screen's
         * one button does both: it installs these and disables [disableFileNames].
         * Plain data (no network in here) keeps the scanner JVM-testable.
         */
        val installSlugs: List<String> = emptyList()
    )

    /** Minimal view of a mod jar; keeps this class free of Android/IO. */
    data class ModJar(val fileName: String, val enabled: Boolean)

    /**
     * Mods that are known to break Sodium (or vice versa).
     * Matched case-insensitively against the jar file name.
     */
    private val OPTIFINE = "optifine"
    private val SODIUM = "sodium"
    private val SODIUM_EXTRAS = listOf("sodiumextra", "sodium-extra", "reeses-sodium-options", "sodiumoptionsapi")
    private val IRIS = "iris"
    private val FABRIC_API = "fabric-api"
    private val INDIGO = "indigo"

    /** Tokens in a file name that mark it as belonging to a different loader. */
    private val FORGE_TOKENS = listOf("forge", "neoforge")

    /**
     * Score the whole folder.
     *
     * @param modsEnabled whether the profile launches the mods at all
     */
    fun scan(
        mods: List<ModJar>,
        loader: ModLoader,
        modsEnabled: Boolean = true
    ): List<Issue> {
        val issues = mutableListOf<Issue>()
        val active = mods.filter { it.enabled }
        fun name(jar: ModJar) = jar.fileName.lowercase()

        // 1) Two copies of the same mod. Minecraft's loader will fail with a
        //    duplicate-mod-id error or, worse, load one at random.
        val byKey = active.groupBy { projectKey(it.fileName) }
        byKey.forEach { (key, jars) ->
            if (jars.size > 1 && key.isNotBlank()) {
                val ranked = jars.sortedByDescending { versionScore(it.fileName) }
                val keep = ranked.first()
                issues += Issue(
                    severity = Severity.BLOCKER,
                    title = "Two copies of ${displayName(key)}",
                    detail = "Minecraft cannot load two versions of the same mod. " +
                        "Keep ${keep.fileName} and disable the rest.",
                    disableFileNames = ranked.drop(1).map { it.fileName },
                    actionLabel = "Disable ${ranked.size - 1} duplicate(s)"
                )
            }
        }

        val hasSodium = active.any { name(it).contains(SODIUM) && !isSodiumExtra(name(it)) }
        val hasOptifine = active.any { name(it).contains(OPTIFINE) }
        val hasIris = active.any { name(it).contains(IRIS) }

        // 2) OptiFine is a whole rendering engine of its own; it and Sodium
        //    cannot coexist, and every modern Fabric profile here expects Sodium.
        if (hasOptifine) {
            issues += Issue(
                severity = if (hasSodium) Severity.BLOCKER else Severity.WARNING,
                title = "OptiFine conflicts with Sodium",
                detail = if (hasSodium) {
                    "OptiFine and Sodium both replace the renderer; keeping both is a guaranteed crash. " +
                        "Disable OptiFine — Sodium is far faster on phones."
                } else {
                    "OptiFine is built for desktop GPUs and blocks Sodium, the biggest FPS win on Android. " +
                        "Prefer Sodium + Iris."
                },
                disableFileNames = active.filter { name(it).contains(OPTIFINE) }.map { it.fileName },
                actionLabel = "Disable OptiFine"
            )
        }

        // 2b) Fast Noise (zfastnoise) + Noisium both patch noise generation and crash Fabric.
        val hasZfastnoise = active.any { name(it).contains("zfastnoise") }
        val hasNoisium = active.any { name(it).contains("noisium") }
        if (hasZfastnoise && hasNoisium) {
            issues += Issue(
                severity = Severity.BLOCKER,
                title = "Fast Noise conflicts with Noisium",
                detail = "zfastnoise and Noisium are incompatible in Fabric and crash on startup. " +
                    "Disable zfastnoise to keep Noisium.",
                disableFileNames = active.filter { name(it).contains("zfastnoise") }.map { it.fileName },
                actionLabel = "Disable zfastnoise"
            )
        }

        // 3) Iris is a shader loader that runs *on top of* Sodium.
        if (hasIris && !hasSodium) {
            issues += Issue(
                severity = Severity.BLOCKER,
                title = "Iris needs Sodium",
                detail = "Iris is a shader loader for Sodium and cannot start without it. " +
                    "Installing Sodium is the fix; it is also the biggest FPS win on Android.",
                disableFileNames = emptyList(),
                actionLabel = "Install Sodium",
                installSlugs = listOf("sodium")
            )
        }

        // 4) A Forge/NeoForge jar inside a Fabric profile: the loader ignores it
        //    silently, so the user sees a missing feature instead of an error.
        if (loader == ModLoader.FABRIC) {
            val foreign = active.filter { jar -> FORGE_TOKENS.any { name(jar).contains(it) } }
            if (foreign.isNotEmpty()) {
                issues += Issue(
                    severity = Severity.WARNING,
                    title = "Forge mod in a Fabric profile",
                    detail = "Fabric ignores Forge/NeoForge jars, so these do nothing: " +
                        foreign.joinToString { it.fileName },
                    disableFileNames = foreign.map { it.fileName },
                    actionLabel = "Disable ${foreign.size} Forge mod(s)"
                )
            }
        }

        // 5) Fabric API is the dependency almost every Fabric mod declares.
        if (loader == ModLoader.FABRIC && active.isNotEmpty() && !active.any { isFabricApi(name(it)) }) {
            val dependents = active.count { !isFabricApi(name(it)) && !isSodiumExtra(name(it)) }
            if (dependents >= 2) {
                issues += Issue(
                    severity = Severity.WARNING,
                    title = "Fabric API is missing",
                    detail = "Most Fabric mods need Fabric API and will crash without it ($dependents mods installed).",
                    disableFileNames = emptyList(),
                    actionLabel = "Install Fabric API",
                    // Fabric API is one Modrinth project; every module id maps to it.
                    installSlugs = listOf("fabric-api")
                )
            }
        }

        // 6) The FPS case: Sodium present but switched off.
        val disabledSodium = mods.any { !it.enabled && name(it).contains(SODIUM) && !isSodiumExtra(name(it)) }
        if (modsEnabled && !hasSodium && disabledSodium) {
            issues += Issue(
                severity = Severity.WARNING,
                title = "Sodium is installed but disabled",
                detail = "Sodium is the single biggest FPS win on Android. Enable it in the mod list " +
                    "or your frame rate will stay at pre-Sodium levels.",
                disableFileNames = emptyList(),
                actionLabel = null
            )
        }

        // 7) All mods disabled at the profile level: explain the FPS gap.
        if (!modsEnabled) {
            issues += Issue(
                severity = Severity.INFO,
                title = "Mods are off for this profile",
                detail = "FPS Boost (Sodium, Lithium, FerriteCore) cannot help while mods are disabled.",
                disableFileNames = emptyList(),
                actionLabel = null
            )
        }

        return issues.sortedBy { it.severity.ordinal }
    }

    /** True when the folder has anything a player should be told about. */
    fun hasBlockingIssue(issues: List<Issue>): Boolean =
        issues.any { it.severity == Severity.BLOCKER }

    /**
     * Identity of a mod across versions: the part of the file name before the
     * first version-looking token.
     *
     * `sodium-fabric-0.6.13+mc1.21.1.jar` → `sodium`
     * `lithium-fabric-0.15.4.jar`        → `lithium`
     * `fabric-api-0.115.1+1.21.1.jar`    → `fabric-api`
     */
    fun projectKey(fileName: String): String {
        val base = fileName.substringBeforeLast('.').lowercase()
        // Everything before the first numeric token is the mod's identity; the
        // loader suffix ("-fabric", "-quilt") stays part of it on purpose, so
        // a Quilt build is never deduplicated against a Fabric build of a
        // different mod that happens to share a name stem.
        val tokens = base.split('-', '_', '.')
        val kept = tokens.takeWhile { token -> token.isNotEmpty() && token.none { it.isDigit() } }
        return kept.joinToString("-").ifBlank { base }
    }

    /**
     * Rough ordering key so the newest jar survives a de-duplication: the
     * first numeric run in the name, compared as a dotted version.
     */
    private fun versionScore(fileName: String): Long {
        val base = fileName.substringBeforeLast('.').lowercase()
        // The mod's own version starts at the first digit and ends at the
        // Minecraft-version suffix ("+mc1.21.1", "+1.21.1") — that suffix must
        // not enter the comparison, or 0.6.9+mc1.21.1 and 0.6.13+mc1.21.1 both
        // score as "0.6.<mc minor>" and the wrong jar survives.
        val fromFirstDigit = base.dropWhile { !it.isDigit() }
        val core = fromFirstDigit.substringBefore('+').substringBefore("mc")
        val numbers = core.split('.', '-', '_')
            .filter { it.isNotEmpty() && it.all(Char::isDigit) }
        if (numbers.isEmpty()) return 0
        val major = numbers.getOrNull(0)?.take(3)?.toLongOrNull() ?: 0
        val minor = numbers.getOrNull(1)?.take(3)?.toLongOrNull() ?: 0
        val patch = numbers.getOrNull(2)?.take(3)?.toLongOrNull() ?: 0
        return major * 1_000_000L + minor * 1_000L + patch
    }

    private fun displayName(key: String): String = key.split('-', ' ', '_')
        .joinToString(" ") { part -> part.replaceFirstChar { it.uppercase() } }
        .ifBlank { "this mod" }

    private fun isSodiumExtra(name: String): Boolean =
        SODIUM_EXTRAS.any { name.contains(it) }

    private fun isFabricApi(name: String): Boolean =
        name.contains(FABRIC_API) || name.contains("fabric_api")
}
