package com.echowrap.app

import android.Manifest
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
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.LibraryMusic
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.echowrap.app.ui.MainViewModel
import com.echowrap.app.ui.screens.HomeScreen
import com.echowrap.app.ui.screens.LibraryScreen
import com.echowrap.app.ui.screens.MiniPlayerBar
import com.echowrap.app.ui.screens.NowPlayingSheet
import com.echowrap.app.ui.screens.OnboardingScreen
import com.echowrap.app.ui.screens.SettingsScreen
import com.echowrap.app.ui.screens.WrappedScreen
import com.echowrap.app.ui.screens.WrappedStoryOverlay
import com.echowrap.app.ui.theme.EchoColors
import com.echowrap.app.ui.theme.EchoWrapTheme

private enum class BottomTab(val label: String, val icon: ImageVector) {
    LIBRARY("Library", Icons.Rounded.LibraryMusic),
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
    val nowPlaying by viewModel.nowPlaying.collectAsStateWithLifecycle()
    val builtInPlayerState by viewModel.builtInPlayerState.collectAsStateWithLifecycle()
    val localSongs by viewModel.localSongs.collectAsStateWithLifecycle()
    val allFolders by viewModel.allFolders.collectAsStateWithLifecycle()
    val artistHierarchyPair by viewModel.artistHierarchyData.collectAsStateWithLifecycle()
    val hasAudioPermission by viewModel.hasAudioPermission.collectAsStateWithLifecycle()
    val isScanningSongs by viewModel.isScanningSongs.collectAsStateWithLifecycle()
    val recentPlays by viewModel.recentPlays.collectAsStateWithLifecycle()
    val todaySummary by viewModel.todaySummary.collectAsStateWithLifecycle()
    val config by viewModel.config.collectAsStateWithLifecycle()
    val selectedPeriod by viewModel.selectedPeriod.collectAsStateWithLifecycle()
    val wrappedReport by viewModel.wrappedReport.collectAsStateWithLifecycle()
    val isLoadingWrapped by viewModel.isLoadingWrapped.collectAsStateWithLifecycle()
    val systemStatus by viewModel.systemStatus.collectAsStateWithLifecycle()
    val installedMusicPackages by viewModel.installedMusicPackages.collectAsStateWithLifecycle()
    val statusMessage by viewModel.statusMessage.collectAsStateWithLifecycle()

    var currentTab by rememberSaveable { mutableStateOf(BottomTab.LIBRARY) }
    var showStoryOverlay by rememberSaveable { mutableStateOf(false) }
    var showNowPlaying by rememberSaveable { mutableStateOf(false) }
    var pendingArtistPhotoKey by rememberSaveable { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshSystemStatus()
                viewModel.refreshAudioLibrary()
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

    val audioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) {
        viewModel.refreshAudioLibrary()
    }

    val artistPhotoLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        val targetKey = pendingArtistPhotoKey
        pendingArtistPhotoKey = null
        if (uri != null && !targetKey.isNullOrBlank()) {
            viewModel.saveArtistPhoto(targetKey, uri)
        }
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
            }
        )
        return
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = EchoColors.BgDark,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                Column {
                    if (builtInPlayerState.songId != null) {
                        MiniPlayerBar(
                            playerState = builtInPlayerState,
                            readPositionMs = viewModel::currentBuiltInPositionMs,
                            onTogglePlayPause = viewModel::toggleBuiltInPlayPause,
                            onNext = viewModel::skipBuiltInNext,
                            onOpenNowPlaying = { showNowPlaying = true }
                        )
                    }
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
            }
        ) { innerPadding ->
            Box(modifier = Modifier.padding(innerPadding)) {
                when (currentTab) {
                    BottomTab.LIBRARY -> LibraryScreen(
                        songs = localSongs,
                        allFolders = allFolders,
                        artistHierarchy = artistHierarchyPair.first,
                        mergeSuggestions = artistHierarchyPair.second,
                        config = config,
                        hasAudioPermission = hasAudioPermission,
                        isScanning = isScanningSongs,
                        playerState = builtInPlayerState,
                        onRequestAudioPermission = {
                            val perms = buildList {
                                add(viewModel.requiredAudioPermission())
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    add(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            }.toTypedArray()
                            audioPermissionLauncher.launch(perms)
                        },
                        onRefreshLibrary = viewModel::refreshAudioLibrary,
                        onPlaySong = { list, idx ->
                            viewModel.playSongs(list, idx, shuffle = false)
                        },
                        onShuffleAll = { list ->
                            val startIdx = if (list.isNotEmpty()) list.indices.random() else 0
                            viewModel.playSongs(list, startIdx, shuffle = true)
                        },
                        onToggleFolder = viewModel::toggleFolderIncluded,
                        onResetFolders = viewModel::resetFolderFilters,
                        onPickArtistPhoto = { canonicalKey ->
                            pendingArtistPhotoKey = canonicalKey
                            artistPhotoLauncher.launch("image/*")
                        },
                        onClearArtistPhoto = viewModel::clearArtistPhoto,
                        onAcceptMergeSuggestion = viewModel::mergeArtistVariant
                    )

                    BottomTab.ACTIVITY -> HomeScreen(
                        nowPlaying = nowPlaying,
                        recentPlays = recentPlays,
                        todaySummary = todaySummary,
                        systemStatus = systemStatus,
                        trackingEnabled = config.trackingEnabled,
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
                        onSavePngCard = viewModel::exportWrappedCard,
                        onPlayTopSongs = viewModel::playTopSongsFromWrapped
                    )

                    BottomTab.SETTINGS -> SettingsScreen(
                        config = config,
                        systemStatus = systemStatus,
                        installedMusicPackages = installedMusicPackages,
                        onUpdateDisplayName = viewModel::setDisplayName,
                        onSelectTheme = viewModel::setThemePreset,
                        onSelectAccent = viewModel::setAccentPreset,
                        onRemoveArtistAlias = viewModel::removeArtistAlias,
                        onToggleTracking = viewModel::setTrackingEnabled,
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

        AnimatedVisibility(
            visible = showNowPlaying && builtInPlayerState.songId != null,
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut()
        ) {
            NowPlayingSheet(
                playerState = builtInPlayerState,
                readPositionMs = viewModel::currentBuiltInPositionMs,
                onDismiss = { showNowPlaying = false },
                onSeekTo = viewModel::seekBuiltInTo,
                onTogglePlayPause = viewModel::toggleBuiltInPlayPause,
                onStop = viewModel::stopBuiltInPlayback,
                onPrevious = viewModel::skipBuiltInPrevious,
                onNext = viewModel::skipBuiltInNext,
                onToggleShuffle = viewModel::toggleBuiltInShuffle,
                onCycleRepeat = viewModel::cycleBuiltInRepeat
            )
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
                    onSaveCard = viewModel::exportWrappedCard,
                    onPlayTopSongs = viewModel::playTopSongsFromWrapped
                )
            }
        }
    }
}
