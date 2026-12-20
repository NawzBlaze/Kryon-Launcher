# Kryon Local Server Hosting — Architecture

Status: living document. S1 shipped (PR #38); this doc covers the S2
(play-while-host budget + world backup sync) and S3 (remote start) design
decisions. Read before touching `LocalServerManager`, the server UI, or the
sync protocol.

Design goals, in priority order (from the spec):
1. **Zero data corruption** — a world has exactly one writer, ever.
2. **Smooth on2 GB entry phones** — the server must yield CPU/RAM to the
   client so play-while-hosting works.
3. **Nothing lost** — every session's world ends up verified on the owner's
   device *and* on every friend's device that opted into sync.
4. **Minimal quality compromise** on the client side.

---

##1. Process model (v2, shipped)

The game client runs in-process (Pojav/Zalith bridge) inside `:game`. The
server is a **third process, `:server`**, hosted by `ServerHostService` (a
specialUse FGS): Android 10+ (W^X policy on API 33 / targetSdk 35) refuses
to `exec()` binaries inside app-private storage — the old
`ProcessBuilder(jre/bin/java)` died with `error=13` (EACCES) — so the server
JVM is launched **in-process** through JLI
(`VMLauncher.launchJVM(["java"] + jvmArgs + ["-jar", "server.jar", "nogui"])`)
on a worker thread inside `:server`, after the game's proven prepare/dlopen
sequence (LoggerBridge → engine loader → `setLdLibraryPath` → launcher ABI
repair → ordered `libjvm`/JRE dlopen → `chdir(serverDir)`).

Lifecycle crosses back to the launcher over two files in the device-private
server dir:
- `server.log` — LoggerBridge stdout/stderr; the launcher tails it for UI
  lines and the `save-all flush` latch.
- `.kryon_status` — `starting` → `exited:<code>` / `failed:<msg>`; a vanished
  `:server` process still stuck on `starting` is treated as a crash
  (native abort / low-memory kill).

Control plane = **loopback RCON** (127.0.0.1:25575, per-session random
password in `server/.kryon_rcon`): `stop` for graceful shutdown,
`save-all flush` before snapshots. The owner's custom server name
(`InstanceSettings.serverMotd`) is written into `server.properties` as the
MOTD at start.

Consequences that fall out of this model:
- The client keeps its own heap/GC; the server never shares the client's
  heap, so RAM budgeting is per-process (see §2).
- The `:server` FGS keeps the session alive across launcher-UI navigation;
  the game keeps running in `:game` — play while hosting is the point.

##2. Play-while-host budget (S2)

Two independent pressures: **RAM** (both JVMs + OS must fit) and **CPU**
(both JVMs' thread pools compete for the same cores).

###2.1 RAM
- Server heap is chosen at start from device RAM and MC version
  (`serverHeapMb`): ≤2.6 GB → 256/384 MB (pre/post-1.18), ≤4.5 GB → 384/512,
  else 512/768.
- If the **client game is already running** when the server starts
  (`GameActivity.gameAlive`), the heap steps down one bracket
  (`coRunHeapMb`: 768→512, 512→384, 384→256, else unchanged) so the two
  heaps + OS stay inside the55 % budget. Live re-plan *after* both are up is
  deliberately rejected: shrinking a running JVM is impossible without
  restarting it, and restarting kicks every player.
- The client-side budget while hosting is enforced at **launch time**: if the
  server is RUNNING, the launch plan's tier is overridden to
  **POTATO on ≤3 GB devices, LOW otherwise** (`hostingClientTier`). This is
  the "auto-Potato client" rule — on small phones the server gets the cores
  and the client stays at the potato preset; on ≥4 GB phones LOW keeps most
  visual quality. The status banner always says when the override applied,
  so the quality trade is visible, never silent.

###2.2 CPU — `-XX:ActiveProcessorCount`
Vanilla sizes its worker pools (chunk system, netty, GC, JIT, ForkJoin)
from `Runtime.availableProcessors()`. `-XX:ActiveProcessorCount=N` sets that
value for the server JVM (documented for Java 8 in the
[Oracle java(1) reference](https://docs.oracle.com/javase/8/docs/technotes/tools/unix/java.html)
and backported to 8u191; it is a **pool-sizing override, not a hard core
cap** — a hard cap would need `taskset`, which needs privileges we don't
have on Android). Setting it means:
- weak device (POTATO/LOW tier): `N = 2` — the server builds ~2-worker
  pools instead of8-thread ones, leaving the rest to the client;
- otherwise: `N = (cores − 2).coerceIn(2, 6)` — the client always keeps at
  least two cores, big phones don't over-provision server threads.

Safety: `-XX:+IgnoreUnrecognizedVMOptions` is the **first** argument, so an
old Java 8 build predating 8u191 ignores the flag instead of refusing to
start.

###2.3 Console (S2 polish)
The RUNNING dialog tails the last 20 log lines in a 110 dp viewport with
auto-scroll to the newest line and a Copy button (clipboard pattern already
used by `BedrockHudChrome`). The log is capped at 200 lines × 400 chars in
the ViewModel.

##3. World backup sync to friends' devices (S2, the "data share" requirement)

###3.1 Why single-writer (research conclusion)
Minecraft's region/anvil format has no multi-writer story: concurrent
writers corrupt `.mca` files (see the duplication/IO-race discussion in the
[Minecraft wiki's duplication history](https://mcdf.wiki.gg/wiki/Java_Edition:Item_Duplication_Methods)
and `save-off` semantics on the
[commands page](https://minecraft.wiki/w/Commands/save)). Every
battle-tested backup tool (mcrcon wrappers, AMB, mc-backup) therefore does:
**quiesce → snapshot → verify → rotate**. We adopt the same pipeline:

1. **Quiesce**: write `save-all flush` to the server's stdin. Per the wiki,
   `save-all flush` writes all chunks to disk immediately (the normal
   `save-all` only queues them); the console answers `Saved the game`. We
   wait for that line, with a5 s timeout fallback.
2. **Snapshot**: zip `server/world/` (excluding `session.lock`) to
   `server/snapshots/world-<timestamp>.zip`, hashing **SHA-256 while
   zipping** (single pass, no re-read).
3. **Manifest**: `server/snapshots/manifest.json` is rewritten atomically
   (temp file + rename) with `{worldName, mcVersion, snapshots[]}` where
   each entry is `{name, createdMs, sizeBytes, sha256}`.
4. **Rotate**: keep the newest5 snapshots; older zips are deleted with
   their manifest entries.

Cadence: on every Stop (final, after the process exits and the world is
saved), every 10 minutes while RUNNING (after `save-all flush`), and on
demand via a **Snapshot now** button. A snapshot run never overlaps another
(monitor-guarded); if one is in flight, the tick skips.

The owner's copies are the primary backup. Friends' copies are **read-only
replicas**: a friend never writes back, so a friend's device can never
corrupt the authoritative world — that is the direct answer to "kuch
galat-valat na ho".

###3.2 Transport — why not HTTP
`targetSdk = 35` with no `usesCleartextTraffic` and no network-security
config means Android's platform stack **blocks cleartext `http://` to LAN
IPs**, and network-security config cannot whitelist arbitrary private IPs.
Options considered:

| Option | Verdict |
|---|---|
| `android:usesCleartextTraffic="true"` | Works, but flips cleartext on for the *entire* app — a real regression for every other connection. Rejected. |
| HTTPS with a self-signed cert | Every friend device must trust/pin a cert we rotate; hostile UX, bug farm. Rejected. |
| **Custom protocol over raw `java.net.Socket`** | Network-security config governs HTTP/HTTPS stacks only; raw sockets with the INTERNET permission are unrestricted. Both peers are Kryon launchers, so we own both ends of the protocol. **Chosen.** |

###3.3 Protocol `KRYONSYNC/1`
Port **25566** (game server is 25565), bound `0.0.0.0`, alive exactly while
the server session is alive (start at `serverStart`, stop after the final
snapshot on Stop/ERROR). One request per connection, then close; max4
concurrent connections (semaphore), 10 s socket timeouts.

```
→ KRYONSYNC/1 <token> MANIFEST\n
← OK <byteLen>\n <raw manifest JSON bytes>

→ KRYONSYNC/1 <token> GET <name>.zip\n
← OK <fileLen> <sha256hex>\n <raw zip bytes>

← ERR <CODE> <message>\n          (any failure)
```

- `<token>` = the owner's **stable 128-bit invite token** (32 hex chars,
  generated once into `kryon_prefs`, shared with the S3 MQTT gate so one
  secret covers both planes). Compared with `MessageDigest.isEqual`
  (constant time). Wrong token → `ERR AUTH`.
- `<name>` must match `[A-Za-z0-9._-]{1,80}\.zip` **and** resolve inside
  the snapshots directory (canonical-path check) — no traversal, ever.
- `GET` only serves files listed in the current manifest.

###3.4 Friend-side restore
In the Local Server dialog (IDLE), a secondary **"Restore a friend's
world backup"** action expands one paste field. The owner's Share sheet
sends a single line `192.168.x.x:25566/<token>`; the friend pastes it whole
(host:port/token — no field juggling). Then:

1. `MANIFEST` → render rows (name, date, size).
2. Tap a row → `GET` → stream to a temp file → **SHA-256 verify against the
   manifest entry** (mismatch = delete + `ERR`, never trusted).
3. Unzip into `<instance>/saves/<worldName>-sync-<timestamp>/` with
   **zip-slip protection** (every entry's canonical path must stay under the
   destination).
4. The world then appears in the instance's singleplayer world list — a
   normal, editable local copy. The friend's copy is created fresh each
   restore; we never overwrite an existing `saves/` folder.

Failure modes and behaviour:

| Failure | Behaviour |
|---|---|
| Owner offline / port closed | Friend gets `connection refused` → status message "owner's server isn't running", nothing written |
| Token mismatch | `ERR AUTH` → message, nothing written |
| SHA-256 mismatch (truncated/corrupt) | temp deleted, `ERR INTEGRITY`, nothing written |
| Zip-slip entry | restore aborts, partial dir deleted, error surfaced |
| Snapshot dir empty (first run) | `MANIFEST` with empty list → "no backups yet" |
| Port 25566 already in use | sync endpoint disabled with a log line; the game server itself is unaffected |
| Owner presses Stop | final snapshot is taken **before** the sync endpoint shuts down |

##4. Remote start (S3, shipped)

Control plane vs data plane are separate problems (phone is behind carrier
NAT):

- **Control**: public MQTT brokers over TLS (`broker.emqx.io`,
  `broker.hivemq.com`, `test.mosquitto.org` — all8883, no backend we run,
  `RemoteStartGate` rotates + exponential backoff2→30 s). The owner's gate
  subscribes `<inviteToken>/cmd`; friends who hold the token (§3.3) publish
  `start`/`stop`/`status` with a `reqId`, the gate answers on
  `<token>/status` echoing the `reqId`. Strict decode: unknown ops and
  blank `reqId`s are dropped, never dispatched. 128-bit token = the
  authorization; rotate to revoke. **Broker-operator visibility is an
  accepted threat-model cost** — documented here so nobody "discovers" it
  later; TLS protects against passive LAN observers only.
- **Gate hosting**: user-opt-in **foreground service**
  (`RemoteStartService`, `specialUse` type) — started only from the Server
  dialog toggle, with a best-effort battery-optimization exemption prompt
  (OEM killers otherwise freeze the gate exactly when friends call).
  `START_STICKY` survives low-memory kills. No UI alive → responder
  answers `error: launcher not open` instead of hanging the friend.
- **Instance targeting (v1 decision)**: `start` boots the **currently
  selected profile** on the owner's launcher — zero races with the
  selection pipeline; owners who want a specific profile hosted keep it
  selected (it's the one they just played). `copyWorld` stays safe
  (never-clobber, §3).
- **Data**: v1 remote start targets **same-WiFi friends** — the status
  reply carries `ip:25565` for Direct Connection; friends never need the
  owner's IP up front (MQTT is topic-addressed). Internet data plane
  (Tailscale/playit) = phase2b, separate research spike.

##5. Standing rules for this subsystem
- The server world has exactly one writer: the owner's server process.
- Friends' devices are read-only replicas; verify SHA-256 before trusting
  any byte.
- Never block Play/launch on server work (no `operationMutex` in server
  paths — a jar download must not stall the launcher).
- `server.properties` keys stay vanilla-safe: unknown keys are ignored by
  old versions and dropped when vanilla rewrites the file.
- No cleartext-HTTP feature regressions (see §3.2).
- FPS is never capped at 60 anywhere, including hosting overrides (the
  override changes the *tier*, not the 260 engine ceiling).
