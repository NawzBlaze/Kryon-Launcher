package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import android.net.Uri
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.ProfileNaming
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.KryonPrimaryButton
import com.kryon.launcher.core.modplatform.ModHealthScanner
import com.kryon.launcher.ui.components.ModHealthCard
import com.kryon.launcher.ui.components.PerformanceCard
import com.kryon.launcher.ui.components.SkinFullBodyPreview
import com.kryon.launcher.ui.theme.KryonSpacing
import com.kryon.launcher.ui.theme.KryonStatus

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
    onBrowseModpacks: () -> Unit,
    onImportMrpack: (Uri) -> Unit,
    onOpenDiscover: () -> Unit,
    onPlayInstance: () -> Unit,
    onLaunchGameSurface: (LaunchSpec, String?) -> Unit,
    onInstallJre: (Int) -> Unit,
    onCancelRuntimeSetup: () -> Unit,
    onDismissLaunchPreview: () -> Unit,
    onStartAnyway: () -> Unit,
    onDismissLaunchVeto: () -> Unit,
    onBlockedPlay: () -> Unit = {},
    onApplyPerformanceAdvice: () -> Unit = {},
    onRerunBenchmark: () -> Unit = {},
    onFixModIssues: () -> Unit = {},
    modFixUndoAvailable: Boolean = false,
    onUndoModFix: () -> Unit = {},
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
        contentPadding = PaddingValues(
            horizontal = KryonSpacing.lg,
            vertical = KryonSpacing.sm
        ),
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
                    text = "Your profiles, your way.",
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

        // I-10: one vocabulary. "Profile" is the launchable unit; "World" means a
        // saves/ folder and only appears under Settings → Worlds.
        // I-8: switching world used to sit below the hero, a tier matrix and three
        // create buttons, so the most common action on the screen was the hardest to
        // reach. The switcher is now the first thing under the greeting.
        item(key = "profiles", contentType = "profiles") {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Your profiles", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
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
                                text = "CURRENT PROFILE",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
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
                                        tint = MaterialTheme.colorScheme.onPrimaryContainer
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
                                            tint = MaterialTheme.colorScheme.onPrimaryContainer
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
                                    // The plan's scale, not the slider's: the interface can force
                                    // the surface up (GuiScaleResolver), and printing the raw
                                    // setting made the card disagree with the session it described.
                                    "${plan?.tier?.displayName ?: "Balanced"} settings  ·  " +
                                        "${plan?.resolutionScalePercent ?: active.settings.resolutionScalePercent}% render scale"
                                } else {
                                    "Keep versions, mods and settings in their own place."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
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
                            // The runtime managers report MB and % in the status text; show it
                            // rather than a bare "completed/total" file counter that said nothing
                            // about how much of a ~250 MB download was left.
                            Text(
                                text = state.statusBanner?.takeIf { it.isNotBlank() }
                                    ?: "${installProgress.stage}  ·  ${installProgress.completed}/${installProgress.total}",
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
                            if (state.isDownloadingRuntime) {
                                TextButton(
                                    onClick = onCancelRuntimeSetup,
                                    modifier = Modifier.heightIn(min = 40.dp)
                                ) {
                                    Text(
                                        "Cancel setup",
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        style = MaterialTheme.typography.labelMedium
                                    )
                                }
                            }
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

                    state.adaptiveProfile?.let { adaptive ->
                        Text(
                            text = "Adaptive: ${adaptive.gpuSummary} · start ${adaptive.initialScalePercent}% · DRS floor ${adaptive.minScalePercent}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        // Two clear instance actions only — Explore lives in the bottom
                        // nav, and world import/export moved to Settings → Worlds so the
                        // hero card stops cramming four clipped buttons into one row.
                        KryonPrimaryButton(
                            onClick = onPlayInstance,
                            enabled = active != null && !actionsLocked,
                            modifier = Modifier.weight(1.6f)
                        ) {
                            Icon(Icons.Default.PlayArrow, contentDescription = null, modifier = Modifier.size(21.dp))
                            Spacer(Modifier.width(7.dp))
                            Text(
                                text = if (installProgress != null) "Preparing" else "Play",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }

        // 4-Tier Phone Performance Switcher
        // Measured performance + the one next step. Sits directly under the
        // play card because "is it fast now?" is the question every FPS fix
        // raises, and the benchmark data already existed — nothing read it.
        // Crash-risk warnings sit above everything else on the screen: a
        // duplicate jar makes the next launch fail before any FPS tuning
        // matters. Renders nothing when the folder is healthy.
        item(key = "modHealth", contentType = "modHealth") {
            // The repair disables jars; while that can still be undone, say so where the
            // issue was. (Audit §9: the button used to be one-way.)
            if (modFixUndoAvailable) {
                ModFixUndoRow(onUndo = onUndoModFix)
            }
            ModHealthCard(issues = state.modIssues, onFix = onFixModIssues)
        }

        item(key = "perfCard", contentType = "perfCard") {
            PerformanceCard(
                report = state.activeBenchmark,
                advice = state.performanceAdvice,
                onApplyAdvice = onApplyPerformanceAdvice,
                onRerun = onRerunBenchmark,
                autoQualityLine = state.autoQualityLine
            )
        }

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
                                    text = tierChipPlans[tier]?.let { "${it.resolutionScalePercent}%" } ?: "—",
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.9f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                                Text(
                                    text = tierChipPlans[tier]?.let { t ->
                                        if (t.targetFpsCap >= 260) "Uncapped" else "≤${t.targetFpsCap} FPS"
                                    } ?: "—",
                                    style = MaterialTheme.typography.labelSmall,
                                    maxLines = 1,
                                    color = if (selected) {
                                        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.75f)
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }

        // Mod packs: browse, create a plain profile, or import a .mrpack file.
        // Every one of these builds its own profile from the pack's index, so none of them
        // needs a profile to be selected first — the old import installed into whatever was
        // active and then complained that the loader was wrong.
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
                    text = "A pack always becomes its own profile, with the Minecraft version " +
                        "and loader it asks for — nothing is installed into a profile you " +
                        "already play.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (active == null) {
                    Text(
                        text = "You do not need a profile first — the pack brings its own.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                OutlinedButton(
                    onClick = onBrowseModpacks,
                    enabled = !actionsLocked,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Browse mod packs", fontWeight = FontWeight.SemiBold)
                }
                OutlinedButton(
                    onClick = { showCreateDialog = true },
                    enabled = !actionsLocked,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text("Create a profile", fontWeight = FontWeight.SemiBold)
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
                    Text("Import a pack file (.mrpack)", fontWeight = FontWeight.SemiBold)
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
                                // I-12: a hard 300 dp made the dialog overflow on short
                                // screens and at large font scales; a maximum keeps the last
                                // row reachable.
                                modifier = Modifier.heightIn(max = 300.dp),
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
                                                    // I-11: a mod that supports 1.13 → 26.x printed
                                                    // every version in the row.
                                                    version.gameVersions.joinToString().ifBlank { "Compatible release" },
                                                    style = MaterialTheme.typography.labelSmall,
                                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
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
                // I-13: Back already dismissed this dialog mid-install, so the visible button
                // refused what the gesture allowed. Both now do the same (safe) thing.
                TextButton(onClick = onDismissModVersions) {
                    Text("Close")
                }
            }
        )
    }

    if (showCreateDialog) {
        CreateInstanceDialog(
            availableVersions = state.availableMcVersions,
            suggestedVersion = plan?.suggestedMcVersion ?: "1.21.1",
            existingNames = state.instances.map { it.name },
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

    // Memory verdict: the launcher refuses a launch it knows cannot reach the title
    // screen, and shows the numbers instead of a native "JVM Exit (1)".
    state.launchVeto?.let { verdict ->
        AlertDialog(
            onDismissRequest = onDismissLaunchVeto,
            title = { Text("Not enough memory", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(verdict, style = MaterialTheme.typography.bodySmall)
                    Text(
                        text = "Starting anyway is allowed — it will most likely exit at the " +
                            "loading screen. Close apps first if you want a real chance.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = onStartAnyway) { Text("Start anyway") }
            },
            dismissButton = {
                TextButton(onClick = onDismissLaunchVeto) { Text("Cancel") }
            }
        )
    }

    // Launch Checklist Dialog — never fakes readiness
    state.launchPreviewSpec?.let { spec ->
        val jliPath = state.readyLibJliPath
        val engineReady = state.isEngineReady
        val allReady = jliPath != null && engineReady
        AlertDialog(
            // Downloads are cancellable now, so the dialog never needs to trap Back
            // or outside taps: dismissing only closes the checklist, and the hero card
            // keeps showing progress with its own Cancel setup button.
            onDismissRequest = onDismissLaunchPreview,
            properties = DialogProperties(
                dismissOnClickOutside = true,
                dismissOnBackPress = true
            ),
            title = { Text(if (allReady) "Ready to Play!" else "Runtime Setup Required", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    LaunchChecklistRow("Minecraft ${active?.minecraftVersion ?: ""} & Libraries", true)
                    LaunchChecklistRow("Java ${spec.requiredJavaMajor} Runtime (${state.deviceProfile?.primaryAbi ?: ""})", jliPath != null)
                    LaunchChecklistRow("LWJGL ${spec.lwjglVersion} & ${spec.activeRenderer.displayName}", engineReady)
                    // The card under this dialog says "missing dependency" while the dialog
                    // says "Ready to Play!", which is exactly how a warning stops being
                    // read. Java/engine readiness is not the whole checklist: a missing
                    // Fabric dependency can end the session after it starts.
                    val pendingModIssues = state.modIssues.count {
                        it.severity == ModHealthScanner.Severity.BLOCKER ||
                            it.installSlugs.isNotEmpty() ||
                            it.disableFileNames.isNotEmpty()
                    }
                    if (pendingModIssues > 0) {
                        Text(
                            text = "$pendingModIssues mod issue(s) below can end this session. " +
                                "The Fix button on that card repairs them in one tap.",
                            style = MaterialTheme.typography.labelSmall,
                            color = KryonStatus.warning
                        )
                    }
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
                                "It needs an internet connection and about 250 MB for Java and the engine, " +
                                "plus roughly 650 MB for the base game on your first Play (about 900 MB total).",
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
                if (state.isDownloadingRuntime) {
                    TextButton(onClick = onCancelRuntimeSetup) { Text("Cancel setup") }
                } else if (allReady) {
                    Button(onClick = { onLaunchGameSurface(spec, jliPath) }) {
                        Text("Start Game")
                    }
                } else {
                    // No dead "disabled" primary button that looks broken: explain instead.
                    TextButton(onClick = { onBlockedPlay() }) {
                        Text("Why can't I play yet?")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = onDismissLaunchPreview) {
                    Text(if (state.isDownloadingRuntime) "Close" else "Cancel")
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

/** Longest profile name the create dialog accepts (see audit I-15). */
private const val PROFILE_NAME_MAX = 32

@Composable
private fun CreateInstanceDialog(
    availableVersions: List<String>,
    suggestedVersion: String,
    existingNames: List<String>,
    onDismiss: () -> Unit,
    onCreate: (String, String, ModLoader) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(suggestedVersion) }
    var loader by remember { mutableStateOf(ModLoader.FABRIC) }
    // I-14: the optimizer's suggestion can be a version the manifest does not list (its
    // default is 1.21.1 and the manifest loads a moment later). Create then built a
    // profile for a version no chip showed, and the install failed afterwards.
    val selectedVersion = availableVersions.firstOrNull { it == version } ?: availableVersions.firstOrNull()

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create a new profile", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    // I-15: names were unbounded. 32 characters is a full line at the
                    // largest font scale the list has to survive.
                    onValueChange = { if (it.length <= PROFILE_NAME_MAX) name = it },
                    label = { Text("Profile Name") },
                    placeholder = { Text("e.g. Smooth Survival") },
                    singleLine = true,
                    supportingText = { Text("${name.length}/$PROFILE_NAME_MAX") },
                    modifier = Modifier.fillMaxWidth()
                )
                Text("Minecraft Version (1.13+ — LWJGL 3 engine)", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                if (availableVersions.isEmpty()) {
                    // Never a silent empty row: say why there is nothing to pick.
                    Text(
                        text = "Loading the available versions…",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        items(availableVersions) { ver ->
                            val javaMajor = MinecraftVersion.parseOrNull(ver)?.requiredJavaMajor ?: 21
                            FilterChip(
                                selected = selectedVersion == ver,
                                onClick = { version = ver },
                                label = { Text("$ver (J$javaMajor)") }
                            )
                        }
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
                Text(
                    text = "1.7.10, 1.8.9 and 1.12.2 need LWJGL 2 natives the arm64 engine " +
                        "doesn't ship, so they can't start here. 1.13+ works.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val target = selectedVersion ?: return@Button
                    // I-15: two profiles with one name produced two identical tiles; the
                    // naming helper that already de-duplicates packs is reused here.
                    val finalName = ProfileNaming.unique(
                        name.ifBlank { "Minecraft $target" },
                        existingNames
                    )
                    onCreate(finalName, target, loader)
                },
                // I-14: nothing to install without a version.
                enabled = selectedVersion != null
            ) {
                Text("Create")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

/**
 * "Undo the repair" row shown on the Play screen after a mod fix disabled files.
 *
 * Closing the loop matters more than the styling: the fix card disappears as soon as the
 * folder is healthy, so without this row the only way back was the mods list.
 */
@Composable
private fun ModFixUndoRow(onUndo: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "Mod files were disabled to fix a conflict.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            TextButton(
                onClick = onUndo,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Undo")
            }
        }
    }
}
