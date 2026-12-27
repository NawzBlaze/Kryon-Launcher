package com.kryon.launcher.core.model

import kotlinx.serialization.Serializable

/**
 * A button on the HUD that presses one keyboard key — used for mod keybinds.
 *
 * Why this exists (field report, 2026-12): "mods need their own keys — Cobblemon
 * opens with M, Simple Voice Chat with V — but there is no such key on the HUD, so
 * the mod can't be used at all." A touch launcher has to synthesise the keys the
 * desktop game expects, or a mod that is installed and working is unreachable.
 *
 * Two rules keep it from becoming the keyboard-that-nobody-wants:
 *
 * 1. **Only keys some installed mod actually uses are added** ([ModKeyCatalog]), and
 *    they are removed again when that mod is deleted ([ControlLayoutConfig.syncedModKeys]).
 *    Manually added keys ([source] = [SOURCE_MANUAL]) are never touched by a sync.
 * 2. **Every key is a normal HUD slot.** Its position, size, opacity and visibility
 *    live in [ControlLayoutConfig.buttonSlots] under [id], so drag/size/opacity/reset
 *    in Customize HUD work on mod keys with no special cases.
 *
 * @param id stable identity: `mod:<slug>:<key>` for mod-supplied keys, `key:<code>`
 *   for manual ones.
 * @param glfwKey GLFW key code sent to the game (65..90 = A..Z, 48..57 = 0..9, …).
 * @param label what the button prints: "R", "M", "Voice".
 * @param source `manual`, or the mod slug that asked for the key.
 */
@Serializable
data class ExtraKeyBinding(
    val id: String,
    val glfwKey: Int,
    val label: String,
    val source: String = SOURCE_MANUAL
) {
    val isManual: Boolean get() = source == SOURCE_MANUAL

    companion object {
        const val SOURCE_MANUAL = "manual"
        const val MOD_SOURCE_PREFIX = "mod:"

        fun manual(glfwKey: Int, label: String = KeyNames.of(glfwKey)): ExtraKeyBinding =
            ExtraKeyBinding(id = "key:$glfwKey", glfwKey = glfwKey, label = label, source = SOURCE_MANUAL)
    }
}

/**
 * GLFW key code → the name a player recognises.
 *
 * Hand-written because core/model has no LWJGL dependency (it is compiled and unit
 * tested on the JVM without the game), and because the names people look for are the
 * short ones: "M", "F5", "⇧ Shift", not `GLFW_KEY_M`.
 */
object KeyNames {

    /** Row of the on-screen keyboard picker: printable code, label. */
    data class KeyCap(val glfwKey: Int, val label: String)

    private val SPECIAL = mapOf(
        32 to "Space", 39 to "'", 44 to ",", 45 to "-", 46 to ".", 47 to "/", 59 to ";", 61 to "=",
        91 to "[", 92 to "\\", 93 to "]", 96 to "`",
        256 to "Esc", 257 to "Enter", 258 to "Tab", 259 to "Backspace", 260 to "Insert",
        261 to "Delete", 262 to "→", 263 to "←", 264 to "↓", 265 to "↑",
        266 to "PgUp", 267 to "PgDn", 268 to "Home", 269 to "End",
        280 to "Caps", 290 to "F1", 291 to "F2", 292 to "F3", 293 to "F4", 294 to "F5",
        295 to "F6", 296 to "F7", 297 to "F8", 298 to "F9", 299 to "F10", 300 to "F11",
        301 to "F12",
        340 to "⇧ Shift", 341 to "Ctrl", 342 to "Alt", 343 to "Super",
        344 to "⇧ Shift", 345 to "Ctrl", 346 to "Alt", 347 to "Super"
    )

