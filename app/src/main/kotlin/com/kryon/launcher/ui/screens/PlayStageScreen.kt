package com.kryon.launcher.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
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
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.kryon.launcher.core.installer.InstallProgress
import com.kryon.launcher.core.model.MinecraftInstance
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.LaunchSpec
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.art.rememberBlockWorldArt
import com.kryon.launcher.ui.components.KronAccent
import com.kryon.launcher.ui.components.NexusEditionLine
import com.kryon.launcher.ui.components.NexusFocusUnderlay
import com.kryon.launcher.ui.components.NexusPageIndicator
import com.kryon.launcher.ui.components.NexusStatusRow
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.ui.theme.NexusDisplay
import kotlinx.coroutines.launch

/**
 * PLAY - the console home screen.
 *
 * Structure, top to bottom:
 *
 *   1. A full-bleed art stage that bleeds under the status bar and is the visual identity of the
 *      selected instance. It is the only large artwork in the app.
 *   2. The game title at display scale, overlapping the foot of the stage so the art and the type
 *      are one object rather than a picture with a caption underneath.
 *   3. The edition line (version · loader) and two real status rows - runtime and engine - because
 *      those are the only two things that decide whether Play will succeed.
 *   4. One Play action, full width, at a fixed 52dp.
 *   5. A swipeable selector that pages between instances. Swiping selects; it does not launch.
 *      Below it, a compact manage affordance.
 *
 * There is no telemetry, no frame rate, no ping and no "online" state anywhere on this screen. The
 * only numbers shown are the ones the launcher itself is configured with and passes to the game.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlayStageScreen(
    state: KryonUiState,
    installProgress: InstallProgress?,
    onSelectInstance: (String) -> Unit,
    onCreateInstance: (String, String, ModLoader) -> Unit,
    onDeleteInstance: (String) -> Unit,
    onApplyPreset: (PerformanceTier) -> Unit,
    onOpenDiscover: () -> Unit,
    onOpenInstances: () -> Unit,
    onPlayInstance: () -> Unit,
    onLaunchGameSurface: (LaunchSpec, String?) -> Unit,
    onInstallJre: (Int) -> Unit,
    onDismissLaunchPreview: () -> Unit,
    onToggleMod: (String) -> Unit = {},
    onBlockedPlay: () -> Unit = {}
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var pendingDeleteId by remember { mutableStateOf<String?>(null) }

    val active = state.activeInstance
    val plan = state.optimizationPlan
    val actionsLocked = state.isBusyOperation || installProgress != null

    val requiredJava = remember(active?.minecraftVersion) {
        active?.let { MinecraftVersion.parseOrNull(it.minecraftVersion)?.requiredJavaMajor } ?: 21
    }
    val hasMatchingJava = state.installedJres.any { jre ->
        JavaRuntimeCompatibility.isMajorCompatible(jre.majorVersion, requiredJava)
    }

    val instances = state.instances
    val selectedIndex = instances.indexOfFirst { it.id == active?.id }.coerceAtLeast(0)
    val pagerState = rememberPagerState(
        initialPage = selectedIndex,
        pageCount = { instances.size.coerceAtLeast(1) }
    )
    val scope = rememberCoroutineScope()
    val animate = !state.reducedAnimations

    // Keep the pager and the view model in step in both directions. `scrollToPage` on the branch
    // where the user swiped avoids fighting the pager mid-fling.
    LaunchedEffect(selectedIndex, instances.size) {
        if (instances.isNotEmpty() && pagerState.currentPage != selectedIndex) {
            pagerState.scrollToPage(selectedIndex)
        }
    }
    LaunchedEffect(pagerState.currentPage, instances.size) {
        if (instances.isNotEmpty()) {
            instances.getOrNull(pagerState.currentPage)?.let { candidate ->
                if (candidate.id != active?.id) onSelectInstance(candidate.id)
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(bottom = KryonTokens.GutterXl),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // The stage is the only thing in the app allowed under the status bar. Everything after it
        // is inset, so the title and Play are never behind the clock.

        // ── The stage ────────────────────────────────────────────────────────────────────────────
        item(key = "stage") {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                // The stage takes a share of the screen rather than a fixed height. Fixed heights
                // left a dead band between the configuration row and the nav on a 640dp phone -
                // the stage was sized for a taller screen and the rest of the content is short.
                // Clamped so it never eats the Play button on a short screen or overwhelms a tall
                // one.
                val stageHeight = (maxHeight * 0.46f)
                    .coerceIn(260.dp, 380.dp)
                val stageWidthPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                    maxWidth.roundToPx()
                }
                val stageHeightPx = with(androidx.compose.ui.platform.LocalDensity.current) {
                    stageHeight.roundToPx()
                }
                val lowEnd = state.optimizationPlan?.tier.let {
                    it == PerformanceTier.POTATO || it == PerformanceTier.LOW
                }
                val accent = KronAccent
                val art: ImageBitmap? = active?.let { inst ->
                    rememberBlockWorldArt(
                        instanceId = inst.id,
                        widthPx = stageWidthPx,
                        heightPx = stageHeightPx,
                        accent = accent,
                        skyTop = MaterialTheme.colorScheme.surface,
                        skyBottom = MaterialTheme.colorScheme.background,
                        lowEnd = lowEnd,
                        // Passed explicitly so the generator can pick a depth direction: on a
                        // light theme, darkening toward black produced near-white ridges on a
                        // near-white sky.
                        darkTheme = state.themePreset.isLight.not()
                    )
                }

                Column {
                    InstanceStage(
                        instance = instances.getOrNull(pagerState.currentPage) ?: active,
                        art = art,
                        accent = accent,
                        height = stageHeight,
                        onDelete = if (instances.size > 1) {
                            { pendingDeleteId = active?.id }
                        } else null,
                        deleteEnabled = !actionsLocked
                    )

                    // Title block, pulled up over the foot of the art so type and image are one
                    // object. The negative offset is what makes this read as a console splash
                    // instead of an image with a heading below it.
                    // The width that decides type size, captured here where the
                    // BoxWithConstraints receiver is unambiguously in scope, and passed down as a
                    // plain value. Nested scopes shadow `maxWidth` and it resolved against the
                    // wrong receiver three composables deep.
                    // `this@BoxWithConstraints` because there is an intervening ColumnScope
                    // receiver here; a bare `maxWidth` does not resolve through it.
                    val stageWidth = this@BoxWithConstraints.maxWidth
                    Column(
                        modifier = Modifier
                            .offset(y = (-34).dp)
                            .padding(horizontal = KryonTokens.GutterMd)
                    ) {
                        NexusEditionLine(
                            // Loader build only when the version line has room; at 1.5x font
                            // scale the third part is what pushes this off the edge.
                            parts = buildList {
                                active?.minecraftVersion?.let { add("MC $it") }
                                active?.modLoader?.displayName?.let { add(it.uppercase()) }
                                if (stageWidth >= 380.dp) {
                                    active?.loaderVersion?.takeIf { it.isNotBlank() }?.let { add(it) }
                                }
                            },
                            color = accent
                        )
                        Spacer(Modifier.height(6.dp))
                        // Responsive display size. A fixed 34sp Title at 1.5x font scale is 51sp,
                        // and "Survival 1.21" at 51sp Black does not fit 360dp - it ran off the
                        // edge. The accessible move is to keep the text on screen and shrink the
                        // type, not to clip the name someone gave their instance.
                        val fitSize = when {
                            stageWidth < 340.dp -> 26.sp
                            stageWidth < 380.dp -> 30.sp
                            else -> 34.sp
                        }
                        val scaledTitle = NexusDisplay.Title.copy(
                            fontSize = fitSize,
                            lineHeight = fitSize * 1.06f
                        )
                        Text(
                            text = active?.name ?: "No instance yet",
                            style = scaledTitle,
                            color = MaterialTheme.colorScheme.onBackground,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                        Spacer(Modifier.height(14.dp))

                        if (active != null) {
                            NexusStatusRow(
                                label = "RUNTIME",
                                value = if (hasMatchingJava) "Java $requiredJava" else "Java $requiredJava needed",
                                ok = hasMatchingJava
                            )
                            Spacer(Modifier.height(6.dp))
                            NexusStatusRow(
                                label = "ENGINE",
                                value = if (state.isEngineReady) "Ready" else "Setup needed",
                                ok = state.isEngineReady
                            )
                        } else {
                            Text(
                                text = "Create an instance to choose a Minecraft version and loader.",
                                style = NexusDisplay.Body,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        Spacer(Modifier.height(18.dp))

                        if (installProgress != null) {
                            InstallBar(installProgress)
                            Spacer(Modifier.height(12.dp))
                        }

                        PlayAction(
                            label = when {
                                installProgress != null -> "Preparing"
                                active == null -> "Create instance"
                                else -> "Play"
                            },
                            enabled = !actionsLocked,
                            onClick = {
                                if (active == null) showCreateDialog = true else onPlayInstance()
                            }
                        )

                        // The one honest caveat, only when it is actually true.
                        if (active != null && !hasMatchingJava) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = "Java $requiredJava is required. Install it in Controls before launching.",
                                style = NexusDisplay.Meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // ── Instance selector ────────────────────────────────────────────────────────────────────
        if (instances.isNotEmpty()) {
            item(key = "selector") {
                Column(modifier = Modifier.offset(y = (-18).dp)) {
                    InstanceCarousel(
                        instances = instances,
                        pagerState = pagerState,
                        accent = KronAccent,
                        actionsLocked = actionsLocked,
                        onPageSelected = { index ->
                            instances.getOrNull(index)?.let { onSelectInstance(it.id) }
                        }
                    )
                    Spacer(Modifier.height(14.dp))
                    BoxWithConstraints(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = KryonTokens.GutterMd)
                    ) {
                        // Both actions share one line with the pager dots only when there is room.
                        // Below 340dp of effective width they move to their own line rather than
                        // overprinting each other, which is what happened at 1.5x font scale.
                        val wide = maxWidth >= 340.dp
                        if (wide) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                NexusPageIndicator(
                                    count = instances.size,
                                    selectedIndex = pagerState.currentPage,
                                    animate = animate
                                )
                                Spacer(Modifier.weight(1f))
                                QuietAction(
                                    label = "Manage",
                                    onClick = onOpenInstances,
                                    enabled = !actionsLocked
                                )
                                Spacer(Modifier.width(KryonTokens.GutterMd))
                                QuietAction(
                                    label = "Mods ${state.instanceMods.size}",
                                    onClick = onOpenDiscover,
                                    enabled = !actionsLocked
                                )
                            }
                        } else {
                            Column {
                                NexusPageIndicator(
                                    count = instances.size,
                                    selectedIndex = pagerState.currentPage,
                                    animate = animate
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterMd)) {
                                    QuietAction(
                                        label = "Manage",
                                        onClick = onOpenInstances,
                                        enabled = !actionsLocked
                                    )
                                    QuietAction(
                                        label = "Mods ${state.instanceMods.size}",
                                        onClick = onOpenDiscover,
                                        enabled = !actionsLocked
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // ── Performance ──────────────────────────────────────────────────────────────────────────
        // Demoted below the fold and reduced to a quiet inline control. It is a rarely-changed
        // setting; on the previous pass it competed with Play for attention.
        if (plan != null && active != null) {
            item(key = "preset") {
                Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                    Spacer(Modifier.height(6.dp))
                    // Stacks on narrow screens and at large font scale instead of pushing the
                    // selector off the right edge.
                    BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                        val stack = maxWidth < 360.dp
                        if (stack) {
                            Column {
                                Text(
                                    text = "PERFORMANCE",
                                    style = NexusDisplay.Marker,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(6.dp))
                                TierSelector(
                                    selected = plan.tier,
                                    enabled = !actionsLocked,
                                    accent = KronAccent,
                                    onSelect = onApplyPreset
                                )
                            }
                        } else {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    text = "PERFORMANCE",
                                    style = NexusDisplay.Marker,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.weight(1f))
                                TierSelector(
                                    selected = plan.tier,
                                    enabled = !actionsLocked,
                                    accent = KronAccent,
                                    onSelect = onApplyPreset
                                )
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    // Configuration, stated as configuration. The frame figure is the ceiling
                    // handed to the game, never a measurement of it.
                    //
                    // Stacked rather than run together with separators: three values at 11sp
                    // monospace plus two 3-space separators is wider than a 320dp screen once the
                    // font scale goes up, and Compose wraps it into a ragged two-line mess. One
                    // value per line stays inside the gutter at every size.
                    val config = listOf(
                        "${plan.recommendedMaxMemoryMb} MB heap",
                        "${plan.resolutionScalePercent}% resolution scale",
                        "${plan.targetFpsCap} FPS cap"
                    )
                    // FlowRow, not Row: at 320dp with a raised font scale three monospace values
                    // do not fit on one line, and a Row clips the last one mid-word. FlowRow wraps
                    // to a second line instead of truncating.
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(KryonTokens.GutterMd),
                        verticalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        config.forEach { line ->
                            Text(
                                text = line,
                                style = NexusDisplay.Meta,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }

        // ── Mods on this instance ────────────────────────────────────────────────────────────────
        if (state.instanceMods.isNotEmpty()) {
            item(key = "modsHeader") {
                Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                    Spacer(Modifier.height(22.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "MODS ON THIS INSTANCE",
                            style = NexusDisplay.Marker,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        QuietAction(label = "Browse", onClick = onOpenDiscover, enabled = !actionsLocked)
                    }
                    Spacer(Modifier.height(6.dp))
                }
            }
            itemsIndexed(state.instanceMods, key = { _, m -> m.fileName }) { index, mod ->
                ModRow(
                    title = mod.title,
                    enabled = mod.enabled,
                    showDivider = index != 0,
                    toggleEnabled = !actionsLocked,
                    onToggle = { onToggleMod(mod.fileName) }
                )
            }
        } else {
            // With no mods the screen used to end in a large empty band. Stating the situation
            // and offering the one action that changes it is better use of the space than
            // nothing, and it is true: there are no mods, and they are installable.
            item(key = "noMods") {
                Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                    Spacer(Modifier.height(20.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "NO MODS INSTALLED",
                            style = NexusDisplay.Marker,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.weight(1f))
                        QuietAction(
                            label = "Browse",
                            onClick = onOpenDiscover,
                            enabled = !actionsLocked
                        )
                    }
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Mods, shaders and resource packs install into this instance. " +
                            "The game reads them the next time it starts.",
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
            title = { Text("Delete instance?", fontWeight = FontWeight.Bold) },
            text = { Text("This permanently deletes all mods, configs and worlds inside this instance.") },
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

    state.launchPreviewSpec?.let { spec ->
        LaunchChecklistDialog(
            state = state,
            spec = spec,
            active = active,
            onDismissLaunchPreview = onDismissLaunchPreview,
            onLaunchGameSurface = onLaunchGameSurface,
            onInstallJre = onInstallJre,
            onBlockedPlay = onBlockedPlay
        )
    }
}

// ── Stage ────────────────────────────────────────────────────────────────────────────────────────

/**
 * Edge-to-edge art with a bottom fade into the page background.
 *
 * The fade is a two-stop vertical gradient drawn over the bitmap - a single composited rect, no
 * blur and no shader. It exists so the title underneath can sit on the artwork's lower edge without
 * a hard seam, which is the one place this design overlaps image and text.
 */
