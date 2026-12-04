# Native crash lead: arm64 heap pointer tagging

Status: **hypothesis, under test.** Nothing here is a confirmed root cause and nothing here is a fix.

Recorded from a Vivo device run. The observations are the user's; the analysis is mine.

---

## 1. What the device actually reported

Environment: Android **API 33**, ABI **arm64-v8a**, app **targetSdk 35**.

```
Exit hook code: 6 (isSignal=true)
VMLauncher.launchJVM returned: did not return
MioPatcher reports running
last visible line: "Pointer tag for ... was truncated"
```

Four facts, read strictly:

1. **`isSignal=true` is the important one.** The exit hook reports a *signal death*. It does not
   report a value returned from `System.exit(6)`. The number 6 arrives through a different path than
   a Java-requested exit, and the two must not be treated as the same event.
2. **`VMLauncher.launchJVM` "did not return."** `JLI_Launch` never came back to the caller. Combined
   with (1), the process died while the VM was running — not during VM creation.
3. **MioPatcher ran.** MioPatcher is a Java agent. `-javaagent` is processed by the VM at startup,
   so Java code was already executing. A VM that failed in `LoadJavaVM()` could not have reached
   that point.
4. **`Pointer tag for ... was truncated`** comes from Bionic's tagged-pointer diagnostics, not from
   Java. That message is emitted on the native side.

### What this rules out

- **"Java exited with code 6"** — contradicted by `isSignal=true`. There is no `System.exit` call
  path that produces a signal death.
- **"`LoadJavaVM()` failed"** — contradicted by MioPatcher having run. A VM that never initialised
  cannot have executed a Java agent's `premain`.

### What it points at

The last visible line is a **native** tagged-pointer diagnostic. The process then died on a signal.
On arm64 with API 30+, Bionic allocates from a heap where the **top byte of a pointer carries a
tag**, and dereferencing a pointer whose tag does not match its allocation raises SIGSEGV/SIGABRT.
That mechanism is exactly designed to catch mismatched or mangled pointers in *native* code.

Two very different situations produce that message, and they must not be conflated:

| Situation | What it means |
| --- | --- |
| **A** — a native library assumes untagged pointers | A library is genuinely incompatible with tagging. Disabling tagging would make the crash disappear. |
| **B** — a native library corrupts a pointer | Tagging is *working correctly*; it is catching a pre-existing memory-safety bug. Disabling it would hide the crash, and the corruption would continue silently. |

**The experiment in this branch distinguishes A from B. It does not fix either.**

---

## 2. The experiment

`app/src/qa/AndroidManifest.xml` declares, for the `qa` flavor only:

```xml
<application android:allowNativeHeapPointerTagging="false" tools:targetApi="q" />
```

### How it is applied

`allowNativeHeapPointerTagging` is an `<application>` attribute. It is read by the platform when the
**process is created**, before any app code runs. It therefore:

- **cannot be set at runtime** — there is no API, and by the time Kotlin runs the decision is made;
- **cannot be scoped to one library** — it is process-wide;
- **is inherited by `:game`** — `GameActivity` runs in a separate `:game` process, and
  application-level attributes apply to every process the app starts.

That last point is why one declaration is enough. If Android ever stops inheriting it, the attribute
must also be declared on the `<activity android:process=":game">`.

### Reading the result

| Outcome on the QA build | Conclusion |
| --- | --- |
| Crash no longer occurs | Supports **A**: something in the native stack assumed untagged pointers. Still needs identifying — this is not a fix. |
| Crash occurs identically | **Not** A. Tagging is not the trigger. Points to B or to an unrelated native fault; the pointer-tag line was a symptom, not the cause. |
| Crash changes (different signal / location) | Tagging is involved but the fault is deeper. Treat as B. |

### Why QA only

Disabling tagging removes a hardware-assisted memory-safety check. If the cause is B, the corruption
continues and simply stops being detected — strictly worse for users. The production manifest is
**deliberately unchanged**, and a unit test plus a CI gate both fail if the attribute leaks into it.

This is not a long-term solution and should not be promoted without evidence that tagging *itself* is
the incompatible part.

---

## 3. Native asset audit

### What ships in the repository

**No `.so` files at all.** The app contains no native code of its own. Every native library is
fetched at first run.

### Provenance

