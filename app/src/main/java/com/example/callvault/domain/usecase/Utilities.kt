package com.example.callvault.domain.usecase

import com.example.callvault.domain.model.*
import com.example.callvault.domain.repo.RecordingRepository

class FilterRecordingsUseCase {
    operator fun invoke(all: List<Recording>, query: String, filter: RecordingFilter): List<Recording> {
        val q = query.trim()
        return all.filter { r ->
            val matchesFilter = when (filter) {
                RecordingFilter.ALL -> true
                RecordingFilter.INCOMING -> r.direction == CallDirection.INCOMING
                RecordingFilter.OUTGOING -> r.direction == CallDirection.OUTGOING
                RecordingFilter.MANUAL -> r.direction == CallDirection.MANUAL
                RecordingFilter.STARRED -> r.starred
            }
            matchesFilter && (q.isEmpty() ||
                r.title.contains(q, ignoreCase = true) ||
                r.contactName?.contains(q, ignoreCase = true) == true ||
                r.number?.contains(q) == true)
        }
    }
}

class CleanupOldRecordingsUseCase(
    private val repo: RecordingRepository,
    private val now: () -> Long = System::currentTimeMillis,
) {
    suspend operator fun invoke(keepDays: Int?): Int {
        if (keepDays == null || keepDays <= 0) return 0
        return repo.deleteOlderThan(now() - keepDays * DAY_MS)
    }
    private companion object { const val DAY_MS = 86_400_000L }
}

/** Pure reducer for telephony callbacks so direction inference is testable. */
object CallPhaseReducer {
    fun reduce(prev: CallSnapshot, raw: RawCallState): CallSnapshot = when (raw) {
        RawCallState.RINGING -> CallSnapshot(CallPhase.RINGING, CallDirection.INCOMING)
        RawCallState.OFFHOOK -> CallSnapshot(
            CallPhase.ACTIVE,
            if (prev.phase == CallPhase.RINGING) CallDirection.INCOMING else prev.direction ?: CallDirection.OUTGOING,
        )
        RawCallState.IDLE -> CallSnapshot()
    }
}

/**
 * Detects "Android is feeding us digital silence", which is what non-privileged apps
 * typically get from the mic while a telephony call owns the audio path.
 */
class SilenceDetector(private val windowSamples: Int = 32, private val silentAtOrBelow: Int = 1) {
    private var consecutive = 0
    fun onAmplitude(amplitude: Int): Boolean {
        consecutive = if (amplitude <= silentAtOrBelow) consecutive + 1 else 0
        return consecutive >= windowSamples
    }
    fun reset() { consecutive = 0 }
}

fun formatDuration(millis: Long): String {
    val totalSec = (millis / 1000).coerceAtLeast(0)
    val h = totalSec / 3600; val m = (totalSec % 3600) / 60; val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** Reduce a long amplitude series to at most [bars] bars scaled 0..100 (peak per bucket). */
fun downsampleWaveform(samples: List<Int>, bars: Int = 64): List<Int> {
    if (samples.isEmpty()) return emptyList()
    if (samples.size <= bars) return samples.map { (it * 100 / 32767).coerceIn(0, 100) }
    val size = samples.size.toDouble() / bars
    return List(bars) { i ->
        val from = (i * size).toInt(); val to = ((i + 1) * size).toInt().coerceAtMost(samples.size).coerceAtLeast(from + 1)
        (samples.subList(from, to).max() * 100 / 32767).coerceIn(0, 100)
    }
}