@Composable
private fun InstanceStage(
    instance: MinecraftInstance?,
    art: ImageBitmap?,
    accent: Color,
    height: androidx.compose.ui.unit.Dp,
    onDelete: (() -> Unit)?,
    deleteEnabled: Boolean
) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(height)
    ) {
        // Base gradient: always drawn, so the stage is complete before the bitmap arrives and stays
        // complete if generation ever fails.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        listOf(
                            MaterialTheme.colorScheme.surface,
                            MaterialTheme.colorScheme.background
                        )
                    )
                )
        )
        if (art != null) {
            androidx.compose.foundation.Image(
                bitmap = art,
                contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Crop
            )
        }
        // Fade to the page background. Two stops, one draw.
        Box(
            Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.45f to Color.Transparent,
                        0.88f to MaterialTheme.colorScheme.background.copy(alpha = 0.75f),
                        1f to MaterialTheme.colorScheme.background
                    )
                )
        )
        // A single hairline seam along the bottom edge of the stage: the "console panel" edge.
        Box(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .height(1.dp)
                .background(accent.copy(alpha = 0.22f))
        )
        if (onDelete != null) {
            IconButton(
                onClick = onDelete,
                enabled = deleteEnabled,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .padding(KryonTokens.GutterSm)
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.background.copy(alpha = 0.35f))
            ) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "Delete ${instance?.name ?: "instance"}",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

