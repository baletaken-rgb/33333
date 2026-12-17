package com.example.callvault.domain.repo

import com.example.callvault.domain.model.AppSettings
import com.example.callvault.domain.model.Recording
import kotlinx.coroutines.flow.Flow

interface RecordingRepository {
    fun observeAll(): Flow<List<Recording>>
    suspend fun get(id: Long): Recording?
    suspend fun insert(recording: Recording): Long
    suspend fun rename(id: Long, title: String)
    suspend fun setStarred(id: Long, starred: Boolean)
    /** Deletes the DB row and the audio file. */
    suspend fun delete(id: Long)
    /** Deletes un-starred recordings that started before [cutoffMillis]. Returns how many were removed. */
    suspend fun deleteOlderThan(cutoffMillis: Long): Int
}

interface SettingsRepository {
    val settings: Flow<AppSettings>
    suspend fun update(transform: (AppSettings) -> AppSettings)
}
