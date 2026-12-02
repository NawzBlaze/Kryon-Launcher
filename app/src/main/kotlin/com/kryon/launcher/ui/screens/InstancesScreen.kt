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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.performance.PotatoBoostCatalog
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.ui.KryonUiState

@Composable
fun InstancesScreen(
    state: KryonUiState,
    installProgress: InstallProgress?,
    onSelectInstance: (String) -> Unit,
    onCreateInstance: (String, String, ModLoader) -> Unit,
    onDeleteInstance: (String) -> Unit,
    onToggleMod: (String) -> Unit,
    onInstallPotatoBoost: () -> Unit,
    onApplyPreset: (PerformanceTier) -> Unit,
    onOpenDiscover: () -> Unit,
    onPlayInstance: () -> Unit,
    onLaunchGameSurface: (LaunchSpec, String?) -> Unit,
    onInstallJre: (Int) -> Unit,
    onDismissLaunchPreview: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val active = state.activeInstance
    val plan = state.optimizationPlan
    val primary = MaterialTheme.colorScheme.primary
    val secondary = MaterialTheme.colorScheme.secondary
    val heroBorderBrush = remember(primary, secondary) {
        Brush.horizontalGradient(listOf(primary, secondary))
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Futuristic Gaming Hero Play Console
        item(key = "hero", contentType = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(MaterialTheme.colorScheme.surface)
                    .border(1.5.dp, heroBorderBrush, RoundedCornerShape(22.dp))
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Surface(
                                color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                                shape = CircleShape
                            ) {
                                Text(
                                    text = if (active != null) {
                                        "${active.minecraftVersion} • ${active.modLoader.displayName}"
                                    } else "Ready",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = active?.name ?: "Create a Profile",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onBackground,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            state.deviceProfile?.let { dev ->
                                if (plan != null) {
                                    Text(
                                        text = "${dev.deviceName} • ${dev.totalRamMb / 1024} GB RAM → ${plan.recommendedMaxMemoryMb} MB • ${plan.resolutionScalePercent}% • ${plan.targetFpsCap} FPS",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                        }

                        if (active != null && state.instances.size > 1) {
                            IconButton(onClick = { pendingDeleteId = active.id }) {
                                Icon(
                                    Icons.Default.DeleteOutline,
                                    contentDescription = "Delete Profile",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }

                    // Isolated Progress Bar (recomposes only here on 200ms ticks!)
                    if (installProgress != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${installProgress.stage} (${installProgress.completed}/${installProgress.total})",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.SemiBold
                            )
                            val fraction = if (installProgress.total > 0) {
                                (installProgress.completed.toFloat() / installProgress.total.toFloat()).coerceIn(0f, 1f)
                            } else 0f
                            LinearProgressIndicator(
                                progress = { fraction },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(6.dp)
                                    .clip(CircleShape)
                            )
                        }
                    }

                    // Status Chips Row (Java • Engine • FPS Boost)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        StatusChip(
                            label = if (state.installedJres.isNotEmpty()) "Java ✓" else "Java needed",
                            ready = state.installedJres.isNotEmpty()
                        )
                        StatusChip(
                            label = if (state.isEngineReady) "Engine ✓" else "Engine needed",
                            ready = state.isEngineReady
                        )
                        StatusChip(
                            label = "${state.instanceMods.count { it.enabled }} Mods",
                            ready = state.instanceMods.any { it.enabled }
                        )
                    }

                    // Primary Actions
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onPlayInstance,
                            enabled = active != null && installProgress == null,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 14.dp),
                            modifier = Modifier.weight(1.35f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = if (installProgress != null) "Preparing..." else "PLAY",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }

                        OutlinedButton(
                            onClick = onInstallPotatoBoost,
                            enabled = active != null && !state.isInstallingItem,
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(vertical = 14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (active?.settings?.potatoBoostApplied == true) {
                                    MaterialTheme.colorScheme.tertiary
                                } else {
                                    MaterialTheme.colorScheme.onBackground
                                }
                            ),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (state.isInstallingItem) {
                                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(6.dp))
                                Text("Boosting...", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                            } else {
                                Icon(
                                    imageVector = if (active?.settings?.potatoBoostApplied == true) Icons.Default.CheckCircle else Icons.Default.Bolt,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = if (active?.settings?.potatoBoostApplied == true) "Boosted" else "Boost FPS",
                                    style = MaterialTheme.typography.labelLarge,
                                    fontWeight = FontWeight.Bold
                                )
                            }
                        }
                    }
                }
            }
        }

        // 4-Tier Phone Performance Switcher
        item(key = "perf", contentType = "perf") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Speed,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Phone Performance Mode",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PerformanceTier.entries.forEach { tier ->
                        val selected = plan?.tier == tier
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier
                                .weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .clickable { onApplyPreset(tier) }
                        ) {
                            Column(
                                modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = when (tier) {
                                        PerformanceTier.POTATO -> "Potato"
                                        PerformanceTier.LOW -> "Low"
                                        PerformanceTier.BALANCED -> "Balanced"
                                        PerformanceTier.HIGH -> "High"
                                    },
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 1
                                )
                                Text(
                                    text = when (tier) {
                                        PerformanceTier.POTATO -> "30 FPS"
                                        PerformanceTier.LOW -> "75% • 60"
                                        PerformanceTier.BALANCED -> "100% • 60"
                                        PerformanceTier.HIGH -> "Shaders"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.85f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.75f)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Profiles Carousel
        item(key = "profiles", contentType = "profiles") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Your Profiles", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    TextButton(onClick = { showCreateDialog = true }) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Profile", fontWeight = FontWeight.SemiBold)
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.instances, key = { it.id }, contentType = { "profileChip" }) { instance ->
                        val isSelected = instance.id == active?.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .width(156.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable { onSelectInstance(instance.id) }
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Text(
                                    text = instance.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = "${instance.minecraftVersion} • ${instance.modLoader.displayName}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }
                    }
                }
            }
        }

        // Installed Mods Quick Toggle List
        item(key = "modsHeader", contentType = "modsHeader") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Extension, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Mods (${state.instanceMods.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onOpenDiscover) {
                    Text("Browse Mods →", fontWeight = FontWeight.SemiBold)
                }
            }

            if (state.instanceMods.isEmpty() && active != null) {
                val boostCount = PotatoBoostCatalog.forLoaderAndVersion(active.modLoader, active.minecraftVersion).size
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("No mods installed yet", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = if (boostCount > 0) {
                                "Tap 'Boost FPS' above to auto-install $boostCount optimization mods for MC ${active.minecraftVersion}."
                            } else {
                                "Use Fabric loader or tap Browse Mods to install packs."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        items(state.instanceMods, key = { it.fileName }, contentType = { "modRow" }) { mod ->
            Surface(
                shape = RoundedCornerShape(14.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(mod.title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            text = if (mod.enabled) "Active" else "Disabled",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (mod.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = mod.enabled, onCheckedChange = { onToggleMod(mod.fileName) })
                }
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

    // Delete Confirmation Dialog
    pendingDeleteId?.let { delId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete Profile?", fontWeight = FontWeight.Bold) },
            text = { Text("This deletes all mods, configs, and worlds inside this profile.") },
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

    // Non-Dismissible Launch Checklist Dialog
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
            title = { Text(if (allReady) "Ready to Play!" else "Quick One-Time Setup", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LaunchChecklistRow("Minecraft ${active?.minecraftVersion ?: ""} & Mods", true)
                    LaunchChecklistRow("Java ${spec.requiredJavaMajor} Runtime", jliPath != null)
                    LaunchChecklistRow("LWJGL & GL4ES / MobileGlues Engine", engineReady)
                    if (!allReady) {
                        Text(
                            text = "Tap below once to download the missing open-source Java & Android 3D graphics engine.",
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
                                Text("Downloading Engine...")
                            } else {
                                Icon(Icons.Default.Download, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("1-Tap Download Game Engine")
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
                    Button(onClick = { onLaunchGameSurface(spec, jliPath) }) {
                        Text(if (allReady) "Start Game" else "Preview Controls")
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

@Composable
private fun StatusChip(label: String, ready: Boolean) {
    Surface(
        shape = CircleShape,
        color = if (ready) MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (ready) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun LaunchChecklistRow(label: String, ready: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = null,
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
private fun CreateInstanceDialog(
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
                Text("Minecraft Version", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(availableVersions) { ver ->
                        val minor = ver.split(".").getOrNull(1)?.toIntOrNull() ?: 21
                        val javaBadge = when {
                            minor >= 21 || (minor == 20 && ver.endsWith(".5") || ver.endsWith(".6")) -> "J21"
                            minor >= 17 -> "J17"
                            else -> "J8"
                        }
                        FilterChip(
                            selected = version == ver,
                            onClick = { version = ver },
                            label = { Text("$ver ($javaBadge)") }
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
