package com.example.callvault.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.*
import androidx.datastore.preferences.preferencesDataStore
import com.example.callvault.domain.model.*
import com.example.callvault.domain.repo.RecordingRepository
import com.example.callvault.domain.repo.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import java.io.File

class RecordingRepositoryImpl(
    private val dao: RecordingDao,
    private val deleteFile: (String) -> Unit = { runCatching { File(it).delete() } },
) : RecordingRepository {
    override fun observeAll(): Flow<List<Recording>> = dao.observeAll().map { list -> list.map { it.toDomain() } }
    override suspend fun get(id: Long) = dao.get(id)?.toDomain()
    override suspend fun insert(recording: Recording) = dao.insert(recording.toEntity())
    override suspend fun rename(id: Long, title: String) = dao.rename(id, title.trim())
    override suspend fun setStarred(id: Long, starred: Boolean) = dao.setStarred(id, starred)
    override suspend fun delete(id: Long) {
        dao.get(id)?.let { deleteFile(it.filePath) }
        dao.delete(id)
    }
    override suspend fun deleteOlderThan(cutoffMillis: Long): Int {
        val old = dao.unstarredOlderThan(cutoffMillis)
        old.forEach { deleteFile(it.filePath); dao.delete(it.id) }
        return old.size
    }
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("settings")

class SettingsRepositoryImpl(private val context: Context) : SettingsRepository {
    private object K {
        val theme = stringPreferencesKey("theme")
        val dynamic = booleanPreferencesKey("dynamic")
        val source = stringPreferencesKey("source")
        val fallback = booleanPreferencesKey("fallback")
        val container = stringPreferencesKey("container")
        val sampleRate = intPreferencesKey("sample_rate")
        val cleanupDays = intPreferencesKey("cleanup_days")   // absent or 0 = off
        val consent = booleanPreferencesKey("consent")
    }

    private fun Preferences.toSettings(): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = this[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            dynamicColor = this[K.dynamic] ?: d.dynamicColor,
            preferredSource = this[K.source]?.let { runCatching { CaptureSource.valueOf(it) }.getOrNull() } ?: d.preferredSource,
            fallbackEnabled = this[K.fallback] ?: d.fallbackEnabled,
            container = this[K.container]?.let { runCatching { AudioContainer.valueOf(it) }.getOrNull() } ?: d.container,
            sampleRate = this[K.sampleRate] ?: d.sampleRate,
            autoCleanupDays = this[K.cleanupDays]?.takeIf { it > 0 },
            consentAcknowledged = this[K.consent] ?: d.consentAcknowledged,
        )
    }

    override val settings: Flow<AppSettings> = context.dataStore.data.map { it.toSettings() }

    override suspend fun update(transform: (AppSettings) -> AppSettings) {
        context.dataStore.edit { p ->
            val cur = p.toSettings()
            val n = transform(cur)
            p[K.theme] = n.themeMode.name; p[K.dynamic] = n.dynamicColor
            p[K.source] = n.preferredSource.name; p[K.fallback] = n.fallbackEnabled
            p[K.container] = n.container.name; p[K.sampleRate] = n.sampleRate
            p[K.cleanupDays] = n.autoCleanupDays ?: 0; p[K.consent] = n.consentAcknowledged
        }
    }
}
