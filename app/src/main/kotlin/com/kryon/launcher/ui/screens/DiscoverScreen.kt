package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.defaultMinSize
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
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.KryonEmptyState
import com.kryon.launcher.ui.theme.KryonSpacing
import com.kryon.launcher.ui.components.KryonShimmer
import com.kryon.launcher.ui.components.KryonSkeletonList
import com.kryon.launcher.ui.components.SectionHeader

@Composable
fun DiscoverScreen(
    state: KryonUiState,
    onQueryChange: (String) -> Unit,
    onSelectKind: (ResourceKind) -> Unit,
    onSearch: () -> Unit,
    onInstallProject: (ModProject) -> Unit,
    onConfirmShaderInstall: () -> Unit,
    onSwitchTierForShader: () -> Unit,
    onDismissShaderInstall: () -> Unit
) {
    LaunchedEffect(Unit) {
        if (state.searchResults.isEmpty() && !state.isSearchingMods) {
            onSearch()
        }
    }

    // Shader install on a weak tier: warn first without inventing measurements, offer the
    // one-tap switch to Balanced (the right tier for shaders), or proceed anyway.
    state.pendingShaderInstall?.let { pending ->
        val tier = state.performanceTier
        AlertDialog(
            onDismissRequest = onDismissShaderInstall,
            title = {
                Text(if (tier == PerformanceTier.POTATO) "Shaders on Potato?" else "Shaders on Low?")
            },
            text = {
                Text(
                    if (tier == PerformanceTier.POTATO) {
                        "Shader packs are much heavier on Potato and can make the game unplayable. Balanced is the recommended tier: it keeps more detail without the same shader cost. Your own benchmark is the final check."
                    } else {
                        "Shaders are heavy on the Low preset and can make the game stutter or look muddy. Balanced is the recommended tier; your benchmark is the final check."
                    }
                )
            },
            confirmButton = {
                TextButton(onClick = onSwitchTierForShader) { Text("Switch to Balanced & install") }
            },
            dismissButton = {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = onDismissShaderInstall) { Text("Cancel") }
                    TextButton(onClick = onConfirmShaderInstall) { Text("Install anyway") }
                }
            }
        )
    }

    val active = state.activeInstance

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = KryonSpacing.screenGutter, vertical = KryonSpacing.md)
    ) {
        Column(
            modifier = Modifier.padding(top = 5.dp, bottom = 13.dp),
            verticalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            Text(
                text = "THE LIBRARY",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.secondary,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "Find your next favourite.",
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = active?.let { "Showing releases for Minecraft ${it.minecraftVersion} · ${it.modLoader.displayName}" }
                    ?: "Search mods, shaders and resource packs.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Search Bar
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            placeholder = { Text("Search the Modrinth library") },
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { onSearch() }),
            trailingIcon = {
                IconButton(onClick = onSearch) {
                    Icon(Icons.Default.Search, contentDescription = "Search")
                }
            },
            modifier = Modifier.fillMaxWidth()
        )

        Spacer(Modifier.height(10.dp))

        // Category Pills
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ResourceKind.entries) { kind ->
                val selected = state.searchResourceKind == kind
                Surface(
                    shape = CircleShape,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .clip(CircleShape)
                        .clickable { onSelectKind(kind) }
                ) {
                    Text(
                        text = kind.displayName + "s",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                        // I-45: 8 dp padding gave a 36 dp chip; 14 dp reaches 48 dp.
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 14.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(8.dp))

        if (active?.modLoader == com.kryon.launcher.core.model.ModLoader.VANILLA &&
            (state.searchResourceKind == ResourceKind.MOD || state.searchResourceKind == ResourceKind.SHADER)
        ) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 8.dp)
            ) {
                Text(
                    text = if (state.searchResourceKind == ResourceKind.MOD) {
                        "Active instance '${active.name}' is Vanilla. Create a Fabric instance to run mods."
                    } else {
                        "Active instance '${active.name}' is Vanilla. Shaders require a Fabric instance with Iris."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                )
            }
        }

        // Quick Search Presets for Easy Discovery
        val quickQueries = listOf(
            "FPS Boost" to "sodium",
            "Mobile Shader" to "makeup-ultra-fast",
            "Bedrock Touch" to "touchcontroller",
            "MiniMap" to "minimap",
            "Dynamic Lights" to "lambdynamiclights"
        )
        LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            items(quickQueries) { (label, term) ->
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surface,
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable {
                            onQueryChange(term)
                            onSearch()
                        }
                ) {
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        // I-45: 6 dp padding gave a 26 dp chip; 17 dp reaches 48 dp.
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 17.dp)
                    )
                }
            }
        }

        Spacer(Modifier.height(10.dp))

        if (state.isInstallingItem) {
            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(6.dp))
        }

        if (state.isSearchingMods) {
            // Skeletons, not a spinner: the wait is the same length, but the
            // screen already shows the shape of what is arriving.
            Column(
                modifier = Modifier.fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                KryonShimmer(
                    modifier = Modifier
                        .fillMaxWidth(0.45f)
                        .height(12.dp)
                )
                KryonSkeletonList(count = 5)
                Text(
                    text = "Fetching releases for ${active?.let { "${it.minecraftVersion} · ${it.modLoader.displayName}" } ?: "your profile"}…",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        } else {
            LazyColumn(
                contentPadding = PaddingValues(bottom = 16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                // Keep performance add-ons opt-in and individually reviewed; avoid a one-tap bundle.
                if (state.searchResourceKind == ResourceKind.MOD && active != null) {
                    item {
                        Surface(
                            shape = RoundedCornerShape(16.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "For ${active.minecraftVersion} (${active.modLoader.displayName}). Check each mod's version, loader, dependencies and conflicts before installing. Performance gains are not guaranteed.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                if (state.searchResults.isEmpty()) {
                    item {
                        KryonEmptyState(
                            icon = Icons.Default.Search,
                            title = if (state.searchQuery.isBlank()) "Nothing to show yet" else "No results for \"${state.searchQuery}\"",
                            body = "Check the spelling, try a shorter keyword, or switch the category above. Results are filtered to the active profile's Minecraft version and loader.",
                            actionLabel = "Search again",
                            onAction = onSearch
                        )
                    }
                }

                if (state.searchResults.isNotEmpty()) {
                    item(key = "results-header") {
                        // One page, most-downloaded first — say so instead of implying the whole
                        // library was searched (the client sends index=downloads, no offset yet).
                        SectionHeader("Top ${state.searchResults.size} by downloads")
                    }
                }

                items(state.searchResults, key = { it.projectId }) { project ->
                    val isInstalled = project.slug in state.installedSlugs
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .fillMaxWidth()
                            .border(
                                1.dp,
                                MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f),
                                RoundedCornerShape(16.dp)
                            )
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            AsyncImage(
                                model = project.iconUrl,
                                contentDescription = project.title,
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(MaterialTheme.colorScheme.surfaceVariant)
                            )
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = project.title,
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = project.description,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    maxLines = 2,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    text = "${project.author} • ${formatDownloads(project.downloads)} downloads",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            // I-17: an icon-only 40 dp button was the smallest target on the
                            // screen and the only way to act on a result. Label + 48 dp minimum
                            // gives it a real hit area and says what it does without a tooltip.
                            Button(
                                onClick = { onInstallProject(project) },
                                enabled = !state.isInstallingItem && !state.isBusyOperation &&
                                    (active != null || project.resourceKind == ResourceKind.MODPACK),
                                shape = RoundedCornerShape(12.dp),
                                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                                modifier = Modifier.defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
                            ) {
                                Icon(
                                    imageVector = if (isInstalled) Icons.Default.Check else Icons.Default.Download,
                                    contentDescription = null,
                                    modifier = Modifier.size(18.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    text = if (isInstalled) "Reinstall" else "Install",
                                    style = MaterialTheme.typography.labelLarge,
                                    maxLines = 1
                                )
                            }
                        }
                    }
                }

                // Desktop PVP clients shelf (ROADMAP Phase 3 #4): honest
                // cards, never a fake install. Every mainstream PVP client
                // is a desktop launcher — the shelf says so and points at
                // Kryon's Android alternative instead of a dead end.
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        SectionHeader("PVP clients — desktop only")
                        DesktopClientCard(
                            name = "Lunar Client",
                            blurb = "65+ mods — keystrokes, FPS, replay. Windows/macOS/Linux only; it cannot run on Android.",
                            site = "https://lunarclient.com"
                        )
                        DesktopClientCard(
                            name = "Badlion Client",
                            blurb = "100+ PVP mods, launched inside Lunar. Desktop only — no Android build exists.",
                            site = "https://badlion.com"
                        )
                        DesktopClientCard(
                            name = "Dawn (ex-Feather)",
                            blurb = "Keystrokes, CPS, reach display — desktop only, and none of those overlays exist in Kryon either.",
                            site = "https://featherclient.org"
                        )
                        // This paragraph used to promise "keystrokes + CPS" and a "Kryon PVP Pack"
                        // that the launcher has never shipped (the CPS/LMB widgets were removed with
                        // their HUD widgets). Advertising a feature that does not exist is the one
                        // thing this project cannot do, so it lists what the HUD actually provides.
                        Text(
                            text = "What Kryon has on Android instead: the Bedrock-style pad, a full HUD " +
                                "editor with undo, an FPS chip, look sensitivity, and one-tap chat, " +
                                "gamemode and camera keys. It does not draw keystroke, CPS or reach overlays.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DesktopClientCard(name: String, blurb: String, site: String) {
    val uriHandler = androidx.compose.ui.platform.LocalUriHandler.current
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surface,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(name, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                Text(
                    "DESKTOP ONLY",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Text(
                blurb,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                site.removePrefix("https://"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                // I-45: labelSmall link, 17 dp of padding each side puts the tap at 48 dp.
                modifier = Modifier
                    .clickable { uriHandler.openUri(site) }
                    .padding(vertical = 17.dp)
            )
        }
    }
}

private fun formatDownloads(count: Long): String = when {
    count >= 1_000_000 -> "${"%.1f".format(count / 1_000_000.0)}M"
    count >= 1_000 -> "${"%.1f".format(count / 1_000.0)}K"
    else -> count.toString()
}
