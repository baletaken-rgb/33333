package com.example.callvault

import com.example.callvault.domain.model.*
import com.example.callvault.domain.repo.RecordingRepository
import com.example.callvault.domain.usecase.*
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Assert.*
import org.junit.Test

private val ALL_GRANTED = AppPermission.entries.toSet()

private fun facts(
    granted: Set<AppPermission> = ALL_GRANTED,
    outcomes: Map<CaptureSource, InitOutcome> = emptyMap(),
    region: String? = "IL",
) = ProbeFacts(37, granted, outcomes, region, 1_000L)

private val NORMAL_PHONE = mapOf(
    CaptureSource.VOICE_CALL to InitOutcome.SECURITY_DENIED,
    CaptureSource.VOICE_DOWNLINK to InitOutcome.FAILED,
    CaptureSource.VOICE_UPLINK to InitOutcome.FAILED,
    CaptureSource.MIC to InitOutcome.INITIALIZED,
    CaptureSource.VOICE_RECOGNITION to InitOutcome.INITIALIZED,
    CaptureSource.VOICE_COMMUNICATION to InitOutcome.INITIALIZED,
    CaptureSource.UNPROCESSED to InitOutcome.INITIALIZED,
)

class CapabilityEvaluatorTest {
    @Test fun `without microphone permission every source needs permission`() {
        val r = CapabilityEvaluator.evaluate(facts(granted = emptySet()))
        assertTrue(r.sources.all { it.status == SourceStatus.NEEDS_PERMISSION })
        assertNull(r.usableSource)
        assertTrue(AppPermission.RECORD_AUDIO in r.missingPermissions)
    }

    @Test fun `regular phone blocks call sources but allows microphone`() {
        val r = CapabilityEvaluator.evaluate(facts(outcomes = NORMAL_PHONE))
        assertEquals(SourceStatus.BLOCKED_BY_OS, r.statusOf(CaptureSource.VOICE_CALL))
        assertEquals(SourceStatus.BLOCKED_BY_OS, r.statusOf(CaptureSource.VOICE_DOWNLINK))
        assertEquals(SourceStatus.AVAILABLE, r.statusOf(CaptureSource.MIC))
        assertFalse(r.directCallCaptureAvailable)
        assertEquals(CaptureSource.MIC, r.usableSource)
    }

    @Test fun `direct call capture wins when the OS actually allows it`() {
        val r = CapabilityEvaluator.evaluate(facts(outcomes = NORMAL_PHONE + (CaptureSource.VOICE_CALL to InitOutcome.INITIALIZED)))
        assertTrue(r.directCallCaptureAvailable)
        assertEquals(CaptureSource.VOICE_CALL, r.usableSource)
    }

    @Test fun `failed non-privileged source is unsupported, not blocked`() {
        val r = CapabilityEvaluator.evaluate(facts(outcomes = NORMAL_PHONE + (CaptureSource.UNPROCESSED to InitOutcome.FAILED)))
        assertEquals(SourceStatus.UNSUPPORTED, r.statusOf(CaptureSource.UNPROCESSED))
    }

    @Test fun `missing optional permissions are reported`() {
        val r = CapabilityEvaluator.evaluate(facts(granted = setOf(AppPermission.RECORD_AUDIO), outcomes = NORMAL_PHONE))
        assertEquals(setOf(AppPermission.POST_NOTIFICATIONS, AppPermission.READ_PHONE_STATE, AppPermission.READ_CALL_LOG), r.missingPermissions.toSet())
    }
}

class RegionPolicyTest {
    @Test fun `known stricter region is flagged, case-insensitively`() {
        assertEquals(RegionTier.STRICTER_RULES_COMMON, RegionPolicies.resolve("de").tier)
    }
    @Test fun `unknown or malformed codes fall back to the standard notice`() {
        assertEquals(RegionTier.STANDARD_NOTICE, RegionPolicies.resolve(null).tier)
        assertEquals(RegionTier.STANDARD_NOTICE, RegionPolicies.resolve("").tier)
        assertEquals(RegionTier.STANDARD_NOTICE, RegionPolicies.resolve("ISR").tier)
        assertNull(RegionPolicies.resolve("ISR").isoCode)
    }
}

class ResolveCaptureSourceUseCaseTest {
    private val resolve = ResolveCaptureSourceUseCase()
    private val report = CapabilityEvaluator.evaluate(facts(outcomes = NORMAL_PHONE))

