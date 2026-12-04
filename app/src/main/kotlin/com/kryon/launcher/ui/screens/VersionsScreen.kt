package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.theme.KryonTokens

/**
 * "Instances" destination, following the Stitch `instances_version_manager_mobile` screen:
 * a title with a New Instance action, a dense list of instances (thumbnail, name, mono
 * version · modloader line, and the heap each one is configured with), then a Runtime Settings
 * panel.
 *
 * Everything is wired to real state: the heap badge is `InstanceSettings.maxMemoryMb`, the Java
 * line comes from the version's real `requiredJavaMajor` and the installed JRE list, and the
 * renderer buttons write `InstanceSettings.renderer`. No play-time or ping figures are shown
 * because the launcher does not record them.
 */
@Composable
fun VersionsScreen(
    state: KryonUiState,
    installProgress: InstallProgress?,
    onSelectInstance: (String) -> Unit,
    onCreateInstance: (String, String, com.kryon.launcher.core.model.ModLoader) -> Unit,
    onDeleteInstance: (String) -> Unit,
    onUpdateRenderer: (RendererBackend, Int, Int) -> Unit,
    onPlayInstance: () -> Unit,
    onOpenControls: () -> Unit
) {
    // See KryonTokens.accentFor: fixed dark-surface accents are invisible on the light presets.
    val accentIce = KryonTokens.accent(KryonTokens.Accent.ICE)
    val accentWarning = KryonTokens.accent(KryonTokens.Accent.WARNING)

    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val active = state.activeInstance
    val actionsLocked = state.isBusyOperation || installProgress != null

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(
            start = KryonTokens.GutterMd,
            end = KryonTokens.GutterMd,
            top = KryonTokens.GutterSm,
            bottom = KryonTokens.GutterLg
        ),
        verticalArrangement = Arrangement.spacedBy(KryonTokens.GutterSm)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Instances",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Button(
                    onClick = { showCreateDialog = true },
                    enabled = !actionsLocked,
                    shape = RoundedCornerShape(50),
                    contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd, vertical = 8.dp)
                ) {
                    Icon(
                        Icons.Default.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text("New Instance", fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
        }

        if (state.instances.isEmpty()) {
            item(key = "empty") {
                Panel {
                    Text(
                        text = "No instances yet",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Create an instance to pick a Minecraft version and modloader. " +
                            "A vanilla 1.21.1 instance is created the first time you launch Kryon.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(state.instances, key = { it.id }, contentType = { "instanceRow" }) { instance ->
            InstanceRow(
                instance = instance,
                isActive = instance.id == active?.id,
                javaReady = instance.javaIsInstalled(state),
                actionsLocked = actionsLocked,
                onSelect = { onSelectInstance(instance.id) },
                onDelete = { pendingDeleteId = instance.id }
            )
        }

        active?.let { instance ->
            item(key = "runtime") {
                Panel {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Runtime Settings",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = instance.javaLabel(state),
                            style = MaterialTheme.typography.labelSmall,
                            fontFamily = FontFamily.Monospace,
                            color = KryonTokens.AccentAmethyst,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Spacer(Modifier.height(KryonTokens.GutterSm))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(
                            text = "Heap (-Xmx)",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = "${instance.settings.maxMemoryMb} MB",
                            style = MaterialTheme.typography.labelMedium,
                            fontFamily = FontFamily.Monospace,
                            fontWeight = FontWeight.Bold,
                            color = accentIce
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Adjust the heap in Controls → Memory, Display & Controls.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    Spacer(Modifier.height(KryonTokens.GutterSm))
                    Text(
                        text = "Graphics renderer",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterXs)) {
                        RendererBackend.entries.forEach { backend ->
                            val chosen = instance.settings.renderer == backend
                            Surface(
                                shape = RoundedCornerShape(KryonTokens.CornerDefault),
                                color = if (chosen) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.surfaceVariant
                                },
                                modifier = Modifier
                                    .weight(1f)
                                    .clip(RoundedCornerShape(KryonTokens.CornerDefault))
                                    .clickable(enabled = !actionsLocked) {
                                        onUpdateRenderer(
                                            backend,
                                            instance.settings.resolutionScalePercent,
                                            instance.settings.maxMemoryMb
                                        )
                                    }
                                    .semantics {
                                        selected = chosen
                                        contentDescription = "${backend.displayName} renderer"
                                    }
                            ) {
                                Box(
                                    modifier = Modifier.padding(vertical = 9.dp),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text(
                                        text = backend.telemetryLabel(),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        maxLines = 1,
                                        color = if (chosen) {
                                            MaterialTheme.colorScheme.onPrimary
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }

                    Spacer(Modifier.height(KryonTokens.GutterSm))
                    Row(horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterSm)) {
                        Button(
                            onClick = onPlayInstance,
                            enabled = !actionsLocked,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd, vertical = 10.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(
                                Icons.Default.PlayArrow,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = if (installProgress != null) "Preparing..." else "Launch",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        OutlinedButton(
                            onClick = onOpenControls,
                            shape = RoundedCornerShape(50),
                            contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd, vertical = 10.dp)
                        ) {
                            Text("Controls", fontWeight = FontWeight.SemiBold, maxLines = 1)
                        }
                    }
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateInstanceDialog(
            availableVersions = state.availableMcVersions,
            // Default to the version the optimiser currently suggests, which is the same default
            // the Play screen uses; the user can still pick any version in the dialog.
            suggestedVersion = state.optimizationPlan?.suggestedMcVersion
                ?: state.availableMcVersions.firstOrNull().orEmpty(),
            onDismiss = { showCreateDialog = false },
            onCreate = { name, version, loader ->
                showCreateDialog = false
                onCreateInstance(name, version, loader)
            }
        )
    }

    pendingDeleteId?.let { id ->
        val instance = state.instances.find { it.id == id }
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete instance?", fontWeight = FontWeight.Bold) },
            text = {
                Text(
                    "This permanently deletes \"${instance?.name ?: id}\" including its mods, " +
                        "configs and worlds."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        pendingDeleteId = null
                        onDeleteInstance(id)
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingDeleteId = null }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun InstanceRow(
    instance: MinecraftInstance,
    isActive: Boolean,
    javaReady: Boolean,
    actionsLocked: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    // Own composition scope: the caller's local vals are not in scope here.
    val accentIce = KryonTokens.accent(KryonTokens.Accent.ICE)
    val accentWarning = KryonTokens.accent(KryonTokens.Accent.WARNING)
    Surface(
        shape = RoundedCornerShape(KryonTokens.CornerMd),
        color = if (isActive) {
            MaterialTheme.colorScheme.surfaceVariant
        } else {
            MaterialTheme.colorScheme.surface
        },
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KryonTokens.CornerMd))
            .border(
                width = if (isActive) KryonTokens.FocusRingDp else KryonTokens.HairlineDp,
                color = if (isActive) {
                    accentIce
                } else {
                    MaterialTheme.colorScheme.outline.copy(alpha = 0.35f)
                },
                shape = RoundedCornerShape(KryonTokens.CornerMd)
            )
            .clickable(enabled = !actionsLocked) { onSelect() }
            .semantics {
                selected = isActive
                contentDescription = buildString {
                    append(instance.name)
                    append(", Minecraft ").append(instance.minecraftVersion)
                    append(", ").append(instance.modLoader.displayName)
                    append(", ").append(instance.settings.maxMemoryMb).append(" megabytes heap")
                    if (isActive) append(", active")
                    if (!javaReady) append(", Java runtime missing")
                }
            }
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(KryonTokens.GutterSm),
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.foundation.Image(
                painter = androidx.compose.ui.res.painterResource(
                    id = com.kryon.launcher.R.drawable.kryon_hero_fallback
                ),
                contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = Modifier
                    .width(64.dp)
                    .height(48.dp)
                    .clip(RoundedCornerShape(KryonTokens.CornerSm))
            )
            Spacer(Modifier.width(KryonTokens.GutterSm))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = instance.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    text = "${instance.minecraftVersion} · ${instance.modLoader.displayName}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    color = if (isActive) {
                        accentIce
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (!javaReady) {
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "Java ${instance.requiredJavaMajor()} runtime not installed",
                        style = MaterialTheme.typography.labelSmall,
                        color = accentWarning,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
            Spacer(Modifier.width(KryonTokens.GutterXs))
            Surface(
                shape = RoundedCornerShape(KryonTokens.CornerSm),
                color = if (isActive) {
                    MaterialTheme.colorScheme.primary
                } else {
                    MaterialTheme.colorScheme.surfaceVariant
                }
            ) {
                Text(
                    text = "${instance.settings.maxMemoryMb} MB",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.Bold,
                    color = if (isActive) {
                        MaterialTheme.colorScheme.onPrimary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    maxLines = 1
                )
            }
            IconButton(onClick = onDelete, enabled = !actionsLocked) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "Delete ${instance.name}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

/** Shared obsidian panel used by the Instances screen. */
@Composable
private fun Panel(content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(KryonTokens.CornerMd))
            .background(MaterialTheme.colorScheme.surface)
            .border(
                KryonTokens.HairlineDp,
                MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                RoundedCornerShape(KryonTokens.CornerMd)
            )
            .padding(KryonTokens.GutterMd),
        content = content
    )
}

private fun MinecraftInstance.requiredJavaMajor(): Int =
    MinecraftVersion.parseOrNull(minecraftVersion)?.requiredJavaMajor ?: 21

private fun MinecraftInstance.javaIsInstalled(state: KryonUiState): Boolean {
    val required = requiredJavaMajor()
    return state.installedJres.any { JavaRuntimeCompatibility.isMajorCompatible(it.majorVersion, required) }
}

private fun MinecraftInstance.javaLabel(state: KryonUiState): String {
    val required = requiredJavaMajor()
    return if (javaIsInstalled(state)) "Java $required installed" else "Java $required needed"
}
