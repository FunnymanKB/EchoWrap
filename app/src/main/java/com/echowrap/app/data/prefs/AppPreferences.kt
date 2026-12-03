package com.echowrap.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "echowrap_prefs")

data class TrackerConfig(
    val trackingEnabled: Boolean = true,
    val minPlaySeconds: Int = 30,
    val minPlayPercent: Int = 50,
    val ignoreUnderSeconds: Int = 5,
    val fullListenPercent: Int = 85,
    val whitelistOnly: Boolean = false,
    val allowedPackages: Set<String> = emptySet(),
    val blockedPackages: Set<String> = DEFAULT_BLOCKED_PACKAGES,
    val discoveredPackages: Set<String> = emptySet()
) {
    fun shouldTrackPackage(packageName: String): Boolean {
        if (!trackingEnabled) return false
        if (packageName.isBlank()) return false
        if (whitelistOnly) {
            return packageName in allowedPackages
        }
        if (packageName in allowedPackages) return true
        return packageName !in blockedPackages
    }

    companion object {
        val DEFAULT_BLOCKED_PACKAGES = setOf(
            "com.google.android.youtube",
            "app.revanced.android.youtube",
            "com.zhiliaoapp.musically",
            "com.ss.android.ugc.trill",
            "com.instagram.android",
            "com.facebook.katana",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "org.telegram.messenger",
            "com.android.chrome",
            "com.huawei.browser",
            "org.mozilla.firefox",
            "com.twitter.android",
            "com.reddit.frontpage",
            "com.netflix.mediaclient",
            "com.huawei.himovie",
            "com.huawei.himovie.overseas"
        )
    }
}

class AppPreferences(private val context: Context) {
    private object Keys {
        val TRACKING_ENABLED = booleanPreferencesKey("tracking_enabled")
        val MIN_PLAY_SECONDS = intPreferencesKey("min_play_seconds")
        val MIN_PLAY_PERCENT = intPreferencesKey("min_play_percent")
        val IGNORE_UNDER_SECONDS = intPreferencesKey("ignore_under_seconds")
        val FULL_LISTEN_PERCENT = intPreferencesKey("full_listen_percent")
        val WHITELIST_ONLY = booleanPreferencesKey("whitelist_only")
        val ALLOWED_PACKAGES = stringSetPreferencesKey("allowed_packages")
        val BLOCKED_PACKAGES = stringSetPreferencesKey("blocked_packages")
        val DISCOVERED_PACKAGES = stringSetPreferencesKey("discovered_packages")
    }

    val configFlow: Flow<TrackerConfig> = context.dataStore.data.map { prefs ->
        TrackerConfig(
            trackingEnabled = prefs[Keys.TRACKING_ENABLED] ?: true,
            minPlaySeconds = prefs[Keys.MIN_PLAY_SECONDS] ?: 30,
            minPlayPercent = prefs[Keys.MIN_PLAY_PERCENT] ?: 50,
            ignoreUnderSeconds = prefs[Keys.IGNORE_UNDER_SECONDS] ?: 5,
            fullListenPercent = prefs[Keys.FULL_LISTEN_PERCENT] ?: 85,
            whitelistOnly = prefs[Keys.WHITELIST_ONLY] ?: false,
            allowedPackages = prefs[Keys.ALLOWED_PACKAGES] ?: emptySet(),
            blockedPackages = prefs[Keys.BLOCKED_PACKAGES] ?: TrackerConfig.DEFAULT_BLOCKED_PACKAGES,
            discoveredPackages = prefs[Keys.DISCOVERED_PACKAGES] ?: emptySet()
        )
    }

    suspend fun setTrackingEnabled(enabled: Boolean) {
        context.dataStore.edit { it[Keys.TRACKING_ENABLED] = enabled }
    }

    suspend fun setMinPlaySeconds(seconds: Int) {
        context.dataStore.edit { it[Keys.MIN_PLAY_SECONDS] = seconds.coerceIn(10, 120) }
    }

    suspend fun setMinPlayPercent(percent: Int) {
        context.dataStore.edit { it[Keys.MIN_PLAY_PERCENT] = percent.coerceIn(20, 90) }
    }

    suspend fun setWhitelistOnly(enabled: Boolean) {
        context.dataStore.edit { it[Keys.WHITELIST_ONLY] = enabled }
    }

    suspend fun setPackageTracked(packageName: String, tracked: Boolean) {
        context.dataStore.edit { prefs ->
            val allowed = (prefs[Keys.ALLOWED_PACKAGES] ?: emptySet()).toMutableSet()
            val blocked = (prefs[Keys.BLOCKED_PACKAGES] ?: TrackerConfig.DEFAULT_BLOCKED_PACKAGES).toMutableSet()
            if (tracked) {
                allowed.add(packageName)
                blocked.remove(packageName)
            } else {
                allowed.remove(packageName)
                blocked.add(packageName)
            }
            prefs[Keys.ALLOWED_PACKAGES] = allowed
            prefs[Keys.BLOCKED_PACKAGES] = blocked
        }
    }

    suspend fun recordDiscoveredPackage(packageName: String) {
        if (packageName.isBlank()) return
        context.dataStore.edit { prefs ->
            val current = prefs[Keys.DISCOVERED_PACKAGES] ?: emptySet()
            if (packageName !in current) {
                prefs[Keys.DISCOVERED_PACKAGES] = current + packageName
            }
        }
    }
}
