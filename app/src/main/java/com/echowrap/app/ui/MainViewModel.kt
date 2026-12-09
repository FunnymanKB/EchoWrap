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
import com.echowrap.app.service.MediaTrackerService
import com.echowrap.app.service.MonitorKeepAliveService
import com.echowrap.app.util.WrappedCardExporter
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
    val ignoringBatteryOptimizations: Boolean = false,
    val listenerConnected: Boolean = false
)

class MainViewModel(application: Application) : AndroidViewModel(application) {
    private val app = application as EchoWrapApp
    private val prefs = app.preferences
    private val repo = app.repository
    private val wrappedEngine = app.wrappedEngine

    val nowPlaying: StateFlow<NowPlayingSnapshot?> = repo.nowPlaying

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

    private val _permissionSnapshot = MutableStateFlow(Pair(false, false))
    val systemStatus: StateFlow<SystemStatus> = combine(
        _permissionSnapshot,
        MediaTrackerService.isConnected
    ) { (notifGranted, ignoringBattery), connected ->
        SystemStatus(
            notificationAccessGranted = notifGranted,
            ignoringBatteryOptimizations = ignoringBattery,
            listenerConnected = connected
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SystemStatus())

    private val _installedMusicPackages = MutableStateFlow<Set<String>>(emptySet())
    val installedMusicPackages: StateFlow<Set<String>> = _installedMusicPackages.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    init {
        viewModelScope.launch(Dispatchers.IO) {
            repo.migrateLegacyArtIfNeeded()
        }
        refreshSystemStatus()
        discoverInstalledMusicApps()
        loadWrapped(WrappedPeriod.THIS_YEAR)
    }

    fun refreshSystemStatus() {
        val ctx = getApplication<Application>()
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(ctx)
        val hasNotifAccess = ctx.packageName in enabledPackages

        val pm = ctx.getSystemService(Context.POWER_SERVICE) as? PowerManager
        val ignoringBattery = pm?.isIgnoringBatteryOptimizations(ctx.packageName) ?: false
        _permissionSnapshot.value = hasNotifAccess to ignoringBattery

        if (hasNotifAccess) {
            if (!MediaTrackerService.isConnected.value) {
                MediaTrackerService.requestServiceRebind(ctx)
            }
            viewModelScope.launch {
                val cfg = prefs.configFlow.first()
                if (cfg.trackingEnabled && cfg.keepAliveMonitor) {
                    MonitorKeepAliveService.start(ctx)
                } else {
                    MonitorKeepAliveService.stop(ctx)
                }
            }
        }
    }

    fun reconnectMonitor() {
        val ctx = getApplication<Application>()
        val enabledPackages = NotificationManagerCompat.getEnabledListenerPackages(ctx)
        if (ctx.packageName !in enabledPackages) {
            _statusMessage.value = "Please enable Notification Access first."
            return
        }
        MediaTrackerService.requestServiceRebind(ctx)
        viewModelScope.launch {
            val cfg = prefs.configFlow.first()
            if (cfg.trackingEnabled && cfg.keepAliveMonitor) {
                MonitorKeepAliveService.start(ctx)
            }
        }
        _statusMessage.value = "Requested listener reconnect."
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

    fun selectPeriod(period: WrappedPeriod) {
        _selectedPeriod.value = period
        loadWrapped(period)
    }

    fun loadWrapped(period: WrappedPeriod = _selectedPeriod.value) {
        viewModelScope.launch {
            _isLoadingWrapped.value = true
            try {
                val cfg = prefs.configFlow.first()
                _wrappedReport.value = wrappedEngine.generateReport(period, cfg)
            } finally {
                _isLoadingWrapped.value = false
            }
        }
    }

    fun setTrackingEnabled(enabled: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            prefs.setTrackingEnabled(enabled)
            val cfg = prefs.configFlow.first()
            if (enabled && cfg.keepAliveMonitor) {
                MonitorKeepAliveService.start(ctx)
            } else {
                MonitorKeepAliveService.stop(ctx)
            }
        }
    }

    fun setKeepAliveMonitor(enabled: Boolean) {
        val ctx = getApplication<Application>()
        viewModelScope.launch {
            prefs.setKeepAliveMonitor(enabled)
            val cfg = prefs.configFlow.first()
            if (enabled && cfg.trackingEnabled) {
                MonitorKeepAliveService.start(ctx)
            } else {
                MonitorKeepAliveService.stop(ctx)
            }
        }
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
