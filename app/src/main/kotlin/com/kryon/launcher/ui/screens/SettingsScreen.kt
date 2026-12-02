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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.model.RendererBackend
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.ui.theme.toColorScheme
import java.io.InputStream
import kotlin.math.roundToInt

@Composable
fun SettingsScreen(
    state: KryonUiState,
    onSelectTheme: (ThemePreset) -> Unit,
    onToggleReducedAnimations: (Boolean) -> Unit,
    onAddOfflineAccount: (String) -> Unit,
    onAddQuickElyByAccount: (String) -> Unit,
    onSignInElyBy: (String, String) -> Unit,
    onSelectAccount: (String) -> Unit,
    onRemoveAccount: (String) -> Unit,
    onUpdateRenderer: (RendererBackend, Int) -> Unit,
    onInstallRecommendedJre: (Int) -> Unit,
    onImportLocalJre: (Int, String, InputStream) -> Unit,
    onImportRendererZip: (RendererBackend, InputStream) -> Unit,
    onImportLwjglZip: (InputStream) -> Unit
) {
    val context = LocalContext.current
    val jrePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.let {
                onImportLocalJre(21, uri.lastPathSegment ?: "jre-21.tar.xz", it)
            }
        }
    }
    val lwjglPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            context.contentResolver.openInputStream(uri)?.let { onImportLwjglZip(it) }
        }
    }
    val rendererPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            val activeRenderer = state.activeInstance?.settings?.renderer
                ?.takeIf { it != RendererBackend.AUTO }
                ?: RendererBackend.MOBILE_GLUES
            context.contentResolver.openInputStream(uri)?.let { onImportRendererZip(activeRenderer, it) }
        }
    }

    var offlineUsername by remember { mutableStateOf("") }
    var elyLogin by remember { mutableStateOf("") }
    var elyPassword by remember { mutableStateOf("") }
    var showAdvanced by remember { mutableStateOf(false) }

    val activeInstance = state.activeInstance
    var scalePercent by remember(activeInstance?.id) {
        mutableFloatStateOf((activeInstance?.settings?.resolutionScalePercent ?: 75).toFloat())
    }
    var selectedRenderer by remember(activeInstance?.id) {
        mutableStateOf(activeInstance?.settings?.renderer ?: RendererBackend.AUTO)
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Accounts Section
        item {
            Text(
                text = "Accounts",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        items(state.accounts, key = { it.id }) { account ->
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (account.isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .clickable { onSelectAccount(account.id) }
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
                            text = if (account.useAuthlibInjector) "${account.authType.displayName} • Skins Enabled" else account.authType.displayName,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (account.isSelected) {
                        Icon(Icons.Default.CheckCircle, contentDescription = "Selected", tint = MaterialTheme.colorScheme.primary)
                    }
                    if (state.accounts.size > 1) {
                        IconButton(onClick = { onRemoveAccount(account.id) }) {
                            Icon(Icons.Default.DeleteOutline, contentDescription = "Remove", tint = MaterialTheme.colorScheme.error)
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
                    OutlinedTextField(
                        value = offlineUsername,
                        onValueChange = { offlineUsername = it },
                        label = { Text("Username") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                if (offlineUsername.isNotBlank()) {
                                    onAddOfflineAccount(offlineUsername)
                                    offlineUsername = ""
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Offline") }
                        Button(
                            onClick = {
                                if (offlineUsername.isNotBlank()) {
                                    onAddQuickElyByAccount(offlineUsername)
                                    offlineUsername = ""
                                }
                            },
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f)
                        ) { Text("Ely.by Quick") }
                    }

                    Spacer(Modifier.height(4.dp))
                    Text("Sign in with Ely.by Account", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = elyLogin,
                        onValueChange = { elyLogin = it },
                        label = { Text("Email or Username") },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = elyPassword,
                        onValueChange = { elyPassword = it },
                        label = { Text("Password") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    )
                    Button(
                        onClick = { onSignInElyBy(elyLogin, elyPassword) },
                        enabled = elyLogin.isNotBlank() && elyPassword.isNotBlank() && !state.isBusyAuthOrSkin,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) { Text("Sign in with Ely.by") }
                }
            }
        }

        // Visual Themes with Color Swatches
        item {
            Text(
                text = "Appearance & Themes",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold
            )
        }

        items(ThemePreset.entries) { preset ->
            val palette = preset.toColorScheme()
            val selected = state.themePreset == preset
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .border(
                        width = if (selected) 1.5.dp else 0.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surface,
                        shape = RoundedCornerShape(16.dp)
                    )
                    .clickable { onSelectTheme(preset) }
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    // Theme Color Swatch Trio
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

        // Smooth UI & Resolution
        item {
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = MaterialTheme.colorScheme.surface,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Speed & Display", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Zero-Lag Launcher Mode", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            Text("Turns off heavy UI animations on older phones", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Switch(
                            checked = state.reducedAnimations,
                            onCheckedChange = onToggleReducedAnimations
                        )
                    }
                    Text("Game Resolution Scale: ${scalePercent.roundToInt()}%", style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.Medium)
                    Slider(
                        value = scalePercent,
                        onValueChange = { scalePercent = it },
                        valueRange = 50f..100f,
                        steps = 9
                    )
                    Button(
                        onClick = { onUpdateRenderer(selectedRenderer, scalePercent.roundToInt()) },
                        enabled = activeInstance != null,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("Save Display Settings")
                    }
                }
            }
        }

        // Collapsible Advanced Engine Tools (Keeps main Settings super clean!)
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
                        Column {
                            Text("Advanced Runtime & Renderers", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                            val jreCount = state.installedJres.size
                            Text("Java Packs: $jreCount • LWJGL: ${state.lwjglJarCount}", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Icon(
                            imageVector = if (showAdvanced) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                            contentDescription = "Toggle Advanced"
                        )
                    }

                    if (showAdvanced) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = { onInstallRecommendedJre(21) },
                                enabled = !state.isDownloadingRuntime,
                                modifier = Modifier.weight(1f)
                            ) { Text("Java 21") }
                            OutlinedButton(
                                onClick = { onInstallRecommendedJre(17) },
                                enabled = !state.isDownloadingRuntime,
                                modifier = Modifier.weight(1f)
                            ) { Text("Java 17") }
                            OutlinedButton(
                                onClick = { onInstallRecommendedJre(8) },
                                enabled = !state.isDownloadingRuntime,
                                modifier = Modifier.weight(1f)
                            ) { Text("Java 8") }
                        }
                        OutlinedButton(
                            onClick = { jrePicker.launch("*/*") },
                            enabled = !state.isDownloadingRuntime,
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Import Local JRE (.tar.xz / .zip)") }

                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            OutlinedButton(
                                onClick = { rendererPicker.launch("application/zip") },
                                modifier = Modifier.weight(1f)
                            ) { Text("Import Renderer") }
                            OutlinedButton(
                                onClick = { lwjglPicker.launch("application/zip") },
                                modifier = Modifier.weight(1f)
                            ) { Text("Import LWJGL") }
                        }

                        RendererBackend.entries.forEach { backend ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { selectedRenderer = backend }
                                    .padding(vertical = 6.dp, horizontal = 4.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(backend.displayName, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
                                    Text(backend.description, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                if (selectedRenderer == backend) {
                                    Icon(Icons.Default.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
