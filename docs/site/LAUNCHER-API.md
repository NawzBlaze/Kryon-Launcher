# Kryon crash-report API — handoff for the launcher developer

This is the contract for sending crash / error reports from the Kryon Launcher
app to the website. It is a small Cloudflare Pages Function backed by KV.
No database, no account system, no third-party service.

## 1. Token (do this first)

The API is protected by a shared token. The code currently falls back to:

```
kryon-reports-2026
```

**Change it** and set a real secret on the Pages project:

```powershell
wrangler pages secret put REPORT_TOKEN --project-name=kryonlauncher
```

Then give the same value to the launcher developer and replace `TOKEN` in the
Kotlin example below.

## 2. Endpoints

| Method | Path | Auth | Purpose |
|---|---|---|---|
| `POST` | `/api/crash-reports` | `X-Report-Token` header | Launcher sends a report |
| `GET` | `/api/crash-reports` | `X-Report-Token` header | Developer reads all reports (newest first) |
| `OPTIONS` | `/api/crash-reports` | none | CORS preflight |

Base URL: `https://kryonlauncher.pages.dev`

There is no browser login; the token is the only credential. Keep it out of
public repos and screenshots.

## 3. Report payload

```json
{
  "type": "crash",
  "appVersion": "0.7.19",
  "device": {
    "model": "Redmi Note 12",
    "android": "13",
    "ramMb": 4096,
    "abi": "arm64-v8a"
  },
  "instance": {
    "minecraftVersion": "1.21.1",
    "loader": "Fabric"
  },
  "message": "Java.lang.OutOfMemoryError",
  "stackTrace": "...",
  "logcat": "...",
  "userNote": "Crashed while loading a world",
  "userReportId": "optional anonymous user id"
}
```

- `type`: `crash` | `error` | `anr` | `feedback` (defaults to `crash`)
- `message`: required, up to 2 000 chars
- at least one of `stackTrace` (20 000 chars) or `logcat` (50 000 chars) is required
- everything else is optional
- the server adds `id` and `receivedAt`, caps the store at 500 reports

Success response: `201 { "ok": true, "id": "...", "count": N }`

## 4. Kotlin example (no extra dependencies)

Hand this file to the AI working on Kryon Launcher. Call it from a background
thread / coroutine — never on the main thread.

```kotlin
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object KryonReportClient {
    private const val ENDPOINT = "https://kryonlauncher.pages.dev/api/crash-reports"
    private const val TOKEN = "kryon-reports-2026" // replace with the real token

    suspend fun sendCrash(
        throwable: Throwable,
        appVersion: String,
        logcat: String = "",
        minecraftVersion: String = "",
        loader: String = "",
        userNote: String = ""
    ): Boolean = withContext(Dispatchers.IO) {
        val payload = JSONObject().apply {
            put("type", "crash")
            put("appVersion", appVersion)
            put("message", throwable.message ?: throwable.javaClass.name)
            put("stackTrace", throwable.stackTraceToString().take(20_000))
            put("logcat", logcat.takeLast(50_000))
            put("userNote", userNote)
            put("device", JSONObject().apply {
                put("model", Build.MODEL)
                put("android", Build.VERSION.RELEASE)
                put("ramMb", Runtime.getRuntime().maxMemory() / 1024 / 1024)
                put("abi", Build.SUPPORTED_ABIS.firstOrNull() ?: "")
            })
            put("instance", JSONObject().apply {
                put("minecraftVersion", minecraftVersion)
                put("loader", loader)
            })
        }

        val connection = URL(ENDPOINT).openConnection() as HttpURLConnection
        connection.requestMethod = "POST"
        connection.setRequestProperty("Content-Type", "application/json; charset=utf-8")
        connection.setRequestProperty("X-Report-Token", TOKEN)
        connection.doOutput = true
        try {
            OutputStreamWriter(connection.outputStream, Charsets.UTF_8).use {
                it.write(payload.toString())
            }
            connection.responseCode in 200..299
        } finally {
            connection.disconnect()
        }
    }
}
```

Wire the **Send report** button on the crash screen to:

```kotlin
lifecycleScope.launch {
    val ok = KryonReportClient.sendCrash(
        throwable = crashThrowable,
        appVersion = BuildConfig.VERSION_NAME,
        logcat = collectedLogcat,
        minecraftVersion = currentInstance?.version ?: "",
        loader = currentInstance?.loader ?: "",
        userNote = note EditText text
    )
    Toast.makeText(context, if (ok) "Report sent" else "Could not send report", Toast.LENGTH_SHORT).show()
}
```

For ANRs / non-fatal errors, send `type = "error"` or `"anr"` with the same shape.

### 4.1 Opt-in performance report (launcher 1.3.5+)

