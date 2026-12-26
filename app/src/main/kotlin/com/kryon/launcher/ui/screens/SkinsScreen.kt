package com.kryon.launcher.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDownload
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.UploadFile
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.kryon.launcher.core.model.SkinModel
import com.kryon.launcher.core.skins.OnlineSkinCatalog
import com.kryon.launcher.core.skins.OnlineSkinItem
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.components.KryonEmptyState
import com.kryon.launcher.ui.components.SectionHeader
import com.kryon.launcher.ui.components.SkinFullBodyPreview
import com.kryon.launcher.ui.components.SkinHeadPreview

@Composable
fun SkinsScreen(
    state: KryonUiState,
    onFetchOnlineSkin: (String, SkinModel) -> Unit,
    onFetchElyBySkin: (String) -> Unit,
    onImportLocalSkin: (String, ByteArray, SkinModel) -> Unit,
    onSelectSkin: (String) -> Unit,
    onDeleteSkin: (String) -> Unit,
    /**
     * Installs the skin-provider mod for the active profile. An offline-mode
     * server never sends skin data, so other players look like default Steves
     * no matter what the launcher does — the client has to fetch skins itself.
     */
    onInstallSkinSupport: () -> Unit = {}
) {
    val context = LocalContext.current
    var searchUser by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf("All") }
    var visibleLimit by remember { mutableStateOf(60) }
    var selectedOnlineSkin by remember { mutableStateOf<OnlineSkinItem?>(null) }
    var selectedModel by remember { mutableStateOf(SkinModel.CLASSIC) }
    var pendingDeleteSkinId by remember { mutableStateOf<String?>(null) }

    val pngPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            if (bytes != null) {
                onImportLocalSkin("Custom Skin", bytes, selectedModel)
            }
        }
    }

    val filteredSkins = remember(searchUser, selectedCategory) {
        OnlineSkinCatalog.featuredSkins.filter { item ->
            val matchesCat = selectedCategory == "All" ||
                item.category.equals(selectedCategory, ignoreCase = true)
            val matchesQuery = searchUser.isBlank() ||
                item.displayName.contains(searchUser, ignoreCase = true) ||
                item.username.contains(searchUser, ignoreCase = true) ||
                item.category.contains(searchUser, ignoreCase = true)
            matchesCat && matchesQuery
        }
    }
    val displayedSkins = remember(filteredSkins, visibleLimit, searchUser) {
        if (searchUser.isNotBlank()) filteredSkins.take(120)
        else filteredSkins.take(visibleLimit)
    }
    val skinRows = remember(displayedSkins) { displayedSkins.chunked(3) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Column(
                modifier = Modifier.padding(top = 3.dp, bottom = 1.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                Text(
                    text = "YOUR CHARACTER",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Show up as yourself.",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onBackground,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "Choose a skin, bring in your own, or find a familiar face.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Other players' skins: the honest explanation, plus the one action that
        // actually changes anything (a client-side skin provider).
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(18.dp)
                    )
                    .padding(16.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "OTHER PLAYERS' SKINS",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.secondary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "An offline-mode server never sends skin data, so friends show up as " +
                            "default skins. A client-side skin provider fetches them for you.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onInstallSkinSupport,
                        enabled = !state.isBusyOperation,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            Icons.Default.CloudDownload,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("Install skin support (CustomSkinLoader)")
                    }
                    Text(
                        text = "Needs a Fabric profile. Your own skin already works here — this only " +
                            "affects how you see everyone else.",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Active Character Showcase
        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(22.dp))
                    .background(
                        Brush.verticalGradient(
                            listOf(
                                MaterialTheme.colorScheme.primaryContainer,
                                MaterialTheme.colorScheme.surface
                            )
                        )
                    )
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.25f),
                        RoundedCornerShape(22.dp)
                    )
                    .padding(18.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkinFullBodyPreview(
                        localFilePath = state.activeSkin?.localFilePath,
                        model = state.activeSkin?.model ?: selectedModel,
                        height = 148.dp
                    )
                    Spacer(Modifier.width(18.dp))
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Surface(
                            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            shape = CircleShape
                        ) {
                            Text(
                                text = state.activeAccount?.authType?.displayName ?: "Offline",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
                            )
                        }
                        Text(
                            text = state.activeSkin?.name ?: "Default Character",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.ExtraBold
                        )
                        Text(
                            text = state.activeSkin?.model?.displayName ?: "Pick any online skin below",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (state.isBusyAuthOrSkin) {
                            LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                        }
                    }
                }
            }
        }

        // Web-Streamed Online Skins Gallery (Zero storage until user taps Setup!)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "Online Skins Gallery (${OnlineSkinCatalog.featuredSkins.size}+)",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "${filteredSkins.size} found",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                Text(
                    text = "Previews stream live — nothing is downloaded until you tap Setup Skin.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                OutlinedTextField(
                    value = searchUser,
                    onValueChange = {
                        searchUser = it
                        visibleLimit = 60
                    },
                    label = { Text("Search 1,000+ skins or any player name") },
                    singleLine = true,
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                )

                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(OnlineSkinCatalog.categories) { cat ->
                        FilterChip(
                            selected = selectedCategory == cat,
                            onClick = {
                                selectedCategory = cat
                                visibleLimit = 60
                            },
                            label = { Text(cat) }
                        )
                    }
                }

                // 1-Tap Setup Selected Online Skin
                selectedOnlineSkin?.let { picked ->
                    Button(
                        onClick = { onFetchOnlineSkin(picked.username, picked.model) },
                        enabled = !state.isBusyAuthOrSkin,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        if (state.isBusyAuthOrSkin) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text("Downloading & applying ${picked.displayName}...")
                        } else {
                            Icon(Icons.Default.CloudDownload, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Download & Setup ${picked.displayName}", fontWeight = FontWeight.Bold)
                        }
                    }
                }

                if (searchUser.isNotBlank()) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { onFetchOnlineSkin(searchUser, selectedModel) },
                            enabled = !state.isBusyAuthOrSkin,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Use '$searchUser'", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        OutlinedButton(
                            onClick = { onFetchElyBySkin(searchUser) },
                            enabled = !state.isBusyAuthOrSkin,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Ely.by Skin", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
        }

        items(skinRows, key = { row -> row.joinToString("_") { it.username } }) { rowItems ->
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                rowItems.forEach { item ->
                    val isPicked = selectedOnlineSkin?.username == item.username
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isPicked) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .border(
                                width = if (isPicked) 1.5.dp else 1.dp,
                                color = if (isPicked) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline.copy(alpha = 0.25f),
                                shape = RoundedCornerShape(16.dp)
                            )
                            .clickable { selectedOnlineSkin = item }
                    ) {
                        Column(
                            modifier = Modifier.padding(8.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            AsyncImage(
                                model = item.previewBodyUrl,
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier
                                    .size(width = 58.dp, height = 82.dp)
                                    .clip(RoundedCornerShape(10.dp))
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = item.displayName,
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = item.category,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                                maxLines = 1
                            )
                        }
                    }
                }
                repeat(3 - rowItems.size) {
                    Spacer(Modifier.weight(1f))
                }
            }
        }

        // A search that legitimately finds nothing gets an explanation and a way
        // out instead of an empty gap under the search field.
        if (filteredSkins.isEmpty()) {
            item {
                KryonEmptyState(
                    icon = Icons.Default.Search,
                    title = if (searchUser.isBlank()) "No skins in this category" else "No skins match \"$searchUser\"",
                    body = if (searchUser.isBlank()) {
                        "Pick another category, or paste any Minecraft username above and tap Use to fetch their skin directly."
                    } else {
                        "Skin sites only know players who have uploaded a skin. Try the exact username, or import a PNG with the Upload button below."
                    },
                    actionLabel = "Clear filters",
                    onAction = {
                        searchUser = ""
                        selectedCategory = "All"
                        visibleLimit = 60
                    }
                )
            }
        }

        if (displayedSkins.size < filteredSkins.size) {
            item {
                OutlinedButton(
                    onClick = { visibleLimit += 60 },
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("Load More Skins (${filteredSkins.size - displayedSkins.size} remaining)")
                }
            }
        }

        // Upload Local Skin
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        text = "Import Skin File (.png)",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        SkinModel.entries.forEach { model ->
                            FilterChip(
                                selected = selectedModel == model,
                                onClick = { selectedModel = model },
                                label = { Text(model.displayName) }
                            )
                        }
                    }
                    OutlinedButton(
                        onClick = { pngPicker.launch("image/png") },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.UploadFile, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Pick Skin PNG from Phone", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }

        item {
            SectionHeader("Saved Skins (${state.skins.size})")
        }

        items(state.skins, key = { it.id }) { skin ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (skin.isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectSkin(skin.id) }
                    .animateItem()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkinHeadPreview(localFilePath = skin.localFilePath, size = 46.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(skin.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
                        Text(skin.model.displayName, style = MaterialTheme.typography.labelSmall)
                    }
                    if (skin.isActive) {
                        Icon(
                            Icons.Default.CheckCircle,
                            contentDescription = "Active",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    IconButton(onClick = { pendingDeleteSkinId = skin.id }) {
                        Icon(
                            Icons.Default.DeleteOutline,
                            contentDescription = "Delete ${skin.name}",
                            tint = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        }
    }

    pendingDeleteSkinId?.let { skinId ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingDeleteSkinId = null },
            title = { Text("Delete Skin?", fontWeight = FontWeight.Bold) },
            text = { Text("Remove this saved skin from your library?") },
            confirmButton = {
                Button(
                    onClick = {
                        onDeleteSkin(skinId)
                        pendingDeleteSkinId = null
                    },
                    colors = androidx.compose.material3.ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                ) { Text("Delete") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { pendingDeleteSkinId = null }) { Text("Cancel") }
            }
        )
    }
}
