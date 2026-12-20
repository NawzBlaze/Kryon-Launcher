# Kryon Launcher v0.7.13

**The game launches again — and the join address is one tap away.**

## 🚀 GAME FIX — "Game Run ni hora direct crash" (100% reproducible since v0.7.11)

Two stacked bugs in the CDS + Java-agent reconcile made **every launch die before the first frame**:

1. **Wrong position** — the opt-in flag `-XX:+AllowArchivingWithJavaAgent` was appended at the END of the launch arguments, which is *after the main class* (`mio.Wrapper`). JLI stops parsing JVM options at the first non-option token, so the flag became a Minecraft program argument — **the JVM never saw it**. With the flag missing, every `-XX:ArchiveClassesAtExit` (first-run archive build) aborted at init, the archive was never written, and the next launch was another doomed dump run.
2. **Locked diagnostic** — the flag only works after `-XX:+UnlockDiagnosticVMOptions` (it is a locked diagnostic option in release JVMs; OpenJDK's own error: *"The unlock option must precede"*).

**Fix:** both flags now travel together, inserted **before the main class** (after the last JVM option, honouring `-cp`/`--add-exports`/`--add-opens` value pairs). Java <20 behaviour (drop CDS when an agent is present) unchanged. Regression test now asserts the full realistic argument order.

## 📋 Server dialog, plain-language

- **Join address is selectable text AND tap-to-copy** — tap it once: *"✓ Copied — friends paste it in Minecraft: Multiplayer → Direct Connection"*. Long-press to select a part.
- **"World backup & restore link"** replaces the confusing bare "World backups:" line, with: *"Saved automatically — friends don't need it to join."*
- **Share** now says *"(Join on the same WiFi network)"* so friends know the one rule.
- Backup-sync log line reworded: *"Backup sync ready on host:port — the restore link is included when you tap Share."*

## 📦 Downloads

Grab **`app-release.apk`** below (verify: `v0.7.13-arm64-v8a.apk.sha256`).

## ⬆ In-place update

Settings → About → "Update to 0.7.13" when offered — settings and instances are kept.

## Coming next

Server features you asked for — **Crossplay (Geyser), ViaVersion/ViaBackwards version bridging, and plugins** — need the server engine moved from vanilla to Paper; that work is up next. Ely.by field validation stays queued for your device test.
