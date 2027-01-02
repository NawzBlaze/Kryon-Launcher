package com.kryon.launcher

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kryon.launcher.core.model.MinecraftVersion
import com.kryon.launcher.core.model.StatusClassifier
import com.kryon.launcher.core.runtime.JavaRuntimeCompatibility
import com.kryon.launcher.core.runtime.UserFeedback
import com.kryon.launcher.ui.KryonUiState
import com.kryon.launcher.core.model.KryonVersion
import com.kryon.launcher.ui.KryonViewModel
import com.kryon.launcher.ui.components.KryonStatusHost
import com.kryon.launcher.ui.components.KryonTopBar
import com.kryon.launcher.ui.components.PerformanceFeedbackUi
import com.kryon.launcher.ui.components.UserFeedbackDialog
import com.kryon.launcher.ui.components.UserFeedbackUi
import com.kryon.launcher.ui.screens.DiscoverScreen
import com.kryon.launcher.ui.screens.InstancesScreen
import com.kryon.launcher.ui.screens.OnboardingScreen
import com.kryon.launcher.ui.screens.SettingsScreen
import com.kryon.launcher.ui.screens.SettingsScratch
import com.kryon.launcher.ui.screens.SkinsScreen
import com.kryon.launcher.ui.theme.KryonMotion
import com.kryon.launcher.ui.theme.KryonSpacing
import com.kryon.launcher.ui.theme.KryonTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            KryonRootApp()
        }

        // KRY-S6: a previous JVM crash can leave hs_err*.log holding the session token
        // verbatim (HotSpot records the java_command line). Scrub at every launcher start
        // so nothing shareable persists on disk (covers cold start and relaunch-on-exit) —
        // but deferred past the first frame: cold start is exactly when a weak CPU is
        // busiest composing the first screen, and a storage scan competing with it makes
        // the launch itself feel laggy. decorView.post runs after the window attaches,
        // so the scrub still happens on every start, just off the critical path.
        window.decorView.post {
            Thread { CrashLogScrubber.scrubAppStorage(filesDir) }.start()
        }
    }
}

private tailrec fun findLifecycleOwner(context: Context): LifecycleOwner? = when (context) {
    is LifecycleOwner -> context
    is ContextWrapper -> findLifecycleOwner(context.baseContext)
    else -> null
}

/**
 * The two facts a player needs before pressing Play, in one line: which Java the
 * active profile will run on, and whether the engine is actually ready.
 *
 * Deliberately short — this sits under the wordmark, not in a banner. Anything
 * that needs an explanation still goes through the status banner.
 */
private fun headerStatusLine(state: KryonUiState): String {
    val instance = state.activeInstance ?: return "SETTING UP YOUR FIRST PROFILE"
    val javaMajor = MinecraftVersion.parseOrNull(instance.minecraftVersion)?.requiredJavaMajor
    val hasJava = javaMajor != null && state.installedJres.any { jre ->
        JavaRuntimeCompatibility.isMajorCompatible(jre.majorVersion, javaMajor)
    }
    val engine = when {
        !state.isEngineReady -> "engine missing"
        !hasJava -> "Java $javaMajor needed"
        else -> "ready to play"
    }
    val tier = state.performanceTier.displayName
    return "$tier  ·  $engine"
}

private enum class KryonTab(val labelRes: Int, val icon: ImageVector) {
    PLAY(R.string.tab_play, Icons.Default.PlayArrow),
    DISCOVER(R.string.tab_mods, Icons.Default.Explore),
    SKINS(R.string.tab_skins, Icons.Default.Face),
    SETTINGS(R.string.tab_settings, Icons.Default.Settings)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KryonRootApp(viewModel: KryonViewModel = viewModel()) {
    val context = LocalContext.current
    val view = LocalView.current
    val state by viewModel.uiState.collectAsState()
    val installProgress by viewModel.installProgress.collectAsState()
    val crashReport by viewModel.crashReportText.collectAsState()
    val crashSendState by viewModel.crashSendState.collectAsState()
    val feedbackSendState by viewModel.feedbackSendState.collectAsState()
    val feedbackPreview by viewModel.feedbackPreview.collectAsState()
    val userFeedbackSendState by viewModel.userFeedbackSendState.collectAsState()
    val performanceCheck by viewModel.performanceCheck.collectAsState()
    val maxSpeedUndoAvailable by viewModel.maxSpeedUndoAvailable.collectAsState()
    val modFixUndoAvailable by viewModel.modFixUndoAvailable.collectAsState()
    val showPerformanceConsentPrompt by viewModel.showPerformanceConsentPrompt.collectAsState()
    val usageTelemetryEnabled by viewModel.usageTelemetryEnabled.collectAsState()
    val dailyPerfTelemetryEnabled by viewModel.dailyPerfTelemetryEnabled.collectAsState()
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }
    var showUserFeedbackDialog by remember { mutableStateOf(false) }
    // I-2: Settings' half-typed forms live here, one level above the tab that owns them,
    // so a tab switch no longer throws them away.
    val settingsScratch = remember { SettingsScratch() }
    val haptics = LocalHapticFeedback.current

