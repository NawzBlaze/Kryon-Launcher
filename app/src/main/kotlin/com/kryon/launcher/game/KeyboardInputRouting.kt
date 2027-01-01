package com.kryon.launcher.game

/**
 * Whether hardware keys should go to the Compose text field before the game.
 *
 * The built-in menu key pad has no BasicTextField, so panel visibility alone is not
 * enough to route keys to Compose. The in-world chat bar has that field too, but it
 * must still be focused before hardware keys are routed to it.
 */
internal fun shouldRouteHardwareKeysToCompose(
    isGrabbed: Boolean,
    useSystemIme: Boolean,
    textFieldFocused: Boolean
): Boolean = (isGrabbed || useSystemIme) && textFieldFocused
