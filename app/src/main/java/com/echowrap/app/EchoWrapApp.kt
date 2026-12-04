package com.echowrap.app

import android.app.Application
import com.echowrap.app.data.db.EchoWrapDatabase
import com.echowrap.app.data.prefs.AppPreferences
import com.echowrap.app.data.repo.TrackingRepository
import com.echowrap.app.player.LocalMusicRepository
import com.echowrap.app.player.PlayerManager
import com.echowrap.app.wrapped.WrappedEngine

class EchoWrapApp : Application() {
    val database: EchoWrapDatabase by lazy { EchoWrapDatabase.getInstance(this) }
    val preferences: AppPreferences by lazy { AppPreferences(this) }
    val repository: TrackingRepository by lazy { TrackingRepository(this, database) }
    val wrappedEngine: WrappedEngine by lazy { WrappedEngine(database.playEventDao()) }
    val localMusicRepository: LocalMusicRepository by lazy { LocalMusicRepository(this) }
    val playerManager: PlayerManager by lazy { PlayerManager(this) }
}
