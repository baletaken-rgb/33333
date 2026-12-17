package com.example.callvault.domain.model

/** Audio sources the app knows about. [privileged] = needs CAPTURE_AUDIO_OUTPUT (system-only). */
enum class CaptureSource(val privileged: Boolean) {
    VOICE_CALL(true),          // both sides of the call, telephony path
    VOICE_DOWNLINK(true),      // remote party only
    VOICE_UPLINK(true),        // local voice only, telephony path
    MIC(false),
    VOICE_RECOGNITION(false),
    VOICE_COMMUNICATION(false),
    UNPROCESSED(false);

    companion object {
        /** Order in which we try to pick a source when the user's preferred one is unusable. */
        val FALLBACK_ORDER = listOf(MIC, VOICE_RECOGNITION, VOICE_COMMUNICATION, UNPROCESSED)
        val DIRECT_CALL_SOURCES = listOf(VOICE_CALL, VOICE_DOWNLINK, VOICE_UPLINK)
    }
}

enum class SourceStatus { AVAILABLE, NEEDS_PERMISSION, BLOCKED_BY_OS, UNSUPPORTED }

enum class InitOutcome { NOT_TRIED, INITIALIZED, FAILED, SECURITY_DENIED }

enum class AppPermission { RECORD_AUDIO, POST_NOTIFICATIONS, READ_PHONE_STATE, READ_CALL_LOG }

data class SourceProbe(val source: CaptureSource, val status: SourceStatus)

enum class RegionTier { STANDARD_NOTICE, STRICTER_RULES_COMMON }

data class RegionPolicy(val isoCode: String?, val tier: RegionTier)

/** Raw, platform-neutral facts gathered by the Android-side probe. */
data class ProbeFacts(
    val sdkInt: Int,
    val granted: Set<AppPermission>,
    val initOutcomes: Map<CaptureSource, InitOutcome>,
    val regionIso: String?,
    val nowMillis: Long,
)

data class CapabilityReport(
    val sdkInt: Int,
    val sources: List<SourceProbe>,
    val usableSource: CaptureSource?,          // best source that is AVAILABLE right now
    val directCallCaptureAvailable: Boolean,   // VOICE_CALL / DOWNLINK / UPLINK usable (rare for non-system apps)
    val missingPermissions: List<AppPermission>,
    val region: RegionPolicy,
    val generatedAtMillis: Long,
) {
    fun statusOf(source: CaptureSource) = sources.firstOrNull { it.source == source }?.status
}

enum class CallDirection { INCOMING, OUTGOING, MANUAL }

enum class AudioContainer(val extension: String, val mime: String) {
    M4A_AAC("m4a", "audio/mp4"),
    WAV("wav", "audio/wav"),
}

data class Recording(
    val id: Long = 0,
    val title: String,
    val number: String?,
    val contactName: String?,
    val direction: CallDirection,
    val startedAtMillis: Long,
    val durationMillis: Long,
    val source: CaptureSource,
    val filePath: String,
    val sizeBytes: Long,
    val starred: Boolean = false,
    val waveform: List<Int> = emptyList(),   // 0..100 per bar
)

enum class ThemeMode { TECH_DARK, LIGHT, SYSTEM }

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.TECH_DARK,
    val dynamicColor: Boolean = false,
    val preferredSource: CaptureSource = CaptureSource.MIC,
    val fallbackEnabled: Boolean = true,
    val container: AudioContainer = AudioContainer.M4A_AAC,
    val sampleRate: Int = 44_100,
    val autoCleanupDays: Int? = null,     // null = keep forever; starred are always kept
    val consentAcknowledged: Boolean = false,
)

enum class RecordingFilter { ALL, INCOMING, OUTGOING, MANUAL, STARRED }

enum class CallPhase { IDLE, RINGING, ACTIVE }
enum class RawCallState { IDLE, RINGING, OFFHOOK }
data class CallSnapshot(val phase: CallPhase = CallPhase.IDLE, val direction: CallDirection? = null)

enum class SessionPhase { IDLE, RECORDING, PAUSED }

data class LiveSession(
    val phase: SessionPhase = SessionPhase.IDLE,
    val elapsedMillis: Long = 0,
    val source: CaptureSource? = null,
    val requestedSource: CaptureSource? = null,
    val levels: List<Float> = emptyList(),        // 0..1, most recent last
    val likelySilencedByOs: Boolean = false,
    val error: SessionError? = null,
) {
    val usedFallback get() = source != null && requestedSource != null && source != requestedSource
}

enum class SessionError { NO_USABLE_SOURCE, PREFERRED_RESTRICTED, START_FAILED, MISSING_PERMISSION }
