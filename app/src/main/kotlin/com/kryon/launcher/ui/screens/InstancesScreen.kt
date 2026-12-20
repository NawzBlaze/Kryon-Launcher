package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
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
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.AlertDialog
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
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
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.InstalledResource
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.ModVersion
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.ServerEngine
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.core.runtime.RemoteFriend
import com.kryon.launcher.core.runtime.RemoteStartProtocol
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.ServerPhase
import com.kryon.launcher.ui.ServerProfileEntry
import com.kryon.launcher.ui.ServerWorldEntry
import com.kryon.launcher.ui.SyncBackup
import com.kryon.launcher.ui.components.SkinFullBodyPreview
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun InstancesScreen(
    state: KryonUiState,
    installProgress: InstallProgress?,
    onSelectInstance: (String) -> Unit,
    onCreateInstance: (String, String, ModLoader) -> Unit,
    onRenameInstance: (String, String) -> Unit,
    onDeleteInstance: (String) -> Unit,
    onToggleMod: (String) -> Unit,
    onRequestModVersions: (InstalledResource) -> Unit,
    onChangeModVersion: (InstalledResource, String) -> Unit,
    onDismissModVersions: () -> Unit,
    onApplyPreset: (PerformanceTier) -> Unit,
    onOpenDiscover: () -> Unit,
    onPlayInstance: () -> Unit,
    onLaunchGameSurface: (LaunchSpec, String?) -> Unit,
    onInstallJre: (Int) -> Unit,
    onDismissLaunchPreview: () -> Unit,
    onBlockedPlay: () -> Unit = {},
    onStartServer: (copyWorld: Boolean) -> Unit = {},
    onStopServer: () -> Unit = {},
    onSyncCheck: (String) -> Unit = {},
    onSyncRestore: (String) -> Unit = {},
    onSnapshotNow: () -> Unit = {},
    onToggleRemoteStart: (Boolean) -> Unit = {},
    onUpdateServerMotd: (String) -> Unit = {},
    serverEngine: ServerEngine = ServerEngine.VANILLA,
    onUpdateServerEngine: (ServerEngine) -> Unit = {},
    serverCrossplay: Boolean = false,
    onUpdateServerCrossplay: (Boolean) -> Unit = {},
    serverVersionBridge: Boolean = false,
    onUpdateServerVersionBridge: (Boolean) -> Unit = {},
    onPickWorld: (String?, String?) -> Unit = { _, _ -> },
    listWorlds: suspend (String) -> List<ServerWorldEntry> = { emptyList() },
    onToggleRemoteFriend: (String, Boolean) -> Unit = { _, _ -> },
    onRemoteStart: (String, String) -> Unit = { _, _ -> }
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var showServerDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<MinecraftInstance?>(null) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val active = state.activeInstance
    val plan = state.optimizationPlan
    // Real per-tier numbers for the profile chips: the old hardcoded labels ("Potato
    // ≤30 FPS", "Low 75%") contradicted the actual plan (60 FPS, 55%) and made every
    // profile look broken. Recompute from the optimizer so the chips can never drift.
    val chipDevice = state.deviceProfile ?: DeviceProfile()
    val chipMcVersion = active?.minecraftVersion
    val chipLoader = active?.modLoader ?: ModLoader.FABRIC
    val tierChipPlans = remember(chipDevice, chipMcVersion, chipLoader) {
        PerformanceTier.entries.associateWith { tier ->
            PotatoOptimizer.buildPlanForTier(
                device = chipDevice,
                tier = tier,
                modLoader = chipLoader,
                instanceVersion = chipMcVersion
            )
        }
    }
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
        item(key = "personalGreeting", contentType = "personalGreeting") {
            Column(
                modifier = Modifier.padding(top = 5.dp, bottom = 1.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                val playerName = state.activeAccount?.username
                    ?.takeIf { it.isNotBlank() && !it.equals("Player", ignoreCase = true) }
                Text(
                    text = if (playerName != null) "WELCOME BACK, ${playerName.uppercase()}" else "WELCOME BACK",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Your worlds, your way.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Pick up where you left off.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Personal world card
        item(key = "hero", contentType = "hero") {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(
                        Brush.linearGradient(
                            colors = listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.surface,
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.65f)
                            )
                        )
                    )
                    .border(
                        1.2.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.35f),
                        RoundedCornerShape(24.dp)
                    )
                    .padding(18.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                            Text(
                                text = "CURRENT WORLD PROFILE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                            )
                            Text(
                                text = if (active != null) {
                                    "${active.minecraftVersion}  ·  ${active.modLoader.displayName}"
                                } else "Nothing selected yet",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        if (active != null) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                IconButton(
                                    onClick = { renameTarget = active },
                                    enabled = !actionsLocked
                                ) {
                                    Icon(
                                        Icons.Default.Edit,
                                        contentDescription = "Rename profile ${active.name}",
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                                    )
                                }
                                if (state.instances.size > 1) {
                                    IconButton(
                                        onClick = { pendingDeleteId = active.id },
                                        enabled = !actionsLocked
                                    ) {
                                        Icon(
                                            Icons.Default.DeleteOutline,
                                            contentDescription = "Delete profile ${active.name}",
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.72f)
                                        )
                                    }
                                }
                            }
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Column(
                            modifier = Modifier.weight(1f),
                            verticalArrangement = Arrangement.spacedBy(5.dp)
                        ) {
                            Text(
                                text = active?.name ?: "Create your first profile",
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (active != null) {
                                    "${plan?.tier?.displayName ?: "Balanced"} settings  ·  ${active.settings.resolutionScalePercent}% render scale"
                                } else {
                                    "Keep versions, mods and settings in their own place."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.76f)
                            )
                        }
                        SkinFullBodyPreview(
                            localFilePath = state.activeSkin?.localFilePath,
                            model = state.activeSkin?.model ?: SkinModel.CLASSIC,
                            height = 118.dp
                        )
                    }

                    if (installProgress != null) {
                        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            Text(
                                text = "${installProgress.stage}  ·  ${installProgress.completed}/${installProgress.total}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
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
                                    .clip(CircleShape),
                                color = MaterialTheme.colorScheme.secondary,
                                trackColor = MaterialTheme.colorScheme.onPrimaryContainer.copy(alpha = 0.16f)
                            )
                        }
                    }

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        StatusChip(
                            label = if (hasMatchingJava) {
                                "Java $requiredJavaForActive ready"
                            } else {
                                "Java $requiredJavaForActive needed — tap to install"
                            },
                            ready = hasMatchingJava,
                            onClick = if (hasMatchingJava || actionsLocked) {
                                null
                            } else {
                                { onInstallJre(requiredJavaForActive) }
                            }
                        )
                        StatusChip(
                            label = if (state.isEngineReady) {
                                "Engine ready"
                            } else {
                                "Engine needed — tap to install"
                            },
                            ready = state.isEngineReady,
                            onClick = if (state.isEngineReady || actionsLocked) {
                                null
                            } else {
                                { onInstallJre(requiredJavaForActive) }
                            }
                        )
                        StatusChip(
                            label = "${state.instanceMods.count { it.enabled }} active mods",
                            ready = state.instanceMods.any { it.enabled }
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        // Two clear instance actions only — Explore lives in the bottom
                        // nav, and world import/export moved to Settings → Worlds so the
                        // hero card stops cramming four clipped buttons into one row.
                        Button(
                            onClick = onPlayInstance,
                            enabled = active != null && !actionsLocked,
                            shape = RoundedCornerShape(15.dp),
                            contentPadding = PaddingValues(vertical = 15.dp),
                            modifier = Modifier
                                .weight(1.6f)
                                .height(52.dp)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(21.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = if (installProgress != null) "Preparing" else "Play world",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                        // Local server (Batch 11 S1): host this instance's world on-device.
                        OutlinedButton(
                            onClick = { showServerDialog = true },
                            enabled = active != null && !actionsLocked,
                            shape = RoundedCornerShape(15.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(52.dp)
                        ) {
                            Icon(Icons.Default.Computer, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "Server",
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1
                            )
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
                        text = "Performance profile",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Tunes memory, graphics and render distance for your phone. FPS is never capped.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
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
                                .semantics {
                                    role = Role.RadioButton
                                    contentDescription = "${tier.displayName} performance preset"
                                }
                                .clickable(enabled = !actionsLocked) { onApplyPreset(tier) }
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
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = tierChipPlans[tier]?.let { t ->
                                        if (t.targetFpsCap >= 260) {
                                            "${t.resolutionScalePercent}% • No FPS cap"
                                        } else {
                                            "${t.resolutionScalePercent}% • ≤${t.targetFpsCap} FPS"
                                        }
                                    } ?: "—",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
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
                    Text("Your worlds", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    TextButton(
                        onClick = { showCreateDialog = true },
                        enabled = !actionsLocked
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New profile", fontWeight = FontWeight.SemiBold)
                    }
                }

                LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(state.instances, key = { it.id }, contentType = { "profileChip" }) { instance ->
                        val isSelected = instance.id == active?.id
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                            modifier = Modifier
                                .width(164.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .border(
                                    width = if (isSelected) 1.5.dp else 1.dp,
                                    color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.35f),
                                    shape = RoundedCornerShape(14.dp)
                                )
                                .clickable(enabled = !actionsLocked) { onSelectInstance(instance.id) }
                                .animateItem()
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
                                    color = MaterialTheme.colorScheme.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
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
                    Text("Installed mods (${state.instanceMods.size})", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                }
                TextButton(onClick = onOpenDiscover) {
                    Text("Explore mods →", fontWeight = FontWeight.SemiBold)
                }
            }

            if (state.instanceMods.isEmpty() && active != null) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("No mods here yet", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                        Text(
                            text = "Explore releases for Minecraft ${active.minecraftVersion}. Check each mod's loader and dependencies before installing.",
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
                            text = buildString {
                                append(if (mod.enabled) "Active" else "Disabled")
                                if (mod.version.isNotBlank()) append(" • ${mod.version}")
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = if (mod.enabled) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (mod.modrinthProjectId != null) {
                        TextButton(
                            onClick = { onRequestModVersions(mod) },
                            enabled = !actionsLocked
                        ) {
                            Text("Versions")
                        }
                    }
                    Switch(
                        checked = mod.enabled,
                        onCheckedChange = { onToggleMod(mod.fileName) },
                        enabled = !actionsLocked
                    )
                }
            }
        }
    }

    state.modVersionTarget?.let { target ->
        AlertDialog(
            onDismissRequest = onDismissModVersions,
            title = { Text("Choose ${target.title} version", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "Compatible with Minecraft ${active?.minecraftVersion ?: "current profile"} • ${active?.modLoader?.displayName ?: "loader"}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    when {
                        state.isLoadingModVersions -> {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                            Text("Loading compatible releases…", style = MaterialTheme.typography.bodySmall)
                        }
                        state.availableModVersions.isEmpty() -> {
                            Text(
                                "No compatible Modrinth releases were found for this profile.",
                                style = MaterialTheme.typography.bodyMedium
                            )
                        }
                        else -> {
                            LazyColumn(
                                modifier = Modifier.height(300.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp)
                            ) {
                                items(state.availableModVersions, key = { it.id }) { version ->
                                    val isCurrent = version.versionNumber == target.version
                                    Surface(
                                        shape = RoundedCornerShape(12.dp),
                                        color = MaterialTheme.colorScheme.surface,
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Row(
                                            modifier = Modifier.padding(10.dp),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                                            verticalAlignment = Alignment.CenterVertically
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    version.versionNumber,
                                                    fontWeight = FontWeight.SemiBold,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (version.name.isNotBlank() && version.name != version.versionNumber) {
                                                    Text(
                                                        version.name,
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                                Text(
                                                    version.gameVersions.joinToString().ifBlank { "Compatible release" },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                                )
                                            }
                                            TextButton(
                                                onClick = { onChangeModVersion(target, version.id) },
                                                enabled = !actionsLocked && !isCurrent
                                            ) {
                                                Text(if (isCurrent) "Current" else "Install")
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                    if (state.isInstallingItem) {
                        Text("Applying selected version…", style = MaterialTheme.typography.labelSmall)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismissModVersions, enabled = !state.isBusyOperation) {
                    Text("Close")
                }
            }
        )
    }

    if (showServerDialog && active != null) {
        LocalServerDialog(
            instanceName = active.name,
            phase = state.serverPhase,
            message = state.serverMessage,
            address = state.serverAddress,
            log = state.serverLog,
            tightMemory = (state.deviceProfile?.totalRamMb ?: 8192) <= 3000,
            syncPath = state.serverSyncPath,
            syncStatus = state.syncStatus,
            syncBackups = state.syncBackups,
            syncBusy = state.syncBusy,
            remoteStartEnabled = state.remoteStartEnabled,
            remoteGateState = state.remoteGateState,
            onStart = onStartServer,
            onStop = onStopServer,
            onSyncCheck = onSyncCheck,
            onSyncRestore = onSyncRestore,
            onSnapshotNow = onSnapshotNow,
            onToggleRemoteStart = onToggleRemoteStart,
            onRemoteStart = onRemoteStart,
            serverMotd = active.settings.serverMotd,
            onUpdateServerMotd = onUpdateServerMotd,
            serverEngine = active.settings.serverEngine,
            onUpdateServerEngine = onUpdateServerEngine,
            serverCrossplay = active.settings.serverCrossplay,
            onUpdateServerCrossplay = onUpdateServerCrossplay,
            serverVersionBridge = active.settings.serverVersionBridge,
            onUpdateServerVersionBridge = onUpdateServerVersionBridge,
            serverWorldInstanceId = active.settings.serverWorldInstanceId,
            serverWorldName = active.settings.serverWorldName,
            onPickWorld = onPickWorld,
            listWorlds = listWorlds,
            pickerProfiles = state.instances.map {
                ServerProfileEntry(it.id, it.name, it.minecraftVersion)
            },
            remoteFriends = state.remoteFriends,
            onToggleRemoteFriend = onToggleRemoteFriend,
            onDismiss = { showServerDialog = false }
        )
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

    renameTarget?.let { target ->
        var draftName by remember(target.id) { mutableStateOf(target.name) }
        AlertDialog(
            onDismissRequest = { renameTarget = null },
            title = { Text("Rename profile", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Give this world a name that means something to you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = draftName,
                        onValueChange = { draftName = it.take(32) },
                        label = { Text("Profile name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        onRenameInstance(target.id, draftName)
                        renameTarget = null
                    },
                    enabled = draftName.isNotBlank() && draftName.trim() != target.name
                ) {
                    Text("Save name")
                }
            },
            dismissButton = {
                TextButton(onClick = { renameTarget = null }) { Text("Cancel") }
            }
        )
    }

    pendingDeleteId?.let { delId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteId = null },
            title = { Text("Delete profile?", fontWeight = FontWeight.Bold) },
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

@Composable
private fun StatusChip(label: String, ready: Boolean, onClick: (() -> Unit)? = null) {
    Surface(
        onClick = onClick ?: {},
        enabled = onClick != null,
        shape = CircleShape,
        color = if (ready) MaterialTheme.colorScheme.primary.copy(alpha = 0.16f) else MaterialTheme.colorScheme.surfaceVariant
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            color = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
private fun LaunchChecklistRow(label: String, ready: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = Icons.Default.CheckCircle,
            contentDescription = if (ready) "Ready" else "Missing",
            tint = if (ready) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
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
        title = { Text("Create a new profile", fontWeight = FontWeight.Bold) },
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

/**
 * Local server control sheet (Batch 11 S1): EULA + world-copy options when
 * idle, live address + share + stop while running, plain-language errors.
 */
@Composable
private fun LocalServerDialog(
    instanceName: String,
    phase: ServerPhase,
    message: String,
    address: String?,
    log: List<String>,
    tightMemory: Boolean,
    syncPath: String?,
    syncStatus: String?,
    syncBackups: List<SyncBackup>?,
    syncBusy: Boolean,
    remoteStartEnabled: Boolean,
    remoteGateState: String,
    onStart: (copyWorld: Boolean) -> Unit,
    onStop: () -> Unit,
    onSyncCheck: (String) -> Unit,
    onSyncRestore: (String) -> Unit,
    onSnapshotNow: () -> Unit,
    onToggleRemoteStart: (Boolean) -> Unit,
    onRemoteStart: (String, String) -> Unit,
    serverMotd: String,
    onUpdateServerMotd: (String) -> Unit,
    serverEngine: ServerEngine,
    onUpdateServerEngine: (ServerEngine) -> Unit,
    serverCrossplay: Boolean,
    onUpdateServerCrossplay: (Boolean) -> Unit,
    serverVersionBridge: Boolean,
    onUpdateServerVersionBridge: (Boolean) -> Unit,
    serverWorldInstanceId: String?,
    serverWorldName: String?,
    onPickWorld: (String?, String?) -> Unit,
    listWorlds: suspend (String) -> List<ServerWorldEntry>,
    pickerProfiles: List<ServerProfileEntry>,
    remoteFriends: List<RemoteFriend>,
    onToggleRemoteFriend: (String, Boolean) -> Unit,
    onDismiss: () -> Unit
) {
    var acceptEula by remember { mutableStateOf(false) }
    // Owner-chosen server name — persisted only if actually edited; applied at
    // next server start (server.properties is written during startup).
    var motdDraft by remember { mutableStateOf(serverMotd.ifBlank { "Kryon • $instanceName" }) }
    var motdTouched by remember { mutableStateOf(false) }
    fun persistMotd() {
        if (motdTouched) onUpdateServerMotd(motdDraft)
    }
    var copyWorld by remember { mutableStateOf(true) }
    var showSync by remember { mutableStateOf(false) }
    var syncTarget by remember { mutableStateOf("") }
    // Tap-to-copy feedback for the join address (the address is also
    // long-press selectable via SelectionContainer).
    var addressCopied by remember { mutableStateOf(false) }
    // World picker: 0 = closed, 1 = choose profile, 2 = choose world.
    var pickerStage by remember { mutableStateOf(0) }
    var pickedProfileId by remember { mutableStateOf<String?>(null) }
    var pickedProfileName by remember { mutableStateOf("") }
    var worldOptions by remember { mutableStateOf<List<ServerWorldEntry>>(emptyList()) }
    LaunchedEffect(pickerStage, pickedProfileId) {
        val profileId = pickedProfileId
        worldOptions = if (pickerStage == 2 && profileId != null) {
            listWorlds(profileId)
        } else {
            emptyList()
        }
    }
    val context = LocalContext.current
    val busy = phase == ServerPhase.PREPARING || phase == ServerPhase.STOPPING

    fun backupLabel(backup: SyncBackup): String {
        val date = SimpleDateFormat("dd MMM, HH:mm", Locale.getDefault()).format(Date(backup.createdMs))
        val size = if (backup.sizeBytes >= 1024L * 1024L) {
            "%.1f MB".format(backup.sizeBytes / 1024.0 / 1024.0)
        } else {
            "${backup.sizeBytes / 1024} KB"
        }
        return "$date · $size"
    }

    AlertDialog(
        onDismissRequest = { if (!busy) { persistMotd(); onDismiss() } },
        title = {
            Column {
                Text(
                    text = when (phase) {
                        ServerPhase.RUNNING -> "Server running"
                        ServerPhase.PREPARING -> "Preparing server…"
                        ServerPhase.STOPPING -> "Stopping server…"
                        ServerPhase.ERROR -> "Server error"
                        ServerPhase.IDLE -> "Local Server"
                    },
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = instanceName,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                when (phase) {
                    ServerPhase.IDLE, ServerPhase.ERROR -> {
                        Text(
                            text = "How it works: tap Start server — friends on the same WiFi then join in Minecraft: Multiplayer → Direct Connection.",
                            style = MaterialTheme.typography.bodySmall
                        )
                        OutlinedTextField(
                            value = motdDraft,
                            onValueChange = { motdDraft = it.take(48); motdTouched = true },
                            label = { Text("Server name (friends see this)") },
                            supportingText = { Text("Shown in Multiplayer · applies at next start") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        // Engine + plugin features — the "server ke features"
                        // section: Paper unlocks crossplay and version bridging.
                        Text(
                            text = "Server type",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { onUpdateServerEngine(ServerEngine.VANILLA) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (serverEngine == ServerEngine.VANILLA) "✓ Vanilla" else "Vanilla",
                                    maxLines = 1
                                )
                            }
                            OutlinedButton(
                                onClick = { onUpdateServerEngine(ServerEngine.PAPER) },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(
                                    text = if (serverEngine == ServerEngine.PAPER) "✓ Paper (plugins)" else "Paper (plugins)",
                                    maxLines = 1
                                )
                            }
                        }
                        if (serverEngine == ServerEngine.PAPER) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = "Crossplay", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "Bedrock players on phone & console join — installs Geyser + Floodgate",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = serverCrossplay,
                                    onCheckedChange = onUpdateServerCrossplay
                                )
                            }
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(text = "Version bridge", style = MaterialTheme.typography.bodySmall)
                                    Text(
                                        text = "Older & newer Minecraft versions join — installs ViaVersion + ViaBackwards",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = serverVersionBridge,
                                    onCheckedChange = onUpdateServerVersionBridge
                                )
                            }
                        } else {
                            Text(
                                text = "Switch to Paper for crossplay, ViaVersion and other plugins.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Current world choice — "Start server" opens the picker
                        // (profile → world) so the owner always chooses which
                        // world friends join.
                        Text(
                            text = "World: " + when {
                                serverWorldInstanceId == null -> "this profile's latest world"
                                serverWorldName == null -> "a fresh new world"
                                else -> serverWorldName
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                        if (phase == ServerPhase.ERROR) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        if (tightMemory) {
                            Text(
                                text = "⚠3 GB or less: play-while-hosting is tight — older MC versions host much lighter.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        // S3 remote start: user opt-in for the MQTT gate.
                        if (phase == ServerPhase.IDLE) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "Remote start",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                    Text(
                                        text = when (remoteGateState) {
                                            "connected" -> "ON — friends can start it from their phone"
                                            "connecting" -> "Connecting to the internet…"
                                            "reconnecting" -> "Reconnecting…"
                                            else -> "OFF — only you can start it from this screen"
                                        },
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                Switch(
                                    checked = remoteStartEnabled,
                                    onCheckedChange = onToggleRemoteStart
                                )
                            }
                            // Per-friend start restriction: every device that has
                            // talked to the gate shows up here; toggle = allow/deny
                            // start+stop (status stays readable for all).
                            if (remoteStartEnabled && remoteFriends.isNotEmpty()) {
                                Column(modifier = Modifier.fillMaxWidth()) {
                                    Text(
                                        text = "Phones that can start the server:",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    remoteFriends.forEach { friend ->
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            modifier = Modifier.fillMaxWidth()
                                        ) {
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = friend.name,
                                                    style = MaterialTheme.typography.bodySmall,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (!friend.allowed) {
                                                    Text(
                                                        text = "Blocked — can't start or stop",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = MaterialTheme.colorScheme.error
                                                    )
                                                }
                                            }
                                            Switch(
                                                checked = friend.allowed,
                                                onCheckedChange = { onToggleRemoteFriend(friend.fid, it) }
                                            )
                                        }
                                    }
                                }
                            }
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = acceptEula, onCheckedChange = { acceptEula = it })
                            Text(
                                text = "I accept the Minecraft EULA",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = copyWorld, onCheckedChange = { copyWorld = it })
                            Text(
                                text = "Copy my latest singleplayer world",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                        if (phase == ServerPhase.IDLE && message.isNotBlank()) {
                            Text(
                                text = message,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        // Friend side of KRYONSYNC/1 (SERVER_ARCHITECTURE §3.4):
                        // one paste field, no key juggling.
                        if (phase == ServerPhase.IDLE) {
                            TextButton(onClick = { showSync = !showSync }) {
                                Text(
                                    if (showSync) "Hide backup restore"
                                    else "Join a friend's server (or restore their backup)…"
                                )
                            }
                            if (showSync) {
                                OutlinedTextField(
                                    value = syncTarget,
                                    onValueChange = { syncTarget = it },
                                    singleLine = true,
                                    label = { Text("Friend's invite link") },
                                    placeholder = { Text("192.168.1.5:25566/<token>") },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Button(
                                    onClick = { onSyncCheck(syncTarget) },
                                    enabled = !syncBusy && syncTarget.isNotBlank(),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(if (syncBusy) "Working…" else "Check for backups")
                                }
                                syncBackups?.forEach { backup ->
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clickable(enabled = !syncBusy) { onSyncRestore(backup.name) }
                                            .padding(vertical = 2.dp)
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = backup.name,
                                                style = MaterialTheme.typography.labelSmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            Text(
                                                text = backupLabel(backup),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            text = "Restore",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                }
                                syncStatus?.let { status ->
                                    Text(
                                        text = status,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                                // S3: ask the owner's gate (MQTT) to boot the server.
                                if (syncTarget.isNotBlank()) {
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        OutlinedButton(
                                            onClick = { onRemoteStart(syncTarget, RemoteStartProtocol.OP_START) },
                                            enabled = !syncBusy,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(text = "Start their server", maxLines = 1)
                                        }
                                        OutlinedButton(
                                            onClick = { onRemoteStart(syncTarget, RemoteStartProtocol.OP_STATUS) },
                                            enabled = !syncBusy,
                                            modifier = Modifier.weight(1f)
                                        ) {
                                            Text(text = "Check status", maxLines = 1)
                                        }
                                    }
                                }
                            }
                        }
                    }
                    ServerPhase.PREPARING, ServerPhase.STOPPING -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Text(text = message, style = MaterialTheme.typography.bodySmall)
                        }
                        if (phase == ServerPhase.PREPARING) {
                            OutlinedButton(
                                onClick = onStop,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = "Cancel start", maxLines = 1)
                            }
                        }
                    }
                    ServerPhase.RUNNING -> {
                        Text(
                            text = "Friends join with:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        // Selectable text + tap-to-copy: the address is the one
                        // thing friends actually need, so make it trivial to grab.
                        SelectionContainer {
                            Text(
                                text = address ?: "…detecting address",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable(enabled = address != null) {
                                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                        cm?.setPrimaryClip(
                                            ClipData.newPlainText("KryonServerAddress", address ?: "")
                                        )
                                        addressCopied = true
                                    }
                            )
                        }
                        if (addressCopied) {
                            LaunchedEffect(addressCopied) {
                                delay(1500)
                                addressCopied = false
                            }
                            Text(
                                text = "✓ Copied — friends paste it in Minecraft: Multiplayer → Direct Connection",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            text = "Both devices on the same WiFi — not a hotspot, not a VPN.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        syncPath?.let { path ->
                            Text(
                                text = "World backup & restore link: $path",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "Saved automatically — friends don't need it to join.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = {
                                    val shareText = buildString {
                                        append("Join my Kryon server: $address")
                                        append("\n(Join on the same WiFi network)")
                                        syncPath?.let { append("\nWorld backup & restore link: $it") }
                                    }
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_TEXT, shareText)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(send, "Share server address"))
                                    }
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = "Share", maxLines = 1)
                            }
                            Button(
                                onClick = onStop,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(text = "Stop", maxLines = 1)
                            }
                        }
                        if (syncPath != null) {
                            OutlinedButton(
                                onClick = onSnapshotNow,
                                enabled = !syncBusy,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = if (syncBusy) "Snapshotting…" else "Snapshot world now",
                                    maxLines = 1
                                )
                            }
                        }
                        if (log.isNotEmpty()) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = "Log",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                TextButton(onClick = {
                                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                    cm?.setPrimaryClip(
                                        ClipData.newPlainText("KryonServerLog", log.joinToString("\n"))
                                    )
                                }) {
                                    Text(text = "Copy", style = MaterialTheme.typography.labelSmall)
                                }
                            }
                            // Auto-scroll to the newest line: the console is only
                            // useful if the tail is what you're looking at.
                            val logScroll = rememberLazyListState()
                            val visibleLog = log.takeLast(20)
                            LaunchedEffect(visibleLog.size) {
                                if (visibleLog.isNotEmpty()) {
                                    logScroll.animateScrollToItem(visibleLog.size - 1)
                                }
                            }
                            LazyColumn(
                                state = logScroll,
                                modifier = Modifier.height(110.dp)
                            ) {
                                items(visibleLog) { line ->
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            when (phase) {
                ServerPhase.IDLE, ServerPhase.ERROR -> Button(
                    // World picker first (profile → world → start), so the owner
                    // always says WHICH world friends are joining.
                    onClick = { persistMotd(); pickerStage = 1 },
                    enabled = acceptEula
                ) {
                    Text(text = "Start server")
                }
                else -> {}
            }
        },
        dismissButton = {
            if (!busy) {
                TextButton(onClick = { persistMotd(); onDismiss() }) { Text(text = "Close") }
            }
        },
        properties = DialogProperties(
            dismissOnBackPress = !busy,
            dismissOnClickOutside = !busy
        )
    )

    // ---- World picker (profile → world → start) ----
    if (pickerStage > 0) {
        AlertDialog(
            onDismissRequest = { pickerStage = 0 },
            title = {
                Text(
                    text = if (pickerStage == 1) "Which profile has the world?" else "Which world to host?",
                    fontWeight = FontWeight.Bold
                )
            },
            text = {
                when (pickerStage) {
                    1 -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Pick the profile that holds the world you want friends to join.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        pickerProfiles.forEach { profile ->
                            OutlinedButton(
                                onClick = {
                                    pickedProfileId = profile.id
                                    pickedProfileName = profile.name
                                    pickerStage = 2
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = "${profile.name} · ${profile.mcVersion}", maxLines = 1)
                            }
                        }
                        if (pickerProfiles.isEmpty()) {
                            Text(
                                text = "No profiles found.",
                                style = MaterialTheme.typography.bodySmall
                            )
                        }
                    }
                    else -> Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "Worlds in $pickedProfileName:",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        worldOptions.forEach { world ->
                            OutlinedButton(
                                onClick = {
                                    onPickWorld(pickedProfileId, world.name)
                                    pickerStage = 0
                                    onStart(copyWorld)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(text = world.name, maxLines = 1)
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                onPickWorld(pickedProfileId, null)
                                pickerStage = 0
                                onStart(copyWorld)
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = if (worldOptions.isEmpty()) "Create a fresh world" else "Fresh new world…",
                                maxLines = 1
                            )
                        }
                        if (worldOptions.isEmpty()) {
                            Text(
                                text = "This profile has no saved worlds yet.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { pickerStage = 0 }) { Text(text = "Cancel") }
            }
        )
    }
}
