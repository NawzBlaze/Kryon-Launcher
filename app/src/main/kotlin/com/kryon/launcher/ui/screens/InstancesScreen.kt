package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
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
import android.net.Uri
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
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.SportsEsports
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
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.animation.AnimatedVisibility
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
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.ui.KryonPacks
import com.kryon.launcher.ui.KryonUiState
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
    onApplyPack: (String) -> Unit,
    onImportMrpack: (Uri) -> Unit,
    onOpenDiscover: () -> Unit,
    onPlayInstance: () -> Unit,
    onPvpModeChange: (Boolean) -> Unit,
    onPvpSmartAimChange: (Boolean) -> Unit,
    onPvpControlsChange: (Boolean) -> Unit,
    onPvpHudChange: (Boolean) -> Unit,
    onPvpHudRead: () -> Boolean,
    onPvpSensitivityChange: (Float) -> Unit,
    onPvpSensitivityRead: () -> Float,
    onLaunchGameSurface: (LaunchSpec, String?) -> Unit,
    onInstallJre: (Int) -> Unit,
    onDismissLaunchPreview: () -> Unit,
    onBlockedPlay: () -> Unit = {},
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<MinecraftInstance?>(null) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val active = state.activeInstance

    val mrpackPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) onImportMrpack(uri)
    }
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
                    }
                }
            }
        }

        // ── PVP MODE: first-class combat feature — top slot, right under the
        // hero card. Never in Quick Actions (standing design rule).
        if (active != null) {
            item(key = "pvp", contentType = "pvp") {
                PvpModeCard(
                    active = active,
                    installProgress = installProgress,
                    onModeChange = onPvpModeChange,
                    onSmartAimChange = onPvpSmartAimChange,
                    onControlsChange = onPvpControlsChange,
                    onHudChange = onPvpHudChange,
                    readHud = onPvpHudRead,
                    onSensitivityChange = onPvpSensitivityChange,
                    readSensitivity = onPvpSensitivityRead,
                    onApplyPack = onApplyPack,
                    onPlayInstance = onPlayInstance
                )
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

        // Mod packs (Phase 1): curated one-tap installs + .mrpack import —
        // the pack page from docs/ROADMAP.md, in the instance flow.
        item(key = "packs", contentType = "packs") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Default.Extension,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = "Mod packs",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                }
                Text(
                    text = "Curated one-tap setups for this profile. Every mod is checked against your " +
                        "Minecraft version — anything that doesn't fit is skipped, never forced.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (active == null) {
                    Text(
                        text = "Pick a profile on the Play screen first.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    KryonPacks.forInstance(active.minecraftVersion, active.modLoader)
                        .filter { pack -> pack.entries.isNotEmpty() }
                        .forEach { pack ->
                            Surface(
                                shape = RoundedCornerShape(14.dp),
                                color = MaterialTheme.colorScheme.surfaceVariant,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Column(
                                    modifier = Modifier.padding(12.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Text(pack.title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        pack.tagline,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    Text(
                                        pack.fixes,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f)
                                    )
                                    Button(
                                        onClick = { onApplyPack(pack.id) },
                                        enabled = !actionsLocked,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier.fillMaxWidth()
                                    ) {
                                        Text("Apply pack (${pack.entries.size} mods)", fontWeight = FontWeight.SemiBold)
                                    }
                                }
                            }
                        }
                    OutlinedButton(
                        onClick = {
                            mrpackPicker.launch(
                                arrayOf("application/zip", "application/octet-stream", "application/x-zip-compressed")
                            )
                        },
                        enabled = !actionsLocked,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Import .mrpack file...", fontWeight = FontWeight.SemiBold)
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
 * PVP Mode card — the launcher's first-class combat feature. Master switch,
 * smart-aim engine toggle, controls preset, PVP HUD, aim sensitivity (written
 * straight to the profile's options.txt so the snap math matches the game's
 * own curve), the curated PVP pack, and a fight-ready Play button.
 */
@Composable
private fun PvpModeCard(
    active: MinecraftInstance?,
    installProgress: InstallProgress?,
    onModeChange: (Boolean) -> Unit,
    onSmartAimChange: (Boolean) -> Unit,
    onControlsChange: (Boolean) -> Unit,
    onHudChange: (Boolean) -> Unit,
    readHud: () -> Boolean,
    onSensitivityChange: (Float) -> Unit,
    readSensitivity: () -> Float,
    onApplyPack: (String) -> Unit,
    onPlayInstance: () -> Unit
) {
    val settings = active?.settings
    val enabled = settings?.pvpMode == true
    var expanded by remember(active?.id, enabled) { mutableStateOf(enabled) }
    var sensitivity by remember(active?.id) { mutableStateOf(readSensitivity()) }
    var hudOn by remember(active?.id) { mutableStateOf(readHud()) }

    Surface(
        shape = RoundedCornerShape(22.dp),
        color = if (enabled) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceVariant,
        border = if (enabled) BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary) else null,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Default.SportsEsports,
                    contentDescription = null,
                    tint = if (enabled) MaterialTheme.colorScheme.primary
                    else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(26.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "PVP MODE",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = if (enabled) {
                            "Combat controls armed — hold a button, tap the target."
                        } else {
                            "Hold Attack + tap anywhere: aim snaps and the hit lands. " +
                                "Off keeps normal survival controls untouched."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = enabled,
                    onCheckedChange = {
                        onModeChange(it)
                        expanded = it
                    }
                )
            }

            AnimatedVisibility(visible = expanded && enabled) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    PvpSettingRow(
                        title = "Smart aim",
                        subtitle = "Hold Attack or Place, tap anywhere — aim snaps to that spot and the hit/place lands there.",
                        checked = settings?.pvpSmartAim ?: true,
                        onCheckedChange = onSmartAimChange
                    )
                    PvpSettingRow(
                        title = "Left-side controls",
                        subtitle = "Attack & Place move to the left and grow to 1.2x (joystick flips right).",
                        checked = settings?.pvpControlsPreset ?: true,
                        onCheckedChange = onControlsChange
                    )
                    PvpSettingRow(
                        title = "PVP HUD",
                        subtitle = "Keystrokes, CPS and live FPS overlay in-game.",
                        checked = hudOn,
                        onCheckedChange = {
                            onHudChange(it)
                            hudOn = readHud()
                        }
                    )

                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "Aim sensitivity",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "${(sensitivity * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Slider(
                            value = sensitivity,
                            onValueChange = { sensitivity = it },
                            onValueChangeFinished = { onSensitivityChange(sensitivity) },
                            valueRange = 0.15f..1.0f,
                            steps = 16
                        )
                        Text(
                            text = "Minecraft's own mouse curve — the tap-snap follows it exactly.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onApplyPack("pvp") },
                            enabled = active != null,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.Extension, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("PVP pack", maxLines = 1)
                        }
                        Button(
                            onClick = onPlayInstance,
                            enabled = active != null && installProgress == null,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(17.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(if (installProgress != null) "Preparing" else "Fight", maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PvpSettingRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.width(10.dp))
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}
