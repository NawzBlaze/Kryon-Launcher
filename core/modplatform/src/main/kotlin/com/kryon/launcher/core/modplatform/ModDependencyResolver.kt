package com.kryon.launcher.core.modplatform

/**
 * Finds the hard dependencies a mods folder does not satisfy.
 *
 * This is the check that turns a wall of red Fabric loader output into one
 * card: "MoreCulling needs cloth-config". Field crash (1.20.1, 2026-12-25):
 * MoreCulling was installed by FPS Boost, cloth-config was not, and the game
 * exited with code 1 before the window ever opened.
 *
 * Only *missing* is reported — version predicates are deliberately not
 * evaluated. Judging "1.20.1-0.24.6 needs cloth-config >= 11.0.99" correctly
 * means implementing Fabric's semantic version ranges, and a false "outdated"
 * warning would be worse than the crash it predicts. The installer resolves
 * the newest compatible build anyway.
 */
object ModDependencyResolver {

    /**
     * Modules the loader or the platform supplies; never installable from
     * Modrinth and never a real gap.
     */
    val BUILT_IN: Set<String> = setOf(
        "minecraft",
        "java",
        "java.base",
        // The loader registers itself under several ids across versions.
        "fabricloader",
        "fabric-loader",
        "fabric_loader",
        "quilt_loader",
        "quilt-loader",
        "quilted_fabric_loader",
        // MixinExtras ships INSIDE Fabric Loader 0.15+. Mods declare it as a
        // dependency, no jar ever provides it, and Modrinth has no project to
        // install — a field report (1.21.1, 2026-12) had this reported as
        // "missing" and the auto-install then failed for the whole batch.
        "mixinextras",
        "mixinextras-fabric",
        "mixin_extras"
    )

    /**
     * `fabric.mod.json` modId → Modrinth project slug, for the cases where they
     * differ. Everything else is assumed to be the same string, which is true
     * for the overwhelming majority of the ecosystem.
     */
    private val SLUG_OVERRIDES = mapOf(
        "cloth-config2" to "cloth-config",
        "clothconfig" to "cloth-config",
        "sodiumextra" to "sodium-extra",
        "ferritecore" to "ferrite-core",
        "entityculling" to "entityculling",
        "moreculling" to "moreculling",
        "modmenu" to "modmenu",
        "yacl" to "yacl",
        "indium" to "indium"
    )

    /**
     * @return distinct, sorted mod ids that are required by something in
     *   [installed] but neither installed nor provided by another jar.
     */
    fun missing(installed: List<FabricModMetadata>): List<String> {
        if (installed.isEmpty()) return emptyList()
        val satisfied = buildSet {
            installed.forEach { add(it.id.lowercase()) }
            installed.forEach { mod -> mod.provides.forEach { add(it.lowercase()) } }
            addAll(BUILT_IN)
        }
        return installed
            .flatMap { mod -> mod.depends.keys }
            .map { it.lowercase().trim() }
            .filter { it.isNotEmpty() && it !in satisfied }
            .distinct()
            .sorted()
    }

    /**
     * Modrinth slug to install for a missing modId. Every Fabric API module
     * (`fabric-rendering-v1`, `fabric-api-base`, …) is shipped by the single
     * `fabric-api` project, so they all resolve to it.
     */
    fun modrinthSlug(modId: String): String {
        val id = modId.lowercase().trim()
        SLUG_OVERRIDES[id]?.let { return it }
        if (id == "fabric-api" || id.startsWith("fabric-")) return "fabric-api"
        return id
    }

    /** Human-readable install plan: unique slugs for a set of missing ids. */
    fun installSlugs(missingIds: List<String>): List<String> =
        missingIds
            .map { it.lowercase().trim() }
            .filter { it.isNotEmpty() && it !in BUILT_IN }
            .map { modrinthSlug(it) }
            .distinct()
            .filter { it.isNotBlank() }
}