    @Test fun `preferred source used when available`() {
        assertEquals(SourceResolution.Direct(CaptureSource.MIC), resolve(report, CaptureSource.MIC, true))
    }
    @Test fun `restricted preferred source falls back to microphone`() {
        assertEquals(SourceResolution.Fallback(CaptureSource.MIC, CaptureSource.VOICE_CALL), resolve(report, CaptureSource.VOICE_CALL, true))
    }
    @Test fun `fallback disabled reports the restriction instead`() {
        assertEquals(SourceResolution.Unavailable(SessionError.PREFERRED_RESTRICTED), resolve(report, CaptureSource.VOICE_CALL, false))
    }
    @Test fun `no microphone permission is surfaced as missing permission`() {
        val r = CapabilityEvaluator.evaluate(facts(granted = emptySet()))
        assertEquals(SourceResolution.Unavailable(SessionError.MISSING_PERMISSION), resolve(r, CaptureSource.MIC, true))
    }
    @Test fun `every microphone source failing yields no usable source`() {
        val dead = CaptureSource.entries.associateWith { InitOutcome.FAILED }
        val r = CapabilityEvaluator.evaluate(facts(outcomes = dead))
        assertEquals(SourceResolution.Unavailable(SessionError.NO_USABLE_SOURCE), resolve(r, CaptureSource.MIC, true))
    }
    @Test fun `fallback order prefers MIC then voice recognition`() {
        val outcomes = NORMAL_PHONE + (CaptureSource.MIC to InitOutcome.FAILED)
        val r = CapabilityEvaluator.evaluate(facts(outcomes = outcomes))
        assertEquals(SourceResolution.Fallback(CaptureSource.VOICE_RECOGNITION, CaptureSource.VOICE_CALL), resolve(r, CaptureSource.VOICE_CALL, true))
    }
}

class LiveBannerResolverTest {
    private val report = CapabilityEvaluator.evaluate(facts(outcomes = NORMAL_PHONE))
    @Test fun `idle with microphone preferred is ready`() =
        assertEquals(LiveBanner.READY, LiveBannerResolver.resolve(report, AppSettings(), LiveSession()))
    @Test fun `idle with restricted preferred source and fallback is ready via fallback`() =
        assertEquals(LiveBanner.READY_FALLBACK, LiveBannerResolver.resolve(report, AppSettings(preferredSource = CaptureSource.VOICE_CALL), LiveSession()))
    @Test fun `idle with restricted preferred source and no fallback is restricted`() =
        assertEquals(LiveBanner.RESTRICTED_PREFERRED,
            LiveBannerResolver.resolve(report, AppSettings(preferredSource = CaptureSource.VOICE_CALL, fallbackEnabled = false), LiveSession()))
    @Test fun `no report yet means checking`() =
        assertEquals(LiveBanner.CHECKING, LiveBannerResolver.resolve(null, AppSettings(), LiveSession()))
    @Test fun `silence while recording wins over fallback`() {
        val s = LiveSession(SessionPhase.RECORDING, source = CaptureSource.MIC, requestedSource = CaptureSource.VOICE_CALL, likelySilencedByOs = true)
        assertEquals(LiveBanner.SILENCED_BY_OS, LiveBannerResolver.resolve(report, AppSettings(), s))
    }
    @Test fun `recording through a fallback is flagged`() {
        val s = LiveSession(SessionPhase.RECORDING, source = CaptureSource.MIC, requestedSource = CaptureSource.VOICE_CALL)
        assertEquals(LiveBanner.ACTIVE_FALLBACK, LiveBannerResolver.resolve(report, AppSettings(), s))
    }
    @Test fun `session error is mapped`() =
        assertEquals(LiveBanner.START_FAILED, LiveBannerResolver.resolve(report, AppSettings(), LiveSession(error = SessionError.START_FAILED)))
}

class FilterRecordingsUseCaseTest {
    private fun rec(id: Long, title: String, dir: CallDirection, starred: Boolean = false, name: String? = null, number: String? = null) =
        Recording(id, title, number, name, dir, id * 1000, 5_000, CaptureSource.MIC, "/x/$id", 10, starred)
    private val all = listOf(
        rec(1, "Dentist", CallDirection.INCOMING, name = "Dr. Levi", number = "0501234567"),
        rec(2, "Landlord", CallDirection.OUTGOING, starred = true),
        rec(3, "Voice memo", CallDirection.MANUAL),
    )
    private val uc = FilterRecordingsUseCase()

    @Test fun `all filter with blank query returns everything`() = assertEquals(3, uc(all, "  ", RecordingFilter.ALL).size)
    @Test fun `direction filters`() {
        assertEquals(listOf(1L), uc(all, "", RecordingFilter.INCOMING).map { it.id })
        assertEquals(listOf(2L), uc(all, "", RecordingFilter.OUTGOING).map { it.id })
        assertEquals(listOf(3L), uc(all, "", RecordingFilter.MANUAL).map { it.id })
    }
    @Test fun `starred filter`() = assertEquals(listOf(2L), uc(all, "", RecordingFilter.STARRED).map { it.id })
    @Test fun `query matches title, contact name and number`() {
        assertEquals(listOf(3L), uc(all, "memo", RecordingFilter.ALL).map { it.id })
        assertEquals(listOf(1L), uc(all, "levi", RecordingFilter.ALL).map { it.id })
        assertEquals(listOf(1L), uc(all, "0501", RecordingFilter.ALL).map { it.id })
    }
    @Test fun `query and filter combine`() = assertTrue(uc(all, "dentist", RecordingFilter.STARRED).isEmpty())
}

