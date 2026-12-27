package com.kryon.launcher.core.model

/**
 * How a HUD control's catalogue label becomes the word printed on the button.
 *
 * The key catalogue describes a control completely — `"Attack / Mine"`,
 * `"Sneak (hold)"` — because that is what Settings has to show. A 56 dp button has room
 * for one word, so the button takes the first clause. This used to be a private
 * expression inside the 1,450-line Compose overlay, where the only way to find out how
 * `"Sprint (lock)"` would print was to install the APK and look at it.
 */
object HudLabel {

    /**
     * First clause of a catalogue label: text before `/` or `(`, trimmed.
     * A label that is *only* a clause (`"(hold)"`) is returned unchanged rather than
     * becoming an empty button, because an unlabelled control is worse than a long one.
     */
    fun short(label: String): String {
        val trimmed = label.trim()
        if (trimmed.isEmpty()) return trimmed
        val cut = trimmed.substringBefore('/').substringBefore('(').trim()
        return cut.ifBlank { trimmed }
    }
}
