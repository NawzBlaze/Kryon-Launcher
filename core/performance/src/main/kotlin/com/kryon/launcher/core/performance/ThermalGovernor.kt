package com.kryon.launcher.core.performance

/**
 * Kryon 1.0 — thermal governor.
 *
 * Phones do not throttle politely: a device that is hot at minute 5 is
 * often at 30 FPS by minute 10, and the only knob the launcher controls
 * without a quality cost is *when* it borrows resolution and render
 * distance. This module maps `PowerManager.getCurrentThermalStatus()`
 * (values 0..5, Android 10+; pre-31 devices report 0) into a [ThermalBudget]
 * the dynamic-resolution controller can enforce.
 *
 * Hysteresis is the whole point: heating is applied *immediately* (a hot
 * reading is real), cooling is applied only after [ThermalTracker.coolerReadingsRequired]
 * consecutive cooler readings. Without that, a device oscillating between
 * MODERATE and LIGHT would resize the surface every second — the exact
 * resize-storm failure Kryon's DRS cooldown exists to prevent.
 *
 * Pure Kotlin: callers pass the raw status int, this module never touches
 * Android APIs, so the state machine is unit-tested on the JVM.
 */
enum class ThermalState {
    NOMINAL,
    LIGHT,
    MODERATE,
    HEAVY,
    SEVERE,
    EMERGENCY
}

data class ThermalBudget(
    val state: ThermalState,
    /** Absolute render-scale ceiling, or null for "no thermal cap". */
    val scaleCapPercent: Int?,
    /** Chunks to trim off the tier's render distance (never below 2). */
    val renderDistanceTrim: Int,
    /** Soft FPS target the adaptive profile aims for. 260 = engine ceiling. */
    val fpsTarget: Int,
    /** Minecraft `particles` level (0 All, 1 Decreased, 2 Minimal). */
    val particleLevel: Int,
    val description: String
)

object ThermalGovernor {

    /** Map a raw `PowerManager.THERMAL_STATUS_*` int (0..5) to a state. */
    fun stateFromStatus(status: Int): ThermalState = when (status) {
        0 -> ThermalState.NOMINAL
        1 -> ThermalState.LIGHT
        2 -> ThermalState.MODERATE
        3 -> ThermalState.HEAVY
        4 -> ThermalState.SEVERE
        else -> ThermalState.EMERGENCY // 5+ is undefined territory; treat as worst case
    }

    fun budget(state: ThermalState): ThermalBudget = when (state) {
        ThermalState.NOMINAL -> ThermalBudget(
            state, null, 0, 260, 0, "Cool — full performance, no thermal limits."
        )
        ThermalState.LIGHT -> ThermalBudget(
            state, 85, 0, 90, 1, "Warming up — render scale capped at 85%."
        )
        ThermalState.MODERATE -> ThermalBudget(
            state, 70, 1, 60, 1, "Hot — render scale capped at 70%, render distance −1."
        )
        ThermalState.HEAVY -> ThermalBudget(
            state, 55, 2, 45, 2, "Very hot — render scale capped at 55%, render distance −2."
        )
        ThermalState.SEVERE -> ThermalBudget(
            state, 45, 3, 30, 2, "Severe heat — scale capped at 45%, render distance −3."
        )
        ThermalState.EMERGENCY -> ThermalBudget(
            state, 40, 4, 30, 2, "Emergency heat — minimum safe scale, maximum trims."
        )
    }

    /** Convenience: raw status int straight to a budget (no hysteresis). */
    fun budgetForStatus(status: Int): ThermalBudget = budget(stateFromStatus(status))
}

/**
 * Stateful thermal tracker with asymmetric hysteresis.
 *
 * @param coolerReadingsRequired consecutive cooler readings before the
 * state steps back down one level (default 3, i.e. ~3 s of DRS ticks).
 */
class ThermalTracker(
    private val coolerReadingsRequired: Int = 3
) {
    private var current: ThermalState = ThermalState.NOMINAL
    private var coolerStreak: Int = 0

    val state: ThermalState get() = current

    fun observe(status: Int): ThermalBudget {
        val incoming = ThermalGovernor.stateFromStatus(status)
        current = when {
            incoming.ordinal > current.ordinal -> {
                coolerStreak = 0
                incoming // heat applies instantly
            }
            incoming.ordinal < current.ordinal -> {
                coolerStreak++
                if (coolerStreak >= coolerReadingsRequired) {
                    coolerStreak = 0
                    ThermalState.entries[current.ordinal - 1] // cool down one step only
                } else {
                    current
                }
            }
            else -> {
                coolerStreak = 0
                current
            }
        }
        return ThermalGovernor.budget(current)
    }
}
