package com.kryon.launcher.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.kryon.launcher.core.model.ThemePreset
import com.kryon.launcher.ui.theme.KryonTheme
import com.kryon.launcher.ui.theme.KryonTokens

/**
 * Previews for the shared layout primitives.
 *
 * These exist because this environment has no emulator: a `@Preview` is the only way to *render*
 * the design system without a device, and `installDebug`-style screenshots are not available. They
 * are deliberately narrow (one screen's worth of content) so they catch the failures that matter -
 * overflow at large font scale, an unreadable light-theme accent, a primary action that is not
 * obviously the primary action.
 *
 * All three font scales Android commonly runs are represented, plus the narrowest width still worth
 * supporting (320dp, which a 5" 720p phone reports once system font scaling is applied).
 */
@Preview(name = "Primitives - dark, phone", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun PrimitivesDarkPreview() {
    KryonTheme(ThemePreset.CATPPUCCIN_MOCHA) {
        PrimitiveSheet()
    }
}

@Preview(name = "Primitives - light, phone", widthDp = 360, heightDp = 640, showBackground = true)
@Composable
private fun PrimitivesLightPreview() {
    KryonTheme(ThemePreset.CATPPUCCIN_LATTE) {
        PrimitiveSheet()
    }
}

@Preview(name = "Primitives - narrow 320dp", widthDp = 320, heightDp = 640, showBackground = true)
@Composable
private fun PrimitivesNarrowPreview() {
    KryonTheme(ThemePreset.CATPPUCCIN_MOCHA) {
        PrimitiveSheet()
    }
}

/**
 * Font scale is applied to previews through `fontScale`, which is what actually changes on a device
 * when the user picks "Largest" in accessibility settings. 1.0 is default, 1.3 is Large, 1.5 is the
 * largest stock step and the one that breaks naive fixed-height layouts.
 */
@Preview(
    name = "Primitives - 1.3x font scale",
    widthDp = 360,
    heightDp = 720,
    fontScale = 1.3f,
    showBackground = true
)
@Composable
private fun PrimitivesLargeFontPreview() {
    KryonTheme(ThemePreset.CATPPUCCIN_MOCHA) {
        PrimitiveSheet()
    }
}

@Preview(
    name = "Primitives - 1.5x font scale, light",
    widthDp = 360,
    heightDp = 760,
    fontScale = 1.5f,
    showBackground = true
)
@Composable
private fun PrimitivesLargestFontPreview() {
    KryonTheme(ThemePreset.CATPPUCCIN_LATTE) {
        PrimitiveSheet()
    }
}

@Composable
private fun PrimitiveSheet() {
    Surface(color = MaterialTheme.colorScheme.background) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(KryonTokens.GutterMd),
            verticalArrangement = Arrangement.spacedBy(KryonTokens.GutterMd)
        ) {
            KryonScreenHeader(
                title = "Survival 1.21.1",
                eyebrow = "Ready to launch",
                supporting = "1.21.1 · Fabric",
                trailing = {
                    Text(
                        text = "···",
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            )

            KryonFactRow(label = "Java", value = "Java 21")
            KryonFactRow(label = "Engine", value = "Ready")
            KryonFactRow(label = "Heap (configured)", value = "2048 MB")

            KryonPrimaryAction(label = "Play", onClick = {})

            KryonPrimaryAction(label = "Preparing", enabled = false, onClick = {})

            KryonGroup {
                KryonSectionLabel(
                    text = "Performance preset",
                    trailing = { KryonTextAction(label = "Edit", onClick = {}) }
                )
                Text(
                    text = "2048 MB heap · 100% resolution · 60 FPS cap",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Spacer(Modifier.height(2.dp))
            Column(modifier = Modifier.fillMaxWidth()) {
                KryonSectionLabel(text = "Your instances")
                Spacer(Modifier.height(KryonTokens.GutterXs))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier
                            .width(3.dp)
                            .height(28.dp)
                            .background(KryonTokens.accent(KryonTokens.Accent.ICE))
                    )
                    Spacer(Modifier.width(KryonTokens.GutterMd))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Survival 1.21.1", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            "1.21.1 · Vanilla",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        "ACTIVE",
                        style = MaterialTheme.typography.labelSmall,
                        color = KryonTokens.accent(KryonTokens.Accent.ICE)
                    )
                }
            }
        }
    }
}