| Asset | Source | Ships in APK? |
| --- | --- | --- |
| `libpojavexec.so`, `libexithook.so`, `libpojavexec_awt.so`, `libbytehook.so`, `libdriver_helper.so`, `libopenal.so`, `libawt_xawt.so`, `libjsound.so` | Extracted from the **ZalithLauncher 2.9 arm64-v8a release APK** (`RendererPackManager.ZALITH_VERSION = "2.9"`) | No — downloaded, extracted to `files/runtimes/native_engine` |
| `libmobileglues.so`, `libMG.so` | Same engine pack | No |
| `libgl4es_114.so` | Same engine pack | No |
| `libjli.so`, `libjvm.so`, `libjava.so`, … | **JRE pack**, downloaded separately | No |
| `libc++_shared.so` | Engine pack, loaded first in `NativeLibraryLoader` | No |

Verified: `find . -name '*.so'` outside `.git` returns nothing, and there are no `jniLibs` directories.
The app's own code is pure Kotlin/Java.

### What I could **not** verify — and why it matters

**I could not inspect the binaries.** Downloading the 183 MB Zalith 2.9 APK fails in this
environment with `SSL_ERROR_SYSCALL` on `release-assets.githubusercontent.com` — the same TLS
blocking that has prevented every binary download in this session. The GitHub API is reachable, so
the release metadata below is real; the artifacts themselves are not.

That means the following specific questions are **unanswered**:

- Whether any library uses `prctl(PR_SET_TAGGED_ADDR_CTRL)` or reads `AT_HWCAP2`/`HWCAP_MTE`.
- Whether any library calls `munmap`/`mmap` in a way that mangles a top-byte tag.
- Whether the shipped `libc++_shared.so` predates tagging support.
- Whether the JRE's `libjvm.so` was built with `-march` flags that assume a particular tag width.

Answering these needs `readelf`/`objdump`/a disassembler against the actual binaries, which requires
downloading them. **Any claim I made about their internals without that would be invented.**

### What the engine's own release notes say

Zalith 2.9 released 2026-11-29. Its notes mention architecture checks, JRE updates
(`Internal-21: 21.0.1 → 21.0.13.1`), renderer configuration timing, and background-blur work. They
contain **no mention of pointer tagging, TBI, MTE, Bionic, SIGABRT, or arm64 tagging compatibility.**
So the engine has not publicly documented this class of problem either way — which is itself
informative: it is not a known-and-documented issue with a published workaround.

### Static observations worth recording

These are from reading the loader code, which I *can* do:

- `NativeLibraryLoader` loads `libc++_shared.so` first, then
  `libbytehook → libdriver_helper → libpojavexec → libexithook → libpojavexec_awt`, and **fails
  closed** on any missing library rather than continuing.
- Libraries are loaded with `System.load(absolutePath)` from `files/runtimes/native_engine`, i.e.
  app-private storage — not from the APK's `lib/` directory. This matters: libs loaded from
  app-private storage are not subject to the platform's APK-library path handling.
- `LIBRARY_NAMES` in `DiagnosticsCollector` already enumerates renderer libraries for reporting.

---

## 4. What the diagnostics ZIP will now contain

The ZIP was **not** available: CI produces only APKs and test reports, and no `:game` process has run
in this environment. So nothing could be inspected.

What has changed so the *next* ZIP is decisive:

- `LaunchDiagnosticsReport` gains a **dedicated field** (not a free-text note) reporting
  `allowNativeHeapPointerTagging` as one of four states: platform default, disabled, enabled, unknown.
- A build that disabled it carries an **explicit caveat in the report itself**: tagging off removes a
  detection mechanism and does not fix a native bug. This is in the artifact the user shares, not
  only in this document — the single most likely misreading is "tagging off, so it's fixed".
- `NativeHeapTagging.describe()` also records the package id and API level, so a ZIP states which
  side of the experiment produced it.
- Below API 29 the report says "platform default" rather than "disabled", because the attribute has
  no effect there and reporting otherwise would be misleading.

The report already carried the ordered launch timeline, which is what distinguishes a signal death
from a JLI return value.

### 4a. The gap the Drive search exposed

Searching for an uploaded archive turned up a real defect rather than a missing file: **the archive
named the signal but never named the library.** "Terminated by native signal (6)" is true and
useless — it does not say whether the abort came from the renderer, the engine, or the platform, and
those are three different investigations.

`NativeFaultDigest` now closes that. Android records the exit of every process it starts, including
children, and on API 30+ it keeps the raw tombstone bytes. `NativeCrashCapture` reads the record for
the **`:game` process specifically** and the digest extracts:

