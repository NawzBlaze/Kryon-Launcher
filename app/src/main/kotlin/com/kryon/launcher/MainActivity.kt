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
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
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
import com.kryon.launcher.ui.KryonViewModel
import com.kryon.launcher.ui.components.KryonTopBar
import com.kryon.launcher.ui.screens.DiscoverScreen
import com.kryon.launcher.ui.screens.InstancesScreen
import com.kryon.launcher.ui.screens.OnboardingScreen
import com.kryon.launcher.ui.screens.SettingsScreen
import com.kryon.launcher.ui.screens.SkinsScreen
import com.kryon.launcher.ui.theme.KryonMotion
import com.kryon.launcher.ui.theme.KryonTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // KRY-S6: a previous JVM crash can leave hs_err*.log holding the session token
        // verbatim (HotSpot records the java_command line). Scrub at every launcher start
        // so nothing shareable persists on disk (covers cold start and relaunch-on-exit).
        Thread { CrashLogScrubber.scrubAppStorage(filesDir) }.start()

        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        setContent {
            KryonRootApp()
        }
    }
}

private tailrec fun findLifecycleOwner(context: Context): LifecycleOwner? = when (context) {
    is LifecycleOwner -> context
    is ContextWrapper -> findLifecycleOwner(context.baseContext)
    else -> null
}

/** Heuristic for banner tinting/dwell time: anything that reads like a failure
 *  stays on screen longer (6.5s) and uses the error container. */
private fun isErrorBanner(banner: String): Boolean =
    banner.contains("fail", ignoreCase = true) ||
        banner.contains("error", ignoreCase = true) ||
        banner.contains("reject", ignoreCase = true) ||
        banner.contains("missing", ignoreCase = true) ||
        banner.contains("unsupported", ignoreCase = true)

private enum class KryonTab(val labelRes: Int, val icon: ImageVector) {
    PLAY(R.string.tab_play, Icons.Default.PlayArrow),
    DISCOVER(R.string.tab_mods, Icons.Default.Explore),
    SKINS(R.string.tab_skins, Icons.Default.Face),
    SETTINGS(R.string.tab_settings, Icons.Default.Settings)
}

@Composable
fun KryonRootApp(viewModel: KryonViewModel = viewModel()) {
    val context = LocalContext.current
    val view = LocalView.current
    val state by viewModel.uiState.collectAsState()
    val installProgress by viewModel.installProgress.collectAsState()
    val crashReport by viewModel.crashReportText.collectAsState()
    val crashSendState by viewModel.crashSendState.collectAsState()
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    val lifecycleOwner = findLifecycleOwner(context)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.checkLastGameCrash()
                // The session that just ended wrote a fresh measurement; show it
                // without waiting for a manual refresh or an app restart.
                viewModel.refreshBenchmark()
            }
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(state.statusBanner) {
        val banner = state.statusBanner
        if (!banner.isNullOrBlank()) {
            val isError = isErrorBanner(banner)
            delay(if (isError) 6500L else 3500L)
            viewModel.clearStatusBanner()
        }
    }

    SideEffect {
        val window = (context as? Activity)?.window ?: return@SideEffect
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
            topBar = {
                Column(modifier = Modifier.statusBarsPadding()) {
                    KryonTopBar(
                        activeAccount = state.activeAccount,
                        activeSkinPath = state.activeSkin?.localFilePath,
                        onProfileClick = { selectedTabIndex = KryonTab.SKINS.ordinal }
                    )
                    state.statusBanner?.let { banner ->
                        val isError = isErrorBanner(banner)
                        Surface(
                            color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = null,
                                    tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = viewModel::clearStatusBanner,
                                    modifier = Modifier.size(32.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Dismiss message",
                                        modifier = Modifier.size(16.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    contentColor = MaterialTheme.colorScheme.onSurface,
                    tonalElevation = 0.dp
                ) {
                    KryonTab.entries.forEachIndexed { index, tab ->
                        val label = stringResource(tab.labelRes)
                        NavigationBarItem(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            icon = { Icon(tab.icon, contentDescription = label) },
                            label = {
                                Text(
                                    label,
                                    maxLines = 1,
                                    fontWeight = if (selectedTabIndex == index) FontWeight.SemiBold else FontWeight.Medium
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
        ) { innerPadding ->
            // Subtle directional slide+fade between tabs (disabled when the
            // user turned on reduced animations — KryonMotion zeroes the
            // durations in that case, so this degrades to an instant swap).
            val motion = remember(state.reducedAnimations) { KryonMotion(reduced = state.reducedAnimations) }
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
                        onBlockedPlay = viewModel::reportLaunchBlocked,
                        onApplyPerformanceAdvice = viewModel::applyPerformanceAdvice,
                        onFixModIssues = viewModel::fixModIssues,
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
                        onUpdateSfpew = viewModel::updateInstanceSfpew,
                        onUpdateGuiScale = viewModel::updateInstanceGuiScale,
                        onUpdateRenderDistance = viewModel::updateInstanceRenderDistance,
                        onApplyShaderFpsPreset = viewModel::applyShaderFpsPreset,
                        onTogglePotatoBoostAuto = viewModel::updateInstancePotatoBoostAuto,
                        onToggleCheatsOnLaunch = viewModel::updateInstanceCheatsOnLaunch,
                        onToggleDynamicResolution = viewModel::updateInstanceDynamicResolution,
                        onSetFramePacing = viewModel::updateInstanceFramePacing,
                        onOpenControlsEditor = { viewModel.openTouchControlsEditor(context) },
                        onInstallRecommendedJre = viewModel::installRecommendedJre,
                        onImportLocalJreUri = viewModel::importLocalJreUri,
                        onImportRendererZipUri = viewModel::importRendererZipUri,
                        onImportLwjglZipUri = viewModel::importLwjglZipUri,
                        onImportWorld = viewModel::importWorldFromTree,
                        onExportWorld = viewModel::exportWorldToTree,
                        onBackupWorld = viewModel::backupActiveWorld,
                        onRestoreBackup = viewModel::restoreWorldBackup,
                        onDeleteBackup = viewModel::deleteWorldBackup
                    )
                    }
                }
            }
        }

        crashReport?.let { report ->
            var crashNote by remember(report) { mutableStateOf("") }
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
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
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
    }
}
