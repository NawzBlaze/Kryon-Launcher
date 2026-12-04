package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kryon.launcher.core.model.ModProject
import com.kryon.launcher.core.model.ResourceKind
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.KronAccent
import com.kryon.launcher.ui.components.NexusEditionLine
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.ui.theme.NexusDisplay

/**
 * MODS - discovery.
 *
 * The one rule this screen enforces visually: **you can never lose sight of what you are installing
 * into.** The compatibility target is pinned directly under the header as a live line
 * (version · loader), and it is restated on every result row, because the single most common way a
 * mod install goes wrong is installing into the wrong version.
 *
 * Results are a list of one-line rows, not cards. A card per result means a 50dp icon, a 2-line
 * description and a button inside a rounded rectangle - three times the vertical cost for the same
 * information, and about four results per screen instead of nine.
 */
@Composable
fun ModsScreen(
    state: KryonUiState,
    onQueryChange: (String) -> Unit,
    onSelectKind: (ResourceKind) -> Unit,
    onSearch: () -> Unit,
    onInstallProject: (ModProject) -> Unit
) {
    LaunchedEffect(Unit) {
        if (state.searchResults.isEmpty() && !state.isSearchingMods) {
            onSearch()
        }
    }

    val active = state.activeInstance
    val accent = KronAccent
    val focus = LocalFocusManager.current

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        // ── Header ───────────────────────────────────────────────────────────────────────────────
        Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
            Spacer(Modifier.height(KryonTokens.GutterLg))

            // Mods leads with *what it installs into*, not with its own name. The compatibility
            // binding in monospace over the title is the screen's identity: you are browsing for
            // one specific instance, and that instance is the first thing you read. The title is
            // the smaller word here rather than the 30sp display line used elsewhere, so no two
            // screens open with the same eyebrow-plus-headline shape.
            if (active != null) {
                NexusEditionLine(
                    // The compatibility binding, in the order it matters. No instance name: this
                    // screen is already scoped to the selected instance, and adding a name here
                    // pushed the version off the end of the line at 320dp.
                    parts = listOf(
                        "MC ${active.minecraftVersion}",
                        active.modLoader.displayName.uppercase(),
                        "${state.instanceMods.size} installed"
                    ),
                    color = accent
                )
                Spacer(Modifier.height(2.dp))
            } else {
                Text(
                    text = "NO INSTANCE SELECTED — create one in Play before installing",
                    style = NexusDisplay.Marker,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(2.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "Mods",
                    style = NexusDisplay.Heading.copy(fontSize = 22.sp, lineHeight = 26.sp),
                    color = MaterialTheme.colorScheme.onBackground
                )
                Spacer(Modifier.width(KryonTokens.GutterSm))
                // A single hairline following the title carries the "discovery" register without
                // a second label.
                Box(
                    Modifier
                        .weight(1f)
                        .padding(top = 3.dp)
                        .height(1.dp)
                        .background(accent.copy(alpha = 0.35f))
                )
                if (state.isInstallingItem) {
                    Spacer(Modifier.width(KryonTokens.GutterSm))
                    CircularProgressIndicator(
                        modifier = Modifier.size(16.dp),
                        strokeWidth = 2.dp,
                        color = accent
                    )
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // ── Search ───────────────────────────────────────────────────────────────────────────────
        OutlinedTextField(
            value = state.searchQuery,
            onValueChange = onQueryChange,
            placeholder = {
                Text(
                    text = "Search mods, shaders, resource packs",
                    style = NexusDisplay.Body,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            singleLine = true,
            shape = RoundedCornerShape(KryonTokens.CornerSm),
            textStyle = NexusDisplay.Body,
            colors = OutlinedTextFieldDefaults.colors(
                unfocusedBorderColor = MaterialTheme.colorScheme.outline.copy(alpha = 0.4f),
                focusedBorderColor = accent,
                cursorColor = accent
            ),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = {
                focus.clearFocus()
                onSearch()
            }),
            trailingIcon = {
                IconButton(onClick = {
                    focus.clearFocus()
                    onSearch()
                }) {
                    Icon(
                        Icons.Default.Search,
                        contentDescription = "Search",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = KryonTokens.GutterMd)
        )

        Spacer(Modifier.height(12.dp))

        // ── Kind selector ────────────────────────────────────────────────────────────────────────
        // Text with an underline indicator instead of three filled pills. Same information, no
        // rounded-rectangle chrome, and it reads as a category switch rather than a filter panel.
        LazyRow(
            contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd),
            horizontalArrangement = Arrangement.spacedBy(20.dp)
        ) {
            items(ResourceKind.entries) { kind ->
                val selected = state.searchResourceKind == kind
                Column(
                    modifier = Modifier
                        .clickable { onSelectKind(kind) }
                        .semantics {
                            this.selected = selected
                            role = Role.Tab
                            contentDescription = kind.displayName
                        }
                ) {
                    Text(
                        text = kind.displayName.uppercase(),
                        style = NexusDisplay.Marker.copy(letterSpacing = 1.4.sp),
                        color = if (selected) {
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
                            .background(if (selected) accent else androidx.compose.ui.graphics.Color.Transparent)
                    )
                }
            }
        }

        Spacer(Modifier.height(4.dp))

        // ── Results ──────────────────────────────────────────────────────────────────────────────
        when {
            state.isSearchingMods -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.TopCenter
                ) {
                    LinearProgressIndicator(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(2.dp),
                        color = accent
                    )
                }
            }

            state.searchResults.isEmpty() -> {
                Column(
                    modifier = Modifier.padding(KryonTokens.GutterMd),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = "No results",
                        style = NexusDisplay.Heading,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    Text(
                        text = "Try a different keyword, or check your connection.",
                        style = NexusDisplay.Body,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            else -> {
                LazyColumn(
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = PaddingValues(bottom = KryonTokens.GutterXl)
                ) {
                    items(state.searchResults, key = { it.projectId }) { project ->
                        val installed = project.slug in state.installedSlugs
                        ModResultRow(
                            project = project,
                            installed = installed,
                            targetVersion = active?.minecraftVersion,
                            targetLoader = active?.modLoader?.displayName,
                            accent = accent,
                            enabled = !state.isInstallingItem && !state.isBusyOperation && active != null,
                            onInstall = { onInstallProject(project) }
                        )
                    }
                }
            }
        }
    }
}

/**
 * One result. Icon, name, a single metadata line that always includes the compatibility target, and
 * a trailing install affordance that is a glyph rather than a full button - at nine rows per screen
 * a row of filled buttons becomes the loudest thing on the page.
 */
@Composable
private fun ModResultRow(
    project: ModProject,
    installed: Boolean,
    targetVersion: String?,
    targetLoader: String?,
    accent: androidx.compose.ui.graphics.Color,
    enabled: Boolean,
    onInstall: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            .padding(horizontal = KryonTokens.GutterMd, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        AsyncImage(
            model = project.iconUrl,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(40.dp)
                .clip(RoundedCornerShape(KryonTokens.CornerSm))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        )
        Spacer(Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = project.title,
                style = NexusDisplay.Body,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            // Compatibility context on every single row, not just in the header.
            Text(
                text = buildString {
                    // Deliberately short: this line sits beside a trailing install glyph on a
                    // 320dp screen. Author, download count and the compatibility target are the
                    // three things worth the width; the loader is already pinned in the header.
                    append(project.author)
                    append("  ·  ")
                    append(formatDownloads(project.downloads))
                    if (targetVersion != null) {
                        append("  ·  MC ")
                        append(targetVersion)
                    }
                },
                style = NexusDisplay.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            val description = project.description
            if (description.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text(
                    text = description,
                    style = NexusDisplay.Body.copy(fontSize = 12.sp, lineHeight = 16.sp),
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Spacer(Modifier.width(10.dp))
        IconButton(
            onClick = onInstall,
            enabled = enabled,
            modifier = Modifier.size(40.dp)
        ) {
            if (installed) {
                Icon(
                    Icons.Default.Check,
                    contentDescription = "Reinstall ${project.title}",
                    tint = accent,
                    modifier = Modifier.size(19.dp)
                )
            } else {
                Icon(
                    Icons.Default.Download,
                    contentDescription = "Install ${project.title}",
                    tint = if (enabled) {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.35f)
                    },
                    modifier = Modifier.size(19.dp)
                )
            }
        }
    }
}

/** Compact download count. Short units because this is read inside a metadata line. */
private fun formatDownloads(count: Long): String = when {
    count >= 1_000_000 -> "%.1fM".format(count / 1_000_000.0)
    count >= 1_000 -> "%.1fK".format(count / 1_000.0)
    else -> count.toString()
}