- the signal and Bionic's abort message, verbatim;
- the **first frame that belongs to a library this launcher manages** — the renderer, the engine, or
  the bundled JRE — as opposed to bionic's `abort()` frame that sits in front of it;
- the distinct libraries in delivery order, so a stack that recurses through one `.so` does not hide
  what changed.

Three deliberate constraints, each of which is a test:

1. **Only basenames are kept.** Tombstone frames carry absolute paths including
   `/files/instances/<instance>/…`, and an instance name is user data. Paths are used to classify a
   frame and then dropped; a test asserts that neither the instance name nor any `/data/` prefix can
   reach the result.
2. **No attribution without evidence.** If every frame is a platform library the digest says the
   dump "does not identify a library" rather than blaming one. Being wrong here is worse than being
   silent, because it sends the next investigation somewhere it will not find the bug.
3. **An absent capture is stated as absent.** A release build may not expose the tombstone at all.
   The report then says the buffer was not readable — *not* "no crash", which is the reading a blank
   section would invite.

One classification order bug was found and fixed while testing: `/apex/` was matched before `/jre`,
so a runtime-pack library under an apex-like path was labelled "system" and the digest would have
blamed the platform for the launcher's own JRE. Regression test added.

---

## 5. Confirmed vs hypothesis

| Claim | Status |
| --- | --- |
| Exit was a **signal**, not a Java return value | **Confirmed by the device output** (`isSignal=true`) |
| Java code had started before the crash | **Confirmed** (MioPatcher is a `-javaagent`) |
| The last native diagnostic concerns pointer tags | **Confirmed** by the message text |
| The crash is caused by Bionic pointer tagging | **Hypothesis** — the experiment tests it |
| Disabling tagging will stop the crash | **Unknown** — that is what the QA build measures |
| Any specific native library is incompatible | **Not investigated** — binaries could not be downloaded |
| A diagnostics archive has been inspected | **No.** No archive exists in CI artifacts or in Drive; only a Stitch UI export was found |
| The next archive can name the faulting library | **Implemented and unit-tested; not yet exercised on a device** |
| Gameplay or FPS is fixed | **No claim.** No gameplay has been verified at all |

---

## 6. The ptrTag build: a second package, not a second APK

The `qa` build is signed with an ephemeral per-runner key, so it cannot update over an existing
`com.kryon.launcher.qa` install. The obvious workaround — uninstall the old one first — is not
acceptable: it deletes that install's instance list, settings and downloaded runtimes.

So the experiment also ships as its own application:

| | `qa` | `ptrTag` |
| --- | --- | --- |
| Package id | `com.kryon.launcher.qa` | **`com.kryon.launcher.qa.ptrtag`** |
| Label | Kryon QA | Kryon QA ptrtag |
| `allowNativeHeapPointerTagging` | `false` | `false` |
| Installs over existing `qa`? | only if the key matches | **n/a — different app** |
| Installs beside production? | yes | **yes** |
| Data | its own | its own, and its own fresh downloads |

The id is produced by `applicationIdSuffix = ".ptrtag"` applied to the `qa` flavor's
`com.kryon.launcher.qa`. That detail is load-bearing: setting `applicationId` absolutely in this
block would apply *and then* suffix it, yielding `com.kryon.launcher.qa.ptrtag.ptrtag` — a build
that compiles, installs and is still the wrong package. A unit test reconstructs the resolved id the
same way AGP does and pins it.

### What "separate app" costs

Because Android gives this app its own data directory, it **starts empty**. It does not share the
production or `qa` app's storage, so it will need:

- the Java runtime downloaded again,
- the native engine pack downloaded again,
- the renderer pack downloaded again,
- and the instance re-created (instances live in the app's private files).

That is a few hundred MB over the network per install, and it is the price of not touching the
existing app. Nothing already on the device is read, modified or deleted.

---

## 7. Reading the result

Install it, launch the same instance, and report one of three outcomes: **no crash**, **same crash**,
or **different crash**. Each maps to a different conclusion in §2.

Use **`com.kryon.launcher.qa.ptrtag`**. It installs beside both existing apps, requires no uninstall,
and cannot disturb either. `com.kryon.launcher.qa` remains available but has the signing limitation
described in §6, which is the reason the ptrTag package exists.

Do not treat a clean run as a fix. It would mean tagging was implicated, and the next step is
identifying which library, not shipping the opt-out.
