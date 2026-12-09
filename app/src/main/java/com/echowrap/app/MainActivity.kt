package com.echowrap.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.echowrap.app.ui.MainViewModel
import com.echowrap.app.ui.screens.HomeScreen
import com.echowrap.app.ui.screens.OnboardingScreen
import com.echowrap.app.ui.screens.SettingsScreen
import com.echowrap.app.ui.screens.WrappedScreen
import com.echowrap.app.ui.screens.WrappedStoryOverlay
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.ui.theme.EchoWrapTheme

private enum class BottomTab(val label: String, val icon: ImageVector) {
    ACTIVITY("Activity", Icons.Rounded.History),
    WRAPPED("Wrapped", Icons.Rounded.AutoAwesome),
    SETTINGS("Settings", Icons.Rounded.Settings)
}

class MainActivity : ComponentActivity() {
    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val config by viewModel.config.collectAsStateWithLifecycle()
            EchoWrapTheme(
                themePreset = config.themePreset,
                accentPreset = config.accentPreset
            ) {
                EchoWrapRoot(
                    viewModel = viewModel,
                    onLaunchIntent = { intent ->
                        runCatching { startActivity(intent) }
                    }
                )
            }
        }
    }
}

@Composable
private fun EchoWrapRoot(
    viewModel: MainViewModel,
    onLaunchIntent: (android.content.Intent) -> Unit
) {
    val context = LocalContext.current
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
    val todaySummary by viewModel.todaySummary.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val selectedPeriod by viewModel.selectedPeriod.collectAsStateWithLifecycle()
    val wrappedReport by viewModel.wrappedReport.collectAsStateWithLifecycle()
    val isLoadingWrapped by viewModel.isLoadingWrapped.collectAsStateWithLifecycle()
    val systemStatus by viewModel.systemStatus.collectAsStateWithLifecycle()
    val installedMusicPackages by viewModel.installedMusicPackages.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(BottomTab.ACTIVITY) }
    var showStoryOverlay by rememberSaveable { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }

    val notifPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) {
        viewModel.refreshSystemStatus()
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
                viewModel.loadWrapped()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(statusMessage) {
        val msg = statusMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        viewModel.consumeStatusMessage()
    }

    val exportLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri)
    }

    if (!config.onboardingDone) {
        OnboardingScreen(
            initialName = config.displayName,
            selectedAccent = config.accentPreset,
            onSelectAccent = viewModel::setAccentPreset,
            onComplete = { chosenName ->
                viewModel.completeOnboarding(chosenName)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                }
            }
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = EchoColors.BgDark,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                NavigationBar(containerColor = EchoColors.SurfaceCard) {
                    BottomTab.entries.forEach { tab ->
                        NavigationBarItem(
                            selected = currentTab == tab,
                            onClick = {
                                currentTab = tab
                                if (tab == BottomTab.WRAPPED) {
                                    viewModel.loadWrapped()
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = tab.label) },
                            label = { Text(tab.label) }
                        )
                    }
                }
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (currentTab) {
                    BottomTab.ACTIVITY -> HomeScreen(
                        listenerName = config.displayName,
                        nowPlaying = nowPlaying,
                        recentPlays = recentPlays,
                        todaySummary = todaySummary,
                        systemStatus = systemStatus,
                        trackingEnabled = config.trackingEnabled,
                        keepAliveEnabled = config.keepAliveMonitor,
                        onReconnectMonitor = viewModel::reconnectMonitor,
                        onOpenNotificationSettings = { onLaunchIntent(viewModel.buildNotificationSettingsIntent()) },
                        onRequestBatteryOptimization = { onLaunchIntent(viewModel.buildBatteryOptimizationIntent()) },
                        onOpenAppSettings = { onLaunchIntent(viewModel.buildAppDetailsIntent()) },
                        onOpenWrappedStory = {
                            viewModel.loadWrapped()
                            currentTab = BottomTab.WRAPPED
                            if (wrappedReport?.isEmpty == false) {
                                showStoryOverlay = true
                            }
                        }
                    )

                    BottomTab.WRAPPED -> WrappedScreen(
                        selectedPeriod = selectedPeriod,
                        report = wrappedReport,
                        isLoading = isLoadingWrapped,
                        onSelectPeriod = viewModel::selectPeriod,
                        onLaunchStory = { showStoryOverlay = true },
                        onSavePngCard = viewModel::exportWrappedCard
                    )

                    BottomTab.SETTINGS -> SettingsScreen(
                        config = config,
                        systemStatus = systemStatus,
                        installedMusicPackages = installedMusicPackages,
                        onUpdateDisplayName = viewModel::setDisplayName,
                        onSelectTheme = viewModel::setThemePreset,
                        onSelectAccent = viewModel::setAccentPreset,
                        onToggleTracking = viewModel::setTrackingEnabled,
                        onToggleKeepAlive = viewModel::setKeepAliveMonitor,
                        onReconnectMonitor = viewModel::reconnectMonitor,
                        onChangeMinSeconds = viewModel::setMinPlaySeconds,
                        onChangeMinPercent = viewModel::setMinPlayPercent,
                        onToggleWhitelistOnly = viewModel::setWhitelistOnly,
                        onTogglePackage = viewModel::setPackageTracked,
                        onOpenNotificationSettings = { onLaunchIntent(viewModel.buildNotificationSettingsIntent()) },
                        onRequestBatteryOptimization = { onLaunchIntent(viewModel.buildBatteryOptimizationIntent()) },
                        onExportBackup = {
                            exportLauncher.launch("echowrap-backup-${System.currentTimeMillis()}.json")
                        },
                        onImportBackup = {
                            importLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                        },
                        onClearHistory = viewModel::clearHistory
                    )
                }
            }
        }

        val report = wrappedReport
        AnimatedVisibility(
            visible = showStoryOverlay && report != null && !report.isEmpty,
            enter = fadeIn(),
            exit = fadeOut()
        ) {
            if (report != null) {
                WrappedStoryOverlay(
                    report = report,
                    onDismiss = { showStoryOverlay = false },
                    onSaveCard = viewModel::exportWrappedCard
                )
            }
        }
    }
}
