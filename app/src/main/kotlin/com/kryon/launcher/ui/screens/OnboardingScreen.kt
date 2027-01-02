package com.kryon.launcher.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.kryon.launcher.R
import com.kryon.launcher.core.model.DeviceProfile
import com.kryon.launcher.core.model.OptimizationPlan
import com.kryon.launcher.core.model.PerformanceTier
import com.kryon.launcher.core.performance.AdaptivePerformanceEngine
import com.kryon.launcher.ui.theme.LocalReducedAnimations

/**
 * First-run onboarding wizard shown when [KryonUiState.needsOnboarding] is true.
 *
 * Four steps:
 * 1. Welcome — branding, what Kryon does, device profile summary.
 * 2. Name your instance — text field, defaults to "Minecraft <version>" when blank.
 * 3. Pick Minecraft version — chip row from availableMcVersions, defaults to the
 *    recommended version for the device's tier.
 * 4. Pick performance tier — four cards with tier name, summary, and the recommended
 *    tier highlighted. The device's auto-detected tier is pre-selected.
 *
 * On finish, calls [onComplete] with the chosen name, version, and tier.
 * On skip, calls [onSkip] which creates a default instance using the device's recommended
 * settings.
 */
@Composable
fun OnboardingScreen(
    deviceProfile: DeviceProfile?,
    optimizationPlan: OptimizationPlan?,
    availableMcVersions: List<String>,
    onComplete: (playerName: String, instanceName: String, minecraftVersion: String, tier: PerformanceTier) -> Unit,
    onSkip: () -> Unit
) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val reducedAnimations = LocalReducedAnimations.current
    val recommendedTier = optimizationPlan?.tier ?: PerformanceTier.BALANCED
    val recommendedVersion = optimizationPlan?.suggestedMcVersion ?: "1.21.4"
    var playerName by rememberSaveable { mutableStateOf("") }
    var instanceName by rememberSaveable { mutableStateOf("") }
    var selectedVersion by rememberSaveable { mutableStateOf(recommendedVersion) }
    var selectedTier by rememberSaveable { mutableStateOf(recommendedTier.name) }

    val totalSteps = 4

    // I-4: Back used to close the app from the middle of the wizard, losing every
    // answer typed so far. On a later step it now steps back; on the first step it is
    // left enabled so the system can still leave the app as the player expects.
    BackHandler(enabled = step > 0) { step -= 1 }

    Surface(
        color = MaterialTheme.colorScheme.background,
        modifier = Modifier.fillMaxSize()
    ) {
        // I-33: the Next/Create row used to be the last child of a scrolling column, so a
        // 640 dp screen at a large font scale (or with the keyboard open) pushed the only
        // way forward below the fold. The content scrolls; the footer does not.
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(24.dp)
                .imePadding(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
            // Progress header: what step this is, what it is called, and how much
            // is left — a first-run wizard should tell you where you are rather
            // than show four anonymous dots.
            val stepTitles = listOf("Welcome", "Your player", "Minecraft version", "Performance")
            val progressTarget = (step + 1).toFloat() / totalSteps.toFloat()
            val progress by animateFloatAsState(
                targetValue = progressTarget,
                animationSpec = if (reducedAnimations) {
                    androidx.compose.animation.core.snap()
                } else {
                    androidx.compose.animation.core.tween(durationMillis = 320)
                },
                label = "onboardingProgress"
            )
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 18.dp),
                verticalArrangement = Arrangement.spacedBy(7.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "STEP ${step + 1} OF $totalSteps",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = stepTitles.getOrElse(step) { "" },
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(5.dp)
                        .clip(CircleShape),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant
                )
            }

            // Skip button top-right
            if (step < totalSteps - 1) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    // I-35: skipping on the version step silently accepted a default the
                    // player never saw, so Skip is hidden exactly there.
                    if (step != 2) {
                        TextButton(onClick = onSkip) {
                            Text("Skip", color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Spacer(Modifier.width(4.dp))
                            Icon(Icons.Default.SkipNext, contentDescription = "Skip", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            // KRY-C28: when "Reduced Launcher Animations" is enabled, swap steps instantly
            // instead of fading - visible feedback, zero motion cost on weak devices.
            AnimatedContent(
                targetState = step,
                transitionSpec = {
                    if (reducedAnimations) {
                        EnterTransition.None togetherWith ExitTransition.None
                    } else {
                        fadeIn() togetherWith fadeOut()
                    }
                },
                label = "onboardingStep"
            ) { currentStep ->
                when (currentStep) {
                    0 -> WelcomeStep(deviceProfile = deviceProfile, optimizationPlan = optimizationPlan)
                    1 -> NameStep(
                        playerName = playerName,
                        onPlayerNameChange = { playerName = it },
                        instanceName = instanceName,
                        onNameChange = { instanceName = it },
                        defaultName = "Minecraft $selectedVersion"
                    )
                    2 -> VersionStep(
                        availableVersions = availableMcVersions,
                        selectedVersion = selectedVersion,
                        onVersionChange = { selectedVersion = it }
                    )
                    3 -> TierStep(
                        selectedTierName = selectedTier,
                        onTierChange = { selectedTier = it },
                        recommendedTier = recommendedTier
                    )
                }
            }

            } // scrollable content

            Spacer(Modifier.height(12.dp))

            // Navigation buttons — pinned, always visible.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                if (step > 0) {
                    OutlinedButton(onClick = { step-- }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Back")
                    }
                } else {
                    Spacer(Modifier.width(1.dp))
                }

                if (step < totalSteps - 1) {
                    Button(onClick = { step++ }) {
                        Text("Next")
                        Spacer(Modifier.width(6.dp))
                        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = "Next", modifier = Modifier.size(18.dp))
                    }
                } else {
                    Button(
                        onClick = {
                            val tier = PerformanceTier.entries.find { it.name == selectedTier } ?: recommendedTier
                            onComplete(playerName, instanceName, selectedVersion, tier)
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
                    ) {
                        Icon(Icons.Default.Check, contentDescription = "Finish", modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Create my profile")
                    }
                }
            }
        }
    }
}

