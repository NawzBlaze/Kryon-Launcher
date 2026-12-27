# Kryon Launcher v1.1.1 — dependencies install themselves

A field-report release: v1.1.0 shipped the HUD editor and licences, and this one
closes the three ways the Play screen could still contradict itself.

## Missing mod dependencies now actually install

A profile with Sodium and Lithium but no **Fabric API** used to end every launch
with a banner that said the download "could not be installed" and no button to fix
it. Three separate flaws were behind that:

- **One attempt, no retry.** The dependency sweep inside the Play flow got exactly
  one chance. A timeout, a 429, or a Wi-Fi→cellular handoff during the download
  turned into a permanent warning until the user pressed Play again. It now tries
  three times (immediately, ~1 s, ~2.4 s) and gives up only on an answer that
  cannot change — "no build for this Minecraft version", a declared conflict, or
  "already installed".
- **The reason was thrown away.** The installer reported *why* a project failed and
  the launcher discarded it, so the message could only ever say "could not be
  installed". The reason is now carried into the card and into logcat
  (`KryonLauncher`, filter by project slug).
- **No action.** The warning card's Fix button only appears when there is a jar to
  disable, so a missing dependency — the one issue with a real fix — rendered a
  message with no button. Cards can now name projects to **install**, and one tap
  downloads them.

Fabric API and Sodium are wired into that path: the "Fabric API is missing" and
"Iris needs Sodium" cards install what they are asking for.

## The Play screen stops contradicting itself

- **"Ready to Play!" no longer appears next to a "missing dependency" warning.** The
  checklist dialog now lists unresolved mod issues and says what they can do,
  instead of claiming everything is fine one row above a red card.
- **The render scale in the profile card is the scale the game runs at.** The card
  printed the profile slider (50 %) while the session ran at 60 %, because
  Minecraft clamps even an explicit GUI scale to the window it is given — and the
  launcher raises the surface so the interface keeps panel density. The plan now
  reports that number, so the "Interface size needs a 60 % render scale" pop-up is
  gone: the launcher no longer argues with its own UI about a value the player never
  chose.
- Stale warnings clear themselves: after a successful download the file-name based
  "Fabric API is missing" card is rescanned away instead of waiting for a restart.

## Smaller things

- `fixModIssues()` handles both halves of a repair (install projects, disable jars)
  under the same operation lock, and reports what it actually did.
- One version source: `1.1.1` / `126`, read from `KryonVersion.kt` by both Gradle and
  the release workflow.

## What is verified

- `ModHealthScannerTest` (11 tests) green on the JVM, including new assertions that
  the Fabric API and Iris cards carry an install action.
- The Play-screen changes are Compose/Android code: CI compiles them
  (`assembleDebug` + `assembleRelease`) and the APK below is built from the same
  commit by the release workflow.

## Known limits

- Retry logic lives in the ViewModel, so it is not unit-tested here — only the
  compile gate and a real device exercise it. If a dependency still fails to
  install on your phone, the card now prints Modrinth's reason; send that line.
- DRS can still step the surface below the interface-safe scale in heavy scenes,
  which shrinks the inventory until it recovers. That is a separate change (it
  trades FPS for a steady GUI) and it is not in this release.
