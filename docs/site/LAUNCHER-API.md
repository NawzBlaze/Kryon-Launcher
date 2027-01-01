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


---

## 5. Launcher Bug Reports & Feature Suggestions (`/api/feedback`)

For user-submitted **Bug reports** and **Feature suggestions** from the launcher UI (no stackTrace or logcat required):

| Method | Path | Auth | Purpose |
|---|---|---|---|
| `POST` | `/api/feedback` | `X-Report-Token` header | Launcher sends a bug report or suggestion |
| `GET` | `/api/feedback` | `X-Report-Token` header | Developer reads all submissions |
| `OPTIONS` | `/api/feedback` | none | CORS preflight |

- **Endpoint:** `https://kryonlauncher.pages.dev/api/feedback`
- **Header:** `X-Report-Token: kryon-reports-2026`
- **Payload:**
```json
{
  "type": "bug",
  "title": "Short summary (max 200 chars)",
  "description": "Detailed bug steps or suggestion (max 3000 chars)",
  "appVersion": "1.3.3",
  "contact": "optional Discord/email",
  "device": { "model": "Redmi Note 12", "android": "13", "ramMb": 4096, "abi": "arm64-v8a" },
  "instance": { "minecraftVersion": "1.21.1", "loader": "FABRIC", "renderer": "mobileglues" }
}
```
- `type`: `"bug"` or `"suggestion"` (defaults to `"bug"`)
- At least one of `title` or `description` is required.
- All submissions appear in the private Admin Console (`https://nawzblaze-kryon-8f4k9p.pages.dev`) under the **Launcher Bugs & Suggestions** tab.
