package com.echowrap.app.data.prefs

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore(name = "echowrap_prefs")

enum class ThemePreset(val label: String) {
    OBSIDIAN("Obsidian Grain"),
    AMOLED("AMOLED Pure"),
    MIDNIGHT("Midnight Indigo"),
    VINYL("Warm Vinyl"),
    LIGHT("Minimal Light")
}

enum class AccentPreset(val label: String, val hex: Long) {
    EMERALD("Thermal Mint", 0xFF1DB954),
    CORAL("Neon Coral", 0xFFFF4D6D),
    VIOLET("Electric Violet", 0xFF8B5CF6),
    CYAN("Arctic Cyan", 0xFF22D3EE),
    AMBER("Solar Gold", 0xFFFBBF24),
    ROSE("Crimson Aura", 0xFFF43F5E)
}

data class TrackerConfig(
    val displayName: String = "",
    val onboardingDone: Boolean = false,
    val themePreset: ThemePreset = ThemePreset.OBSIDIAN,
    val accentPreset: AccentPreset = AccentPreset.EMERALD,
    val trackingEnabled: Boolean = true,
    val minPlaySeconds: Int = 30,
    val minPlayPercent: Int = 50,
    val ignoreUnderSeconds: Int = 5,
    val fullListenPercent: Int = 85,
    val whitelistOnly: Boolean = false,
    val allowedPackages: Set<String> = emptySet(),
    val blockedPackages: Set<String> = DEFAULT_BLOCKED_PACKAGES,
    val discoveredPackages: Set<String> = emptySet(),
    val allowedFolders: Set<String> = emptySet(),
    val excludedFolders: Set<String> = emptySet(),
    val artistAliases: Map<String, String> = emptyMap(),
    val artistPhotos: Map<String, String> = emptyMap()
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

    fun isFolderIncluded(folderPath: String): Boolean {
        if (folderPath in excludedFolders) return false
        if (folderPath in allowedFolders) return true
        if (allowedFolders.isNotEmpty()) return false
        return !isJunkFolder(folderPath)
    }

    companion object {
        private val JUNK_FOLDER_KEYWORDS = listOf(
            "whatsapp",
            "voice note",
            "voicenote",
            "recordings",
            "callrecord",
            "call record",
            "sound_recorder",
            "ringtones",
            "notifications",
            "alarms",
            "telegram audio",
            "telegram/telegram audio"
        )

        fun isJunkFolder(folderPath: String): Boolean {
            val lower = folderPath.lowercase()
            return JUNK_FOLDER_KEYWORDS.any { lower.contains(it) }
        }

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
    private val json = Json { ignoreUnknownKeys = true }

    private object Keys {
        val DISPLAY_NAME = stringPreferencesKey("display_name")
        val ONBOARDING_DONE = booleanPreferencesKey("onboarding_done")
        val THEME_PRESET = stringPreferencesKey("theme_preset")
        val ACCENT_PRESET = stringPreferencesKey("accent_preset")
        val TRACKING_ENABLED = booleanPreferencesKey("tracking_enabled")
        val MIN_PLAY_SECONDS = intPreferencesKey("min_play_seconds")
        val MIN_PLAY_PERCENT = intPreferencesKey("min_play_percent")
        val IGNORE_UNDER_SECONDS = intPreferencesKey("ignore_under_seconds")
        val FULL_LISTEN_PERCENT = intPreferencesKey("full_listen_percent")
        val WHITELIST_ONLY = booleanPreferencesKey("whitelist_only")
        val ALLOWED_PACKAGES = stringSetPreferencesKey("allowed_packages")
        val BLOCKED_PACKAGES = stringSetPreferencesKey("blocked_packages")
        val DISCOVERED_PACKAGES = stringSetPreferencesKey("discovered_packages")
        val ALLOWED_FOLDERS = stringSetPreferencesKey("allowed_folders")
        val EXCLUDED_FOLDERS = stringSetPreferencesKey("excluded_folders")
        val ARTIST_ALIASES_JSON = stringPreferencesKey("artist_aliases_json")
        val ARTIST_PHOTOS_JSON = stringPreferencesKey("artist_photos_json")
    }

    val configFlow: Flow<TrackerConfig> = context.dataStore.data.map { prefs ->
        val themeName = prefs[Keys.THEME_PRESET]
        val accentName = prefs[Keys.ACCENT_PRESET]
        val aliases = decodeMap(prefs[Keys.ARTIST_ALIASES_JSON])
        val photos = decodeMap(prefs[Keys.ARTIST_PHOTOS_JSON])
        val storedName = prefs[Keys.DISPLAY_NAME].orEmpty()

        TrackerConfig(
            displayName = storedName,
            onboardingDone = prefs[Keys.ONBOARDING_DONE] ?: false,
            themePreset = ThemePreset.entries.firstOrNull { it.name == themeName } ?: ThemePreset.OBSIDIAN,
            accentPreset = AccentPreset.entries.firstOrNull { it.name == accentName } ?: AccentPreset.EMERALD,
            trackingEnabled = prefs[Keys.TRACKING_ENABLED] ?: true,
            minPlaySeconds = prefs[Keys.MIN_PLAY_SECONDS] ?: 30,
            minPlayPercent = prefs[Keys.MIN_PLAY_PERCENT] ?: 50,
            ignoreUnderSeconds = prefs[Keys.IGNORE_UNDER_SECONDS] ?: 5,
            fullListenPercent = prefs[Keys.FULL_LISTEN_PERCENT] ?: 85,
            whitelistOnly = prefs[Keys.WHITELIST_ONLY] ?: false,
            allowedPackages = prefs[Keys.ALLOWED_PACKAGES] ?: emptySet(),
            blockedPackages = prefs[Keys.BLOCKED_PACKAGES] ?: TrackerConfig.DEFAULT_BLOCKED_PACKAGES,
            discoveredPackages = prefs[Keys.DISCOVERED_PACKAGES] ?: emptySet(),
            allowedFolders = prefs[Keys.ALLOWED_FOLDERS] ?: emptySet(),
            excludedFolders = prefs[Keys.EXCLUDED_FOLDERS] ?: emptySet(),
            artistAliases = aliases,
            artistPhotos = photos
        )
    }

    suspend fun completeOnboarding(name: String) {
        context.dataStore.edit { prefs ->
            prefs[Keys.DISPLAY_NAME] = name.trim().take(40)
            prefs[Keys.ONBOARDING_DONE] = true
        }
    }

    suspend fun setDisplayName(name: String) {
        context.dataStore.edit { it[Keys.DISPLAY_NAME] = name.trim().take(40) }
    }

    suspend fun setThemePreset(preset: ThemePreset) {
        context.dataStore.edit { it[Keys.THEME_PRESET] = preset.name }
    }

    suspend fun setAccentPreset(preset: AccentPreset) {
        context.dataStore.edit { it[Keys.ACCENT_PRESET] = preset.name }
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

    suspend fun setFolderIncluded(folderPath: String, included: Boolean, allDiscoveredFolders: List<String>) {
        context.dataStore.edit { prefs ->
            val currentAllowed = (prefs[Keys.ALLOWED_FOLDERS] ?: emptySet()).toMutableSet()
            val currentExcluded = (prefs[Keys.EXCLUDED_FOLDERS] ?: emptySet()).toMutableSet()

            // First time user explicitly customizes folders, seed current defaults into allowedFolders
            if (currentAllowed.isEmpty() && allDiscoveredFolders.isNotEmpty()) {
                for (f in allDiscoveredFolders) {
                    if (f !in currentExcluded && !TrackerConfig.isJunkFolder(f)) {
                        currentAllowed.add(f)
                    }
                }
            }

            if (included) {
                currentAllowed.add(folderPath)
                currentExcluded.remove(folderPath)
            } else {
                currentAllowed.remove(folderPath)
                currentExcluded.add(folderPath)
            }
            prefs[Keys.ALLOWED_FOLDERS] = currentAllowed
            prefs[Keys.EXCLUDED_FOLDERS] = currentExcluded
        }
    }

    suspend fun resetFolderFilters() {
        context.dataStore.edit { prefs ->
            prefs[Keys.ALLOWED_FOLDERS] = emptySet()
            prefs[Keys.EXCLUDED_FOLDERS] = emptySet()
        }
    }

    suspend fun setArtistAlias(variantKey: String, canonicalName: String) {
        context.dataStore.edit { prefs ->
            val map = decodeMap(prefs[Keys.ARTIST_ALIASES_JSON]).toMutableMap()
            map[variantKey.trim().lowercase()] = canonicalName.trim()
            prefs[Keys.ARTIST_ALIASES_JSON] = json.encodeToString(map)
        }
    }

    suspend fun removeArtistAlias(variantKey: String) {
        context.dataStore.edit { prefs ->
            val map = decodeMap(prefs[Keys.ARTIST_ALIASES_JSON]).toMutableMap()
            map.remove(variantKey.trim().lowercase())
            prefs[Keys.ARTIST_ALIASES_JSON] = json.encodeToString(map)
        }
    }

    suspend fun setArtistPhoto(canonicalKey: String, filePath: String?) {
        context.dataStore.edit { prefs ->
            val map = decodeMap(prefs[Keys.ARTIST_PHOTOS_JSON]).toMutableMap()
            val normKey = canonicalKey.trim().lowercase()
            if (filePath.isNullOrBlank()) {
                map.remove(normKey)
            } else {
                map[normKey] = filePath
            }
            prefs[Keys.ARTIST_PHOTOS_JSON] = json.encodeToString(map)
        }
    }

    private fun decodeMap(raw: String?): Map<String, String> {
        if (raw.isNullOrBlank()) return emptyMap()
        return runCatching { json.decodeFromString<Map<String, String>>(raw) }.getOrDefault(emptyMap())
    }
}