    fun of(glfwKey: Int): String = when (val special = SPECIAL[glfwKey]) {
        null -> when (glfwKey) {
            in 65..90 -> ('A' + (glfwKey - 65)).toString()
            in 48..57 -> ('0' + (glfwKey - 48)).toString()
            in 320..329 -> "Num ${glfwKey - 320}"
            else -> "Key $glfwKey"
        }
        else -> special
    }

    /**
     * The full PC keyboard, in the order a picker should show it: digits, letters,
     * function keys, arrows, then modifiers. This is what "add any key you want"
     * means — not a short list of curated extras.
     */
    val PICKER_ROWS: List<List<KeyCap>> = buildList {
        add((48..57).map { KeyCap(it, of(it)) })
        add((65..90).map { KeyCap(it, of(it)) })
        add((290..301).map { KeyCap(it, of(it)) })
        add(listOf(265, 264, 263, 262, 266, 267).map { KeyCap(it, of(it)) })
        add(listOf(32, 258, 257, 256, 261, 340).map { KeyCap(it, of(it)) })
        add(listOf(341, 342, 259, 280).map { KeyCap(it, of(it)) })
    }
}

/**
 * Which HUD keys an installed mod needs.
 *
 * A curated table, not a guess: every entry below is a documented default keybind of
 * that mod (Cobblemon 1.8.4 declares R/M/O/↑/↓/Left Alt; Simple Voice Chat uses V;
 * Mod Menu uses M; JourneyMap uses J; the common zoom mods use C). Curated on purpose —
 * scanning jars for keybind registrations would need the game's own class files, and
 * a wrong guess puts a button on the HUD that does nothing.
 */
object ModKeyCatalog {

    /**
     * @param modTokens lowercase substrings matched against installed jar file names
     *   (the launcher has file names without opening every jar).
     */
    data class Entry(
        val modTokens: List<String>,
        val slug: String,
        val keys: List<Key>,
        val purpose: String
    ) {
        data class Key(val glfwKey: Int, val label: String, val action: String)
    }

    val ENTRIES: List<Entry> = listOf(
        Entry(
            modTokens = listOf("cobblemon"),
            slug = "cobblemon",
            keys = listOf(
                Entry.Key(82, "R", "Send out / recall, start a battle"),
                Entry.Key(77, "M", "Party summary"),
                Entry.Key(79, "O", "Hide or show the party overlay"),
                Entry.Key(265, "▲", "Previous party slot"),
                Entry.Key(264, "▼", "Next party slot"),
                Entry.Key(342, "Alt", "Freelook while riding")
            ),
            purpose = "Cobblemon"
        ),
        Entry(
            modTokens = listOf("voicechat", "voice-chat", "simplevoicechat"),
            slug = "simple-voice-chat",
            keys = listOf(Entry.Key(86, "Voice", "Voice chat menu")),
            purpose = "Simple Voice Chat"
        ),
        Entry(
            modTokens = listOf("modmenu", "mod-menu"),
            slug = "mod-menu",
            keys = listOf(Entry.Key(77, "M", "Open the mod list")),
            purpose = "Mod Menu"
        ),
        Entry(
            modTokens = listOf("journeymap"),
            slug = "journeymap",
            keys = listOf(Entry.Key(74, "J", "Open the world map")),
            purpose = "JourneyMap"
        ),
        Entry(
            modTokens = listOf("zoomify", "okzoomer", "ok-zoomer", "justzoom"),
            slug = "zoom",
            keys = listOf(Entry.Key(67, "C", "Hold to zoom")),
            purpose = "Zoom"
        )
    )

    /**
     * Keys the HUD already provides, so adding them again would show two buttons that
     * do the same thing: the voice slot (default V), offhand (F), sprint (Ctrl), jump
     * (Space), sneak (Shift), WASD movement, and the inventory key.
     */
    val ALREADY_IN_HUD: Set<Int> = setOf(86, 70, 341, 344, 32, 340, 87, 65, 83, 68, 69, 81, 256)

