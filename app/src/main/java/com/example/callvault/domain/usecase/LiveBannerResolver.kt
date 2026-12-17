package com.example.callvault.domain.usecase

import com.example.callvault.domain.model.*

enum class Severity { NEUTRAL, GOOD, WARN, BAD }

enum class LiveBanner(val severity: Severity) {
    CHECKING(Severity.NEUTRAL),
    READY(Severity.GOOD),
    READY_FALLBACK(Severity.WARN),
    ACTIVE(Severity.GOOD),
    ACTIVE_FALLBACK(Severity.WARN),
    SILENCED_BY_OS(Severity.WARN),
    NEEDS_PERMISSION(Severity.WARN),
    RESTRICTED_PREFERRED(Severity.BAD),
    NO_SOURCE(Severity.BAD),
    START_FAILED(Severity.BAD),
}

object LiveBannerResolver {
    fun resolve(report: CapabilityReport?, settings: AppSettings, session: LiveSession): LiveBanner {
        session.error?.let { return fromError(it) }
        if (session.phase != SessionPhase.IDLE) return when {
            session.likelySilencedByOs -> LiveBanner.SILENCED_BY_OS
            session.usedFallback -> LiveBanner.ACTIVE_FALLBACK
            else -> LiveBanner.ACTIVE
        }
        if (report == null) return LiveBanner.CHECKING
        return when (val r = ResolveCaptureSourceUseCase()(report, settings.preferredSource, settings.fallbackEnabled)) {
            is SourceResolution.Direct -> LiveBanner.READY
            is SourceResolution.Fallback -> LiveBanner.READY_FALLBACK
            is SourceResolution.Unavailable -> fromError(r.reason)
        }
    }

    private fun fromError(e: SessionError) = when (e) {
        SessionError.MISSING_PERMISSION -> LiveBanner.NEEDS_PERMISSION
        SessionError.PREFERRED_RESTRICTED -> LiveBanner.RESTRICTED_PREFERRED
        SessionError.NO_USABLE_SOURCE -> LiveBanner.NO_SOURCE
        SessionError.START_FAILED -> LiveBanner.START_FAILED
    }
}
