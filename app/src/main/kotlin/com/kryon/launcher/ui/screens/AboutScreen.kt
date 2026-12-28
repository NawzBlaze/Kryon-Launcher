package com.kryon.launcher.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.kryon.launcher.R

/**
 * Everything a user (or an app reviewer) should be able to find in ten seconds and
 * currently cannot: which build this is, what it runs on top of, who wrote it, what
 * licences apply, and where the source lives.
 *
 * Kryon is GPL-3.0 and ships GPL/MIT/Apache components both in the APK and by
 * download, so "About" is not decoration here — it is the licence notice. It is a
 * dialog rather than a seventh screen because it is reference material, not a
 * destination: nobody should lose their place in Settings to read a version number.
 *
 * [columns] is passed in so the same composable can render as a wide two-column
 * sheet in landscape as a single column in portrait without a second layout.
 */
@Composable
fun AboutKryonDialog(onDismiss: () -> Unit) {
    Dialog(
        onDismissRequest = onDismiss,
        // The default dialog width is a fraction of the screen, which on a phone in
        // landscape leaves a cramped column; size it ourselves and stay scrollable.
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerLow,
            modifier = Modifier
                .padding(horizontal = 16.dp, vertical = 24.dp)
                .fillMaxWidth()
                .widthIn(max = 520.dp)
                .heightIn(max = 640.dp)
                .border(
                    width = 1.dp,
                    color = MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                    shape = RoundedCornerShape(24.dp)
                )
        ) {
            Column(
                modifier = Modifier
                    .verticalScroll(rememberScrollState())
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                BrandBlock()
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                BuildBlock()
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                CreditsBlock()
                HorizontalDivider(color = MaterialTheme.colorScheme.outline.copy(alpha = 0.3f))
                LicencesBlock()
                Spacer(Modifier.height(2.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text("Close", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

@Composable
private fun BrandBlock() {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primaryContainer,
                            MaterialTheme.colorScheme.secondaryContainer
                        )
                    )
                ),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = painterResource(id = R.drawable.kryon_brand_logo),
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier.size(42.dp)
            )
        }
        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = "Kryon Launcher",
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Minecraft: Java Edition on Android",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                MetaChip("v${com.kryon.launcher.BuildConfig.VERSION_NAME}")
                MetaChip("build ${com.kryon.launcher.BuildConfig.VERSION_CODE}")
                if (com.kryon.launcher.BuildConfig.DEBUG) {
                    MetaChip("debug")
                }
            }
        }
    }
}

@Composable
private fun MetaChip(label: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.75f)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
        )
    }
}

/**
 * The facts that decide whether a bug report is actionable: what package is
 * installed, what Android it needs, and what the runtime floor is.
 */
