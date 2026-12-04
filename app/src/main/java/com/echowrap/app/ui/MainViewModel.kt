package com.echowrap.app.ui

import android.app.Application
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.PowerManager
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.app.NotificationManagerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.echowrap.app.EchoWrapApp
import com.echowrap.app.data.backup.BackupManager
import com.echowrap.app.data.db.RangeSummaryRow
import com.echowrap.app.data.db.RecentPlayRow
import com.echowrap.app.data.prefs.AccentPreset
import com.echowrap.app.data.prefs.ThemePreset
import com.echowrap.app.data.prefs.TrackerConfig
import com.echowrap.app.data.repo.NowPlayingSnapshot
import com.echowrap.app.data.repo.TrackingRepository
import com.echowrap.app.player.AudioFolderInfo
import com.echowrap.app.player.BuiltInPlayerState
import com.echowrap.app.player.LocalSong
import com.echowrap.app.util.ArtCache
import com.echowrap.app.util.WrappedCardExporter
import com.echowrap.app.wrapped.ArtistClusterEngine
import com.echowrap.app.wrapped.ArtistHierarchyNode
import com.echowrap.app.wrapped.ArtistMergeSuggestion
import com.echowrap.app.wrapped.ArtistTrackContribution
import com.echowrap.app.wrapped.WrappedPeriod
import com.echowrap.app.wrapped.WrappedReport
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

