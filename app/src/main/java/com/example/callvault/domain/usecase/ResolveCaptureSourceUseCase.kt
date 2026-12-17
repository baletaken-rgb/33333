package com.example.callvault.domain.usecase

import com.example.callvault.domain.model.*

sealed interface SourceResolution {
    data class Direct(val source: CaptureSource) : SourceResolution
    data class Fallback(val source: CaptureSource, val requested: CaptureSource) : SourceResolution
    data class Unavailable(val reason: SessionError) : SourceResolution
}

class ResolveCaptureSourceUseCase {
    operator fun invoke(
        report: CapabilityReport,
        preferred: CaptureSource,
        fallbackEnabled: Boolean,
    ): SourceResolution {
        if (report.statusOf(preferred) == SourceStatus.AVAILABLE) return SourceResolution.Direct(preferred)
        if (AppPermission.RECORD_AUDIO in report.missingPermissions) {
            return SourceResolution.Unavailable(SessionError.MISSING_PERMISSION)
        }
        if (!fallbackEnabled) return SourceResolution.Unavailable(SessionError.PREFERRED_RESTRICTED)
        val fallback = CaptureSource.FALLBACK_ORDER.firstOrNull { report.statusOf(it) == SourceStatus.AVAILABLE }
        return if (fallback != null) SourceResolution.Fallback(fallback, preferred)
        else SourceResolution.Unavailable(SessionError.NO_USABLE_SOURCE)
    }
}