The launcher's Settings → Performance Feedback card posts **one** report, only when the
player taps *Send report*. The endpoint's `type` enum has no `performance` value, so the
report travels as `type = "feedback"` with a fixed marker:

- `message` starts with `Performance report — ` followed by the human summary
  (`OnePlus CPH2385 · 96 FPS sustained (under the 120 Hz panel)` / `MC 1.21.1 · Fabric ·
  BALANCED tier · 24 mods · Kryon 1.3.5`).
- `logcat` carries the machine payload as JSON text:

```json
{
  "schema": 1,
  "appVersion": "1.3.5",
  "device": { "model": "CPH2385", "manufacturer": "OnePlus", "android": "14",
              "abi": "arm64-v8a", "cores": 8, "ramMb": 8192, "soc": "MT6789",
              "gpu": "Mali-G57" },
  "profile": { "minecraftVersion": "1.21.1", "loader": "Fabric", "renderer": "MOBILE_GLUES",
               "tier": "BALANCED", "heapMb": 2048, "renderScalePercent": 70,
               "modCount": 24, "shaderPack": "", "framePacing": "peak" },
  "session": { "panelHz": 120, "sustainedFps": 96, "averageFps": 104, "worstFps": 41,
               "samples": 240, "drsHitFloor": false, "durationSeconds": 240,
               "maxFpsWritten": 120 }
}
```

`device`/`instance` are also sent as top-level objects (same fields the crash flow uses), so
a dashboard can group without parsing `logcat`. Nothing identifying is included: no account,
no world name, no server address, no file paths, no install id. A session shorter than 10
one-second samples is never sent — it says nothing about frame rate.

When the phone has run the 60-second in-game benchmark, a top-level `benchmark` object is added
next to `device`/`instance` — `verdict`, `averageFps`, `minimumFps`, `p1LowFps`, `p95Fps`,
`stutterSeconds`, `durationSeconds`, `scalePercent`, `renderer` and the last 120 one-second
`samples`. One FPS number says little; p1/p95 and stutter seconds say whether it was smooth.

The player can also use **Share instead**, which hands the same text to any app; that path
needs no server.

The card lives in `settings` (Compose) and is fed by `KryonViewModel.sendPerformanceFeedback`;
the payload is built by `core/performance/PerformanceFeedback.kt`, which is unit-tested
(JSON escaping, bounds, the "is this a real session" rule).

## 4.2 Player bug reports and suggestions

The launcher exposes **Settings → Help & feedback → Bug report / Suggestion**. The
player reviews the request and explicitly taps **Submit**; there is no background or
automatic upload. The request goes to:

```text
POST https://kryonlauncher.pages.dev/api/feedback
Content-Type: application/json; charset=utf-8
X-Report-Token: <report token>
```

The launcher uses the supplied feedback shape, with `type` set to `bug` or
`suggestion`:

```json
{
  "type": "bug",
  "title": "Short summary (maximum 200 characters)",
  "description": "Steps or suggestion (maximum 3000 characters)",
  "appVersion": "1.3.23",
  "contact": "optional Discord/email",
  "device": {
    "model": "Redmi Note 12",
    "android": "13",
    "ramMb": 4096,
    "abi": "arm64-v8a"
  },
  "instance": {
    "minecraftVersion": "1.21.1",
    "loader": "FABRIC",
    "renderer": "mobileglues"
  }
}
```

`contact` is omitted when blank. The app adds only the current app version and the
available device/active-profile fields above; it does not add an account, world,
server address, file path or install identifier. `UserFeedback.kt` owns validation
and JSON escaping, and `UserFeedbackTest.kt` covers the contract and limits.

The static website source in this repository does not contain the Cloudflare
Pages Functions for `/api/feedback` or the existing reviews/crash APIs. The
reviews page loads its feed only from `/api/reviews`; it does not read
`/api/feedback`. Therefore in-app bug reports and suggestions are **not
automatically displayed** on the website's bug-reports/reviews page. A separate,
authenticated read/dashboard integration is required if they should appear there;
the launcher must not expose the shared token to browser JavaScript.

## 5. Reading the reports

```powershell
curl -H "X-Report-Token: kryon-reports-2026" https://kryonlauncher.pages.dev/api/crash-reports
```

Or open the KV namespace `DATA` in the Cloudflare dashboard and read the key
`kryon:crash-reports`. Reports are JSON, newest first.

## 6. Website rating notes

The website's **Rate Kryon** widget stores one review per device
(`POST /api/reviews` with a `deviceId`); submitting again updates that device's
existing review instead of creating a duplicate. Screenshots are stored under
`kryon:reviewimg:<id>` and served by `/api/review-image?id=<id>`.
