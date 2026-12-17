package com.example.callvault.di

import android.app.Application
import androidx.room.Room
import com.example.callvault.data.AppDatabase
import com.example.callvault.data.RecordingRepositoryImpl
import com.example.callvault.data.SettingsRepositoryImpl
import com.example.callvault.domain.model.LiveSession
import com.example.callvault.domain.repo.RecordingRepository
import com.example.callvault.domain.repo.SettingsRepository
import com.example.callvault.platform.*
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.File

/** Hand-rolled DI keeps the sample dependency-light; swap for Hilt/Koin if you prefer. */
class AppContainer(private val app: Application) {
    private val db by lazy { Room.databaseBuilder(app, AppDatabase::class.java, "callvault.db").build() }
    val recordingRepository: RecordingRepository by lazy { RecordingRepositoryImpl(db.recordings()) }
    val settingsRepository: SettingsRepository by lazy { SettingsRepositoryImpl(app) }
    val capabilityProbe by lazy { CapabilityProbe(app) }
    val callTracker by lazy { CallStateTracker(app) }
    val callLog by lazy { CallLogLookup(app) }
    val player by lazy { PlayerController() }
    val sessionHolder = MutableStateFlow(LiveSession())

    /** App-specific storage: no storage permission needed, removed on uninstall. */
    fun recordingsDir(): File = (app.getExternalFilesDir("recordings") ?: File(app.filesDir, "recordings")).also { it.mkdirs() }
}
