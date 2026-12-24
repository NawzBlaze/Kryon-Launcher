package com.kryon.launcher.core.modplatform

import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModVersion

/**
 * Kryon 1.0 wave 2 — client-side compatibility filtering for Modrinth
 * version lists.
 *
 * The API is already queried with `game_versions` and `loaders` facets,
 * but a CDN/proxy response (or a future API change) should never install
 * a build for the wrong game version or loader into a profile — the
 * failure only surfaces in-game, after the mod is already enabled. This
 * selector re-checks every candidate locally before the install path
 * trusts it, and picks the newest compatible build (the API returns
 * versions newest-first, which the selector preserves).
 *
 * Pure functions over the model; unit-tested on the JVM.
 */
object ModVersionSelector {

    /** True when [version] declares support for [gameVersion] and [loader]. */
    fun isCompatible(
        version: ModVersion,
        gameVersion: String?,
        loader: ModLoader?
    ): Boolean {
        if (!gameVersion.isNullOrBlank() &&
            version.gameVersions.none { it.equals(gameVersion, ignoreCase = true) }
        ) {
            return false
        }
        if (loader != null && loader != ModLoader.VANILLA &&
            version.loaders.none { it.equals(loader.modrinthSlug, ignoreCase = true) }
        ) {
            return false
        }
        return true
    }

    /** Compatible versions only, preserving the API's newest-first order. */
    fun filterCompatible(
        versions: List<ModVersion>,
        gameVersion: String?,
        loader: ModLoader?
    ): List<ModVersion> = versions.filter { isCompatible(it, gameVersion, loader) }

    /** The newest compatible version, or null when none matches. */
    fun pickBest(
        versions: List<ModVersion>,
        gameVersion: String?,
        loader: ModLoader?
    ): ModVersion? = filterCompatible(versions, gameVersion, loader).firstOrNull()

    /**
     * Fallback for broadly-compatible kinds (shaders, resource packs) when
     * no release lists [gameVersion] exactly: only versions whose declared
     * game versions are all at or below the target are safe — a pack built
     * for a NEWER Minecraft carries a higher `pack_format` and the game
     * rejects it outright ("installed but doesn't work in game"). Prefer an
     * exact match, then the version whose newest supported game version is
     * closest below the target. Returns an empty list when nothing is safe,
     * so the caller reports "no release" instead of installing a broken one.
     */
    fun pickFallback(
        versions: List<ModVersion>,
        gameVersion: String
    ): List<ModVersion> {
        val target = MinecraftVersion.parseOrNull(gameVersion) ?: return emptyList()
        val safe = versions.filter { version ->
            val parsed = version.gameVersions.mapNotNull { MinecraftVersion.parseOrNull(it) }
            parsed.isNotEmpty() && parsed.all { it <= target }
        }
        if (safe.isEmpty()) return emptyList()
        // Exact matches first (newest-first order preserved), then the
        // closest-supported-below group, still newest-first.
        val exact = safe.filter { v -> v.gameVersions.any { it.equals(gameVersion, ignoreCase = true) } }
        val below = safe.filterNot { it in exact }
            .sortedByDescending { v ->
                v.gameVersions.mapNotNull { MinecraftVersion.parseOrNull(it) }.maxOrNull()
            }
        return exact + below
    }
}
