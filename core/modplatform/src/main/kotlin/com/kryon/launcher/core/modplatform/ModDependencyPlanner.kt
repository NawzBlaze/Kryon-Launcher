package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.ModDependency

/**
 * Decides, **before** anything is downloaded, which other mods a mod needs.
 *
 * Field feedback (2026-12): "if a mod needs another mod to run, tell me at install
 * time that more mods have to be downloaded." The install path was already
 * dependency-aware — [ModInstallCoordinator] walks the graph and installs required
 * dependencies — but it did that silently. A player who taps Install on Cobblemon
 * and then sees five extra jars (Fabric API, GeckoLib, …) in the list has no way to
 * tell whether the launcher did something clever or grabbed the wrong things.
 *
 * This turns the same graph into a list a dialog can show. It is deliberately
 * **advisory**: it reads what the chosen version declares and answers "what else
 * does this need that is not already on disk", it does not re-implement Fabric's
 * semantic version ranges. A dependency whose version predicate cannot be checked
 * here is still installed by the coordinator, at the exact version the mod declares
 * ([Offer.versionId]) when one is given.
 *
 * Pure data in, pure data out: no network, no disk, so the policy is unit-testable.
 */
object ModDependencyPlanner {

    /** One required dependency, ready to be listed in a prompt. */
    data class Offer(
        /** Modrinth project id (or slug when the API sent one). */
        val projectId: String,
        /**
         * The exact version the dependent mod was built against, when it declared one.
         * Passing this to the installer is what stops "Fabric API installed, but the
         * one version number that mod needs".
         */
        val versionId: String? = null,
        /** Human label, filled in by the caller once it has resolved the project. */
        val label: String = ""
    )

    /**
     * Ids that are never a download: the loader, the game, the JVM, and libraries the
     * loader already ships (MixinExtras lives inside Fabric Loader 0.15+).
     */
    private val NOT_INSTALLABLE: Set<String> = ModDependencyResolver.BUILT_IN + setOf(
        "forge",
        "neoforge",
        "quilt_loader",
        "quilted_fabric_loader",
        "fabric-rendering-v1", // provided by fabric-api, declaring mods sometimes miss that
        "cloth_config" // spelling variants; the real project is cloth-config
    )

    /**
     * @param dependencies the chosen version's `dependencies` array.
     * @param installedKeys normalised project ids and slugs already in the mods
     *   folder (lowercase). Anything here is not offered again.
     * @return one [Offer] per required, missing dependency — deduplicated, in the
     *   order the mod declared them (which is the mod's own priority order).
     */
    fun required(
        dependencies: List<ModDependency>,
        installedKeys: Set<String>
    ): List<Offer> {
        val normalisedInstalled = installedKeys.map { normalise(it) }.toSet()
        val seen = mutableSetOf<String>()
        return dependencies.mapNotNull { dep ->
            if (!dep.dependencyType.equals("required", ignoreCase = true)) return@mapNotNull null
            val id = dep.projectId?.trim().orEmpty()
            if (id.isEmpty()) return@mapNotNull null
            val key = normalise(id)
            if (key in NOT_INSTALLABLE) return@mapNotNull null
            // Fabric mod ids and Modrinth slugs disagree in one very common way: the
            // jar declares `cloth-config2` while the project is `cloth-config` (the 2
            // marks the 1.17+ rewrite). Treating "id, id without a trailing 2, and id
            // with one" as the same mod stops the dialog offering a library that is
            // already on disk.
            val variants = variantsOf(key)
            if (variants.any { it in normalisedInstalled }) return@mapNotNull null
            if (!seen.add(key)) return@mapNotNull null
            Offer(projectId = id, versionId = dep.versionId?.takeIf { it.isNotBlank() })
        }
    }

    /** A mod id and its common spelling variants, for "is this already installed". */
    private fun variantsOf(key: String): List<String> = listOf(
        key,
        key.removeSuffix("2"),
        if (key.endsWith("2")) key else key + "2"
    )

    /** Modrinth ids and slugs are case-insensitive and sometimes dash/underscore mixed. */
    fun normalise(value: String): String =
        value.trim().lowercase().replace('_', '-')

    /**
     * One line for the dialog, e.g. "Fabric API" or "Fabric API (exact version from
     * Cobblemon)". Labels resolved by the caller win; the id is the fallback so a
     * failed lookup never hides a dependency.
     */
    fun describe(offer: Offer): String {
        val name = offer.label.ifBlank { offer.projectId }
        return if (offer.versionId != null) "$name (version pinned by the mod)" else name
    }
}