@Immutable
data class SystemStatus(
    val notificationAccessGranted: Boolean = false,
    val ignoringBatteryOptimizations: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as EchoWrapApp
    private val prefs = app.preferences
    private val repo = app.repository
    private val wrappedEngine = app.wrappedEngine
    private val localMusicRepo = app.localMusicRepository
    private val playerManager = app.playerManager

    val nowPlaying: StateFlow<NowPlayingSnapshot?> = repo.nowPlaying
    val builtInPlayerState: StateFlow<BuiltInPlayerState> = playerManager.playerState

    val recentPlays: StateFlow<List<RecentPlayRow>> = repo.observeRecentPlays(80)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    val config: StateFlow<TrackerConfig> = prefs.configFlow
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TrackerConfig())

    @OptIn(ExperimentalCoroutinesApi::class)
    val todaySummary: StateFlow<RangeSummaryRow> = MutableStateFlow(Unit)
        .flatMapLatest {
            val zone = ZoneId.systemDefault()
            val startOfDay = LocalDate.now(zone).atStartOfDay(zone).toInstant().toEpochMilli()
            repo.observeSummaryInRange(startOfDay, Long.MAX_VALUE)
        }
        .stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            RangeSummaryRow(0, 0, 0, 0L, 0, 0, 0)
        )

    private val _selectedPeriod = MutableStateFlow(WrappedPeriod.THIS_YEAR)
    val selectedPeriod: StateFlow<WrappedPeriod> = _selectedPeriod.asStateFlow()

    private val _wrappedReport = MutableStateFlow<WrappedReport?>(null)
    val wrappedReport: StateFlow<WrappedReport?> = _wrappedReport.asStateFlow()

    private val _isLoadingWrapped = MutableStateFlow(false)
    val isLoadingWrapped: StateFlow<Boolean> = _isLoadingWrapped.asStateFlow()

    private val _systemStatus = MutableStateFlow(SystemStatus())
    val systemStatus: StateFlow<SystemStatus> = _systemStatus.asStateFlow()

    private val _installedMusicPackages = MutableStateFlow<Set<String>>(emptySet())
    val installedMusicPackages: StateFlow<Set<String>> = _installedMusicPackages.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _localSongs = MutableStateFlow<List<LocalSong>>(emptyList())
    val localSongs: StateFlow<List<LocalSong>> = _localSongs.asStateFlow()

    private val _allFolders = MutableStateFlow<List<AudioFolderInfo>>(emptyList())
    val allFolders: StateFlow<List<AudioFolderInfo>> = _allFolders.asStateFlow()

    private val _hasAudioPermission = MutableStateFlow(localMusicRepo.hasAudioPermission())
    val hasAudioPermission: StateFlow<Boolean> = _hasAudioPermission.asStateFlow()

    private val _isScanningSongs = MutableStateFlow(false)
    val isScanningSongs: StateFlow<Boolean> = _isScanningSongs.asStateFlow()

    val artistHierarchyData: StateFlow<Pair<List<ArtistHierarchyNode>, List<ArtistMergeSuggestion>>> =
        combine(_localSongs, recentPlays, config) { songs, _, cfg ->
            withContext(Dispatchers.IO) {
                val stats = app.database.playEventDao().getTrackWrappedStatsInRange(0L, Long.MAX_VALUE)
                val contribByKey = linkedMapOf<String, ArtistTrackContribution>()

                for (row in stats) {
                    val key = TrackingRepository.buildTrackKey(row.artist, row.title)
                    contribByKey[key] = ArtistTrackContribution(
                        trackKey = key,
                        rawArtistField = row.artist,
                        playCount = row.playCount,
                        totalListenedMs = row.totalListenedMs,
                        artPath = row.artPath
                    )
                }
                for (song in songs) {
                    val key = TrackingRepository.buildTrackKey(song.artist, song.title)
                    if (key !in contribByKey) {
                        contribByKey[key] = ArtistTrackContribution(
                            trackKey = key,
                            rawArtistField = song.artist,
                            playCount = 0,
                            totalListenedMs = 0L,
                            artPath = null
                        )
                    }
                }
                ArtistClusterEngine.buildHierarchy(
                    contributions = contribByKey.values.toList(),
                    userAliases = cfg.artistAliases,
                    artistPhotos = cfg.artistPhotos
                )
            }
        }.stateIn(
            viewModelScope,
            SharingStarted.WhileSubscribed(5_000),
            emptyList<ArtistHierarchyNode>() to emptyList()
        )

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repo.migrateLegacyArtIfNeeded()
        }
        playerManager.connect()
        refreshSystemStatus()
        refreshAudioLibrary()
        discoverInstalledMusicApps()
        loadWrapped(WrappedPeriod.THIS_YEAR)
    }

    fun requiredAudioPermission(): String = localMusicRepo.requiredAudioPermission()

    fun refreshSystemStatus() {
        val ctx = getApplication<Application>()
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(ctx)
        val hasNotifAccess = ctx.packageName in enabledPackages

        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false

        _systemStatus.value = SystemStatus(
            notificationAccessGranted = hasNotifAccess,
            ignoringBatteryOptimizations = ignoringBattery
        )
    }

    fun refreshAudioLibrary() {
        val granted = localMusicRepo.hasAudioPermission()
        _hasAudioPermission.value = granted
        if (!granted) return
        viewModelScope.launch {
            _isScanningSongs.value = true
            try {
                val cfg = prefs.configFlow.first()
                val res = localMusicRepo.scanLibrary(cfg)
                _localSongs.value = res.songs
                _allFolders.value = res.allFolders
            } finally {
                _isScanningSongs.value = false
            }
        }
    }

    private fun discoverInstalledMusicApps() {
        viewModelScope.launch(Dispatchers.IO) {
            val ctx = getApplication<Application>()
            val pm = ctx.packageManager
            val found = mutableSetOf<String>()

            val musicIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_APP_MUSIC)
            val audioIntent = Intent(Intent.ACTION_VIEW).setType("audio/*")

            val matches = pm.queryIntentActivities(musicIntent, PackageManager.MATCH_DEFAULT_ONLY) +
                pm.queryIntentActivities(audioIntent, PackageManager.MATCH_DEFAULT_ONLY)
            for (info in matches) {
                val pkg = info.activityInfo?.packageName
                if (!pkg.isNullOrBlank() && pkg != ctx.packageName) {
                    found.add(pkg)
                }
            }
            _installedMusicPackages.value = found
        }
    }

    fun playSongs(songs: List<LocalSong>, startIndex: Int, shuffle: Boolean = false) {
        playerManager.playQueue(songs, startIndex, shuffle)
    }

    fun playTopSongsFromWrapped() {
        val report = _wrappedReport.value ?: return
        val songs = _localSongs.value
        if (songs.isEmpty()) {
            _statusMessage.value = "Grant audio access in Library to play your Top Songs."
            return
        }
        val byKey = songs.associateBy { TrackingRepository.buildTrackKey(it.artist, it.title) }
        val byTitle = songs.associateBy { it.title.trim().lowercase() }
        val matched = report.topTracks.mapNotNull { row ->
            byKey[TrackingRepository.buildTrackKey(row.artist, row.title)]
                ?: byTitle[row.title.trim().lowercase()]
        }.distinctBy { it.id }

        if (matched.isEmpty()) {
            _statusMessage.value = "Top tracks weren't found in your enabled folders."
            return
        }
        playerManager.playQueue(matched, 0, shuffle = false)
        _statusMessage.value = "Playing Your Top Songs (${matched.size} tracks)."
    }

    fun toggleBuiltInPlayPause() = playerManager.togglePlayPause()
    fun stopBuiltInPlayback() = playerManager.stopPlayback()
    fun seekBuiltInTo(positionMs: Long) = playerManager.seekTo(positionMs)
    fun skipBuiltInNext() = playerManager.skipNext()
    fun skipBuiltInPrevious() = playerManager.skipPrevious()
    fun toggleBuiltInShuffle() = playerManager.toggleShuffle()
    fun cycleBuiltInRepeat() = playerManager.cycleRepeatMode()
    fun currentBuiltInPositionMs(): Long = playerManager.currentPositionMs()

    fun completeOnboarding(name: String) {
        viewModelScope.launch { prefs.completeOnboarding(name) }
    }

    fun setDisplayName(name: String) {
        viewModelScope.launch {
            prefs.setDisplayName(name)
            loadWrapped()
            _statusMessage.value = "Display name saved."
        }
    }

    fun setThemePreset(preset: ThemePreset) {
        viewModelScope.launch { prefs.setThemePreset(preset) }
    }

    fun setAccentPreset(preset: AccentPreset) {
        viewModelScope.launch { prefs.setAccentPreset(preset) }
    }

    fun toggleFolderIncluded(folderPath: String, included: Boolean) {
        viewModelScope.launch {
            val allPaths = _allFolders.value.map { it.folderPath }
            prefs.setFolderIncluded(folderPath, included, allPaths)
            refreshAudioLibrary()
        }
    }

    fun resetFolderFilters() {
        viewModelScope.launch {
            prefs.resetFolderFilters()
            refreshAudioLibrary()
            _statusMessage.value = "Folder filters reset (WhatsApp & Recordings excluded)."
        }
    }

    fun saveArtistPhoto(canonicalKey: String, imageUri: Uri) {
        viewModelScope.launch {
            val savedPath = withContext(Dispatchers.IO) {
                ArtCache.saveArtistPhotoFromUri(getApplication(), canonicalKey, imageUri)
            }
            if (savedPath != null) {
                prefs.setArtistPhoto(canonicalKey, savedPath)
                loadWrapped()
                _statusMessage.value = "Artist photo saved offline."
            } else {
                _statusMessage.value = "Could not load selected image."
            }
        }
    }

    fun clearArtistPhoto(canonicalKey: String) {
        viewModelScope.launch {
            prefs.setArtistPhoto(canonicalKey, null)
            loadWrapped()
        }
    }

    fun mergeArtistVariant(sourceVariant: String, targetCanonical: String) {
        viewModelScope.launch {
            prefs.setArtistAlias(sourceVariant, targetCanonical)
            loadWrapped()
            _statusMessage.value = "Merged \"$sourceVariant\" into \"$targetCanonical\"."
        }
    }

    fun removeArtistAlias(variantKey: String) {
        viewModelScope.launch {
            prefs.removeArtistAlias(variantKey)
            loadWrapped()
        }
    }

    fun selectPeriod(period: WrappedPeriod) {
        _selectedPeriod.value = period
        loadWrapped(period)
    }

    fun loadWrapped(period: WrappedPeriod = _selectedPeriod.value) {
        viewModelScope.launch {
            _isLoadingWrapped.value = true
            try {
                val cfg = prefs.configFlow.first()
                _wrappedReport.value = wrappedEngine.generateReport(period, cfg, _localSongs.value)
            } finally {
                _isLoadingWrapped.value = false
            }
        }
    }

    fun setTrackingEnabled(enabled: Boolean) {
        viewModelScope.launch { prefs.setTrackingEnabled(enabled) }
    }

    fun setMinPlaySeconds(seconds: Int) {
        viewModelScope.launch { prefs.setMinPlaySeconds(seconds) }
    }

    fun setMinPlayPercent(percent: Int) {
        viewModelScope.launch { prefs.setMinPlayPercent(percent) }
    }

    fun setWhitelistOnly(enabled: Boolean) {
        viewModelScope.launch { prefs.setWhitelistOnly(enabled) }
    }

    fun setPackageTracked(packageName: String, tracked: Boolean) {
        viewModelScope.launch { prefs.setPackageTracked(packageName, tracked) }
    }

    fun clearHistory() {
        viewModelScope.launch {
            repo.clearAllHistory()
            loadWrapped()
            _statusMessage.value = "Listening history cleared."
        }
    }

    fun exportBackup(uri: Uri) {
        viewModelScope.launch {
            val result = BackupManager.exportToUri(getApplication(), app.database, uri)
            _statusMessage.value = result.fold(
                onSuccess = { count -> "Exported $count listening events offline." },
                onFailure = { "Export failed: ${it.localizedMessage}" }
            )
        }
    }

    fun importBackup(uri: Uri) {
        viewModelScope.launch {
            val result = BackupManager.importFromUri(getApplication(), app.database, uri)
            _statusMessage.value = result.fold(
                onSuccess = { count ->
                    loadWrapped()
                    "Imported $count new listening events."
                },
                onFailure = { "Import failed: ${it.localizedMessage}" }
            )
        }
    }

    fun exportWrappedCard() {
        val report = _wrappedReport.value ?: return
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                WrappedCardExporter.saveWrappedPoster(getApplication(), report)
            }
            _statusMessage.value = result.fold(
                onSuccess = { "Saved Wrapped card to Pictures/EchoWrap." },
                onFailure = { "Could not save card: ${it.localizedMessage}" }
            )
        }
    }

    fun consumeStatusMessage() {
        _statusMessage.value = null
    }

    fun buildNotificationSettingsIntent(): Intent =
        Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)

    fun buildBatteryOptimizationIntent(): Intent {
        val ctx = getApplication<Application>()
        return Intent(
            Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
            Uri.parse("package:${ctx.packageName}")
        )
    }

    fun buildAppDetailsIntent(): Intent {
        val ctx = getApplication<Application>()
        return Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${ctx.packageName}")
        )
    }
}
