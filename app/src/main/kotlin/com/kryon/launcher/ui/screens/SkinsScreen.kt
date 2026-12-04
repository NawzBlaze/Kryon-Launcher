package com.kryon.launcher.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.skins.OnlineSkinCatalog
import com.kryon.launcher.core.skins.OnlineSkinItem
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.art.rememberBlockWorldArt
import com.kryon.launcher.ui.components.KronAccent
import com.kryon.launcher.ui.components.NexusEditionLine
import com.kryon.launcher.ui.components.SkinFullBodyPreview
import com.kryon.launcher.ui.components.SkinHeadPreview
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.ui.theme.NexusDisplay

/**
 * SKINS - the character.
 *
 * The player is the subject of this screen, so the player is the largest object on it: a full-body
 * render at 200dp inside a stage that is deliberately the same construction as the Play stage
 * (gradient field, one accent seam, no card border). That is the single repeated form in the app -
 * a "stage" - and because it is used for exactly two things (the featured instance and the active
 * character) it reads as identity rather than as a layout template.
 *
 * Everything else is secondary: the saved-skin strip, and then three ways to get a new one, all of
 * which collapse into one input rather than three separate cards.
 */
@Composable
fun SkinsScreen(
    state: KryonUiState,
    onFetchOnlineSkin: (String, SkinModel) -> Unit,
    onFetchElyBySkin: (String) -> Unit,
    onImportLocalSkin: (String, ByteArray, SkinModel) -> Unit,
    onSelectSkin: (String) -> Unit,
    onDeleteSkin: (String) -> Unit
) {
    val context = LocalContext.current
    var searchUser by remember { mutableStateOf("") }
    var selectedOnlineSkin by remember { mutableStateOf<OnlineSkinItem?>(null) }
    var selectedModel by remember { mutableStateOf(SkinModel.CLASSIC) }
    var pendingDeleteSkinId by remember { mutableStateOf<String?>(null) }

    val pngPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.use { it.readBytes() }?.let { bytes ->
                onImportLocalSkin("Custom Skin", bytes, selectedModel)
            }
        }
    }

    val accent = KronAccent
    val activeSkin = state.activeSkin
    // Same low-end signal the artwork on Play uses, so both hero surfaces degrade together.
    val lowEnd = state.optimizationPlan?.tier?.let {
        it == PerformanceTier.POTATO || it == PerformanceTier.LOW
    } ?: true

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
        contentPadding = PaddingValues(bottom = KryonTokens.GutterXl),
        verticalArrangement = Arrangement.spacedBy(0.dp)
    ) {
        // No header block. The stage is the first thing on the screen and the character's own name
        // is the headline underneath it - the screen introduces its subject by showing it. Every
        // other screen names itself first; this one is the exception, on purpose.

        // ── The character stage ──────────────────────────────────────────────────────────────────
        // 224dp, not a hero-sized 300dp. On an 800dp-tall phone this leaves the saved-skin strip
        // and the whole "find a skin" block above the fold; at 268dp the import button was the
        // first thing below it, which buried a core action.
        item(key = "stage") {
            BoxWithConstraints(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(224.dp)
            ) {
                // The same procedural world as Play, because these are the two hero surfaces and
                // they should feel like the same product. Distinction comes from treatment, not
                // from a different picture: here it is dimmed back so the character reads on top,
                // and a portal ring replaces the terrain seam.
                val density = LocalDensity.current
                val artWidthPx = with(density) { maxWidth.roundToPx() }
                val artHeightPx = with(density) { 224.dp.roundToPx() }
                // `instanceId` is a cache key, so the character's name is passed through it: the
                // artwork is deterministic per key, and every skin gets its own world rather than
                // every character standing in the same landscape.
                val art = rememberBlockWorldArt(
                    instanceId = activeSkin?.id ?: "kryon-default-character",
                    widthPx = artWidthPx,
                    heightPx = artHeightPx,
                    accent = accent,
                    skyTop = MaterialTheme.colorScheme.surface,
                    skyBottom = MaterialTheme.colorScheme.background,
                    lowEnd = lowEnd,
                    darkTheme = !state.themePreset.isLight
                )
                Box(
                    Modifier
                        .fillMaxSize()
                        .background(
                            Brush.verticalGradient(
                                listOf(
                                    accent.copy(alpha = 0.10f),
                                    MaterialTheme.colorScheme.background
                                )
                            )
                        )
                )
                if (art != null) {
                    Image(
                        bitmap = art,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        alpha = 0.75f,
                        modifier = Modifier.fillMaxSize()
                    )
                }
                // A single hairline ring sits behind the figure - the "portal" motif, drawn as an
                // outlined circle, which costs one draw and no image.
                Box(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .size(168.dp)
                        .clip(CircleShape)
                        .background(Color.Transparent)
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .clip(CircleShape)
                            .background(
                                Brush.verticalGradient(
                                    listOf(
                                        accent.copy(alpha = 0.06f),
                                        Color.Transparent
                                    )
                                )
                            )
                    )
                }
                SkinFullBodyPreview(
                    localFilePath = activeSkin?.localFilePath,
                    model = activeSkin?.model ?: selectedModel,
                    height = 168.dp,
                    modifier = Modifier.align(Alignment.Center)
                )
                if (state.isBusyAuthOrSkin) {
                    CircularProgressIndicator(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .size(28.dp),
                        strokeWidth = 2.dp,
                        color = accent
                    )
                }
                // Accent seam along the bottom of the stage, matching Play.
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(accent.copy(alpha = 0.20f))
                )
            }
        }

        // ── Active skin identity ─────────────────────────────────────────────────────────────────
        item(key = "identity") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                Text(
                    text = activeSkin?.name ?: "Default character",
                    style = NexusDisplay.Heading,
                    color = MaterialTheme.colorScheme.onBackground,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(4.dp))
                NexusEditionLine(
                    parts = listOfNotNull(
                        (activeSkin?.model ?: selectedModel).displayName,
                        state.activeAccount?.authType?.displayName,
                        initOrNull(state.activeAccount?.username)
                    ),
                    color = accent
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Applies the next time Minecraft launches.",
                    style = NexusDisplay.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ── Saved skins ──────────────────────────────────────────────────────────────────────────
        if (state.skins.isNotEmpty()) {
            item(key = "saved_header") {
                Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                    Spacer(Modifier.height(26.dp))
                    SectionLabel(label = "SAVED", trailing = "${state.skins.size}", accent = accent)
                }
            }
            item(key = "saved_strip") {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(state.skins, key = { it.id }) { skin ->
                        SavedSkinTile(
                            name = skin.name,
                            model = skin.model.displayName,
                            localFilePath = skin.localFilePath,
                            active = skin.isActive,
                            accent = accent,
                            onSelect = { onSelectSkin(skin.id) },
                            onDelete = { pendingDeleteSkinId = skin.id }
                        )
                    }
                }
            }
        }

        // ── Find a skin ──────────────────────────────────────────────────────────────────────────
        item(key = "find") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                Spacer(Modifier.height(28.dp))
                SectionLabel(label = "FIND A SKIN", trailing = null, accent = accent)
                Spacer(Modifier.height(10.dp))
                OutlinedTextField(
                    value = searchUser,
                    onValueChange = { searchUser = it },
                    label = { Text("Minecraft or Ely.by username") },
                    singleLine = true,
                    shape = RoundedCornerShape(KryonTokens.CornerSm),
                    textStyle = NexusDisplay.Body,
                    leadingIcon = {
                        Icon(
                            Icons.Default.Search,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    modifier = Modifier.fillMaxWidth()
                )
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SkinModel.entries.forEach { model ->
                        ModelChip(
                            label = model.displayName,
                            selected = selectedModel == model,
                            accent = accent,
                            onClick = { selectedModel = model }
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Box(Modifier.weight(1f)) {
                        PillAction(
                            label = "Fetch from web",
                            filled = true,
                            enabled = searchUser.isNotBlank() && !state.isBusyAuthOrSkin,
                            onClick = { onFetchOnlineSkin(searchUser, selectedModel) }
                        )
                    }
                    Box(Modifier.weight(1f)) {
                        PillAction(
                            label = "Ely.by",
                            filled = false,
                            enabled = searchUser.isNotBlank() && !state.isBusyAuthOrSkin,
                            onClick = { onFetchElyBySkin(searchUser) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                PillAction(
                    label = "Import PNG from phone",
                    filled = false,
                    enabled = true,
                    onClick = { pngPicker.launch("image/png") }
                )

                Spacer(Modifier.height(28.dp))
                SectionLabel(label = "FEATURED", trailing = null, accent = accent)
                Spacer(Modifier.height(10.dp))
            }
        }

        item(key = "featured") {
            LazyRow(
                contentPadding = PaddingValues(horizontal = KryonTokens.GutterMd),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(
                    OnlineSkinCatalog.featuredSkins.filter { item ->
                        searchUser.isBlank() ||
                            item.displayName.contains(searchUser, ignoreCase = true) ||
                            item.category.contains(searchUser, ignoreCase = true)
                    },
                    key = { it.username }
                ) { item ->
                    OnlineSkinTile(
                        item = item,
                        picked = selectedOnlineSkin?.username == item.username,
                        accent = accent,
                        onPick = { selectedOnlineSkin = item }
                    )
                }
            }
        }

        selectedOnlineSkin?.let { picked ->
            item(key = "setup_selected") {
                Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                    Spacer(Modifier.height(14.dp))
                    PillAction(
                        label = if (state.isBusyAuthOrSkin) {
                            "Setting up ${picked.displayName}…"
                        } else {
                            "Set ${picked.displayName} as my skin"
                        },
                        filled = true,
                        enabled = !state.isBusyAuthOrSkin,
                        onClick = { onFetchOnlineSkin(picked.username, picked.model) }
                    )
                }
            }
        }

        // ── Footnote ─────────────────────────────────────────────────────────────────────────────
        item(key = "footnote") {
            Column(modifier = Modifier.padding(horizontal = KryonTokens.GutterMd)) {
                Spacer(Modifier.height(24.dp))
                Text(
                    text = "Online skins are browsed from the web and only saved to this device " +
                        "when you set them. A skin does not change gameplay.",
                    style = NexusDisplay.Meta,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    pendingDeleteSkinId?.let { skinId ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSkinId = null },
            title = { Text("Delete skin?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove this saved skin from your library?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSkin(skinId)
                        pendingDeleteSkinId = null
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error
                    )
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSkinId = null }) { Text("Cancel") }
            }
        )
    }
}

// ── parts ───────────────────────────────────────────────────────────────────────────────────────

@Composable
private fun SectionLabel(label: String, trailing: String?, accent: Color) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = label,
            style = NexusDisplay.Marker.copy(letterSpacing = 1.6.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.width(10.dp))
        Box(
            Modifier
                .weight(1f)
                .height(1.dp)
                .background(accent.copy(alpha = 0.20f))
        )
        if (trailing != null) {
            Spacer(Modifier.width(10.dp))
            Text(
                text = trailing,
                style = NexusDisplay.Meta,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * A saved skin.
 *
 * The active one is marked by the accent seam under the tile plus full-strength type - the same
 * two signals the instance covers use, so "selected" means the same thing on every screen.
 */
@Composable
private fun SavedSkinTile(
    name: String,
    model: String,
    localFilePath: String?,
    active: Boolean,
    accent: Color,
    onSelect: () -> Unit,
    onDelete: () -> Unit
) {
    Column(modifier = Modifier.width(96.dp)) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(112.dp)
                .clip(RoundedCornerShape(KryonTokens.CornerSm))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
                .clickable(onClick = onSelect)
                .semantics {
                    selected = active
                    role = Role.RadioButton
                    contentDescription = "$name, $model" + if (active) ", active" else ""
                }
        ) {
            SkinHeadPreview(
                localFilePath = localFilePath,
                size = 56.dp,
                modifier = Modifier.align(Alignment.Center)
            )
            if (active) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(accent)
                )
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .size(30.dp)
            ) {
                Icon(
                    Icons.Default.DeleteOutline,
                    contentDescription = "Delete $name",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                    modifier = Modifier.size(15.dp)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = name,
            style = NexusDisplay.Body.copy(fontSize = 12.sp, lineHeight = 16.sp),
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
            color = if (active) {
                MaterialTheme.colorScheme.onBackground
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = model.uppercase(),
            style = NexusDisplay.Marker.copy(fontSize = 8.5.sp, letterSpacing = 0.8.sp),
            color = if (active) accent else MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun OnlineSkinTile(
    item: OnlineSkinItem,
    picked: Boolean,
    accent: Color,
    onPick: () -> Unit
) {
    Column(
        modifier = Modifier
            .width(104.dp)
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .clickable(onClick = onPick)
            .semantics {
                selected = picked
                role = Role.RadioButton
                contentDescription = item.displayName
            }
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(126.dp)
                .clip(RoundedCornerShape(KryonTokens.CornerSm))
                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f)),
            contentAlignment = Alignment.Center
        ) {
            AsyncImage(
                model = item.previewBodyUrl,
                contentDescription = null,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(width = 64.dp, height = 100.dp)
                    .clip(RoundedCornerShape(KryonTokens.CornerSm))
            )
            if (picked) {
                Box(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .height(2.dp)
                        .background(accent)
                )
            }
        }
        Spacer(Modifier.height(6.dp))
        Text(
            text = item.displayName,
            style = NexusDisplay.Body.copy(fontSize = 12.sp, lineHeight = 16.sp),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            text = item.category.uppercase(),
            style = NexusDisplay.Marker.copy(fontSize = 8.5.sp, letterSpacing = 0.8.sp),
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun ModelChip(label: String, selected: Boolean, accent: Color, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .background(
                if (selected) accent.copy(alpha = 0.15f)
                else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)
            )
            .clickable(onClick = onClick)
            .semantics {
                this.selected = selected
                role = Role.RadioButton
                contentDescription = label
            }
            .padding(horizontal = 14.dp, vertical = 8.dp)
    ) {
        Text(
            text = label.uppercase(),
            style = NexusDisplay.Marker,
            fontWeight = FontWeight.Bold,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
}

@Composable
private fun PillAction(
    label: String,
    filled: Boolean,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val accent = KronAccent
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(46.dp)
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .background(
                when {
                    !enabled -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    filled -> accent
                    else -> MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
                }
            )
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = label.uppercase(),
            style = NexusDisplay.Marker.copy(letterSpacing = 1.0.sp),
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

/** First two characters of a username, uppercased, or null when there is no account. */
private fun initOrNull(username: String?): String? =
    username?.trim()?.takeIf { it.isNotEmpty() }?.take(2)?.uppercase()