// ── Primary action ──────────────────────────────────────────────────────────────────────────────

/**
 * The one primary action on the screen.
 *
 * Deliberate rather than decorative. Three things make it read as the thing to press, and none of
 * them is a glow:
 *
 *  - **Scale.** It is the widest and tallest interactive element, and the only filled surface on
 *    the screen. Everything else is text or a hairline.
 *  - **A cut corner.** The leading edge is squared off and the trailing corners are rounded. A
 *    plain pill is the shape of a settings button; the asymmetric corner reads as a console key.
 *  - **A pressed state that moves.** The surface travels 1dp down and the accent dims by 8% while
 *    held, so the control answers the finger immediately instead of waiting for the launch.
 *
 * The label is set in the marker face at 13sp with wide tracking. It is not an icon-only button:
 * "PLAY" is the word that carries the intent, and it stays legible at 1.5x font scale.
 */
@Composable
private fun PlayAction(label: String, enabled: Boolean, onClick: () -> Unit) {
    val accent = KronAccent
    val height = KryonTokens.PrimaryActionHeight
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg = when {
        !enabled -> MaterialTheme.colorScheme.surfaceVariant
        pressed -> accent.copy(alpha = 0.92f)
        else -> accent
    }
    val fg = if (enabled) {
        MaterialTheme.colorScheme.background
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }
    val shape = RoundedCornerShape(
        topStart = 2.dp,
        bottomStart = 2.dp,
        topEnd = KryonTokens.CornerMd,
        bottomEnd = KryonTokens.CornerMd
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .offset(y = if (pressed) 1.dp else 0.dp)
            .height(height)
            .clip(shape)
            .background(bg)
            .clickable(
                enabled = enabled,
                role = Role.Button,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            )
            .semantics { contentDescription = if (enabled) "$label game" else label },
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            Icons.Default.PlayArrow,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(12.dp))
        Text(
            text = label.uppercase(),
            style = NexusDisplay.Marker.copy(letterSpacing = 3.sp, fontSize = 13.sp),
            fontWeight = FontWeight.Black,
            color = fg,
            maxLines = 1
        )
    }
}

