package com.example.callvault.data

import androidx.room.*
import com.example.callvault.domain.model.CallDirection
import com.example.callvault.domain.model.CaptureSource
import com.example.callvault.domain.model.Recording
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recordings", indices = [Index("startedAt")])
data class RecordingEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val number: String?,
    val contactName: String?,
    val direction: String,
    val startedAt: Long,
    val durationMs: Long,
    val source: String,
    val filePath: String,
    val sizeBytes: Long,
    val starred: Boolean,
    val waveform: String,
)

fun RecordingEntity.toDomain() = Recording(
    id = id, title = title, number = number, contactName = contactName,
    direction = runCatching { CallDirection.valueOf(direction) }.getOrDefault(CallDirection.MANUAL),
    startedAtMillis = startedAt, durationMillis = durationMs,
    source = runCatching { CaptureSource.valueOf(source) }.getOrDefault(CaptureSource.MIC),
    filePath = filePath, sizeBytes = sizeBytes, starred = starred,
    waveform = waveform.split(',').mapNotNull { it.toIntOrNull() },
)

fun Recording.toEntity() = RecordingEntity(
    id = id, title = title, number = number, contactName = contactName,
    direction = direction.name, startedAt = startedAtMillis, durationMs = durationMillis,
    source = source.name, filePath = filePath, sizeBytes = sizeBytes, starred = starred,
    waveform = waveform.joinToString(","),
)

@Dao
interface RecordingDao {
    @Query("SELECT * FROM recordings ORDER BY startedAt DESC")
    fun observeAll(): Flow<List<RecordingEntity>>

    @Query("SELECT * FROM recordings WHERE id = :id")
    suspend fun get(id: Long): RecordingEntity?

    @Insert
    suspend fun insert(entity: RecordingEntity): Long

    @Query("UPDATE recordings SET title = :title WHERE id = :id")
    suspend fun rename(id: Long, title: String)

    @Query("UPDATE recordings SET starred = :starred WHERE id = :id")
    suspend fun setStarred(id: Long, starred: Boolean)

    @Query("DELETE FROM recordings WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("SELECT * FROM recordings WHERE startedAt < :cutoff AND starred = 0")
    suspend fun unstarredOlderThan(cutoff: Long): List<RecordingEntity>
}

@Database(entities = [RecordingEntity::class], version = 1, exportSchema = true)
abstract class AppDatabase : RoomDatabase() {
    abstract fun recordings(): RecordingDao
}
