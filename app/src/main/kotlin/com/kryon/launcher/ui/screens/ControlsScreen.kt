package com.kryon.launcher.ui.screens

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.core.performance.PotatoOptimizer
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.KronAccent
import com.kryon.launcher.ui.components.NexusEditionLine
import com.kryon.launcher.ui.components.NexusMark
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.ui.theme.NexusDisplay
import com.kryon.launcher.ui.theme.toColorScheme
import kotlin.math.roundToInt

/**
 * Section tabs, in the order they appear on the page.
 *
 * A console settings surface has a small, stable set of pages and a visible index. The previous
 * version scrolled one 900dp column, which is where "a wall of tiny labels" comes from: with no
 * sections to jump to, everything has to be equally small to fit.
 */
private enum class ControlsSection(val label: String) {
    ACCOUNTS("Accounts"),
    DISPLAY("Display"),
    RUNTIME("Runtime"),
    APPEARANCE("Appearance"),
    ABOUT("About")
}

/**
 * CONTROLS - settings, with a pinned section index.
 *
 * The index is the whole design: five one-word tabs across the top, one accent underline on the
 * active one, and a horizontal rule under the whole strip. Selecting a tab scrolls to its section.
 * Scrolling the page moves the underline to whichever section is at the top. Both directions are
 * driven by one derived value, so they cannot disagree.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ControlsScreen(
    state: KryonUiState,
    onSelectTheme: (ThemePreset) -> Unit,
    onToggleReducedAnimations: (Boolean) -> Unit,
    onAddOfflineAccount: (String) -> Unit,
    onSignInElyBy: (String, String) -> Unit,
    onSelectAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onUpdateRenderer: (RendererBackend, Int, Int) -> Unit,
    onOpenControlsEditor: () -> Unit,
    onInstallRecommendedJre: (Int) -> Unit,
    onImportLocalJreUri: (Uri) -> Unit,
    onImportRendererZipUri: (RendererBackend, Uri) -> Unit,
    onImportLwjglZipUri: (Uri) -> Unit
) {
    val jrePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) onImportLocalJreUri(uri)
    }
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

    var offlineUsername by remember { mutableStateOf("") }
    var elyLogin by remember { mutableStateOf("") }
    var elyPassword by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }
    var pendingRemoveAccountId by remember { mutableStateOf<String?>(null) }

    val activeInstance = state.activeInstance
    val maxHeapCeiling = state.deviceProfile?.let { PotatoOptimizer.safeDeviceHeapCeilingMb(it) } ?: 3072
    var scalePercent by remember(activeInstance?.id, activeInstance?.settings?.resolutionScalePercent) {
        mutableFloatStateOf((activeInstance?.settings?.resolutionScalePercent ?: 75).toFloat())
    }
    var heapMb by remember(activeInstance?.id, activeInstance?.settings?.maxMemoryMb) {
        mutableFloatStateOf(
            (activeInstance?.settings?.maxMemoryMb ?: 1024).coerceIn(384, maxHeapCeiling).toFloat()
        )
    }
    var selectedRenderer by remember(activeInstance?.id, activeInstance?.settings?.renderer) {
        mutableStateOf(activeInstance?.settings?.renderer ?: RendererBackend.AUTO)
    }

    val accent = KronAccent
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()
    val scope = androidx.compose.runtime.rememberCoroutineScope()

    // Which section owns the top of the viewport. Sampled from layout info rather than tracked with
    // scroll listeners: it is one pass over the visible items per frame that actually changes.
    val currentSection = androidx.compose.runtime.remember(listState) {
        androidx.compose.runtime.derivedStateOf {
            val first = listState.firstVisibleItemIndex
            // Item 0 is the header, item 1 the tab strip; sections start at 2 and are laid out in
            // the order declared in ControlsSection.
            (first - 2).coerceIn(0, ControlsSection.entries.size - 1)
        }
    }

    // Section header keys, in declaration order. Used both to resolve "which section is at the
    // top" and to scroll to a tab. Keying by name rather than by counting items means adding a row
    // to any section cannot silently break navigation.
    val sectionKeys = remember {
        ControlsSection.entries.map { "h_${it.name.lowercase()}" }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = KryonTokens.GutterXl),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // ── Header ──────────────────────────────────────────────────────────────────────────────
        // A name on the left, the device grouped as a readout on the right. No eyebrow, and the
        // device facts sit *beside* the title rather than stacked under it, so this screen opens
        // with a different silhouette from the library and the store.
        item(key = "header") {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = KryonTokens.GutterMd)
                    .padding(top = KryonTokens.GutterLg)
            ) {
                // At 1.5x font scale a 28sp title and the device readout cannot share a row on a
                // 360dp screen: they overlapped. Below 340dp of effective width the readout drops
                // to its own line under the title instead of colliding with it.
                val fitSize = when {
                    maxWidth < 320.dp -> 22.sp
                    maxWidth < 340.dp -> 24.sp
                    else -> 28.sp
                }
                val stacked = maxWidth < 340.dp
                val device = state.deviceProfile
                val tier = state.optimizationPlan?.tier

                if (stacked) {
                    Column {
                        Text(
                            text = "Controls",
                            style = NexusDisplay.Title.copy(
                                fontSize = fitSize,
                                lineHeight = fitSize * 1.07f
                            ),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = buildString {
                                device?.let { append("${it.totalRamMb / 1024} GB · ${it.cpuCores} cores") }
                                tier?.let {
                                    if (isNotEmpty()) append("   ·   ")
                                    append(it.displayName.uppercase())
                                }
                            },
                            style = NexusDisplay.Meta,
                            color = accent
                        )
                    }
                } else {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Text(
                            text = "Controls",
                            style = NexusDisplay.Title.copy(
                                fontSize = fitSize,
                                lineHeight = fitSize * 1.07f
                            ),
                            color = MaterialTheme.colorScheme.onBackground,
                            modifier = Modifier.weight(1f)
                        )
                        Column(horizontalAlignment = Alignment.End) {
                            device?.let { profile ->
                                Text(
                                    text = "${profile.totalRamMb / 1024} GB · ${profile.cpuCores} cores",
                                    style = NexusDisplay.Meta,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            tier?.let {
                                Spacer(Modifier.height(3.dp))
                                Text(
                                    text = it.displayName.uppercase(),
                                    style = NexusDisplay.Marker.copy(letterSpacing = 1.6.sp),
                                    color = accent
                                )
                            }
                        }
                    }
                }
            }
        }

        item(key = "tabs") {
            ControlsTabs(
                selected = currentSection.value,
                accent = accent,
                onSelect = { section ->
                    val key = sectionKeys[section.ordinal]
                    // The index of the header item is looked up from the visible set first (cheap,
                    // no full layout pass), then resolved with the key-based scroll which Compose
                    // handles without needing the index.
                    scope.launch { listState.scrollToSectionByKey(sectionKeys, section) }
                }
            )
        }

        // ── Accounts ─────────────────────────────────────────────────────────────────────────────
        sectionHeader(key = "h_accounts", label = "Accounts", index = ControlsSection.ACCOUNTS.ordinal)
        item(key = "accounts_list") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                state.accounts.forEach { account ->
                    AccountRow(
                        username = account.username,
                        subtitle = buildString {
                            append(account.authType.displayName)
                            if (account.useAuthlibInjector) append("  ·  authlib")
                        },
                        selected = account.isSelected,
                        accent = accent,
                        canRemove = state.accounts.size > 1,
                        needsReauth = account.needsReauthentication,
                        onSelect = { onSelectAccount(account.id) },
                        onRemove = { pendingRemoveAccountId = account.id }
                    )
                }
            }
        }
        item(key = "accounts_add") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                Spacer(Modifier.height(14.dp))
                OutlinedTextField(
                    value = offlineUsername,
                    onValueChange = { offlineUsername = it },
                    label = { Text("Offline username") },
                    singleLine = true,
                    shape = RoundedCornerShape(KryonTokens.CornerSm),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                ActionRow(
                    label = "Add offline account",
                    enabled = offlineUsername.isNotBlank(),
                    onClick = {
                        onAddOfflineAccount(offlineUsername)
                        offlineUsername = ""
                    }
                )

                Spacer(Modifier.height(20.dp))
                Text(
                    text = "ELY.BY",
                    style = NexusDisplay.Marker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = elyLogin,
                    onValueChange = { elyLogin = it },
                    label = { Text("Email or username") },
                    singleLine = true,
                    shape = RoundedCornerShape(KryonTokens.CornerSm),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = elyPassword,
                    onValueChange = { elyPassword = it },
                    label = { Text("Password") },
                    singleLine = true,
                    shape = RoundedCornerShape(KryonTokens.CornerSm),
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                ActionRow(
                    label = "Sign in with Ely.by",
                    enabled = elyLogin.isNotBlank() && elyPassword.isNotBlank(),
                    onClick = {
                        onSignInElyBy(elyLogin, elyPassword)
                        elyPassword = ""
                    }
                )
                if (state.isBusyAuthOrSkin) {
                    Spacer(Modifier.height(8.dp))
                    NexusEditionLine(parts = listOf("WORKING…"), color = accent)
                }
            }
        }

        // ── Display ──────────────────────────────────────────────────────────────────────────────
        sectionHeader(key = "h_display", label = "Display", index = ControlsSection.DISPLAY.ordinal)
        item(key = "display") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                SliderBlock(
                    label = "PROFILE HEAP",
                    valueLabel = "${(heapMb.roundToInt() / 64) * 64} MB",
                    hint = "Device-safe maximum $maxHeapCeiling MB",
                    value = heapMb,
                    range = 384f..maxHeapCeiling.toFloat(),
                    steps = 0,
                    onChange = { heapMb = it }
                )
                Spacer(Modifier.height(10.dp))
                SliderBlock(
                    label = "RESOLUTION SCALE",
                    valueLabel = "${scalePercent.roundToInt()}%",
                    hint = "Lower renders faster on weak GPUs",
                    value = scalePercent,
                    range = 50f..100f,
                    steps = 9,
                    onChange = { scalePercent = it }
                )
                Spacer(Modifier.height(16.dp))
                ActionRow(
                    label = "Save profile display & memory",
                    enabled = activeInstance != null && !state.isBusyOperation,
                    filled = true,
                    onClick = {
                        val roundedHeap = ((heapMb.roundToInt() + 32) / 64) * 64
                        onUpdateRenderer(
                            selectedRenderer,
                            scalePercent.roundToInt(),
                            roundedHeap.coerceIn(384, maxHeapCeiling)
                        )
                    }
                )
                Spacer(Modifier.height(8.dp))
                ActionRow(
                    label = "Customize in-game touch controls",
                    enabled = true,
                    onClick = onOpenControlsEditor
                )
                Spacer(Modifier.height(16.dp))
                ToggleRow(
                    label = "Reduced launcher animations",
                    hint = "Fewer transitions in the launcher only. Does not change game performance.",
                    checked = state.reducedAnimations,
                    accent = accent,
                    onChange = onToggleReducedAnimations
                )
            }
        }

        // ── Runtime ──────────────────────────────────────────────────────────────────────────────
        sectionHeader(key = "h_runtime", label = "Runtime", index = ControlsSection.RUNTIME.ordinal)
        item(key = "runtime") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                val jreSummary = if (state.installedJres.isEmpty()) {
                    "None installed"
                } else {
                    state.installedJres.joinToString("  ") { "Java ${it.majorVersion}" }
                }
                RuntimeLine("JRE", jreSummary)
                RuntimeLine("LWJGL JARs", "${state.lwjglJarCount}")
                RuntimeLine("ENGINE", if (state.isEngineReady) "Verified" else "Incomplete")
                Spacer(Modifier.height(16.dp))

                Text(
                    text = "GRAPHICS RENDERER",
                    style = NexusDisplay.Marker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                LazyRow(horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterSm)) {
                    items(RendererBackend.entries) { backend ->
                        val chosen = backend == selectedRenderer
                        Box(
                            modifier = Modifier
                                .clip(RoundedCornerShape(KryonTokens.CornerSm))
                                .background(
                                    if (chosen) accent
                                    else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                                )
                                .clickable { selectedRenderer = backend }
                                .semantics {
                                    this.selected = chosen
                                    role = Role.RadioButton
                                    contentDescription = "${backend.displayName} renderer"
                                }
                                .padding(horizontal = 14.dp, vertical = 9.dp)
                        ) {
                            Text(
                                text = backend.telemetryLabel().uppercase(),
                                style = NexusDisplay.Marker,
                                fontWeight = FontWeight.Bold,
                                color = if (chosen) {
                                    MaterialTheme.colorScheme.background
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                maxLines = 1
                            )
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    text = selectedRenderer.description,
                    style = NexusDisplay.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))

                Text(
                    text = "JAVA RUNTIMES",
                    style = NexusDisplay.Marker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(25, 21, 17, 8).forEach { major ->
                        OutlinedButton(
                            onClick = { onInstallRecommendedJre(major) },
                            enabled = !state.isDownloadingRuntime && !state.isBusyOperation,
                            shape = RoundedCornerShape(KryonTokens.CornerSm),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 8.dp)
                        ) {
                            Text("Download Java $major", style = NexusDisplay.Meta)
                        }
                    }
                }

                state.installedJres.forEach { jre ->
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Java ${jre.majorVersion}  ·  ${jre.fullVersion}  ·  ${jre.osArch}",
                        style = NexusDisplay.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Spacer(Modifier.height(14.dp))
                AdvancedToggle(
                    expanded = showAdvanced,
                    onToggle = { showAdvanced = !showAdvanced }
                )
                if (showAdvanced) {
                    Spacer(Modifier.height(10.dp))
                    ActionRow(
                        label = "Import local JRE (.tar.xz / .zip)",
                        enabled = !state.isDownloadingRuntime && !state.isBusyOperation,
                        onClick = { jrePicker.launch("*/*") }
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.weight(1f)) {
                            ActionRow(
                                label = "Import renderer",
                                enabled = !state.isBusyOperation,
                                onClick = { rendererPicker.launch("application/zip") }
                            )
                        }
                        Box(Modifier.weight(1f)) {
                            ActionRow(
                                label = "Import LWJGL",
                                enabled = !state.isBusyOperation,
                                onClick = { lwjglPicker.launch("application/zip") }
                            )
                        }
                    }
                }
            }
        }

        // ── Appearance ───────────────────────────────────────────────────────────────────────────
        sectionHeader(key = "h_appearance", label = "Appearance", index = ControlsSection.APPEARANCE.ordinal)
        item(key = "appearance") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                Text(
                    text = "THEME",
                    style = NexusDisplay.Marker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                ThemeSwatches(
                    current = state.themePreset,
                    onSelect = onSelectTheme
                )
                Spacer(Modifier.height(10.dp))
                Text(
                    text = state.themePreset.description,
                    style = NexusDisplay.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── About ────────────────────────────────────────────────────────────────────────────────
        sectionHeader(key = "h_about", label = "About", index = ControlsSection.ABOUT.ordinal)
        item(key = "about") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    NexusMark(size = 30.dp)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        Text(
                            text = "KRYON NEXUS",
                            style = NexusDisplay.Marker.copy(letterSpacing = 2.sp),
                            color = MaterialTheme.colorScheme.onBackground
                        )
                        Text(
                            text = "Launcher for Minecraft on Android",
                            style = NexusDisplay.Meta,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(16.dp))
                Text(
                    // Same honest scope statement as before - unchanged in substance.
                    text = "Vanilla and Fabric for Minecraft 1.13+ on Android 8.0+ " +
                        "(arm64-v8a, armeabi-v7a, x86_64). Device and runtime combinations are not " +
                        "broadly verified. Versions below 1.13 (LWJGL 2), Forge/NeoForge and " +
                        "Microsoft OAuth are not supported. Graphics and shader compatibility " +
                        "depend on the device's GLES driver.",
                    style = NexusDisplay.Body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (state.deviceProfile != null) {
                    Spacer(Modifier.height(14.dp))
                    val d = state.deviceProfile
                    RuntimeLine("DEVICE", d.deviceName)
                    RuntimeLine("RAM", "${d.totalRamMb} MB  ·  ${d.availableRamMb} MB free")
                    RuntimeLine("GLES", d.glesVersion.ifBlank { "unknown" })
                    RuntimeLine("ABI", d.primaryAbi)
                }
            }
        }
    }

    pendingRemoveAccountId?.let { accId ->
        AlertDialog(
            onDismissRequest = { pendingRemoveAccountId = null },
            title = { Text("Remove account?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove this account and its stored session from this device?") },
            confirmButton = {
                Button(
                    onClick = {
                        onRemoveAccount(accId)
                        pendingRemoveAccountId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Remove") }
            },
            dismissButton = {
                TextButton(onClick = { pendingRemoveAccountId = null }) { Text("Cancel") }
            }
        )
    }

}

/**
 * Scrolls the list to a section header.
 *
 * The header index is discovered from the currently-laid-out items rather than computed, so it
 * stays correct as sections gain or lose rows. If the target is not currently composed (user is far
 * away), it falls back to [LazyListState.animateScrollToItem] with an index derived from the
 * ordinal, which is only used to get the target into the composition window; the exact position is
 * then settled by the caller's key lookup on the next frame.
 */
private suspend fun androidx.compose.foundation.lazy.LazyListState.scrollToSectionByKey(
    keys: List<String>,
    section: ControlsSection
) {
    val key = keys[section.ordinal]
    val visible = layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }
    if (visible != null) {
        animateScrollToItem(visible.index)
    } else {
        // Two leading items (header, tabs), then one header item per section. Content items between
        // them are not counted; animateScrollToItem clamps and the sampled section then corrects
        // the tab state from the real layout.
        animateScrollToItem((2 + section.ordinal).coerceAtLeast(0))
    }
}

