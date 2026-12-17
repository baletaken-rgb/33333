package com.example.callvault.domain.usecase

import com.example.callvault.domain.model.*

/** Pure logic: turns raw probe facts into a user-facing capability report. */
object CapabilityEvaluator {

    fun evaluate(facts: ProbeFacts): CapabilityReport {
        val hasMic = AppPermission.RECORD_AUDIO in facts.granted

        val probes = CaptureSource.entries.map { source ->
            val status = when {
                !hasMic -> SourceStatus.NEEDS_PERMISSION
                else -> when (facts.initOutcomes[source] ?: InitOutcome.NOT_TRIED) {
                    InitOutcome.INITIALIZED -> SourceStatus.AVAILABLE
                    InitOutcome.SECURITY_DENIED -> SourceStatus.BLOCKED_BY_OS
                    InitOutcome.FAILED, InitOutcome.NOT_TRIED ->
                        if (source.privileged) SourceStatus.BLOCKED_BY_OS else SourceStatus.UNSUPPORTED
                }
            }
            SourceProbe(source, status)
        }

        val available = probes.filter { it.status == SourceStatus.AVAILABLE }.map { it.source }.toSet()
        val usable = (CaptureSource.DIRECT_CALL_SOURCES + CaptureSource.FALLBACK_ORDER)
            .firstOrNull { it in available }

        val missing = AppPermission.entries.filter { it !in facts.granted }

        return CapabilityReport(
            sdkInt = facts.sdkInt,
            sources = probes,
            usableSource = usable,
            directCallCaptureAvailable = CaptureSource.DIRECT_CALL_SOURCES.any { it in available },
            missingPermissions = missing,
            region = RegionPolicies.resolve(facts.regionIso),
            generatedAtMillis = facts.nowMillis,
        )
    }
}

/**
 * Informational only, NOT legal advice. Laws about recording calls differ by country, state and
 * even by who is on the call. Have this table reviewed before shipping and keep it data-driven.
 */
object RegionPolicies {
    private val stricterCommon = setOf("DE", "AT", "CH", "FR")

    fun resolve(iso: String?): RegionPolicy {
        val code = iso?.trim()?.uppercase()?.takeIf { it.length == 2 }
        val tier = if (code in stricterCommon) RegionTier.STRICTER_RULES_COMMON else RegionTier.STANDARD_NOTICE
        return RegionPolicy(code, tier)
    }
}
