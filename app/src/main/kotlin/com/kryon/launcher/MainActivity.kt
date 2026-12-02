package com.kryon.launcher

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Explore
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kryon.launcher.ui.KryonViewModel
import com.kryon.launcher.ui.components.KryonTopBar
import com.kryon.launcher.ui.screens.DiscoverScreen
import com.kryon.launcher.ui.screens.InstancesScreen
import com.kryon.launcher.ui.screens.SettingsScreen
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

private enum class KryonTab(val label: String, val icon: ImageVector) {
    PLAY("Play", Icons.Default.PlayArrow),
    DISCOVER("Mods", Icons.Default.Explore),
    SKINS("Skins", Icons.Default.Face),
    SETTINGS("Settings", Icons.Default.Settings)
}

@Composable
fun KryonRootApp(viewModel: KryonViewModel = viewModel()) {
    val context = LocalContext.current
    val state by viewModel.uiState.collectAsState()
    var selectedTabIndex by rememberSaveable { mutableIntStateOf(0) }

    LaunchedEffect(Unit) {
        viewModel.checkLastGameCrash()
    }

    LaunchedEffect(state.statusBanner) {
        if (!state.statusBanner.isNullOrBlank()) {
            delay(2800L)
            viewModel.clearStatusBanner()
        }
    }

    KryonTheme(preset = state.themePreset) {
        Scaffold(
            topBar = {
                Column(modifier = Modifier.statusBarsPadding()) {
                    KryonTopBar(
                        activeAccount = state.activeAccount,
                        activeSkinPath = state.activeSkin?.localFilePath,
                        performanceTier = state.optimizationPlan?.tier,
                        onProfileClick = { selectedTabIndex = KryonTab.SKINS.ordinal }
                    )
                    state.statusBanner?.let { banner ->
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 4.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Default.Info,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    text = banner,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.Medium,
                                    color = MaterialTheme.colorScheme.onPrimaryContainer
                                )
                            }
                        }
                    }
                }
            },
            bottomBar = {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.surface,
                    tonalElevation = 0.dp
                ) {
                    KryonTab.entries.forEachIndexed { index, tab ->
                        NavigationBarItem(
                            selected = selectedTabIndex == index,
                            onClick = { selectedTabIndex = index },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (KryonTab.entries[selectedTabIndex]) {
                    KryonTab.PLAY -> InstancesScreen(
                        state = state,
                        onSelectInstance = viewModel::selectInstance,
                        onCreateInstance = viewModel::createInstance,
                        onDeleteInstance = viewModel::deleteInstance,
                        onToggleMod = viewModel::toggleInstalledMod,
                        onInstallPotatoBoost = viewModel::installPotatoBoostPack,
                        onApplyPreset = viewModel::applyPerformancePreset,
                        onOpenDiscover = { selectedTabIndex = KryonTab.DISCOVER.ordinal },
                        onPlayInstance = viewModel::playActiveInstance,
                        onLaunchGameSurface = { spec, jliPath ->
                            viewModel.launchGameSurface(context, spec, jliPath)
                        },
                        onInstallJre = viewModel::installCompleteRuntime,
                        onDismissLaunchPreview = viewModel::dismissLaunchPreview
                    )
                    KryonTab.DISCOVER -> DiscoverScreen(
                        state = state,
                        onQueryChange = viewModel::updateSearchQuery,
                        onSelectKind = viewModel::selectSearchResourceKind,
                        onSearch = viewModel::searchModrinth,
                        onInstallProject = viewModel::installModrinthProject,
                        onInstallPotatoBoost = viewModel::installPotatoBoostPack
                    )
                    KryonTab.SKINS -> SkinsScreen(
                        state = state,
                        onFetchOnlineSkin = viewModel::fetchOnlineSkin,
                        onFetchElyBySkin = viewModel::fetchElyBySkin,
                        onImportLocalSkin = viewModel::importLocalSkin,
                        onSelectSkin = viewModel::setActiveSkin,
                        onDeleteSkin = viewModel::deleteSkin
                    )
                    KryonTab.SETTINGS -> SettingsScreen(
                        state = state,
                        onSelectTheme = viewModel::selectTheme,
                        onToggleReducedAnimations = viewModel::setReducedAnimations,
                        onAddOfflineAccount = viewModel::addOfflineAccount,
                        onAddQuickElyByAccount = viewModel::addQuickElyByAccount,
                        onSignInElyBy = viewModel::signInElyBy,
                        onSelectAccount = viewModel::selectAccount,
                        onRemoveAccount = viewModel::removeAccount,
                        onUpdateRenderer = viewModel::updateInstanceRenderer,
                        onInstallRecommendedJre = viewModel::installRecommendedJre,
                        onImportLocalJre = viewModel::importLocalJre,
                        onImportRendererZip = viewModel::importRendererZip,
                        onImportLwjglZip = viewModel::importLwjglZip
                    )
                }
            }
        }
    }
}