    /**
     * The mod keys this instance needs.
     *
     * @param modFileNames installed jar file names.
     * @param extraKeysAlreadyInHud keys covered by the built-in HUD buttons; defaults
     *   to [ALREADY_IN_HUD].
     * @return one binding per (mod, key), de-duplicated by key code: if two installed
     *   mods both bind M, the HUD gets one M.
     */
    fun forInstalled(
        modFileNames: List<String>,
        extraKeysAlreadyInHud: Set<Int> = ALREADY_IN_HUD
    ): List<ExtraKeyBinding> {
        if (modFileNames.isEmpty()) return emptyList()
        val lowerNames = modFileNames.map { it.lowercase() }
        val seenKeys = mutableSetOf<Int>()
        val result = mutableListOf<ExtraKeyBinding>()
        for (entry in ENTRIES) {
            if (lowerNames.none { name -> entry.modTokens.any { it in name } }) continue
            for (key in entry.keys) {
                if (key.glfwKey in extraKeysAlreadyInHud) continue
                if (!seenKeys.add(key.glfwKey)) continue
                result += ExtraKeyBinding(
                    id = "${ExtraKeyBinding.MOD_SOURCE_PREFIX}${entry.slug}:${key.glfwKey}",
                    glfwKey = key.glfwKey,
                    label = key.label,
                    source = entry.slug
                )
            }
        }
        return result
    }

    /** Human line for a guide or a dialog: "Cobblemon — R: send out / recall, M: summary …". */
    fun describeInstalled(modFileNames: List<String>): List<String> {
        val lowerNames = modFileNames.map { it.lowercase() }
        return ENTRIES.filter { entry -> lowerNames.any { name -> entry.modTokens.any { it in name } } }
            .map { entry ->
                entry.purpose + " — " + entry.keys.joinToString(", ") { "${it.label}: ${it.action}" }
            }
    }
}

// ------------------------------------------------------------ layout helpers ----

/**
 * Adds [binding], or replaces the existing one with the same id.
 *
 * Idempotent on purpose: the mod-key sync runs on every launch, and a layout that
 * grew a duplicate button per launch would be unusable after a week.
 */
fun ControlLayoutConfig.withExtraKey(binding: ExtraKeyBinding): ControlLayoutConfig {
    val existing = extraKeys.indexOfFirst { it.id == binding.id }
    val keys = if (existing >= 0) {
        extraKeys.toMutableList().also { it[existing] = binding }
    } else {
        extraKeys + binding
    }
    return copy(extraKeys = keys)
}

/** Removes a key and its position/size override, so a re-added key starts clean. */
fun ControlLayoutConfig.withoutExtraKey(id: String): ControlLayoutConfig =
    copy(extraKeys = extraKeys.filterNot { it.id == id }, buttonSlots = buttonSlots - id)

/**
 * Reconciles the mod-supplied keys with what is installed right now.
 *
 * - a key a newly installed mod needs is added;
 * - a key whose mod is gone is removed (that is "delete the mod, the key goes too");
 * - manual keys, their positions and every other slot are untouched;
 * - a mod key the player dragged keeps its position because the id is stable.
 */
fun ControlLayoutConfig.syncedModKeys(required: List<ExtraKeyBinding>): ControlLayoutConfig {
    val manual = extraKeys.filter { it.isManual }
    // Manual first: if a player added M by hand and a mod also wants M, the manual
    // button wins the dedupe and the mod's duplicate is dropped.
    val merged = (manual + required).distinctBy { it.id }
    val mergedIds = merged.map { it.id }.toSet()
    val droppedIds = extraKeys.map { it.id }.filterNot { it in mergedIds }.toSet()
    return copy(
        extraKeys = merged,
        // A key that vanished with its mod takes its position override with it, so a
        // later reinstall re-adds the key at the default spot instead of wherever the
        // old button happened to sit.
        buttonSlots = buttonSlots.filterKeys { it !in droppedIds }
    )
}
