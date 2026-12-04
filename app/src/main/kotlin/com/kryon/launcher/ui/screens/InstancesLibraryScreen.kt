package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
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
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.KronAccent
import com.kryon.launcher.ui.components.NexusFocusUnderlay
import com.kryon.launcher.ui.components.NexusMark
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.ui.theme.NexusDisplay

/**
 * INSTANCES - the library.
 *
 * A console library is scanned, not read: you look for a shape you recognise, and the focused item
 * is obvious without reading a label. So this screen is a cover grid rather than a list of rows.
 * Each cover is a small procedural mark generated from the instance id (the same seed the Play
 * stage uses, so an instance's cover and its hero art are recognisably the same instance), plus the
 * version and loader in monospace.
 *
 * The loader is carried by a letterform and a hue, not by a pill: FABRIC in cyan, VANILLA in the
 * neutral. That keeps "what will this run" visible in one glance across the whole grid.
 *
 * Below the grid, the runtime controls for whichever instance is selected, because that is where a
 * user goes when a launch does not work - not into a global settings page.
 */
@Composable
fun InstancesLibraryScreen(
    state: KryonUiState,
    installProgress: InstallProgress?,
    onSelectInstance: (String) -> Unit,
    onCreateInstance: (String, String, ModLoader) -> Unit,
    onDeleteInstance: (String) -> Unit,
    onUpdateRenderer: (RendererBackend, Int, Int) -> Unit,
    onPlayInstance: () -> Unit,
    onOpenControls: () -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }
    val active = state.activeInstance
    val actionsLocked = state.isBusyOperation || installProgress != null
    val accent = KronAccent

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(top = KryonTokens.GutterLg, bottom = KryonTokens.GutterXl),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // ── Header ──────────────────────────────────────────────────────────────────────────────
        // No eyebrow-over-title stack here. The count *is* the headline: "3 INSTANCES" reads as a
        // shelf label, and the noun is the oversized word rather than a small caps kicker. This is
        // deliberately a different header shape from Mods, Controls and Skins so the library does
        // not open the same way as the settings screens.
        item(key = "header") {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = KryonTokens.GutterMd, end = KryonTokens.GutterMd),
                verticalAlignment = Alignment.Bottom
            ) {
                Text(
                    text = if (state.instances.isEmpty()) "" else "${state.instances.size}",
                    style = NexusDisplay.Title.copy(fontSize = 46.sp, lineHeight = 46.sp),
                    color = accent
                )
                if (state.instances.isNotEmpty()) {
                    Spacer(Modifier.width(KryonTokens.GutterSm))
                }
                Text(
                    text = "INSTANCES",
                    style = NexusDisplay.Marker.copy(fontSize = 12.sp, letterSpacing = 1.6.sp),
                    color = MaterialTheme.colorScheme.onBackground,
                    modifier = Modifier.padding(bottom = 7.dp)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    text = "NEW",
                    style = NexusDisplay.Marker,
                    color = accent,
                    modifier = Modifier
                        .heightIn(min = 44.dp)
                        .clip(RoundedCornerShape(KryonTokens.CornerSm))
                        .clickable(enabled = !actionsLocked) { showCreateDialog = true }
                        .padding(vertical = 15.dp)
                        .semantics { role = Role.Button }
                )
            }
        }

        if (state.instances.isEmpty()) {
            item(key = "empty") {
                Column(modifier = Modifier.padding(KryonTokens.GutterMd)) {
                    Spacer(Modifier.height(30.dp))
                    NexusMark(size = 40.dp)
                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "No instances",
                        style = NexusDisplay.Heading,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "Create one to pick a Minecraft version and loader. A vanilla " +
                            "instance is created the first time Kryon launches.",
                        style = NexusDisplay.Body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        } else {
            // Two rows of covers browsing horizontally. Deliberately not a LazyVerticalGrid: on a
            // 2 GB phone a grid inside a LazyColumn nests scroll containers and double-measures
            // height. A fixed-height row per chunk is cheap and predictable.
            items(state.instances.chunked(2).withIndex().toList()) { (rowIndex, rowInstances) ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(
                            start = KryonTokens.GutterMd,
                            end = KryonTokens.GutterMd,
                            top = if (rowIndex == 0) KryonTokens.GutterLg else KryonTokens.GutterMd
                        ),
                    horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterMd)
                ) {
                    rowInstances.forEach { instance ->
                        InstanceCover(
                            instance = instance,
                            selected = instance.id == active?.id,
                            javaReady = instance.javaIsInstalled(state),
                            accent = accent,
                            enabled = !actionsLocked,
                            onSelect = { onSelectInstance(instance.id) },
                            onLongPressDelete = if (state.instances.size > 1) {
                                { pendingDeleteId = instance.id }
                            } else null,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    // Keep the second column's width stable when the last row has one item.
                    if (rowInstances.size == 1) {
                        Spacer(Modifier.weight(1f))
                    }
                }
            }
        }

        if (active != null) {
            item(key = "runtime") {
                Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                    Spacer(Modifier.height(28.dp))
                    SectionRule(label = "RUNTIME", accent = accent)
                    Spacer(Modifier.height(14.dp))

                    RuntimeFact(
                        label = "JAVA",
                        value = active.javaLabelFor(state),
                        mono = true
                    )
                    RuntimeFact(
                        label = "HEAP",
                        value = "${active.settings.maxMemoryMb} MB",
                        mono = true
                    )

                    Spacer(Modifier.height(16.dp))
                    Text(
                        text = "RENDERER",
                        style = NexusDisplay.Marker,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    RendererChoice(
                        current = active.settings.renderer,
                        enabled = !actionsLocked,
                        accent = accent,
                        onChoose = { backend ->
                            onUpdateRenderer(
                                backend,
                                active.settings.resolutionScalePercent,
                                active.settings.maxMemoryMb
                            )
                        }
                    )

                    Spacer(Modifier.height(20.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterSm)) {
                        ActionPill(
                            label = if (installProgress != null) "PREPARING" else "LAUNCH",
                            filled = true,
                            enabled = !actionsLocked,
                            onClick = onPlayInstance,
                            modifier = Modifier.weight(1f)
                        )
                        ActionPill(
                            label = "CONTROLS",
                            filled = false,
                            enabled = true,
                            onClick = onOpenControls,
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = "Heap and display are edited in Controls. Long-press a cover to " +
                            "delete an instance.",
                        style = NexusDisplay.Meta,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreateInstanceDialog(
            availableVersions = state.availableMcVersions,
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
        AlertDialog(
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
                TextButton(onClick = { pendingDeleteId = null }) { Text("Cancel") }
            }
        )
    }
}

/**
 * A library cover.
 *
 * The whole tile is one focus target. Selected state is carried by three things at once - the
 * accent hairline under the cover, a lifted cover surface and full-strength type for the name - so
 * it survives both a dark theme and a high-contrast accessibility setting.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun InstanceCover(
    instance: com.kryon.launcher.core.model.MinecraftInstance,
    selected: Boolean,
    javaReady: Boolean,
    accent: Color,
    enabled: Boolean,
    onSelect: () -> Unit,
    onLongPressDelete: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val loaderTint = if (instance.modLoader == ModLoader.FABRIC) {
        accent
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    Column(modifier = modifier) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(RoundedCornerShape(KryonTokens.CornerMd))
                // Long press is threaded through to a confirmation dialog, never an immediate
                // delete. `clickable` cannot report a long press at all, which is why the
                // documented gesture did nothing.
                .combinedClickable(
                    enabled = enabled,
                    onLongClick = onLongPressDelete,
                    onClick = onSelect
                )
                .semantics {
                    role = Role.Tab
                    this.selected = selected
                    contentDescription = buildString {
                        append(instance.name)
                        append(", Minecraft ")
                        append(instance.minecraftVersion)
                        append(", ")
                        append(instance.modLoader.displayName)
                        if (selected) append(", selected")
                        // Screen readers have no long press. Say the action exists, since the
                        // gesture is otherwise undiscoverable without sighted trial and error.
                        if (onLongPressDelete != null) append(". Long press to delete")
                    }
                }
        ) {
            // Cover field: a two-stop gradient in the loader's hue. Cheap, and it gives every
            // instance a recognisable colour block without decoding a bitmap.
            Box(
                Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                loaderTint.copy(alpha = if (selected) 0.30f else 0.13f),
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
            )
            if (selected) {
                NexusFocusUnderlay(
                    modifier = Modifier.fillMaxSize(),
                    accent = accent
                )
            }
            // Loader mark: the letterform, bottom-left, at display weight.
            Text(
                text = if (instance.modLoader == ModLoader.FABRIC) "F" else "V",
                style = NexusDisplay.Title.copy(fontSize = 40.sp, lineHeight = 40.sp),
                color = loaderTint.copy(alpha = if (selected) 0.95f else 0.55f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(start = 12.dp, bottom = 6.dp)
            )
            // Version, top-right, monospace. Real data only.
            Text(
                text = instance.minecraftVersion,
                style = NexusDisplay.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(10.dp)
            )
            if (selected) {
                Box(
                    Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                        .width(3.dp)
                        .height(18.dp)
                        .clip(CircleShape)
                        .background(accent)
                )
            }
            if (!javaReady) {
                // Genuine blocker, stated as one word rather than an icon with an unknown meaning.
                Text(
                    text = "JAVA",
                    style = NexusDisplay.Marker.copy(fontSize = 9.sp, letterSpacing = 1.sp),
                    color = MaterialTheme.colorScheme.error,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(10.dp)
                )
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(
            text = instance.name,
            style = NexusDisplay.Heading.copy(fontSize = 15.sp, lineHeight = 19.sp),
            color = if (selected) {
                MaterialTheme.colorScheme.onBackground
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Spacer(Modifier.height(2.dp))
        // Version only. The loader is already the letterform on the cover, so repeating its name
        // here wastes the one line available at 320dp and ellipsises the number that matters.
        Text(
            // The cover carries the Minecraft version top-right, so the caption only needs the
            // loader - and the loader build number when there is one.
            text = instance.modLoader.displayName +
                (instance.loaderVersion.takeIf { it.isNotBlank() }?.let { "  $it" } ?: ""),
            style = NexusDisplay.Edition,
            color = if (selected) loaderTint else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun SectionRule(label: String, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(text = label, style = NexusDisplay.Marker, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(accent.copy(alpha = 0.25f))
        )
    }
}

@Composable
private fun RuntimeFact(label: String, value: String, mono: Boolean) {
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
            style = if (mono) NexusDisplay.Meta else NexusDisplay.Body,
            fontWeight = FontWeight.Medium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun RendererChoice(
    current: RendererBackend,
    enabled: Boolean,
    accent: Color,
    onChoose: (RendererBackend) -> Unit
) {
    LazyRow(horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterSm)) {
        items(RendererBackend.entries) { backend ->
            val chosen = backend == current
            Surface(
                shape = RoundedCornerShape(KryonTokens.CornerSm),
                color = if (chosen) accent else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                modifier = Modifier
                    .clip(RoundedCornerShape(KryonTokens.CornerSm))
                    .clickable(enabled = enabled) { onChoose(backend) }
                    .semantics {
                        this.selected = chosen
                        role = Role.RadioButton
                        contentDescription = "${backend.displayName} renderer"
                    }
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
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun ActionPill(
    label: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = KronAccent
    Row(
        modifier = modifier
            .height(46.dp)
            .clip(RoundedCornerShape(KryonTokens.CornerMd))
            .background(
                when {
                    !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                    filled -> accent
                    else -> Color.Transparent
                }
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 14.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (filled) {
            Icon(
                Icons.Default.PlayArrow,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.background,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = NexusDisplay.Marker.copy(letterSpacing = 1.4.sp),
            fontWeight = FontWeight.Bold,
            color = when {
                !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
                filled -> MaterialTheme.colorScheme.background
                else -> MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1
        )
    }
}

// ── helpers shared with the old screen ──────────────────────────────────────────────────────────

/** Short, unambiguous renderer name for a narrow selector. */
internal fun RendererBackend.telemetryLabel(): String = when (this) {
    RendererBackend.AUTO -> "Auto"
    RendererBackend.GL4ES -> "GL4ES"
    RendererBackend.MOBILE_GLUES -> "Glues"
    // Keeps the build green if a renderer is added later; the new backend name shows verbatim.
    else -> displayName.substringBefore(' ')
}

private fun com.kryon.launcher.core.model.MinecraftInstance.requiredJavaMajor(): Int =
    MinecraftVersion.parseOrNull(minecraftVersion)?.requiredJavaMajor ?: 21

private fun com.kryon.launcher.core.model.MinecraftInstance.javaIsInstalled(state: KryonUiState): Boolean {
    val major = requiredJavaMajor()
    return state.installedJres.any { JavaRuntimeCompatibility.isMajorCompatible(it.majorVersion, major) }
}

private fun com.kryon.launcher.core.model.MinecraftInstance.javaLabelFor(state: KryonUiState): String {
    val major = requiredJavaMajor()
    return if (javaIsInstalled(state)) "Java $major" else "Java $major · missing"
}
