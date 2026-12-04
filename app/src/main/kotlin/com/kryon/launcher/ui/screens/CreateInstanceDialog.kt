package com.kryon.launcher.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.ModLoader
import com.kryon.launcher.ui.components.KronAccent
import com.kryon.launcher.ui.theme.KryonTokens
import com.kryon.launcher.ui.theme.NexusDisplay

/**
 * Create-instance dialog.
 *
 * Lives on its own now that both Play and the library open it, and it is styled in the NEXUS
 * language rather than Material's: a tracked marker title, monospace version chips with the
 * required Java major shown on each (that number is the thing people get wrong), and one filled
 * primary action.
 */
@Composable
internal fun CreateInstanceDialog(
    availableVersions: List<String>,
    suggestedVersion: String,
    onDismiss: () -> Unit,
    onCreate: (String, String, ModLoader) -> Unit
) {
    var name by remember { mutableStateOf("") }
    var version by remember { mutableStateOf(suggestedVersion) }
    var loader by remember { mutableStateOf(ModLoader.FABRIC) }
    val accent = KronAccent

    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Column {
                Text(text = "NEW INSTANCE", style = NexusDisplay.Marker, color = accent)
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "Create instance",
                    style = NexusDisplay.Heading,
                    fontWeight = FontWeight.Bold
                )
            }
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Name") },
                    placeholder = { Text("e.g. Smooth Survival") },
                    singleLine = true,
                    shape = RoundedCornerShape(KryonTokens.CornerSm),
                    textStyle = NexusDisplay.Body,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "MINECRAFT VERSION",
                    style = NexusDisplay.Marker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                LazyRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    items(availableVersions) { ver ->
                        val javaMajor = MinecraftVersion.parseOrNull(ver)?.requiredJavaMajor ?: 21
                        SelectChip(
                            label = "$ver  J$javaMajor",
                            selected = version == ver,
                            accent = accent,
                            onClick = { version = ver }
                        )
                    }
                }

                Text(
                    text = "LOADER",
                    style = NexusDisplay.Marker,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    ModLoader.entries.forEach { item ->
                        SelectChip(
                            label = item.displayName,
                            selected = loader == item,
                            accent = accent,
                            onClick = { loader = item }
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onCreate(name.ifBlank { "Minecraft $version" }, version, loader)
                }
            ) { Text("Create") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun SelectChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(KryonTokens.CornerSm))
            .clickable(onClick = onClick)
            .semantics {
                this.selected = selected
                role = Role.RadioButton
                contentDescription = label
            }
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        Text(
            text = label,
            style = NexusDisplay.Meta,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
            color = if (selected) accent else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
        if (selected) {
            // Accent underline: the same selection cue used on tabs, covers and the nav rail.
            Box(
                Modifier
                    .align(androidx.compose.ui.Alignment.BottomCenter)
                    .fillMaxWidth()
                    .height(1.5.dp)
                    .background(accent)
            )
        }
    }
}
