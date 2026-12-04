package com.kryon.launcher

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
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
import com.kryon.launcher.ui.components.KryonHudBottomBar
import com.kryon.launcher.ui.components.KryonNavDestinations
import com.kryon.launcher.ui.screens.ModsScreen
import com.kryon.launcher.ui.screens.PlayStageScreen
import com.kryon.launcher.ui.screens.InstancesLibraryScreen
import com.kryon.launcher.ui.screens.ControlsScreen
import com.kryon.launcher.ui.screens.SkinsScreen
import com.kryon.launcher.ui.theme.KryonTheme
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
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

/**
 * Destinations of the Stitch HUD rail.
 *
 * The design calls for Play / Instances / Mods / Controls. Kryon has five real screens, so the rail
 * carries five: Play (launch hub), Instances (profile manager), Mods (Modrinth browser), Controls
 * (the controls/video settings surface) and Skins. Nothing that existed before lost its entry -
 * Settings and Skins previously shared one tab; each now has its own, and the controls editor and
 * runtime import screens stay behind the Controls destination.
 */
private object KryonDestinations {
    const val PLAY = "play"
    const val INSTANCES = "instances"
    const val MODS = "mods"
    const val CONTROLS = "controls"
    const val SKINS = "skins"
}

@Composable
fun KryonRootApp(viewModel: KryonViewModel = viewModel()) {
    val context = LocalContext.current
    val view = LocalView.current
    val state by viewModel.uiState.collectAsState()
    val installProgress by viewModel.installProgress.collectAsState()
    val crashReport by viewModel.crashReportText.collectAsState()
    var selectedDestination by rememberSaveable { mutableStateOf(KryonDestinations.PLAY) }

    val lifecycleOwner = findLifecycleOwner(context)
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.checkLastGameCrash()
        }
        lifecycleOwner?.lifecycle?.addObserver(observer)
        onDispose { lifecycleOwner?.lifecycle?.removeObserver(observer) }
    }

    LaunchedEffect(state.statusBanner) {
        val banner = state.statusBanner
        if (!banner.isNullOrBlank()) {
            val isError = banner.contains("fail", ignoreCase = true) ||
                banner.contains("error", ignoreCase = true) ||
                banner.contains("reject", ignoreCase = true) ||
                banner.contains("missing", ignoreCase = true) ||
                banner.contains("unsupported", ignoreCase = true)
            delay(if (isError) 6500L else 3500L)
            viewModel.clearStatusBanner()
        }
    }

    SideEffect {
        val window = (context as? Activity)?.window ?: return@SideEffect
        WindowCompat.getInsetsController(window, view).isAppearanceLightStatusBars = state.themePreset.isLight
    }

    KryonTheme(preset = state.themePreset) {
        Scaffold(
            // Zero insets: each screen manages its own top spacing so the Play stage can bleed
            // behind the status bar while list screens still start below it. The bottom rail
            // applies navigationBarsPadding itself.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            topBar = {
                // The KRYON wordmark and build tag used to live here. They are gone on purpose:
                // the Play stage carries the product identity, and a permanent 44dp bar of chrome
                // above it made the stage start below the fold on a 640dp phone. What remains is
                // the transient status banner, which is real state and must stay reachable from
                // every destination.
                Column(modifier = Modifier.statusBarsPadding()) {
                    state.statusBanner?.let { banner ->
                        val isError = banner.contains("fail", ignoreCase = true) ||
                            banner.contains("error", ignoreCase = true) ||
                            banner.contains("reject", ignoreCase = true) ||
                            banner.contains("missing", ignoreCase = true) ||
                            banner.contains("unsupported", ignoreCase = true)
                        Surface(
                            color = if (isError) {
                                MaterialTheme.colorScheme.errorContainer
                            } else {
                                MaterialTheme.colorScheme.surfaceVariant
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 6.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = null,
                                    tint = if (isError) {
                                        MaterialTheme.colorScheme.error
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isError) {
                                        MaterialTheme.colorScheme.onErrorContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    modifier = Modifier.weight(1f)
                                )
                                IconButton(
                                    onClick = viewModel::clearStatusBanner,
                                    modifier = Modifier.size(30.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Close,
                                        contentDescription = "Dismiss message",
                                        modifier = Modifier.size(14.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            },
            bottomBar = {
                KryonHudBottomBar(
                    destinations = KryonNavDestinations,
                    selectedId = selectedDestination,
                    onSelect = { selectedDestination = it },
                    // This setting existed, was persisted, defaulted on for POTATO/LOW devices and
                    // was described as using "fewer visual effects" - but nothing read it. It now
                    // governs the only motion in the launcher.
                    animateSelection = !state.reducedAnimations
                )
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (selectedDestination) {
                    KryonDestinations.PLAY -> PlayStageScreen(
                        state = state,
                        installProgress = installProgress,
                        onSelectInstance = viewModel::selectInstance,
                        onCreateInstance = viewModel::createInstance,
                        onDeleteInstance = viewModel::deleteInstance,
                        onApplyPreset = viewModel::applyPerformancePreset,
                        onOpenDiscover = { selectedDestination = KryonDestinations.MODS },
                        onOpenInstances = { selectedDestination = KryonDestinations.INSTANCES },
                        onPlayInstance = viewModel::playActiveInstance,
                        onLaunchGameSurface = { spec, jliPath ->
                            viewModel.launchGameSurface(context, spec, jliPath)
                        },
                        onInstallJre = viewModel::installCompleteRuntime,
                        onDismissLaunchPreview = viewModel::dismissLaunchPreview,
                        onToggleMod = viewModel::toggleInstalledMod,
                        onBlockedPlay = viewModel::reportLaunchBlocked
                    )
                    KryonDestinations.INSTANCES -> InstancesLibraryScreen(
                        state = state,
                        installProgress = installProgress,
                        onSelectInstance = viewModel::selectInstance,
                        onCreateInstance = viewModel::createInstance,
                        onDeleteInstance = viewModel::deleteInstance,
                        onUpdateRenderer = { backend, scale, heap ->
                            viewModel.updateInstanceRenderer(backend, scale, heap)
                        },
                        onPlayInstance = viewModel::playActiveInstance,
                        onOpenControls = { selectedDestination = KryonDestinations.CONTROLS }
                    )
                    KryonDestinations.MODS -> ModsScreen(
                        state = state,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSelectKind = viewModel::selectSearchResourceKind,
                        onSearch = viewModel::searchModrinth,
                        onInstallProject = viewModel::installModrinthProject
                    )
                    KryonDestinations.SKINS -> SkinsScreen(
                        state = state,
                        onFetchOnlineSkin = viewModel::fetchOnlineSkin,
                        onFetchElyBySkin = viewModel::fetchElyBySkin,
                        onImportLocalSkin = viewModel::importLocalSkin,
                        onSelectSkin = viewModel::setActiveSkin,
                        onDeleteSkin = viewModel::deleteSkin
                    )
                    KryonDestinations.CONTROLS -> ControlsScreen(
                        state = state,
                        onSelectTheme = viewModel::selectTheme,
                        onToggleReducedAnimations = viewModel::setReducedAnimations,
                        onAddOfflineAccount = viewModel::addOfflineAccount,
                        onSignInElyBy = viewModel::signInElyBy,
                        onSelectAccount = viewModel::selectAccount,
                        onRemoveAccount = viewModel::removeAccount,
                        onUpdateRenderer = viewModel::updateInstanceRenderer,
                        onOpenControlsEditor = { viewModel.openTouchControlsEditor(context) },
                        onInstallRecommendedJre = viewModel::installRecommendedJre,
                        onImportLocalJreUri = viewModel::importLocalJreUri,
                        onImportRendererZipUri = viewModel::importRendererZipUri,
                        onImportLwjglZipUri = viewModel::importLwjglZipUri
                    )
                }
            }
        }

        // Crash Dialog — retains crash files until user explicitly clears them
        crashReport?.let { report ->
            AlertDialog(
                onDismissRequest = {},
                title = { Text(stringResource(R.string.crash_dialog_title), fontWeight = FontWeight.Bold) },
                text = {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(
                            modifier = Modifier
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState())
                        ) {
                            Text(
                                text = report,
                                fontFamily = FontFamily.Monospace,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                    TextButton(onClick = viewModel::dismissCrashReport) {
                        Text(stringResource(R.string.crash_dialog_clear))
                    }
                }
            )
        }
    }
}