@Composable
private fun BuildBlock() {
    val rows = listOf(
        "Package" to "com.kryon.launcher",
        "Requires" to "Android 8.0 (API 26) or newer",
        "Architectures" to "arm64-v8a · armeabi-v7a · x86_64",
        "Minecraft" to "1.13 – 1.21.11 · 26.1 – 26.4.1",
        "Java" to "8 · 17 · 21 · 25 (auto-selected per version)",
        "Engine" to "ZalithLauncher 2.9.2 (downloaded, verified)"
    )
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel("Build")
        rows.forEach { (key, value) ->
            Row(modifier = Modifier.fillMaxWidth()) {
                Text(
                    text = key,
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.width(104.dp)
                )
                Text(
                    text = value,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun CreditsBlock() {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel("Credits")
        Text(
            text = "Created and developed by Shahnawaz Hussain (NawzBlaze).",
            style = MaterialTheme.typography.bodySmall
        )
        Text(
            text = "Kryon stands on ZalithLauncher 2, PojavLauncher, GL4ES, " +
                "MobileGlues, authlib-injector and the OpenJDK Android builds. " +
                "None of it is ours; all of it is credited below and in " +
                "THIRD_PARTY_NOTICES.md.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val uriHandler = LocalUriHandler.current
        Text(
            text = "github.com/NawzBlaze/Kryon-Launcher",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.primary,
            modifier = Modifier
                .clip(RoundedCornerShape(6.dp))
                .clickable {
                    runCatching { uriHandler.openUri("https://github.com/NawzBlaze/Kryon-Launcher") }
                }
                // I-45: a 14 sp link measured ~20 dp tall. Symmetric padding puts the
                // touch target at the 48 dp minimum without moving the text.
                .padding(vertical = 14.dp)
        )
    }
}

/** One row of the licence list. [url] is null when the notice lives inside the APK. */
private data class ComponentNotice(
    val name: String,
    val licence: String,
    val url: String? = null
)

private val KryonComponentNotices = listOf(
    ComponentNotice(
        "Kryon Launcher",
        "GPL-3.0",
        "https://github.com/NawzBlaze/Kryon-Launcher/blob/main/LICENSE"
    ),
    ComponentNotice(
        "ZalithLauncher 2.9.2",
        "GPL-3.0",
        "https://github.com/ZalithLauncher/ZalithLauncher2"
    ),
    ComponentNotice(
        "PojavLauncher",
        "GPL-3.0",
        "https://github.com/PojavLauncherTeam/PojavLauncher"
    ),
    ComponentNotice("OpenJDK Android builds (8/17/21/25)", "GPL-2.0 + Classpath Exception"),
    ComponentNotice("Caciocavallo (AWT)", "GPL-2.0 + Classpath Exception"),
    ComponentNotice(
        "authlib-injector 1.2.8",
        "GPL-3.0",
        "https://github.com/yushijinhun/authlib-injector"
    ),
    ComponentNotice("LWJGL 3.3.3 / 3.4.1", "BSD-3-Clause", "https://www.lwjgl.org/"),
    ComponentNotice("GL4ES", "MIT", "https://github.com/ptitSeb/gl4es"),
    ComponentNotice(
        "MobileGlues",
        "LGPL-2.1",
        "https://github.com/MobileGL-Dev/MobileGlues"
    ),
    ComponentNotice("Mesa 3D (Kopper / Zink)", "MIT", "https://www.mesa3d.org/"),
    ComponentNotice("SDL3 and sdl2-compat", "Zlib", "https://github.com/libsdl-org/SDL"),
    ComponentNotice("OpenAL Soft", "LGPL-2.0+", "https://github.com/kcat/openal-soft"),
    ComponentNotice("Freetype", "FTL / GPL-2.0"),
    ComponentNotice("Shaderc", "Apache-2.0"),
    ComponentNotice("ByteHook", "MIT", "https://github.com/bytedance/bhook"),
    ComponentNotice("JNA", "LGPL-2.1 / Apache-2.0"),
    ComponentNotice("Jetpack Compose, AndroidX", "Apache-2.0", "https://developer.android.com/jetpack"),
    ComponentNotice("Kotlin & kotlinx", "Apache-2.0", "https://kotlinlang.org/"),
    ComponentNotice("OkHttp", "Apache-2.0", "https://square.github.io/okhttp/"),
    ComponentNotice("Coil", "Apache-2.0", "https://coil-kt.github.io/coil/"),
    ComponentNotice("Apache Commons Compress", "Apache-2.0"),
    ComponentNotice("XZ for Java", "0BSD", "https://tukaani.org/xz/java.html")
)

@Composable
private fun LicencesBlock() {
    val uriHandler = LocalUriHandler.current
    var expanded by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        SectionLabel("Open-source licences")
        Text(
            text = "Kryon is free software under the GNU GPL v3.0. It bundles or downloads " +
                "the components below; each keeps its own licence.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        val visible = if (expanded) KryonComponentNotices else KryonComponentNotices.take(6)
        visible.forEach { notice ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(8.dp))
                    .let { base ->
                        if (notice.url != null) {
                            base.clickable {
                                runCatching { uriHandler.openUri(notice.url) }
                            }
                        } else {
                            base
                        }
                    }
                    // I-45: rows that open a licence page are taps, so they get the
                    // 48 dp target; plain rows stay compact.
                    .padding(vertical = if (notice.url != null) 14.dp else 3.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = notice.name,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    text = notice.licence,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    textAlign = TextAlign.End
                )
            }
        }
        if (KryonComponentNotices.size > 6) {
            TextButton(onClick = { expanded = !expanded }) {
                Text(
                    text = if (expanded) {
                        "Show less"
                    } else {
                        "Show all ${KryonComponentNotices.size} components"
                    },
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        TextButton(
            onClick = {
                runCatching {
                    uriHandler.openUri(
                        "https://github.com/NawzBlaze/Kryon-Launcher/blob/main/THIRD_PARTY_NOTICES.md"
                    )
                }
            }
        ) {
            Text(
                text = "Full notices & licence texts",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text = text,
        style = MaterialTheme.typography.labelMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/**
 * Compact entry point for Settings: one row that reads like a settings item and opens
 * [AboutKryonDialog]. Kept here so the Settings screen does not grow another 80 lines.
 */
@Composable
fun AboutKryonRow(onOpen: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.6f),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onOpen)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 52.dp)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = "About & licences",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold
                )
                Text(
                    text = "Version, credits and every open-source component",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                text = "›",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
