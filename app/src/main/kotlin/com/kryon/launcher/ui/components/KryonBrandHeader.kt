package com.kryon.launcher.ui.components

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.kryon.launcher.R
import com.kryon.launcher.core.model.Account
import com.kryon.launcher.core.model.PerformanceTier

@Composable
fun KryonTopBar(
    activeAccount: Account?,
    activeSkinPath: String?,
    performanceTier: PerformanceTier?,
    onProfileClick: () -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Image(
                    painter = painterResource(id = R.drawable.kryon_brand_logo),
                    contentDescription = "Kryon Launcher Logo",
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                )
                Spacer(Modifier.width(10.dp))
                Column {
                    Text(
                        text = "Kryon",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onBackground
                    )
                    // Phase 4: professional subtitle copy. The old strings ("Minimal game
                    // settings", "Higher game settings", etc.) were inconsistent and
                    // "Higher" was ungrammatical. Now uses the tier's displayName + a
                    // clean noun phrase so the top bar reads as a finished product.
                    Text(
                        text = when (performanceTier) {
                            PerformanceTier.POTATO -> "Potato tier · Minecraft Java Edition"
                            PerformanceTier.LOW -> "Low tier · Minecraft Java Edition"
                            PerformanceTier.BALANCED -> "Balanced tier · Minecraft Java Edition"
                            PerformanceTier.HIGH -> "High tier · Minecraft Java Edition"
                            null -> "Minecraft Java Edition"
                        },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }

            Surface(
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable(onClick = onProfileClick)
            ) {
                Row(
                    modifier = Modifier.padding(start = 4.dp, end = 12.dp, top = 4.dp, bottom = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SkinHeadPreview(localFilePath = activeSkinPath, size = 28.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = activeAccount?.username ?: "Player",
                        style = MaterialTheme.typography.labelLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}