// ── Selector ────────────────────────────────────────────────────────────────────────────────────

/**
 * Horizontal pager over the instances.
 *
 * Paging (not a free-scrolling row) because a console selector snaps: one item is always focused,
 * and there is never a half-item ambiguity about what Play will launch. Each page shows the name,
 * the edition, and a focused/unfocused treatment - a thin accent rule under the focused tile and
 * nothing at all under the others.
 */
@Composable
private fun InstanceCarousel(
    instances: List<MinecraftInstance>,
    pagerState: androidx.compose.foundation.pager.PagerState,
    accent: Color,
    actionsLocked: Boolean,
    onPageSelected: (Int) -> Unit
) {
    HorizontalPager(
        state = pagerState,
        contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd),
        pageSpacing = KryonTokens.GutterSm,
        userScrollEnabled = !actionsLocked
    ) { page ->
        val instance = instances.getOrNull(page) ?: return@HorizontalPager
        val focused = pagerState.currentPage == page
        val lift by animateFloatAsState(
            targetValue = if (focused) 1f else 0.55f,
            animationSpec = tween(KryonTokens.MotionStateChangeMs),
            label = "tile-$page"
        )
        Box(modifier = Modifier.fillMaxWidth()) {
            if (focused) {
                NexusFocusUnderlay(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(72.dp),
                    accent = accent
                )
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 72.dp)
                    .clip(RoundedCornerShape(KryonTokens.CornerMd))
                    .clickable(enabled = !actionsLocked) { onPageSelected(page) }
                    .padding(horizontal = KryonTokens.GutterMd, vertical = 12.dp)
                    .semantics {
                        role = Role.Tab
                        selected = focused
                        contentDescription =
                            "${instance.name}, Minecraft ${instance.minecraftVersion}, " +
                                instance.modLoader.displayName + if (focused) ", selected" else ""
                    }
            ) {
                Text(
                    text = instance.name,
                    style = NexusDisplay.Heading,
                    color = if (focused) {
                        MaterialTheme.colorScheme.onBackground
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = lift)
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                // Constrained to the tile: at 1.5x font scale this line is wider than a pager page,
                // and an unconstrained edition line spills over the neighbouring tile.
                BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                    NexusEditionLine(
                        parts = if (maxWidth >= 200.dp) {
                            listOf(instance.minecraftVersion, instance.modLoader.displayName)
                        } else {
                            listOf(instance.minecraftVersion)
                        },
                        color = if (focused) {
                            accent
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = lift * 0.9f)
                        },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
    }
}

// ── Small parts ─────────────────────────────────────────────────────────────────────────────────

@Composable
private fun QuietAction(label: String, onClick: () -> Unit, enabled: Boolean = true) {
    Text(
        text = label.uppercase(),
        style = NexusDisplay.Marker,
        color = if (enabled) {
            MaterialTheme.colorScheme.onSurfaceVariant
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
        },
        modifier = Modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 14.dp),
        maxLines = 1
    )
}