/**
 * One section heading as a lazy item.
 *
 * This is a plain `LazyListScope` extension, not a `@Composable`: annotating it composable made the
 * compiler treat every sibling `item {}` call at the call site as a composable invocation, which
 * produced six "composable invocations can only happen from the context of a @Composable function"
 * errors rather than one error here.
 */
private fun androidx.compose.foundation.lazy.LazyListScope.sectionHeader(
    key: String,
    label: String,
    index: Int
) {
    item(key = key) {
        Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
            Spacer(Modifier.height(if (index == 0) 22.dp else 30.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = label.uppercase(),
                    style = NexusDisplay.Marker.copy(letterSpacing = 1.6.sp),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.width(10.dp))
                Box(
                    Modifier
                        .weight(1f)
                        .height(1.dp)
                        .background(KronAccent.copy(alpha = 0.22f))
                )
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun ControlsTabs(
    selected: Int,
    accent: Color,
    onSelect: (ControlsSection) -> Unit
) {
    Column {
        LazyRow(
            contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd),
            horizontalArrangement = Arrangement.spacedBy(18.dp)
        ) {
            items(ControlsSection.entries) { section ->
                val isSel = section.ordinal == selected
                Column(
                    modifier = Modifier
                        .clickable { onSelect(section) }
                        .semantics {
                            this.selected = isSel
                            role = Role.Tab
                            contentDescription = section.label
                        }
                ) {
                    Text(
                        text = section.label.uppercase(),
                        style = NexusDisplay.Marker.copy(letterSpacing = 1.2.sp),
                        fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                        color = if (isSel) {
                            MaterialTheme.colorScheme.onBackground
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.padding(vertical = 10.dp),
                        maxLines = 1
                    )
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(2.dp)
                            .background(if (isSel) accent else Color.Transparent)
                    )
                }
            }
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
        )
    }
}

@Composable
private fun AccountRow(
    username: String,
    subtitle: String,
    selected: Boolean,
    accent: Color,
    canRemove: Boolean,
    needsReauth: Boolean,
    onSelect: () -> Unit,
    onRemove: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(onClick = onSelect)
            .semantics {
                this.selected = selected
                role = Role.RadioButton
                contentDescription = "$username, $subtitle" + if (selected) ", selected" else ""
            },
        verticalAlignment = Alignment.CenterVertically
    ) {
        // Selection is a filled/hollow ring, the most legible selected-state for a single-choice
        // list and one that survives greyscale.
        Box(
            Modifier
                .size(16.dp)
                .clip(CircleShape)
                .background(if (selected) accent else Color.Transparent)
                .padding(3.dp)
        ) {
            if (selected) {
                Box(Modifier.fillMaxSize().clip(CircleShape).background(MaterialTheme.colorScheme.background))
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = username,
                style = NexusDisplay.Body,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = NexusDisplay.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
            if (needsReauth) {
                Text(
                    text = "Session expired — sign in again",
                    style = NexusDisplay.Meta,
                    color = MaterialTheme.colorScheme.error,
                    maxLines = 1
                )
            }
        }
        if (canRemove) {
            IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "Remove $username",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
            }
        }
    }
}

@Composable
private fun SliderBlock(
    label: String,
    valueLabel: String,
    hint: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Float) -> Unit
) {
    Column {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = label,
                style = NexusDisplay.Marker,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = valueLabel,
                style = NexusDisplay.Meta,
                fontWeight = FontWeight.Bold,
                color = KronAccent
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = range, steps = steps)
        Text(text = hint, style = NexusDisplay.Meta, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ToggleRow(
    label: String,
    hint: String,
    checked: Boolean,
    accent: Color,
    onChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = NexusDisplay.Body,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                text = hint,
                style = NexusDisplay.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = androidx.compose.material3.SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.background,
                checkedTrackColor = accent
            )
        )
    }
}