    val lifecycleOwner = findLifecycleOwner(context)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> {
                    viewModel.checkLastGameCrash()
                    // Detection is cheap when throttled; the cached-update path can
                    // present a newly found fix without waiting for the next poll.
                    viewModel.requestUpdateCheck()
                    // The session that just ended wrote a fresh measurement; show it
                    // without waiting for a manual refresh or an app restart.
                    viewModel.refreshBenchmark()
                    viewModel.evaluatePerformanceTelemetry()
                }
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    // A poll already in flight must not open a dialog over another app.
                    viewModel.setUpdateForeground(false)
                }
                else -> Unit
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(state.statusBanner) {
        val banner = state.statusBanner
        if (!banner.isNullOrBlank()) {
            delay(StatusClassifier.dwellMillis(banner))
            viewModel.clearStatusBanner()
        }
    }

    SideEffect {
        // LocalContext is commonly a ContextWrapper around the Activity; use
        // the same unwrapping as the lifecycle observer or themed status-bar
        // icon colors silently stop being applied.
        val window = (findLifecycleOwner(context) as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = state.themePreset.isLight
            isAppearanceLightNavigationBars = state.themePreset.isLight
        }
    }

    KryonTheme(preset = state.themePreset, reducedAnimations = state.reducedAnimations) {
        // Phase 4: show the onboarding wizard on first run instead of the main UI.
        // The wizard collects instance name, Minecraft version, and performance tier from
        // the user, then calls completeOnboarding() to create the first instance.
        if (state.needsOnboarding) {
            OnboardingScreen(
                deviceProfile = state.deviceProfile,
                optimizationPlan = state.optimizationPlan,
                availableMcVersions = state.availableMcVersions,
                onComplete = { playerName, name, version, tier ->
                    viewModel.completeOnboarding(playerName, name, version, tier)
                },
                onSkip = viewModel::skipOnboarding
            )
            return@KryonTheme
        }

        BackHandler(enabled = selectedTabIndex != 0) {
            selectedTabIndex = 0
        }

        Scaffold(
            containerColor = MaterialTheme.colorScheme.background,
            // I-3: edge-to-edge is enabled in onCreate, so android:adjustResize no longer
            // shrinks the window. Without imePadding the keyboard covered whatever field
            // was focused (account name, search, instance name) instead of scrolling to it.
            modifier = Modifier.imePadding(),
            topBar = {
                Column(modifier = Modifier.statusBarsPadding()) {
                    KryonTopBar(
                        activeAccount = state.activeAccount,
                        activeSkinPath = state.activeSkin?.localFilePath,
                        onProfileClick = { selectedTabIndex = KryonTab.SKINS.ordinal },
                        statusLine = headerStatusLine(state)
                    )
                }
            },
            bottomBar = {
                // A hairline seam above the bar reads as chrome rather than as a
                // floating strip of colour, and the bar keeps the same surface
                // tone as the cards above it.
                Column {
                    HorizontalDivider(
                        thickness = 1.dp,
                        color = MaterialTheme.colorScheme.outline.copy(alpha = 0.28f)
                    )
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        contentColor = MaterialTheme.colorScheme.onSurface,
                        tonalElevation = 0.dp
                    ) {
                        KryonTab.entries.forEachIndexed { index, tab ->
                            val label = stringResource(tab.labelRes)
                            val selected = selectedTabIndex == index
                            NavigationBarItem(
                                selected = selected,
                                onClick = {
                                    // A tick on every tab change: on a phone this is the
                                    // difference between "I tapped" and "did it register?".
                                    // I-6: LongPress is the heaviest feedback Android has and
                                    // reads as a warning buzz; TextHandleMove is the light tick.
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    selectedTabIndex = index
                                },
                                icon = {
                                    Icon(
                                        tab.icon,
                                        contentDescription = label,
                                        modifier = Modifier.size(if (selected) 25.dp else 23.dp)
                                    )
                                },
                                label = {
                                    Text(
                                        label,
                                        maxLines = 1,
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
                                    )
                                },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onPrimaryContainer,
                                    selectedTextColor = MaterialTheme.colorScheme.onSurface,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            // Subtle directional slide+fade between tabs (disabled when the
            // user turned on reduced animations — KryonMotion zeroes the
            // durations in that case, so this degrades to an instant swap).
            val motion = remember(state.reducedAnimations) { KryonMotion(reduced = state.reducedAnimations) }
            // I-2: AnimatedContent disposes the outgoing tab, and with it every piece of
            // rememberSaveable state that tab owned — scroll position, half-typed account
            // fields, an open search. A SaveableStateHolder keyed on the tab keeps each
            // tab's state alive while it is off-screen.
            val tabStateHolder = rememberSaveableStateHolder()
            Box(modifier = Modifier.padding(innerPadding)) {
                AnimatedContent(
                    targetState = selectedTabIndex,
                    transitionSpec = {
                        val direction = if (targetState > initialState) 1 else -1
                        (slideInHorizontally(tween(motion.standardMillis)) { direction * it / 4 } + fadeIn(tween(motion.standardMillis)))
                            .togetherWith(slideOutHorizontally(tween(motion.standardMillis)) { -direction * it / 4 } + fadeOut(tween(motion.standardMillis)))
                    },
                    label = "tabTransition"
                ) { targetIndex ->
                    tabStateHolder.SaveableStateProvider(targetIndex) {
                        when (KryonTab.entries[targetIndex]) {
                        KryonTab.PLAY -> InstancesScreen(
                            state = state,
                            installProgress = installProgress,
                            onSelectInstance = viewModel::selectInstance,
                            onCreateInstance = viewModel::createInstance,
                            onRenameInstance = viewModel::renameInstance,
                            onDeleteInstance = viewModel::deleteInstance,
                            onToggleMod = viewModel::toggleInstalledMod,
                            onRequestModVersions = viewModel::requestModVersions,
                            onChangeModVersion = viewModel::changeInstalledModVersion,
                            onDismissModVersions = viewModel::dismissModVersions,
                            onApplyPreset = viewModel::applyPerformancePreset,
                            onBrowseModpacks = {
                                viewModel.selectSearchResourceKind(com.kryon.launcher.core.model.ResourceKind.MODPACK)
                                selectedTabIndex = KryonTab.DISCOVER.ordinal
                            },
                            onImportMrpack = viewModel::importMrpack,
                            onOpenDiscover = { selectedTabIndex = KryonTab.DISCOVER.ordinal },
                            onPlayInstance = viewModel::playActiveInstance,
                            onLaunchGameSurface = { spec, jliPath ->
                                viewModel.launchGameSurface(context, spec, jliPath)
                            },
                            onInstallJre = viewModel::installCompleteRuntime,
                            onDismissLaunchPreview = viewModel::dismissLaunchPreview,
                            onStartAnyway = viewModel::startLaunchAnyway,
                            onDismissLaunchVeto = viewModel::dismissLaunchVeto,
                            onBlockedPlay = viewModel::reportLaunchBlocked,
                            onApplyPerformanceAdvice = viewModel::applyPerformanceAdvice,
                            onFixModIssues = viewModel::fixModIssues,
                            modFixUndoAvailable = modFixUndoAvailable,
                            onUndoModFix = viewModel::undoModFix,
                            onRerunBenchmark = viewModel::rerunBenchmark,
                        )
                        KryonTab.DISCOVER -> DiscoverScreen(
                            state = state,
                            onQueryChange = viewModel::updateSearchQuery,
                            onSelectKind = viewModel::selectSearchResourceKind,
                            onSearch = viewModel::searchModrinth,
                            onInstallProject = viewModel::requestInstallProject,
                            onConfirmShaderInstall = viewModel::confirmPendingShaderInstall,
                            onSwitchTierForShader = viewModel::switchTierAndInstallShader,
                            onDismissShaderInstall = viewModel::dismissPendingShaderInstall
                        )
                        KryonTab.SKINS -> SkinsScreen(
                            state = state,
                            onFetchOnlineSkin = viewModel::fetchOnlineSkin,
                            onFetchElyBySkin = viewModel::fetchElyBySkin,
                            onImportLocalSkin = viewModel::importLocalSkin,
                            onSelectSkin = viewModel::setActiveSkin,
                            onDeleteSkin = viewModel::deleteSkin,
                            onInstallSkinSupport = viewModel::installSkinSupportMod
                        )
                        KryonTab.SETTINGS -> SettingsScreen(
                            state = state,
                            onSelectTheme = viewModel::selectTheme,
                            onToggleReducedAnimations = viewModel::setReducedAnimations,
                            onAddOfflineAccount = viewModel::addOfflineAccount,
                            onSignInElyBy = viewModel::signInElyBy,
                            onSelectAccount = viewModel::selectAccount,
                            onRemoveAccount = viewModel::removeAccount,
                            onUpdateRenderer = viewModel::updateInstanceRenderer,
                            onSelectRenderer = viewModel::updateInstanceRendererOnly,
                            onUpdateSfpew = viewModel::updateInstanceSfpew,
                            onUpdateInternalScaling = viewModel::updateInstanceInternalScaling,
                            onUpdateSustainedPerformance = viewModel::updateInstanceSustainedPerformance,
                            onUpdateGuiScale = viewModel::updateInstanceGuiScale,
                            onSetCompactInterface = viewModel::updateInstanceCompactInterface,
                            onUpdateRenderDistance = viewModel::updateInstanceRenderDistance,
                            onApplyShaderFpsPreset = viewModel::applyShaderFpsPreset,
                            onTogglePotatoBoostAuto = viewModel::updateInstancePotatoBoostAuto,
                            onToggleCheatsOnLaunch = viewModel::updateInstanceCheatsOnLaunch,
                            onSetFramePacing = viewModel::updateInstanceFramePacing,
                            onSelectGraphicsQuality = viewModel::updateInstanceGraphicsQuality,
                            onOpenControlsEditor = { viewModel.openTouchControlsEditor(context) },
                            onInstallRecommendedJre = viewModel::installRecommendedJre,
                            onImportLocalJreUri = viewModel::importLocalJreUri,
                            onImportRendererZipUri = viewModel::importRendererZipUri,
                            onImportLwjglZipUri = viewModel::importLwjglZipUri,
                            onImportWorld = viewModel::importWorldFromTree,
                            onExportWorld = viewModel::exportWorldToTree,
                            onSaveData = viewModel::saveInstanceDataToTree,
                            onRestoreData = viewModel::restoreInstanceDataFromTree,
                            onBackupWorld = { viewModel.backupActiveWorld() },
                            onRestoreBackup = viewModel::restoreWorldBackup,
                            onDeleteBackup = viewModel::deleteWorldBackup,
                            onRefreshStorage = viewModel::refreshStorageUsage,
                            onCleanUpStorage = viewModel::cleanUpStorage,
                            onRefreshWorlds = viewModel::refreshProfileWorlds,
                            onBackupWorldNamed = { name -> viewModel.backupActiveWorld(name) },
                            performanceCheck = performanceCheck,
                            performanceFeedback = PerformanceFeedbackUi(
                                preview = feedbackPreview,
                                sending = feedbackSendState is KryonViewModel.FeedbackSendState.Sending,
                                sent = feedbackSendState is KryonViewModel.FeedbackSendState.Sent,
                                nothingMeasured = feedbackSendState is KryonViewModel.FeedbackSendState.NothingMeasured,
                                error = (feedbackSendState as? KryonViewModel.FeedbackSendState.Error)?.message
                            ),
                            onRefreshPerformanceFeedback = viewModel::refreshPerformanceFeedback,
                            onSendPerformanceFeedback = { note -> viewModel.sendPerformanceFeedback(note) },
                            onSharePerformanceFeedback = viewModel::sharePerformanceFeedback,
                            onOpenUserFeedback = {
                                viewModel.resetUserFeedbackSendState()
                                showUserFeedbackDialog = true
                            },
                            onApplyMaxSpeedPreset = viewModel::applyMaxSpeedPreset,
                            onApplySharpPreset = viewModel::applySharpPreset,
                            maxSpeedUndoAvailable = maxSpeedUndoAvailable,
                            onUndoMaxSpeedPreset = viewModel::undoMaxSpeedPreset,
                            usageTelemetryEnabled = usageTelemetryEnabled,
                            onToggleUsageTelemetry = viewModel::setUsageTelemetryEnabled,
                            dailyPerfTelemetryEnabled = dailyPerfTelemetryEnabled,
                            onToggleDailyPerfTelemetry = viewModel::setDailyPerfTelemetryEnabled,
                            scratch = settingsScratch
                        )
                        } // when (tab)
                    } // SaveableStateProvider
                }
                // I-1: the banner floats over the content instead of living inside the top
                // bar, where every message changed the bar's height and shifted the whole
                // screen down and back mid-scroll.
                KryonStatusHost(
                    message = state.statusBanner,
                    onDismiss = viewModel::clearStatusBanner,
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .padding(horizontal = KryonSpacing.md, vertical = KryonSpacing.sm)
                )
            }
        }

        // Dependency pre-flight: shown BEFORE anything is downloaded, so the player
        // knows the full download (Cobblemon needs Fabric API, GeckoLib, …) instead of
        // finding extra jars afterwards and wondering what the launcher grabbed.
        state.dependencyPrompt?.let { prompt ->
            AlertDialog(
                onDismissRequest = { viewModel.dismissDependencyPrompt() },
                title = { Text("${prompt.project.title} needs ${prompt.offers.size} more ${if (prompt.offers.size == 1) "mod" else "mods"}", fontWeight = FontWeight.Bold) },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.heightIn(max = 260.dp).verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            "Without these, ${prompt.project.title} will crash or never enable. " +
                                "They are not installed on this profile yet:"
                        )
                        prompt.lines().forEach { line ->
                            // A bullet list, not a sentence: the count is the number of
                            // downloads, so it has to be readable at a glance.
                            Text("• $line", fontWeight = FontWeight.SemiBold)
                        }
                        Text(
                            "Mods already in the profile are not listed. Tapping download installs " +
                                "these and ${prompt.project.title} together.",
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.confirmDependencyPrompt() }) {
                        Text("Download all")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissDependencyPrompt() }) {
                        Text("Cancel")
                    }
                }
            )
        }

        // Update prompt: never forced. Foreground polls and resume/cold start
        // can present a newer fix tag, with one prompt per tag per session and
        // a short cooldown between different tags. Back/dismiss snoozes only
        // this tag for 7 days. While downloading, this dialog shows progress.
        state.pendingUpdate?.let { update ->
            val progress = state.updateDownloadProgress
            AlertDialog(
                onDismissRequest = { if (progress == null) viewModel.dismissUpdateLater() },
                title = {
                    Text("Kryon ${update.versionName} is ready", fontWeight = FontWeight.Bold)
                },
                text = {
                    Column(
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier
                            .heightIn(max = 300.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            "You are on Kryon ${KryonVersion.VERSION_NAME}. This update is optional — " +
                                "your current version keeps working, and you can install this whenever it suits you."
                        )
                        val notesLines = update.notes.lineSequence()
                            .map { it.trim().trimStart('#', '-', '*', ' ').trim() }
                            .filter { it.isNotBlank() }
                            .take(8)
                            .toList()
                        if (notesLines.isNotEmpty()) {
                            Text("What's new", fontWeight = FontWeight.SemiBold)
                            notesLines.forEach { line ->
                                Text("• $line", style = MaterialTheme.typography.bodySmall)
                            }
                        }
                        if (progress != null) {
                            if (progress >= 0f) {
                                LinearProgressIndicator(
                                    progress = { progress.coerceIn(0f, 1f) },
                                    modifier = Modifier.fillMaxWidth()
                                )
                                Text(
                                    "Downloading update… ${(progress * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            } else {
                                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                Text(
                                    "Downloading update…",
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    if (progress != null) {
                        TextButton(onClick = { viewModel.cancelUpdateDownload() }) {
                            Text("Cancel")
                        }
                    } else {
                        Button(onClick = { viewModel.downloadAndInstallUpdate() }) {
                            Text("Update now")
                        }
                    }
                },
                dismissButton = {
                    if (progress == null) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { viewModel.dismissUpdateSkip() }) {
                                Text("Skip this version")
                            }
                            TextButton(onClick = { viewModel.dismissUpdateLater() }) {
                                Text("Later")
                            }
                        }
                    }
                }
            )
        }

        if (showPerformanceConsentPrompt && crashReport == null) {
            AlertDialog(
                onDismissRequest = { viewModel.respondToPerformanceConsent(false) },
                title = { Text("Share Performance Data?", fontWeight = FontWeight.Bold) },
                text = {
                    Text(
                        "Share anonymous performance data (2-minute stabilized Peak FPS, render settings, " +
                            "device model and a random per-install ID) to help tune Kryon Launcher. " +
                            "No account, chat, world name, or crash log is included.\n\n" +
                            "If you allow this, your device shares one snapshot per instance and performance profile (Low, Balanced, High) " +
                            "and only re-updates when you update Kryon — no daily spam, and we won't ask again."
                    )
                },
                confirmButton = {
                    Button(onClick = { viewModel.respondToPerformanceConsent(true) }) {
                        Text("Share Performance Data")
                    }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.respondToPerformanceConsent(false) }) {
                        Text("No Thanks")
                    }
                }
            )
        }

        crashReport?.let { report ->            var crashNote by remember(report) { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { viewModel.dismissCrashReport(deleteLogs = false) },
                title = { Text(stringResource(R.string.crash_dialog_title), fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .heightIn(max = 220.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = report,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        OutlinedTextField(
                            value = crashNote,
                            onValueChange = { crashNote = it },
                            label = { Text("What happened? (optional)") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        if (crashSendState is KryonViewModel.CrashSendState.Error) {
                            Text(
                                text = (crashSendState as KryonViewModel.CrashSendState.Error).message,
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            TextButton(onClick = {
                                val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                cm?.setPrimaryClip(ClipData.newPlainText("KryonCrashLog", report))
                            }) { Text(stringResource(R.string.crash_dialog_copy)) }
                            TextButton(onClick = {
                                val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                    type = "text/plain"
                                    putExtra(Intent.EXTRA_TEXT, report)
                                }
                                context.startActivity(Intent.createChooser(shareIntent, "Share Crash Log"))
                            }) { Text(stringResource(R.string.crash_dialog_share)) }
                            TextButton(
                                enabled = crashSendState !is KryonViewModel.CrashSendState.Sending &&
                                    crashSendState !is KryonViewModel.CrashSendState.Sent,
                                onClick = { viewModel.sendCrashReport(crashNote) }
                            ) {
                                Text(
                                    when (crashSendState) {
                                        is KryonViewModel.CrashSendState.Sending -> "Sending…"
                                        is KryonViewModel.CrashSendState.Sent -> "Sent ✓"
                                        else -> "Send Report"
                                    }
                                )
                            }
                        }
                    }
                },
                confirmButton = {
                    Button(onClick = {
                        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                        cm?.setPrimaryClip(ClipData.newPlainText("KryonCrashLog", report))
                        viewModel.dismissCrashReport()
                    }) { Text("Copy & Clear") }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissCrashReport(deleteLogs = false) }) {
                        Text("Keep & Close")
                    }
                }
            )
        }

        if (showUserFeedbackDialog) {
            UserFeedbackDialog(
                ui = UserFeedbackUi(
                    sending = userFeedbackSendState is KryonViewModel.UserFeedbackSendState.Sending,
                    sent = userFeedbackSendState is KryonViewModel.UserFeedbackSendState.Sent,
                    error = (userFeedbackSendState as? KryonViewModel.UserFeedbackSendState.Error)?.message
                ),
                onDismiss = { showUserFeedbackDialog = false },
                onSend = { kind, title, description, contact ->
                    viewModel.sendUserFeedback(kind, title, description, contact)
                }
            )
        }
    }
}
