package com.kryon.launcher.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.core.performance.FrameStability
import com.kryon.launcher.core.performance.PerformanceDiagnosis
import com.kryon.launcher.core.instances.StorageCleaner
import com.kryon.launcher.core.performance.VideoDetailProfile
import com.kryon.launcher.core.performance.SpeedPreset
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.core.performance.PotatoMinecraftOptionsTuner
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.AdaptivePerformanceCard
import com.kryon.launcher.ui.components.MaxSpeedOffer
import com.kryon.launcher.ui.components.PerformanceCheckCard
import com.kryon.launcher.ui.components.PerformanceFeedbackCard
import com.kryon.launcher.ui.components.PerformanceFeedbackUi
import com.kryon.launcher.ui.components.SectionHeader
import com.kryon.launcher.ui.components.UserFeedbackCard
import com.kryon.launcher.ui.theme.toColorScheme
import kotlin.math.roundToInt

/**
 * Heap sizes move in 64 MB steps. The label and the save path must round the same way:
 * truncating one and rounding the other printed "960 MB" for a value saved as 1024 MB.
 */
private fun snapHeapMb(rawMb: Float): Int = ((rawMb.roundToInt() + 32) / 64) * 64

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    state: KryonUiState,
    onSelectTheme: (ThemePreset) -> Unit,
    onToggleReducedAnimations: (Boolean) -> Unit,
    onAddOfflineAccount: (String) -> Unit,
    onSignInElyBy: (String, String) -> Unit,
    onSelectAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onUpdateRenderer: (RendererBackend, Int, Int) -> Unit,
    onSelectRenderer: (RendererBackend) -> Unit = {},
    onUpdateSfpew: (Boolean) -> Unit = {},
    onUpdateInternalScaling: (Int) -> Unit = {},
    onUpdateSustainedPerformance: (Boolean) -> Unit = {},
    onUpdateGuiScale: (Int) -> Unit,
    onSetCompactInterface: (Boolean) -> Unit = {},
    onUpdateRenderDistance: (Int) -> Unit,
    onApplyShaderFpsPreset: () -> Unit,
    onTogglePotatoBoostAuto: (Boolean) -> Unit,
    onToggleCheatsOnLaunch: (Boolean) -> Unit,
    onSetFramePacing: (String) -> Unit,
    onSelectGraphicsQuality: (String) -> Unit = {},
    onOpenControlsEditor: () -> Unit,
    onInstallRecommendedJre: (Int) -> Unit,
    onImportLocalJreUri: (Uri) -> Unit,
    onImportRendererZipUri: (RendererBackend, Uri) -> Unit,
    onImportLwjglZipUri: (Uri) -> Unit,
    onImportWorld: (Uri, String) -> Unit,
    onExportWorld: (Uri, String) -> Unit,
    onSaveData: (Uri) -> Unit = {},
    onRestoreData: (Uri) -> Unit = {},
    onBackupWorld: () -> Unit = {},
    onRestoreBackup: (String) -> Unit = {},
    onDeleteBackup: (String) -> Unit = {},
    onRefreshStorage: () -> Unit = {},
    onCleanUpStorage: () -> Unit = {},
    onRefreshWorlds: () -> Unit = {},
    onBackupWorldNamed: (String) -> Unit = {},
    performanceCheck: List<PerformanceDiagnosis.Finding> = emptyList(),
    performanceFeedback: PerformanceFeedbackUi = PerformanceFeedbackUi(),
    onRefreshPerformanceFeedback: () -> Unit = {},
    onSendPerformanceFeedback: (String) -> Unit = {},
    onSharePerformanceFeedback: () -> Unit = {},
    onOpenUserFeedback: () -> Unit = {},
    onApplyMaxSpeedPreset: () -> Unit = {},
    onApplySharpPreset: () -> Unit = {},
    maxSpeedUndoAvailable: Boolean = false,
    onUndoMaxSpeedPreset: () -> Unit = {},
    usageTelemetryEnabled: Boolean = true,
    onToggleUsageTelemetry: (Boolean) -> Unit = {},
    dailyPerfTelemetryEnabled: Boolean = false,
    onToggleDailyPerfTelemetry: (Boolean) -> Unit = {},
    // I-2: owned by the caller (KryonRootApp) so the half-typed forms survive a tab
    // switch; the password stays here rather than in rememberSaveable, which would put
    // it in the saved-instance Bundle.
    scratch: SettingsScratch = remember { SettingsScratch() }
) {
    val jrePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onImportLocalJreUri(uri)
    }
    val uriHandler = LocalUriHandler.current
    // World import/export pickers — these live in Settings → Worlds (moved off the
    // Play hero card so every action has one sensible home).
    var worldImportTargetId by remember { mutableStateOf<String?>(null) }
    // Reference material lives in a dialog, not a seventh tab: nobody should
    // lose their place in Settings to read a version number.
    var showAboutDialog by remember { mutableStateOf(false) }
    var worldExportTargetId by remember { mutableStateOf<String?>(null) }
    // One-world backups: the list comes from the ViewModel (it owns the profile folder).
    var showWorldBackupPicker by remember { mutableStateOf(false) }
    var showCleanConfirm by remember { mutableStateOf(false) }
    val worldImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        val targetId = worldImportTargetId
        if (uri != null && targetId != null) onImportWorld(uri, targetId)
        worldImportTargetId = null
    }
    val worldExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        val targetId = worldExportTargetId
        if (uri != null && targetId != null) onExportWorld(uri, targetId)
        worldExportTargetId = null
    }
    val dataExportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri -> if (uri != null) onSaveData(uri) }
    val dataImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri -> if (uri != null) onRestoreData(uri) }
    // Profile sizes are walked on IO in the ViewModel; scan when Settings opens (the only
    // screen that shows them) instead of on every resume, which would cost a full walk of
    // every profile's mods folder after each game session.
    LaunchedEffect(Unit) { onRefreshStorage() }
    val lwjglPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onImportLwjglZipUri(uri)
    }
    val rendererPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val activeRenderer = state.activeInstance?.settings?.renderer
                ?.takeIf { it != RendererBackend.AUTO }
                ?: RendererBackend.MOBILE_GLUES
            onImportRendererZipUri(activeRenderer, uri)
        }
    }

    // I-31: a rotation collapsed the section and forgot it had been open.
    var showAdvanced by rememberSaveable { mutableStateOf(false) }
    var pendingRemoveAccountId by remember { mutableStateOf<String?>(null) }

    val activeInstance = state.activeInstance
    val maxHeapCeiling = state.deviceProfile?.let { PotatoOptimizer.safeDeviceHeapCeilingMb(it) } ?: 3072
    var scalePercent by remember(activeInstance?.id, activeInstance?.settings?.resolutionScalePercent) {
        mutableFloatStateOf((activeInstance?.settings?.resolutionScalePercent ?: 75).toFloat())
    }
    var heapMb by remember(activeInstance?.id, activeInstance?.settings?.maxMemoryMb) {
        mutableFloatStateOf((activeInstance?.settings?.maxMemoryMb ?: 1024).coerceIn(384, maxHeapCeiling).toFloat())
    }
    // The label and save path must use the same clamped value. A 32-bit
    // device can have a 700 MB ceiling; snapping 700 to 704 for the label
    // while saving 700 made the UI report a setting that was not saved.
    val savedHeapMb = snapHeapMb(heapMb).coerceIn(384, maxHeapCeiling)
    var renderDistance by remember(activeInstance?.id, activeInstance?.settings?.renderDistance) {
        mutableFloatStateOf((activeInstance?.settings?.renderDistance ?: 6).toFloat())
    }
    var selectedRenderer by remember(activeInstance?.id, activeInstance?.settings?.renderer) {
        mutableStateOf(activeInstance?.settings?.renderer ?: RendererBackend.AUTO)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier.padding(top = 4.dp, bottom = 2.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "YOUR SPACE",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Make it yours.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Accounts, appearance, controls and the engine behind your worlds.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Kryon 1.0: adaptive engine summary (GPU class, score, scale, thermal).
        item {
            AdaptivePerformanceCard(state.adaptiveProfile)
        }

        // Accounts Section
        item {
            SectionHeader("Accounts")
        }

        items(state.accounts, key = { it.id }) { account ->
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (account.isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onSelectAccount(account.id) }
                    .animateItem()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(account.username, fontWeight = FontWeight.Bold)
                        Text(
                            text = if (account.useAuthlibInjector) "${account.authType.displayName} • Authlib Enabled" else account.authType.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (account.needsReauthentication) {
                            Text(
                                text = "Session expired — sign in again to use this account. It cannot join online servers until then.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (account.isSelected) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Selected account", tint = MaterialTheme.colorScheme.primary)
                    }
                    if (state.accounts.size > 1) {
                        IconButton(onClick = { pendingRemoveAccountId = account.id }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove ${account.username}", tint = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Add Player Account", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)

                    // Microsoft sign-in is intentionally absent for now (removed in 0.7.7):
                    // Ely.by + Offline accounts are the supported paths until the MS flow
                    // is reworked. Do not reintroduce the device-code card without a fix.

                    Spacer(Modifier.height(4.dp))
                    OutlinedTextField(
                        value = scratch.offlineUsername,
                        onValueChange = { scratch.offlineUsername = it },
                        label = { Text("Offline Username") },
                        singleLine = true,
                        // I-30: a Minecraft name is ASCII, has no autocorrect and no
                        // capitalisation of its own — the system keyboard was rewriting it.
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Ascii,
                            autoCorrect = false,
                            capitalization = KeyboardCapitalization.None
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            if (scratch.offlineUsername.isNotBlank()) {
                                onAddOfflineAccount(scratch.offlineUsername)
                                scratch.offlineUsername = ""
                            }
                        },
                        enabled = scratch.offlineUsername.isNotBlank(),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Add Offline Account") }

                    Spacer(Modifier.height(4.dp))
                    Text("Sign in with Ely.by Account", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = scratch.elyLogin,
                        onValueChange = { scratch.elyLogin = it },
                        label = { Text("Email or Username") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Email,
                            autoCorrect = false,
                            capitalization = KeyboardCapitalization.None
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = scratch.elyPassword,
                        onValueChange = { scratch.elyPassword = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Password,
                            autoCorrect = false,
                            capitalization = KeyboardCapitalization.None
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = scratch.elyTwoFactor,
                        onValueChange = { scratch.elyTwoFactor = it },
                        label = { Text("2FA Code (if enabled)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.NumberPassword,
                            autoCorrect = false
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = {
                            // Ely.by Yggdrasil has no TOTP parameter: docs say to
                            // concatenate it onto the password as `password:token`.
                            val wirePassword = if (scratch.elyTwoFactor.isNotBlank()) {
                                "${scratch.elyPassword}:${scratch.elyTwoFactor.trim()}"
                            } else {
                                scratch.elyPassword
                            }
                            onSignInElyBy(scratch.elyLogin, wirePassword)
                            scratch.elyPassword = ""
                            scratch.elyTwoFactor = ""
                        },
                        enabled = scratch.elyLogin.isNotBlank() && scratch.elyPassword.isNotBlank() && !state.isBusyAuthOrSkin,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Sign in with Ely.by") }
                    // Account self-service lives on Ely.by's own site — surface it
                    // here instead of making users hunt for it (field report:
                    // "forget password wagera ka koi option bhi nahi hai").
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // I-45: TextButton content padding leaves a 40 dp box; these two
                        // are the only recovery routes for a locked-out account.
                        TextButton(
                            onClick = { uriHandler.openUri("https://account.ely.by/forgot-password") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Forgot password?", style = MaterialTheme.typography.labelMedium)
                        }
                        TextButton(
                            onClick = { uriHandler.openUri("https://account.ely.by/register") },
                            modifier = Modifier.heightIn(min = 48.dp)
                        ) {
                            Text("Create account", style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
        }

        // Visual Themes with Color Swatches
        item {
            SectionHeader("Appearance & Themes")
        }

        items(ThemePreset.entries) { preset ->
            val palette = preset.toColorScheme()
            val selected = state.themePreset == preset
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .border(
                        width = if (selected) 1.5.dp else 0.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(18.dp)
                    )
                    .clickable { onSelectTheme(preset) }
                    .animateItem()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Box(Modifier.size(16.dp).clip(CircleShape).background(palette.background).border(1.dp, palette.outline, CircleShape))
                        Box(Modifier.size(16.dp).clip(CircleShape).background(palette.primary))
                        Box(Modifier.size(16.dp).clip(CircleShape).background(palette.secondary))
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(preset.displayName, fontWeight = FontWeight.Bold)
                        Text(preset.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    if (selected) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Active Theme", tint = MaterialTheme.colorScheme.primary)
                    }
                }
            }
        }

        // KRY-C28: the reduced-animations preference. Persisted via KryonViewModel
        // ("reduced_anim") and consumed through LocalReducedAnimations by the shell,
        // so the toggle has a real, visible effect on potato devices.
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Reduced Launcher Animations", fontWeight = FontWeight.Bold)
                        Text(
                            "Skip screen transitions; saves GPU work on slow devices",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Switch(
                        checked = state.reducedAnimations,
                        onCheckedChange = { onToggleReducedAnimations(it) }
                    )
                }
            }
        }

        // ── Worlds: import / export (moved here from the Play hero card) ──
        item {
            SectionHeader("Worlds")
        }

        item {
            val activeWorld = state.activeInstance
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = activeWorld != null) {
                        worldImportTargetId = activeWorld?.id
                        worldImportLauncher.launch(null)
                    }
                    .animateItem()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.FolderOpen,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Import world", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (activeWorld != null) {
                                "Copy a world folder (it must contain level.dat) into ${activeWorld.name}"
                            } else {
                                "Pick a profile on the Play screen first"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            val activeWorld = state.activeInstance
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = activeWorld != null) {
                        val target = activeWorld ?: return@clickable
                        worldExportTargetId = target.id
                        worldExportLauncher.launch("${target.name.replace('/', '_')}-world.zip")
                    }
                    .animateItem()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Share,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Export world", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (activeWorld != null) {
                                "Save ${activeWorld.name}'s latest world as a .zip to share or back up"
                            } else {
                                "Pick a profile on the Play screen first"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            val activeProfile = state.activeInstance
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Save data / Restore data", fontWeight = FontWeight.Bold)
                    Text(
                        "Manual full-profile ZIP: worlds, mods, configs, resource/shader packs and profile settings. " +
                            "Choose a persistent folder such as Documents or Downloads so the backup survives uninstall. " +
                            "JRE, renderer packs, logs and cache are excluded. Close the game before saving.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            enabled = activeProfile != null && !state.isBusyOperation,
                            onClick = {
                                val name = activeProfile?.name?.replace('/', '_') ?: "profile"
                                dataExportLauncher.launch("$name-kryon-backup.zip")
                            }
                        ) { Text("Save data") }
                        OutlinedButton(
                            enabled = !state.isBusyOperation,
                            onClick = {
                                dataImportLauncher.launch(
                                    arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream")
                                )
                            }
                        ) { Text("Restore data") }
                    }
                    Text(
                        "Restore creates a new profile and never overwrites existing worlds. Nothing is uploaded or deleted automatically.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
        }

        // Wave 2: one-tap world backup + restore list for the active profile.
        item {
            val activeWorld = state.activeInstance
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = activeWorld != null) { onBackupWorld() }
                    .animateItem()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Backup,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Back up worlds", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (activeWorld != null) {
                                "Snapshot all of ${activeWorld.name}'s worlds (keeps the last 10)"
                            } else {
                                "Pick a profile on the Play screen first"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        item {
            val activeWorld = state.activeInstance
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable(enabled = activeWorld != null) {
                        onRefreshWorlds()
                        showWorldBackupPicker = true
                    }
                    .animateItem()
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Default.Backup,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Back up one world", fontWeight = FontWeight.Bold)
                        Text(
                            text = if (activeWorld != null) {
                                "Pick a single world of ${activeWorld.name} — cheaper than all of them"
                            } else {
                                "Pick a profile on the Play screen first"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Icon(
                        Icons.Default.KeyboardArrowRight,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (state.worldBackups.isNotEmpty()) {
            items(state.worldBackups, key = { it.fileName }) { backup ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().animateItem()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(backup.displayName, fontWeight = FontWeight.Bold)
                            Text(
                                text = "${backup.sizeBytes / 1024} KB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        TextButton(onClick = { onRestoreBackup(backup.fileName) }) {
                            Text("Restore")
                        }
                        TextButton(onClick = { onDeleteBackup(backup.fileName) }) {
                            Text("Delete")
                        }
                    }
                }
            }
        }

        // ── Storage: the profile's footprint, and one button for the junk ──
        item {
            SectionHeader("Storage")
        }

        item {
            val activeProfile = state.activeInstance
            // The footprint of THIS profile, not the sum: the rows below carry the sizes, so
            // the headline must not silently report every profile's megabytes as one profile's.
            val activeRow = state.profileStorage.firstOrNull { it.isActive }
            val usedMb = activeRow?.megabytes ?: (state.storageTotalBytes / (1024 * 1024))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth().animateItem()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = when {
                            activeProfile == null -> "Pick a profile on the Play screen first"
                            // Never print "0 MB" while the scan is still running.
                            activeRow == null -> "Measuring ${activeProfile.name}…"
                            else -> "${activeProfile.name} uses $usedMb MB"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "Old backups beyond the newest ${StorageCleaner.DEFAULT_KEEP_BACKUPS}, crash " +
                            "dumps, crash reports and rotated logs pile up over a few weeks and are " +
                            "safe to delete. Worlds, mods, configs and play settings are never touched.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (state.profileStorage.size > 1) {
                        Text(
                            text = "All profiles together: ${state.storageTotalBytes / (1024 * 1024)} MB",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Button(
                        // It deletes every backup past the kept count, plus crash reports and
                        // logs — with no undo. One tap used to be enough to lose eight worlds.
                        onClick = { showCleanConfirm = true },
                        enabled = activeProfile != null,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Free up space")
                    }
                }
            }
        }

        // Every profile's size, biggest first — one row each, no screen of its own.
        if (state.profileStorage.size > 1) {
            items(state.profileStorage, key = { "storage-" + it.instanceId }) { row ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth().animateItem()
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (row.isActive) "${row.name} (playing)" else row.name,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${row.megabytes} MB",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // Smooth UI, Memory & Resolution
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Memory, Display & Controls", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        "Memory for Minecraft: $savedHeapMb MB",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Bigger helps a large modpack load its world without running out; too big " +
                            "starves Android and makes everything slower. This device can safely " +
                            "give $maxHeapCeiling MB.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = heapMb,
                        onValueChange = { heapMb = it },
                        valueRange = 384f..maxHeapCeiling.toFloat()
                    )

                    Text("Game Resolution Scale: ${scalePercent.roundToInt()}%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Slider(
                        value = scalePercent,
                        onValueChange = { scalePercent = it },
                        // Matches the storage clamp (30–100%): weak devices can
                        // deliberately run at the 30% floor, where the Auto GUI
                        // plan also lands the comfort-sized interface.
                        valueRange = 30f..100f,
                        // 14 intermediate stops made the label read "44%"; 13 gives 30/35/40…100.
                        steps = 13
                    )
                    // There used to be a "Dynamic Resolution" switch here. It was
                    // removed when the launch path pinned DRS off entirely (each
                    // step resized the surface Minecraft takes its GUI size
                    // from, so inventories changed size mid-game). Since 1.3.18
                    // the band lock (GuiScaleResolver.sameGuiScaleFloorPercent)
                    // confines weak-tier DRS steps to the launch GUI size, so the
                    // resize is safe again and runs automatically on Potato/Low
                    // profiles — the slider above stays the ceiling it borrows
                    // down from, never above it.
                    Text(
                        "On Potato/Low phones Kryon also borrows resolution during heavy " +
                            "scenes — stepping down and back up inside the same GUI size, " +
                            "so your inventory never changes size mid-game. Lower the " +
                            "slider above for a permanently lighter session.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // Detail level: the half of the per-frame cost that resolution cannot
                    // buy back. On an entry GPU, Fancy graphics + full mipmaps + clouds at
                    // 60% scale runs slower than Fast graphics at 80% — and looks worse.
                    val qualitySetting = activeInstance?.settings?.graphicsQuality ?: "auto"
                    val resolvedQuality = VideoDetailProfile.resolve(
                        qualitySetting,
                        state.optimizationPlan?.tier
                    )
                    Text(
                        "Graphics detail: ${resolvedQuality.label}" +
                            if (qualitySetting == "auto") " (auto)" else "",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        resolvedQuality.blurb + " Written into the profile's options.txt on every " +
                            "launch, so an in-game change or a mod update cannot silently undo it.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "auto" to "Auto",
                            "performance" to "Performance",
                            "balanced" to "Balanced",
                            "quality" to "Quality"
                        ).forEach { (id, label) ->
                            if (qualitySetting == id) {
                                Button(onClick = { onSelectGraphicsQuality(id) }) { Text(label) }
                            } else {
                                OutlinedButton(onClick = { onSelectGraphicsQuality(id) }) { Text(label) }
                            }
                        }
                    }
                    val panelHz = state.deviceProfile?.refreshRateHz
                    val hasPanel = panelHz != null && panelHz in 30..240
                    val pacing = PotatoMinecraftOptionsTuner.FramePacing.fromId(
                        activeInstance?.settings?.framePacing
                    )
                    val pacingId = pacing.id
                    val storedFpsCap = activeInstance?.settings?.targetFpsCap
                        ?: FrameStability.MAX_CAP
                    val storedOverride = FrameStability.storedCapFor(storedFpsCap)
                    val effectivePacing = PotatoMinecraftOptionsTuner.effectiveFramePacing(
                        state.optimizationPlan?.tier,
                        pacing,
                        storedOverride
                    )
                    val uncapped = effectivePacing == PotatoMinecraftOptionsTuner.FramePacing.UNCAPPED
                    val peakCap = FrameStability.capFor(
                        panelHz ?: 0,
                        storedOverride,
                        uncapped = uncapped,
                        pacing = effectivePacing.id
                    )
                    // One line that states the launch behaviour and the mode, in the order a player
                    // asks: "how high can it go" then "what does that mode do".
                    Text(
                        "Frame rate: " + when {
                            uncapped -> "Uncapped / unlimited (260 sentinel) · vsync off"
                            pacingId == "peak" -> "Peak render ahead, up to $peakCap FPS · vsync off"
                            hasPanel -> "$panelHz FPS, your screen's rate · vsync on"
                            else -> "your screen's rate · vsync on"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    if (effectivePacing != pacing) {
                        Text(
                            "Potato launches its default Peak profile as unlimited so a 60 Hz panel " +
                                "does not silently become a 120 FPS cap. Choose Match display or a lower " +
                                "numeric cap to override it.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    Text(
                        "Peak FPS restores render-ahead behavior with vsync off. Match display pins " +
                            "the cap to the refresh rate with vsync on for the coolest run. Uncapped " +
                            "writes vanilla's unlimited sentinel and costs more heat and battery.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "A 60 Hz panel still presents at most 60 distinct frames per second. Peak and " +
                            "Uncapped can make the counter read higher; Match display keeps it at the " +
                            "panel rate. ${FrameStability.MAX_CAP} is vanilla's unlimited sentinel, not " +
                            "a numeric cap or a promise. When a measured session falls short, Kryon lowers detail and render distance " +
                            "for the next launch instead of adding more work.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        listOf(
                            "peak" to "Peak FPS",
                            "sync" to "Match display",
                            "uncapped" to "Uncapped"
                        ).forEach { (id, label) ->
                            if (pacingId == id) {
                                Button(onClick = { onSetFramePacing(id) }) { Text(label) }
                            } else {
                                OutlinedButton(onClick = { onSetFramePacing(id) }) { Text(label) }
                            }
                        }
                    }
                    val guiChoice = activeInstance?.settings?.guiScale ?: 0
                    val compactInterface = activeInstance?.settings?.compactInterface ?: false
                    Text(
                        text = when {
                            guiChoice != 0 -> "Inventory / GUI Scale: GUI $guiChoice"
                            compactInterface -> "Inventory / GUI Scale: Compact (largest, cheapest picture)"
                            else -> "Inventory / GUI Scale: Auto — your screen's own size"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        // The reason the inventory used to come out tiny, in the one place a
                        // player would look for the fix: Minecraft sizes its interface from the
                        // window it draws into, and Kryon draws into a reduced surface, so the
                        // two numbers — render scale and GUI scale — have to be planned together.
                        "Minecraft sizes its interface from the window it draws into, and the game " +
                            "is laid out from the screen's long side, so a low render scale can come " +
                            "out with visibly smaller menus. Kryon plans one render scale with the GUI " +
                            "scale that fits it, and moves the render scale only as far as your " +
                            "screen's own menu size needs — sometimes down (fewer pixels, same menus), " +
                            "sometimes up, to host the GUI size you picked. Compact normally keeps your " +
                            "slider exactly; on weak tiers a Potato GUI-reference correction can adjust " +
                            "it when Compact would make the menus smaller than Potato.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // The slider is the profile's choice; the plan is what the session runs.
                    // When they differ, say both, or the launcher looks like it ignored the
                    // slider (the "why is Potato at 60%" report).
                    val plannedScale = state.optimizationPlan?.resolutionScalePercent
                    val savedScale = activeInstance?.settings?.resolutionScalePercent
                    if (guiChoice == 0 && !compactInterface &&
                        plannedScale != null && savedScale != null && plannedScale != savedScale
                    ) {
                        val pixelShare = if (savedScale > 0) plannedScale * plannedScale * 100 / (savedScale * savedScale) else 100
                        Text(
                            text = if (plannedScale < savedScale) {
                                "Slider choice: $savedScale%. GUI-safe launch surface: $plannedScale% " +
                                    "(not $savedScale%). The slider is the requested ceiling; the launch " +
                                    "surface is planned with the GUI size. Render distance is separate. " +
                                    "The surface is ${100 - pixelShare}% lighter to fill. Compact normally keeps $savedScale%."
                            } else {
                                "This profile launches at $plannedScale% so the GUI size you picked " +
                                    "fits the screen: ${pixelShare - 100}% more pixels than $savedScale%."
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    if (compactInterface && guiChoice == 0 &&
                        plannedScale != null && savedScale != null && plannedScale != savedScale
                    ) {
                        Text(
                            text = "Potato GUI reference: this weak-tier profile launches at " +
                                "$plannedScale% instead of $savedScale% so the menus are not smaller than Potato.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.primary
                        )
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        if (guiChoice == 0 && !compactInterface) {
                            Button(onClick = { onUpdateGuiScale(0) }) { Text("Auto") }
                        } else {
                            OutlinedButton(onClick = { onUpdateGuiScale(0) }) { Text("Auto") }
                        }
                        if (compactInterface) {
                            Button(onClick = { onSetCompactInterface(true) }) { Text("Compact") }
                        } else {
                            OutlinedButton(onClick = { onSetCompactInterface(true) }) { Text("Compact") }
                        }
                        listOf(1 to "Small", 2 to "Normal", 3 to "Large", 4 to "Huge").forEach { (value, label) ->
                            if (guiChoice == value) {
                                Button(onClick = { onUpdateGuiScale(value) }) { Text(label) }
                            } else {
                                OutlinedButton(onClick = { onUpdateGuiScale(value) }) { Text(label) }
                            }
                        }
                    }
                    Text(
                        "Render Distance: ${renderDistance.roundToInt()} chunks",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Medium
                    )
                    Text(
                        "Lower it for more FPS on weak phones; raise it to see farther. Applied on the next launch.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = renderDistance,
                        onValueChange = { renderDistance = it },
                        onValueChangeFinished = { onUpdateRenderDistance(renderDistance.roundToInt()) },
                        valueRange = 2f..16f,
                        steps = 13
                    )
                    OutlinedButton(
                        onClick = onApplyShaderFpsPreset,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Apply shader preset (55% scale, 6 chunks)")
                    }
                    Text(
                        "Research is consistent: under a shader pack the pack's own quality profile " +
                            "and the render scale decide the frame rate, not render distance. This " +
                            "preset keeps a 6-chunk world and a 55% render scale, and at launch Kryon " +
                            "selects the pack's lowest profile that still has shadows (Complementary " +
                            "'Very Low' = 4-chunk shadows, reflections, no volumetrics). The pack and " +
                            "phone decide the result; use the benchmark or Performance Feedback to compare " +
                            "a lighter pack profile with shaders off.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    // P0-C 7.1: boost mods auto-install on the first Fabric launch by
                    // default; this is the opt-out. Saved immediately per profile.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto FPS Boost Mods", fontWeight = FontWeight.Bold)
                            Text(
                                "Installs Sodium, Lithium, FerriteCore and friends automatically on this profile's first launch. Turn off if you manage mods yourself.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = activeInstance?.settings?.potatoBoostAutoInstall ?: true,
                            enabled = activeInstance != null,
                            onCheckedChange = onTogglePotatoBoostAuto
                        )
                    }
                    // Game-mode switcher support: pre-launch allowCommands patch
                    // (LevelDatCheats). Java Edition keeps achievements with cheats
                    // on, so the only reason to opt out is personal preference.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Game Mode Switcher", fontWeight = FontWeight.Bold)
                            Text(
                                "Turn on cheats in this profile's worlds before launch so the in-game Game mode button works.",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.width(12.dp))
                        Switch(
                            checked = activeInstance?.settings?.enableCheatsOnLaunch ?: true,
                            enabled = activeInstance != null,
                            onCheckedChange = onToggleCheatsOnLaunch
                        )
                    }
                    Button(
                        onClick = {
                            onUpdateRenderer(
                                selectedRenderer,
                                scalePercent.roundToInt(),
                                savedHeapMb
                            )
                        },
                        enabled = activeInstance != null && !state.isBusyOperation,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save scale & memory")
                    }
                    OutlinedButton(
                        onClick = onOpenControlsEditor,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Customize In-Game Touch Controls")
                    }
                }
            }
        }

        // Collapsible Advanced Engine Tools
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { showAdvanced = !showAdvanced }
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Advanced Runtime & Renderers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            val jreSummary = if (state.installedJres.isEmpty()) "None" else state.installedJres.joinToString { "J${it.majorVersion}" }
                            Text(
                                "Java: $jreSummary • LWJGL JARs: ${state.lwjglJarCount}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Icon(
                            imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle Advanced Runtime Tools"
                        )
                    }

                    if (showAdvanced) {
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            listOf(25, 21, 17, 8).forEach { major ->
                                OutlinedButton(
                                    onClick = { onInstallRecommendedJre(major) },
                                    enabled = !state.isDownloadingRuntime && !state.isBusyOperation
                                ) { Text("Java $major") }
                            }
                        }

                        if (state.installedJres.isNotEmpty()) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                state.installedJres.forEach { jre ->
                                    Text(
                                        text = "• Java ${jre.majorVersion} (${jre.fullVersion}, ${jre.osArch})",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.tertiary
                                    )
                                }
                            }
                        }

                        OutlinedButton(
                            onClick = { jrePicker.launch("*/*") },
                            enabled = !state.isDownloadingRuntime && !state.isBusyOperation,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Import Local JRE (.tar.xz / .zip)") }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { rendererPicker.launch("application/zip") },
                                enabled = !state.isBusyOperation,
                                modifier = Modifier.weight(1f)
                            ) { Text("Import Renderer") }
                            OutlinedButton(
                                onClick = { lwjglPicker.launch("application/zip") },
                                enabled = !state.isBusyOperation,
                                modifier = Modifier.weight(1f)
                            ) { Text("Import LWJGL") }
                        }

                        RendererBackend.entries.forEach { backend ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    // A radio row that only moved a local check mark looked
                                    // applied and was not: the check reverted on the next visit.
                                    // Selecting a renderer now persists it immediately.
                                    .clickable {
                                        selectedRenderer = backend
                                        onSelectRenderer(backend)
                                    }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(backend.displayName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(backend.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (selectedRenderer == backend) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = "Selected Renderer", tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }

                        // SFPEW: traps FPE crashes on <= 1.16.5 with MobileGlues.
                        val sfpewOn = activeInstance?.settings?.useSfpew ?: false
                        // <= 1.16.5: MobileGlues can crash on some GPUs without SFPEW.
                        val sfpewLegacy = activeInstance?.let { inst ->
                            !com.kryon.launcher.core.model.MinecraftVersion.isAtLeast(inst.minecraftVersion, "1.16.6")
                        } == true
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("SFPEW compatibility layer", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = if (sfpewLegacy && !sfpewOn) {
                                        "This profile runs <= 1.16.5: MobileGlues can crash on some GPUs without SFPEW — turn it on."
                                    } else {
                                        "Wraps MobileGlues to trap floating-point exceptions (older MC, some GPUs). Off by default."
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = sfpewOn,
                                enabled = activeInstance != null,
                                onCheckedChange = onUpdateSfpew
                            )
                        }

                        // Internal (mod-side) scaling: the 3D view renders
                        // small inside a full-size surface; menus stay sharp.
                        val internalPercent = activeInstance?.settings?.internalRenderScalePercent ?: 0
                        val internalOn = internalPercent > 0
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Internal scaling (sharp menus)", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Renders the 3D view at a smaller internal size and upscales it, so inventory and menus stay native-sharp. Needs the Render Scale mod (installed with FPS Boost); turns itself off with shader packs.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = internalOn,
                                enabled = activeInstance != null,
                                onCheckedChange = { on ->
                                    // 55% is the CPU-bound starting point for
                                    // weak phones (pixels cheap, chunks dear).
                                    onUpdateInternalScaling(if (on) 55 else 0)
                                }
                            )
                        }
                        if (internalOn) {
                            var internalScale by remember(activeInstance?.id, internalPercent) {
                                mutableFloatStateOf(internalPercent.toFloat())
                            }
                            Text(
                                text = "Internal scale: ${internalScale.roundToInt()}%",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp)
                            )
                            Slider(
                                value = internalScale,
                                onValueChange = { internalScale = it },
                                onValueChangeFinished = {
                                    onUpdateInternalScaling(internalScale.roundToInt())
                                },
                                valueRange = 30f..90f,
                                steps = 11,
                                enabled = activeInstance != null
                            )
                        }

                        // Sustained performance mode: steadier late-session clocks.
                        val sustainedOn = activeInstance?.settings?.sustainedPerformanceMode ?: false
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Sustained performance mode", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                Text(
                                    text = "Asks the system for steadier clocks late in a session instead of peak-then-throttle (Android 12+). Some chips ignore it. Off by default.",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Switch(
                                checked = sustainedOn,
                                enabled = activeInstance != null,
                                onCheckedChange = onUpdateSustainedPerformance
                            )
                        }
                    }
                }
            }
        }

        // ── Performance: why the number is what it is, and what the phone measured ──
        // One section, two cards. Two neighbouring headers ("Performance Check" and
        // "Performance Feedback") made the same subject look like two features, and the
        // max-speed action read like a floating advert under a list of problems — it is
        // the answer to a finding, so it lives inside the finding card.
        item {
            SectionHeader("Performance")
        }

        item {
            // One read of the profile feeds both cards and the diagnosis, so they can never
            // disagree about what was measured.
            LaunchedEffect(state.selectedInstanceId) { onRefreshPerformanceFeedback() }
            val preset = SpeedPreset.maxSpeed(state.deviceProfile?.totalRamMb ?: 0)
            val lowTier = state.optimizationPlan?.tier?.name in setOf("POTATO", "LOW")
            // Presets move whichever scale currently owns the pixels:
            // the internal percent while internal scaling is on (the
            // ViewModel re-checks mod presence before writing), else the
            // surface percent.
            val effectiveScale = (activeInstance?.settings?.internalRenderScalePercent ?: 0)
                .takeIf { it > 0 }
                ?: (activeInstance?.settings?.resolutionScalePercent ?: 100)
            val stillHeavy = effectiveScale > preset.scalePercent
            val currentScale = effectiveScale
            val currentRd = activeInstance?.settings?.renderDistance ?: 6
            val sharpValues = SpeedPreset.sharp(currentScale)
            val offerSharp = lowTier && activeInstance != null &&
                !SpeedPreset.isAlreadySharp(currentScale, currentRd)
            val offerMaxSpeed = maxSpeedUndoAvailable ||
                performanceCheck.any { it.title.startsWith("Max speed mode") } ||
                (lowTier && stillHeavy)
            PerformanceCheckCard(
                findings = performanceCheck,
                maxSpeedOffer = if (offerMaxSpeed) {
                    MaxSpeedOffer(
                        scalePercent = preset.scalePercent,
                        renderDistance = preset.renderDistance,
                        canUndo = maxSpeedUndoAvailable
                    )
                } else {
                    null
                },
                onApplyMaxSpeed = onApplyMaxSpeedPreset,
                onUndoMaxSpeed = onUndoMaxSpeedPreset,
                sharpOffer = if (offerSharp) {
                    MaxSpeedOffer(
                        scalePercent = sharpValues.scalePercent,
                        renderDistance = sharpValues.renderDistance,
                        canUndo = maxSpeedUndoAvailable
                    )
                } else {
                    null
                },
                onApplySharp = onApplySharpPreset
            )
        }

        item {
            PerformanceFeedbackCard(
                ui = performanceFeedback,
                onRefresh = onRefreshPerformanceFeedback,
                onSend = onSendPerformanceFeedback,
                onShare = onSharePerformanceFeedback
            )
        }

        item {
            UserFeedbackCard(onOpen = onOpenUserFeedback)
        }

        // Privacy & Telemetry controls
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Privacy & Telemetry", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Telemetry uses a random per-install ID and device/performance data. " +
                            "No account, name, chat, world name, or crash log is included.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Usage & playtime", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Sends install ID, device/app info and session duration. Can be turned off.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = usageTelemetryEnabled, onCheckedChange = onToggleUsageTelemetry)
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
                            Text("Performance profile metrics", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text(
                                "Shares 2-minute stabilized Peak FPS once per instance, profile & app update.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = dailyPerfTelemetryEnabled, onCheckedChange = onToggleDailyPerfTelemetry)
                    }
                }
            }
        }

        // Honest Compatibility & Support Matrix Note
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Compatibility & Limitations", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "Includes Vanilla/Fabric setup for Minecraft 1.13+ (plus Ely.by and Offline accounts) and targets Android 8.0+ (arm64-v8a, armeabi-v7a, x86_64). " +
                            "Minecraft versions below 1.13 (LWJGL 2) and Forge/NeoForge are not supported. " +
                            "Graphics and shader compatibility depend on device drivers.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Developer & Open-Source Credits
        item {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                        RoundedCornerShape(18.dp)
                    )
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Developer & Credits",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Surface(
                            shape = RoundedCornerShape(8.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                text = "v${com.kryon.launcher.BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                            )
                        }
                    }
                    // One entry, not four: the version chip above says which build this
                    // is, and everything else (author, credits, licences, source link)
                    // lives in the About dialog so the two can never disagree.
                    AboutKryonRow(onOpen = { showAboutDialog = true })
                }
            }
        }
    }

    if (showCleanConfirm) {
        val profileName = state.activeInstance?.name ?: "this profile"
        AlertDialog(
            onDismissRequest = { showCleanConfirm = false },
            title = { Text("Free up storage space?", fontWeight = FontWeight.Bold) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("This removes, from $profileName only:", fontWeight = FontWeight.SemiBold)
                    Text("• backups older than the newest ${StorageCleaner.DEFAULT_KEEP_BACKUPS}")
                    Text("• crash dumps and crash reports")
                    Text("• rotated logs and leftovers from an interrupted restore")
                    Text(
                        "Worlds, mods, configs and play settings are untouched. There is no undo — " +
                            "export a backup first if you might want an older one back.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                Button(onClick = {
                    showCleanConfirm = false
                    onCleanUpStorage()
                }) { Text("Free up space") }
            },
            dismissButton = {
                TextButton(onClick = { showCleanConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showAboutDialog) {
        AboutKryonDialog(onDismiss = { showAboutDialog = false })
    }

    if (showWorldBackupPicker) {
        AlertDialog(
            onDismissRequest = { showWorldBackupPicker = false },
            title = { Text("Back up one world", fontWeight = FontWeight.Bold) },
            text = {
                if (state.profileWorlds.isEmpty()) {
                    Text("No worlds yet — play this profile or import a world first.")
                } else {
                    Column(
                        modifier = Modifier
                            .heightIn(max = 320.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        state.profileWorlds.forEach { worldName ->
                            TextButton(
                                onClick = {
                                    showWorldBackupPicker = false
                                    onBackupWorldNamed(worldName)
                                },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(worldName, maxLines = 1)
                            }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { showWorldBackupPicker = false }) { Text("Cancel") }
            }
        )
    }

    pendingRemoveAccountId?.let { accId ->
        AlertDialog(
            onDismissRequest = { pendingRemoveAccountId = null },
            title = { Text("Remove Account?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove this account and its stored session from this device?") },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveAccount(accId)
                        pendingRemoveAccountId = null
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveAccountId = null }) { Text("Cancel") }
            }
        )
    }
}

/**
 * Scratch state for the Settings screen's forms.
 *
 * These four values used to be `remember`ed inside [SettingsScreen]. Settings is one of
 * four tabs in an `AnimatedContent`, which disposes the outgoing tab — so switching to
 * Play and back wiped whatever had been typed. The holder lives one level up (in
 * `KryonRootApp`, which is never disposed) and deliberately does *not* use
 * `rememberSaveable`: one of the fields is a password and must not reach the
 * saved-instance Bundle.
 */
class SettingsScratch {
    var offlineUsername by mutableStateOf("")
    var elyLogin by mutableStateOf("")
    var elyTwoFactor by mutableStateOf("")
    var elyPassword by mutableStateOf("")
}
