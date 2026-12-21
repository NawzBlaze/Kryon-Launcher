package com.kryon.launcher.ui

import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.performance.PotatoBoostCatalog

/**
 * Phase 1 mod packs (docs/ROADMAP.md): the boost catalog — and a light
 * quality-of-life set — surfaced as explicit one-tap installs with a visible
 * "what it fixes" card, instead of a silent first-launch side effect.
 *
 * Entries are (Modrinth slug, display name) pairs resolved through
 * [PotatoBoostCatalog.forLoaderAndVersion]'s version/loader gating at apply
 * time: incompatible mods are skipped with a count, never forced (installBatch
 * semantics: no compatible release = skipped, not failed).
 */
data class KryonPack(
    val id: String,
    val title: String,
    val tagline: String,
    /** Plain words for the card: what problem this pack solves. */
    val fixes: String,
    val entries: List<Pair<String, String>>
)

object KryonPacks {

    fun forInstance(minecraftVersion: String, modLoader: ModLoader): List<KryonPack> = buildList {
        val performanceEntries = PotatoBoostCatalog
            .forLoaderAndVersion(modLoader, minecraftVersion)
            .map { it.modrinthSlug to it.displayName }
        if (performanceEntries.isNotEmpty()) {
            add(
                KryonPack(
                    id = "performance",
                    title = "Kryon Performance Pack",
                    tagline = "Late chunks, start-up stutter and lost FPS — the whole boost catalog as one install",
                    fixes = "The packaged fix for \"chunks load unbelievably late\": Sodium (rendering rewrite), " +
                        "C2ME + Noisium (chunk building and worldgen), Lithium + FerriteCore (game loop and memory), " +
                        "plus light-engine and culling mods where your version supports them. Every mod is checked " +
                        "against this profile's Minecraft version — anything that doesn't fit is skipped, never forced.",
                    entries = performanceEntries
                )
            )
        }
        add(
            KryonPack(
                id = "vanilla-plus",
                title = "Kryon Vanilla+",
                tagline = "Quality-of-life only — nothing that changes how the game plays",
                fixes = "Mod Menu (see and configure mods), AppleSkin (food values), Controlling (searchable " +
                    "keybinds), Zoomify (smooth zoom). Interface and convenience only; version-incompatible " +
                    "entries are skipped with a visible count.",
                entries = listOf(
                    "modmenu" to "Mod Menu",
                    "appleskin" to "AppleSkin",
                    "controlling" to "Controlling",
                    "zoomify" to "Zoomify"
                )
            )
        )
        add(
            KryonPack(
                id = "pvp",
                title = "Kryon PVP Pack",
                tagline = "Fight-ready — FPS, visibility and combat QoL in one tap",
                fixes = "Sodium + Entity Culling keep frames high when a fight starts; " +
                    "Toggle Sprint keeps you sprinting through clicks; Low Fire and HitColor " +
                    "keep the screen readable while trading hits; Gamma Utils lights up caves " +
                    "and night fights. Keystrokes, CPS and the FPS slot come from the PVP HUD " +
                    "in the quick menu — launcher-drawn, no mods needed. Entries your Minecraft " +
                    "version doesn't support are skipped with a visible count, never forced.",
                entries = listOf(
                    "sodium" to "Sodium",
                    "entityculling" to "Entity Culling",
                    "toggle-sprint" to "Toggle Sprint",
                    "low-fire" to "Low Fire",
                    "hitcolor" to "HitColor",
                    "gamma-utils" to "Gamma Utils (Fullbright)"
                )
            )
        )
    }
}