/** Minecraft's own ceiling for a player name; shown instead of silently truncating. */
private const val PLAYER_NAME_MAX = 16

@Composable
private fun WelcomeStep(deviceProfile: DeviceProfile?, optimizationPlan: OptimizationPlan?) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Image(
            painter = painterResource(id = R.drawable.kryon_brand_logo),
            contentDescription = "Kryon Launcher Logo",
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .size(96.dp)
                .clip(RoundedCornerShape(24.dp))
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = "Welcome to Kryon",
            style = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Your Minecraft worlds, profiles and character, together in one place. " +
                "Kryon handles the Android setup behind the scenes.",
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(32.dp))

        // Device profile summary
        if (deviceProfile != null) {
            Surface(
                color = MaterialTheme.colorScheme.surfaceVariant,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
 Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        text = "Your Device",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    DeviceInfoRow("Model", deviceProfile.deviceName)
                    DeviceInfoRow("RAM", "${deviceProfile.totalRamMb} MB total")
                    DeviceInfoRow("CPU", "${deviceProfile.cpuCores} cores")
                    DeviceInfoRow("ABI", if (deviceProfile.is64Bit) "64-bit (${deviceProfile.primaryAbi})" else "32-bit (${deviceProfile.primaryAbi})")
                    DeviceInfoRow(
                        "GPU",
                        AdaptivePerformanceEngine.classify(deviceProfile).summary +
                            " · score ${AdaptivePerformanceEngine.deviceScore(deviceProfile)}/100"
                    )
                    optimizationPlan?.let { plan ->
                        Spacer(Modifier.height(8.dp))
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Recommended: ${plan.tier.displayName} tier\n${plan.tier.summary}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(12.dp)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceInfoRow(label: String, value: String) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun NameStep(
    playerName: String,
    onPlayerNameChange: (String) -> Unit,
    instanceName: String,
    onNameChange: (String) -> Unit,
    defaultName: String
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Set your player & profile name",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Choose your in-game player name and the profile name shown on the Play tab.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(
            value = playerName,
            // I-34: typing just stopped at 16 characters with no explanation. The limit
            // is a real Minecraft constraint, so the field now says so.
            onValueChange = { if (it.length <= PLAYER_NAME_MAX) onPlayerNameChange(it) },
            label = { Text("Player Name") },
            placeholder = { Text("Player") },
            singleLine = true,
            supportingText = { Text("${playerName.length}/$PLAYER_NAME_MAX — Minecraft names are 16 characters at most") },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Ascii,
                autoCorrect = false,
                capitalization = KeyboardCapitalization.None
            ),
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        OutlinedTextField(
            value = instanceName,
            onValueChange = onNameChange,
            // I-10: "World" here means the launchable profile, not a saves/ folder.
            label = { Text("Profile Name") },
            placeholder = { Text(defaultName) },
            singleLine = true,
            modifier = Modifier.fillMaxWidth()
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Leave blank to use \"Player\" and \"$defaultName\"",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun VersionStep(
    availableVersions: List<String>,
    selectedVersion: String,
    onVersionChange: (String) -> Unit
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Choose your Minecraft version",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Select the Minecraft: Java Edition version to install. You can create more instances with different versions later.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))

        // Always offer the pre-selected version as a chip. The plan can now recommend
        // a build the offline list does not carry (e.g. 1.18.2 on a 2 GB phone), and a
        // selected version with no visible chip reads as a broken step. If the list is
        // empty the selection is still the only choice.
        val versions = (listOf(selectedVersion) + availableVersions).distinct()
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            versions.forEach { version ->
                FilterChip(
                    selected = version == selectedVersion,
                    onClick = { onVersionChange(version) },
                    label = { Text(version, fontWeight = FontWeight.Medium) }
                )
            }
        }
        Spacer(Modifier.height(16.dp))
        // Users ask for 1.7.10/1.8.9/1.12.2 by name. Saying so up front — and why
        // — is better than letting the install fail two screens later.
        Text(
            text = "1.7.10, 1.8.9 and 1.12.2 can't run here: they load LWJGL 2, and the " +
                "arm64 engine ships LWJGL 3. 1.13 and newer (including 1.21.1) work.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun TierStep(
    selectedTierName: String,
    onTierChange: (String) -> Unit,
    recommendedTier: PerformanceTier
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            text = "Set the performance balance",
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onBackground,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Low and Balanced are the safer quality/FPS choices for most phones. Potato is experimental and can significantly reduce quality. High graphics is for flagships and does not guarantee higher FPS. You can switch profiles any time from the Performance profile row on the Play screen.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = "Potato* is experimental with significant quality loss. Low or Balanced is recommended according to your device specifications.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.error,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))

        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            PerformanceTier.entries.forEach { tier ->
                val isSelected = tier.name == selectedTierName
                val isRecommended = tier == recommendedTier
                Surface(
                    onClick = { onTierChange(tier.name) },
                    color = if (isSelected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            width = if (isSelected) 2.dp else 1.dp,
                            color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                            shape = RoundedCornerShape(16.dp)
                        )
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                text = if (tier == PerformanceTier.POTATO) "Potato* (experimental)" else tier.displayName,
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                            )
                            if (isRecommended) {
                                Surface(
                                    color = MaterialTheme.colorScheme.tertiaryContainer,
                                    shape = RoundedCornerShape(8.dp)
                                ) {
                                    Text(
                                        text = "Recommended",
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = MaterialTheme.colorScheme.onTertiaryContainer,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                                    )
                                }
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = tier.summary,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isSelected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
