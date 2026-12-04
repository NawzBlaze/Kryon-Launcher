package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontFamily
import com.kryon.launcher.ui.components.KryonFactRow
import com.kryon.launcher.ui.components.KryonPrimaryAction
import com.kryon.launcher.ui.components.KryonScreenHeader
import com.kryon.launcher.ui.components.KryonSectionLabel
import com.kryon.launcher.ui.components.KryonTextAction
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.core.model.RendererBackend
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.ui.KryonUiState

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstancesScreen(
    state: KryonUiState,
    installProgress: InstallProgress?,
    onSelectInstance: (String) -> Unit,
    onCreateInstance: (String, String, ModLoader) -> Unit,
    onDeleteInstance: (String) -> Unit,
    onToggleMod: (String) -> Unit,
    onApplyPreset: (PerformanceTier) -> Unit,
    onOpenDiscover: () -> Unit,
    onPlayInstance: () -> Unit,
    onLaunchGameSurface: (LaunchSpec, String?) -> Unit,
    onInstallJre: (Int) -> Unit,
    onDismissLaunchPreview: () -> Unit,
    onBlockedPlay: () -> Unit = {}
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val active = state.activeInstance
    val plan = state.optimizationPlan
    // Accents are resolved against the active surface: the dark-surface values measured
    // 1.37-1.99:1 on the light presets, which made status tints unreadable there.
    val telemIce = KryonTokens.accent(KryonTokens.Accent.ICE)
    val telemSuccess = KryonTokens.accent(KryonTokens.Accent.SUCCESS)
    val telemWarning = KryonTokens.accent(KryonTokens.Accent.WARNING)

    val requiredJavaForActive = active?.let {
        MinecraftVersion.parseOrNull(it.minecraftVersion)?.requiredJavaMajor
    } ?: 21
    val hasMatchingJava = state.installedJres.any { jre ->
        JavaRuntimeCompatibility.isMajorCompatible(jre.majorVersion, requiredJavaForActive)
    }
    val actionsLocked = state.isBusyOperation || installProgress != null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Hero Play Stage — Stitch "Home & Play Hub": full-bleed artwork with a tonal scrim at the
        // bottom, instance/metadata chips on top of it, and the launch actions below the stage.
        // ── Play stage ────────────────────────────────────────────────────────────────────────
        //
        // This was a rounded card with a generated artwork layer, a gradient scrim on top of it, a
        // gradient border, a version pill, a delete button, a progress bar, three status chips and
        // a two-button row - seven competing elements above the fold. It is now type, one fact
        // list, and one action: the screen answers "which instance" and "what happens if I tap it"
        // and nothing else. That is the PS5 home-screen rule (one focused tile, everything else
        // secondary) applied without any of its visual language.
        item(key = "hero", contentType = "hero") {
            Column(modifier = Modifier.fillMaxWidth()) {
                KryonScreenHeader(
                    title = active?.name ?: "No instance yet",
                    eyebrow = if (active != null) {
                        "Ready to launch"
                    } else {
                        "Kryon Launcher"
                    },
                    supporting = when {
                        active == null -> "Create an instance to choose a Minecraft version."
                        else -> "${active.minecraftVersion} · ${active.modLoader.displayName}"
                    },
                    trailing = if (active != null && state.instances.size > 1) {
                        {
                            IconButton(
                                onClick = { pendingDeleteId = active.id },
                                enabled = !actionsLocked,
                                modifier = Modifier.size(48.dp)
                            ) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Delete profile ${active.name}",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    } else {
                        null
                    }
                )

                Spacer(Modifier.height(KryonTokens.GutterLg))

                // The facts that actually decide whether this launch will work, as a quiet list
                // instead of a strip of coloured badges. Heap/renderer/scale are what the launcher
                // is configured to pass; they are labelled as configuration, never as live
                // telemetry, and no frame rate is implied.
                if (active != null && plan != null) {
                    KryonFactRow(
                        label = "Java",
                        value = if (hasMatchingJava) "Java $requiredJavaForActive" else "Java $requiredJavaForActive needed",
                        valueColor = if (hasMatchingJava) {
                            telemSuccess
                        } else {
                            telemWarning
                        }
                    )
                    KryonFactRow(
                        label = "Engine",
                        value = if (state.isEngineReady) "Ready" else "Setup needed",
                        valueColor = if (state.isEngineReady) {
                            telemSuccess
                        } else {
                            telemWarning
                        }
                    )
                    KryonFactRow(
                        label = "Heap (configured)",
                        value = "${active.settings.maxMemoryMb} MB"
                    )
                    KryonFactRow(
                        label = "Renderer",
                        value = active.settings.renderer.telemetryLabel()
                    )
                    KryonFactRow(
                        label = "Resolution",
                        value = "${active.settings.resolutionScalePercent}% · cap ${active.settings.targetFpsCap} FPS"
                    )
                    Spacer(Modifier.height(KryonTokens.GutterMd))
                }

                if (installProgress != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(KryonTokens.GutterXs)) {
                        Text(
                            text = "${installProgress.stage} (${installProgress.completed}/${installProgress.total})",
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        val fraction = if (installProgress.total > 0) {
                            (installProgress.completed.toFloat() / installProgress.total.toFloat()).coerceIn(0f, 1f)
                        } else 0f
                        LinearProgressIndicator(
                            progress = { fraction },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(3.dp)
                                .clip(CircleShape)
                        )
                        Spacer(Modifier.height(KryonTokens.GutterMd))
                    }
                }

                KryonPrimaryAction(
                    label = when {
                        installProgress != null -> "Preparing"
                        active == null -> "Create instance"
                        else -> "Play"
                    },
                    enabled = !actionsLocked && (active != null || !actionsLocked),
                    supporting = if (active != null && !hasMatchingJava) {
                        "Java $requiredJavaForActive is required. Install it in Controls first."
                    } else {
                        null
                    },
                    onClick = {
                        if (active == null) showCreateDialog = true else onPlayInstance()
                    }
                )

                Spacer(Modifier.height(KryonTokens.GutterSm))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterMd)
                ) {
                    KryonTextAction(
                        label = "Browse mods",
                        enabled = active != null && !actionsLocked,
                        onClick = onOpenDiscover
                    )
                    KryonTextAction(
                        label = "Manage instances",
                        enabled = !actionsLocked,
                        onClick = { showCreateDialog = true }
                    )
                }
            }
        }

        // Performance preset. Four equal filled pills made this look like the most important
        // control on the screen; it is a rarely-changed setting. It is now a segmented control on
        // one line, sized like an input rather than a call to action, with the consequence of the
        // selected tier stated once underneath.
        item(key = "perf", contentType = "perf") {
            Column(modifier = Modifier.fillMaxWidth()) {
                KryonSectionLabel(text = "Performance preset")
                Spacer(Modifier.height(KryonTokens.GutterSm))
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(KryonTokens.CornerSm))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                        .padding(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    PerformanceTier.entries.forEach { tier ->
                        val selected = plan?.tier == tier
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .height(38.dp)
                                .clip(RoundedCornerShape(KryonTokens.CornerSm))
                                .background(
                                    if (selected) {
                                        MaterialTheme.colorScheme.primary
                                    } else {
                                        Color.Transparent
                                    }
                                )
                                .semantics {
                                    role = Role.RadioButton
                                    contentDescription = "${tier.displayName} performance preset"
                                }
                                .clickable(enabled = !actionsLocked) { onApplyPreset(tier) },
                            contentAlignment = Alignment.Center
                        ) {
                            Text(
                                text = when (tier) {
                                    PerformanceTier.POTATO -> "Min"
                                    PerformanceTier.LOW -> "Low"
                                    PerformanceTier.BALANCED -> "Bal"
                                    PerformanceTier.HIGH -> "High"
                                },
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                color = if (selected) {
                                    MaterialTheme.colorScheme.onPrimary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
                if (plan != null) {
                    Spacer(Modifier.height(KryonTokens.GutterXs))
                    Text(
                        // States what the preset actually changes, in configuration terms. The
                        // frame number is a ceiling the launcher passes to the game, not a promise
                        // of performance, so it is worded that way.
                        text = "${plan.recommendedMaxMemoryMb} MB heap · " +
                            "${plan.resolutionScalePercent}% resolution · ${plan.targetFpsCap} FPS cap",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Instances. Deliberately not a carousel of artwork tiles: a horizontal scroller hides
        // instances off-screen, makes "which one is active" a decoration problem (a floating
        // "ACTIVE" badge), and costs a 64dp bitmap per tile on a weak phone. A left-aligned list
        // shows every instance at once, puts the active marker in a fixed column so it is scanning
        // by position rather than by colour, and renders as text only.
        item(key = "profiles", contentType = "profiles") {
            Column(modifier = Modifier.fillMaxWidth()) {
                KryonSectionLabel(
                    text = "Your instances",
                    trailing = {
                        KryonTextAction(
                            label = "New",
                            enabled = !actionsLocked,
                            onClick = { showCreateDialog = true }
                        )
                    }
                )
                Spacer(Modifier.height(KryonTokens.GutterXs))
                state.instances.forEach { instance ->
                    val isSelected = instance.id == active?.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(KryonTokens.CornerSm))
                            .clickable(enabled = !actionsLocked) { onSelectInstance(instance.id) }
                            .padding(vertical = 10.dp, horizontal = 2.dp)
                            .semantics {
                                this.selected = isSelected
                                contentDescription =
                                    "${instance.name}, Minecraft ${instance.minecraftVersion}, " +
                                        "${instance.modLoader.displayName}" +
                                        if (isSelected) ", active" else ""
                            },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Fixed 3dp marker column: position, not colour, carries "active".
                        Box(
                            modifier = Modifier
                                .width(3.dp)
                                .height(28.dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (isSelected) telemIce else Color.Transparent)
                        )
                        Spacer(Modifier.width(KryonTokens.GutterMd))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = instance.name,
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${instance.minecraftVersion} · ${instance.modLoader.displayName}",
                                style = MaterialTheme.typography.labelSmall,
                                fontFamily = FontFamily.Monospace,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (isSelected) {
                            Text(
                                text = "ACTIVE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = telemIce
                            )
                        }
                    }
                }
            }
        }

        // Mods. A count, the toggle list, and one way in to the browser. No card per mod: the
        // switch is the whole affordance, so a row of type plus a switch is all that is needed.
        item(key = "modsHeader", contentType = "modsHeader") {
            KryonSectionLabel(
                text = "Mods · ${state.instanceMods.size}",
                trailing = {
                    KryonTextAction(label = "Browse", onClick = onOpenDiscover)
                }
            )
            if (state.instanceMods.isEmpty() && active != null) {
                Spacer(Modifier.height(KryonTokens.GutterXs))
                Text(
                    text = "No mods installed for ${active.minecraftVersion}. The browser checks " +
                        "game version, loader and dependencies before installing.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        items(state.instanceMods, key = { it.fileName }, contentType = { "modRow" }) { mod ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 2.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = mod.title,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = if (mod.enabled) "Enabled" else "Disabled",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (mod.enabled) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                        }
                    )
                }
                Switch(
                    checked = mod.enabled,
                    onCheckedChange = { onToggleMod(mod.fileName) }
                )
            }
        }
    }

    if (showCreateDialog) {
        CreateInstanceDialog(
            availableVersions = state.availableMcVersions,
            suggestedVersion = plan?.suggestedMcVersion ?: "1.21.1",
            onDismiss = { showCreateDialog = false },
            onCreate = { name, version, loader ->
                onCreateInstance(name, version, loader)
                showCreateDialog = false
            }
        )
    }

    pendingDeleteId?.let { delId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete Profile?", fontWeight = FontWeight.Bold) },
            text = { Text("This permanently deletes all mods, configs, and worlds inside this profile.") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteInstance(delId)
                        pendingDeleteId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteId = null }) { Text("Cancel") }
            }
        )
    }

    // Launch Checklist Dialog — never fakes readiness
    state.launchPreviewSpec?.let { spec ->
        val jliPath = state.readyLibJliPath
        val engineReady = state.isEngineReady
        val allReady = jliPath != null && engineReady
        AlertDialog(
            onDismissRequest = {
                if (!state.isDownloadingRuntime) onDismissLaunchPreview()
            },
            properties = DialogProperties(
                dismissOnClickOutside = !state.isDownloadingRuntime,
                dismissOnBackPress = !state.isDownloadingRuntime
            ),
            title = { Text(if (allReady) "Ready to Play!" else "Runtime Setup Required", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LaunchChecklistRow("Minecraft ${active?.minecraftVersion ?: ""} & Libraries", true)
                    LaunchChecklistRow("Java ${spec.requiredJavaMajor} Runtime (${state.deviceProfile?.primaryAbi ?: ""})", jliPath != null)
                    LaunchChecklistRow("LWJGL ${spec.lwjglVersion} & ${spec.activeRenderer.displayName}", engineReady)
                    state.launchBlockedReason?.let { reason ->
                        Text(
                            text = reason,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (!allReady) {
                        if (state.engineMissingItems.isNotEmpty()) {
                            Text(
                                text = "Missing: ${state.engineMissingItems.take(4).joinToString()}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        Text(
                            text = "Download & Verify installs the Java ${spec.requiredJavaMajor} runtime and the native graphics engine, then re-checks them. " +
                                "It needs an internet connection and roughly 250 MB of free storage.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onInstallJre(spec.requiredJavaMajor) },
                            enabled = !state.isDownloadingRuntime,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (state.isDownloadingRuntime) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text("Setting up Engine...")
                            } else {
                                Icon(Icons.Default.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("1-Tap Download & Verify")
                            }
                        }
                        if (state.isDownloadingRuntime) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            state.statusBanner?.let { msg ->
                                Text(msg, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                            }
                        }
                    }
                }
            },
            confirmButton = {
                if (!state.isDownloadingRuntime) {
                    if (allReady) {
                        Button(onClick = { onLaunchGameSurface(spec, jliPath) }) {
                            Text("Start Game")
                        }
                    } else {
                        // No dead "disabled" primary button that looks broken: explain instead.
                        TextButton(onClick = { onBlockedPlay() }) {
                            Text("Why can't I play yet?")
                        }
                    }
                }
            },
            dismissButton = {
                if (!state.isDownloadingRuntime) {
                    TextButton(onClick = onDismissLaunchPreview) { Text("Cancel") }
                }
            }
        )
    }
}

/** Short, unambiguous renderer name for a narrow telemetry cell or selector. */
internal fun RendererBackend.telemetryLabel(): String = when (this) {
    RendererBackend.AUTO -> "Auto"
    RendererBackend.GL4ES -> "GL4ES"
    RendererBackend.MOBILE_GLUES -> "Glues"
    // Keeps the build green if a renderer is added later; the new backend name shows verbatim.
    else -> displayName.substringBefore(' ')
}

@Composable
private fun LaunchChecklistRow(label: String, ready: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = if (ready) "Ready" else "Missing",
            tint = if (ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.outline,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = if (ready) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

@Composable
internal fun CreateInstanceDialog(
    availableVersions: List<String>,
    suggestedVersion: String,
    onDismiss: () -> Unit,
    onCreate: (String, String, ModLoader) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(suggestedVersion) }
    var loader by remember { mutableStateOf(ModLoader.FABRIC) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create New Profile", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile Name") },
                    placeholder = { Text("e.g. Smooth Survival") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Minecraft Version (1.13+ LWJGL 3)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(availableVersions) { ver ->
                        val javaMajor = MinecraftVersion.parseOrNull(ver)?.requiredJavaMajor ?: 21
                        FilterChip(
                            selected = version == ver,
                            onClick = { version = ver },
                            label = { Text("$ver (J$javaMajor)") }
                        )
                    }
                }
                Text("Loader", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ModLoader.entries.forEach { item ->
                        FilterChip(
                            selected = loader == item,
                            onClick = { loader = item },
                            label = { Text(item.displayName) }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(onClick = { onCreate(name.ifBlank { "Minecraft $version" }, version, loader) }) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