class FakeRecordingRepository(initial: List<Recording>) : RecordingRepository {
    private val items = MutableStateFlow(initial)
    var lastCutoff: Long? = null
    override fun observeAll(): Flow<List<Recording>> = items
    override suspend fun get(id: Long) = items.value.firstOrNull { it.id == id }
    override suspend fun insert(recording: Recording): Long { items.value += recording; return recording.id }
    override suspend fun rename(id: Long, title: String) { items.value = items.value.map { if (it.id == id) it.copy(title = title) else it } }
    override suspend fun setStarred(id: Long, starred: Boolean) { items.value = items.value.map { if (it.id == id) it.copy(starred = starred) else it } }
    override suspend fun delete(id: Long) { items.value = items.value.filterNot { it.id == id } }
    override suspend fun deleteOlderThan(cutoffMillis: Long): Int {
        lastCutoff = cutoffMillis
        val gone = items.value.filter { it.startedAtMillis < cutoffMillis && !it.starred }
        items.value -= gone.toSet(); return gone.size
    }
}

class CleanupOldRecordingsUseCaseTest {
    private val day = 86_400_000L
    private fun rec(id: Long, ageDays: Long, starred: Boolean = false) =
        Recording(id, "r$id", null, null, CallDirection.MANUAL, 100 * day - ageDays * day, 1, CaptureSource.MIC, "/x", 1, starred)

    @Test fun `null or zero retention deletes nothing`() = runTest {
        val repo = FakeRecordingRepository(listOf(rec(1, 400)))
        val uc = CleanupOldRecordingsUseCase(repo) { 100 * day }
        assertEquals(0, uc(null)); assertEquals(0, uc(0))
        assertNull(repo.lastCutoff)
    }
    @Test fun `deletes only old unstarred recordings`() = runTest {
        val repo = FakeRecordingRepository(listOf(rec(1, 40), rec(2, 40, starred = true), rec(3, 5)))
        val removed = CleanupOldRecordingsUseCase(repo) { 100 * day }(30)
        assertEquals(1, removed)
        assertNull(repo.get(1))
        assertNotNull(repo.get(2))   // starred is kept
        assertNotNull(repo.get(3))   // recent is kept
    }
}

class CallPhaseReducerTest {
    @Test fun `ringing then offhook is an incoming call`() {
        val ringing = CallPhaseReducer.reduce(CallSnapshot(), RawCallState.RINGING)
        assertEquals(CallPhase.RINGING, ringing.phase)
        val active = CallPhaseReducer.reduce(ringing, RawCallState.OFFHOOK)
        assertEquals(CallSnapshot(CallPhase.ACTIVE, CallDirection.INCOMING), active)
    }
    @Test fun `offhook without ringing is outgoing`() =
        assertEquals(CallSnapshot(CallPhase.ACTIVE, CallDirection.OUTGOING), CallPhaseReducer.reduce(CallSnapshot(), RawCallState.OFFHOOK))
    @Test fun `repeated offhook keeps the original direction`() {
        val first = CallPhaseReducer.reduce(CallPhaseReducer.reduce(CallSnapshot(), RawCallState.RINGING), RawCallState.OFFHOOK)
        assertEquals(CallDirection.INCOMING, CallPhaseReducer.reduce(first, RawCallState.OFFHOOK).direction)
    }
    @Test fun `idle clears everything`() =
        assertEquals(CallSnapshot(), CallPhaseReducer.reduce(CallSnapshot(CallPhase.ACTIVE, CallDirection.OUTGOING), RawCallState.IDLE))
}

class SilenceDetectorTest {
    @Test fun `flags only after a full window of silence`() {
        val d = SilenceDetector(windowSamples = 4)
        assertFalse(d.onAmplitude(0)); assertFalse(d.onAmplitude(0)); assertFalse(d.onAmplitude(1))
        assertTrue(d.onAmplitude(0))
    }
    @Test fun `any real audio resets the window`() {
        val d = SilenceDetector(windowSamples = 3)
        d.onAmplitude(0); d.onAmplitude(0)
        assertFalse(d.onAmplitude(900))
        assertFalse(d.onAmplitude(0))
    }
}

class FormattingTest {
    @Test fun `duration formats`() {
        assertEquals("00:00", formatDuration(0))
        assertEquals("01:05", formatDuration(65_000))
        assertEquals("1:01:01", formatDuration(3_661_000))
        assertEquals("00:00", formatDuration(-5))
    }
    @Test fun `waveform downsampling is bounded and scaled`() {
        val out = downsampleWaveform(List(1000) { 32767 }, bars = 64)
        assertEquals(64, out.size); assertTrue(out.all { it == 100 })
        assertTrue(downsampleWaveform(emptyList()).isEmpty())
        assertEquals(listOf(0, 49), downsampleWaveform(listOf(0, 16383), bars = 64))
    }
}