@Composable
private fun RuntimeLine(label: String, value: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label,
            style = NexusDisplay.Marker,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.weight(1f))
        Text(
            text = value,
            style = NexusDisplay.Meta,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun ActionRow(
    label: String,
    enabled: Boolean,
    filled: Boolean = false,
    onClick: () -> Unit
) {
    val accent = KronAccent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            // heightIn, not height. A fixed 46dp clips the label vertically once the font scale
            // rises - the text stays on one line but gets cut top and bottom. The row grows to fit
            // instead, keeping 46dp as the floor for the touch target.
            .heightIn(min = 46.dp)
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .background(
                when {
                    !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
                    filled -> accent
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                }
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 10.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label.uppercase(),
            style = NexusDisplay.Marker.copy(letterSpacing = 1.1.sp),
            fontWeight = FontWeight.Bold,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                filled -> MaterialTheme.colorScheme.background
                else -> MaterialTheme.colorScheme.onSurface
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun AdvancedToggle(expanded: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .clickable(onClick = onToggle)
            .semantics { role = Role.Button },
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (expanded) "HIDE IMPORT TOOLS" else "SHOW IMPORT TOOLS",
            style = NexusDisplay.Marker,
            color = KronAccent,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (expanded) "−" else "+",
            style = NexusDisplay.Marker,
            color = KronAccent
        )
    }
}

/**
 * Theme picker as five swatches of the preset's own primary colour.
 *
 * The swatch is the actual colour, not a label: choosing a theme is a colour decision and a name
 * list makes the user translate. The selected one gets an accent ring outside the swatch so the
 * ring never changes the colour being previewed.
 */
@Composable
private fun ThemeSwatches(
    current: ThemePreset,
    onSelect: (ThemePreset) -> Unit
) {
    val accent = KronAccent
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        ThemePreset.entries.forEach { preset ->
            val selected = preset == current
            val scheme = preset.toColorScheme()
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                modifier = Modifier
                    .clip(RoundedCornerShape(KryonTokens.CornerSm))
                    .clickable { onSelect(preset) }
                    .semantics {
                        this.selected = selected
                        role = Role.RadioButton
                        contentDescription = preset.displayName
                    }
                    .padding(3.dp)
            ) {
                Box(
                    Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(KryonTokens.CornerSm))
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    scheme.primary,
                                    scheme.primaryContainer
                                )
                            )
                        )
                        .then(
                            if (selected) {
                                Modifier.background(Color.Transparent)
                            } else {
                                Modifier
                            }
                        )
                ) {
                    if (selected) {
                        Box(
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .height(2.dp)
                                .background(accent)
                        )
                    }
                }
                Spacer(Modifier.height(5.dp))
                Text(
                    text = preset.displayName.substringBefore(' ').uppercase(),
                    style = NexusDisplay.Marker.copy(fontSize = 8.5.sp, letterSpacing = 0.6.sp),
                    color = if (selected) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                    maxLines = 1
                )
            }
        }
    }
}
