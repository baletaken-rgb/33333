package com.example.callvault

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import com.example.callvault.di.AppContainer
import com.example.callvault.domain.usecase.CleanupOldRecordingsUseCase
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first

class CallVaultApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel(CHANNEL_RECORDING, getString(R.string.channel_recording), NotificationManager.IMPORTANCE_LOW)
        )
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            val days = container.settingsRepository.settings.first().autoCleanupDays
            CleanupOldRecordingsUseCase(container.recordingRepository)(days)
        }
    }

    companion object { const val CHANNEL_RECORDING = "recording" }
}