@Composable
private fun TierSelector(
    selected: PerformanceTier,
    enabled: Boolean,
    accent: Color,
    onSelect: (PerformanceTier) -> Unit
) {
    Row(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        PerformanceTier.entries.forEach { tier ->
            val isSel = tier == selected
            val label = when (tier) {
                PerformanceTier.POTATO -> "MIN"
                PerformanceTier.LOW -> "LOW"
                PerformanceTier.BALANCED -> "BAL"
                PerformanceTier.HIGH -> "HIGH"
            }
            Text(
                text = label,
                style = NexusDisplay.Marker.copy(letterSpacing = 0.8.sp),
                fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium,
                color = if (isSel) accent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .clickable(enabled = enabled) { onSelect(tier) }
                    .padding(horizontal = 9.dp, vertical = 8.dp)
                    .semantics {
                        role = Role.RadioButton
                        contentDescription = "${tier.displayName} performance preset"
                    }
            )
        }
    }
}

@Composable
private fun InstallBar(progress: InstallProgress) {
    Column {
        Text(
            text = "${progress.stage.uppercase()}  ${progress.completed}/${progress.total}",
            style = NexusDisplay.Marker,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))
        val fraction = if (progress.total > 0) {
            (progress.completed.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f)
        } else 0f
        LinearProgressIndicator(
            progress = { fraction },
            modifier = Modifier
                .fillMaxWidth()
                .height(2.dp)
                .clip(CircleShape),
            color = KronAccent
        )
    }
}

/**
 * One installed mod, with a working enable/disable switch.
 *
 * The whole row is the target, not just the ON/OFF word: toggling a mod is a routine action and a
 * 20dp glyph is not a fair hit area. The row is 48dp tall and the label carries the state for
 * screen readers, so the state is not expressed by colour alone.
 */
@Composable
private fun ModRow(
    title: String,
    enabled: Boolean,
    showDivider: Boolean,
    toggleEnabled: Boolean,
    onToggle: () -> Unit
) {
    Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
        if (showDivider) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(MaterialTheme.colorScheme.outline.copy(alpha = 0.22f))
            )
        }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .toggleable(
                    value = enabled,
                    enabled = toggleEnabled,
                    role = Role.Switch,
                    onValueChange = { onToggle() }
                ),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = title,
                style = NexusDisplay.Body,
                color = if (enabled) {
                    MaterialTheme.colorScheme.onSurface
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                },
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (enabled) "ON" else "OFF",
                style = NexusDisplay.Marker,
                color = if (enabled) KronAccent else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 10.dp)
            )
        }
    }
}
