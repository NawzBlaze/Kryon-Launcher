# Kryon 1.0 Remaster — Wave 3

Status: implemented; CI green on `0293b3e` (PR #78). Device testing pending.

## What changed

The in-game input layer re-implemented the same decisions in four places
(joystick, D-pad, touch input, quick menu): deadzone math, movement-mask
bits, tap/hold/long-press timings, and sensitivity clamping. Wave 3
consolidates them into one tested core.

- `core/runtime/InputMath.kt` — pure, unit-tested input math:
  `stickReading`, `maskChanges`, `lookDelta`, `clampSensitivity`,
  `stepSensitivity`, `hotbarSlotAt`, `tapDecision`, `shouldStartMineHold`,
  plus the canonical timing constants (`TAP_MS` 260, `HOLD_MS` 300,
  `MENU_LONG_PRESS_MS` 380). Tests in `InputMathTest` (6 cases).
- `BedrockControlsOverlay` — joystick and D-pad share `maskChanges` /
  `stickReading`; the rim sprint-lock documented but never implemented
  now works: hold past 88% forward for 380 ms and Sprint stays locked
  until the stick returns to center (key release handled on dispose too).
- `BedrockTouchInput` — tap/hold/long-press decisions and look scaling
  go through `InputMath` instead of inline literals.
- `GameKeyboard` — the comma key was missing from the alpha layer's
  top row (`:` duplicated); restored. Repeat keys (⌫, ←, →) now call
  through `rememberUpdatedState` so a repeat loop never uses a stale
  callback.
- `BedrockHudChrome` — quick-menu look-sensitivity steps use
  `InputMath.stepSensitivity` (bounded, one-decimal snapped).
- `SettingsScreen` — resolution slider range now matches the storage
  clamp (35–100%, previously floored at 50%).
- `KryonViewModel` — Discover search debounced 350 ms; an explicit
  search cancels the pending debounce.

## History note

The local waves 1–2 baseline (`e0c020f`) was rebased onto the remote
`0333dc1` history so the push fast-forwarded (`0333dc1..0293b3e`) with
no duplicate commits.

## Field verification still needed

- Rim sprint-lock feel and unlock timing on a real device.
- Keyboard comma key and repeat-key behaviour.
- Search responsiveness with a slow connection.
