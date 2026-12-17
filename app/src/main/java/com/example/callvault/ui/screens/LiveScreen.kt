package com.example.callvault.ui.screens

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.callvault.R
import com.example.callvault.domain.model.*
import com.example.callvault.domain.usecase.LiveBanner
import com.example.callvault.domain.usecase.ResolveCaptureSourceUseCase
import com.example.callvault.domain.usecase.Severity
import com.example.callvault.domain.usecase.SourceResolution
import com.example.callvault.domain.usecase.formatDuration
import com.example.callvault.platform.RecordingServiceController
import com.example.callvault.platform.isGranted
import com.example.callvault.ui.LiveViewModel
import com.example.callvault.ui.appViewModel
import com.example.callvault.ui.components.*
import com.example.callvault.ui.theme.*

@Composable
fun LiveScreen() {
    val ctx = LocalContext.current
    val vm = appViewModel { LiveViewModel(it.sessionHolder, it.callTracker, it.capabilityProbe, it.settingsRepository) }
    val ui by vm.state.collectAsStateWithLifecycle()
    val sem = LocalSemanticColors.current
    val s = ui.session
    val recording = s.phase != SessionPhase.IDLE
    var showConsent by remember { mutableStateOf(false) }
    val resolved = ui.report?.let { ResolveCaptureSourceUseCase()(it, ui.settings.preferredSource, ui.settings.fallbackEnabled) }
    val activeSource: CaptureSource? = s.source ?: when (resolved) {
        is SourceResolution.Direct -> resolved.source
        is SourceResolution.Fallback -> resolved.source
        else -> null
    }

    LifecycleResumeEffect(Unit) { vm.refresh(); onPauseOrDispose { } }

    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        vm.refresh()
        if (ctx.isGranted(AppPermission.RECORD_AUDIO)) RecordingServiceController.start(ctx)
    }
    fun startFlow() {
        val need = buildList {
            if (!ctx.isGranted(AppPermission.RECORD_AUDIO)) add(Manifest.permission.RECORD_AUDIO)
            if (!ctx.isGranted(AppPermission.POST_NOTIFICATIONS)) add(Manifest.permission.POST_NOTIFICATIONS)
        }
        if (need.isEmpty()) RecordingServiceController.start(ctx) else permissions.launch(need.toTypedArray())
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        Text(stringResource(R.string.nav_live), style = MaterialTheme.typography.headlineMedium, modifier = Modifier.padding(top = 8.dp))
        StatusBanner(ui.banner, ui.settings.preferredSource, activeSource)

        if (ui.call.phase != CallPhase.IDLE) {
            AssistChip(onClick = {}, shape = PillShape,
                leadingIcon = { Icon(Icons.Default.Call, null, Modifier.size(18.dp)) },
                label = { Text(stringResource(when {
                    ui.call.phase == CallPhase.RINGING -> R.string.call_ringing
                    ui.call.direction == CallDirection.INCOMING -> R.string.call_active_incoming
                    else -> R.string.call_active_outgoing
                })) })
        }

        Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(16.dp)) {
            PulseRing(active = s.phase == SessionPhase.RECORDING, color = sem.recording, modifier = Modifier.size(240.dp)) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(formatDuration(s.elapsedMillis), style = NumericStyles.timerLarge)
                    Text(stringResource(when (s.phase) {
                        SessionPhase.RECORDING -> R.string.state_recording
                        SessionPhase.PAUSED -> R.string.state_paused
                        SessionPhase.IDLE -> R.string.state_idle
                    }), style = MaterialTheme.typography.labelLarge,
                        color = if (s.phase == SessionPhase.RECORDING) sem.recording else MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            LiveWaveform(s.levels, if (recording) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant)
            val shown = activeSource
            if (shown != null) AssistChip(onClick = {}, shape = PillShape,
                leadingIcon = { Icon(Icons.Default.Mic, null, Modifier.size(18.dp)) },
                label = { Text(stringResource(R.string.source_pill, stringResource(shown.labelRes()))) })
        }

        if (!recording) {
            Button(
                onClick = { if (ui.settings.consentAcknowledged) startFlow() else showConsent = true },
                shape = PillShape, modifier = Modifier.fillMaxWidth().height(60.dp),
            ) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(10.dp)); Text(stringResource(R.string.action_start), style = MaterialTheme.typography.titleMedium) }
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.fillMaxWidth()) {
                FilledTonalButton(
                    onClick = { if (s.phase == SessionPhase.PAUSED) RecordingServiceController.resume(ctx) else RecordingServiceController.pause(ctx) },
                    shape = PillShape, modifier = Modifier.weight(1f).height(60.dp),
                ) {
                    Icon(if (s.phase == SessionPhase.PAUSED) Icons.Default.PlayArrow else Icons.Default.Pause, null); Spacer(Modifier.width(8.dp))
                    Text(stringResource(if (s.phase == SessionPhase.PAUSED) R.string.action_resume else R.string.action_pause))
                }
                Button(
                    onClick = { RecordingServiceController.stop(ctx) }, shape = PillShape,
                    colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error, contentColor = MaterialTheme.colorScheme.onError),
                    modifier = Modifier.weight(1f).height(60.dp),
                ) { Icon(Icons.Default.Stop, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.action_stop)) }
            }
        }

        if (ui.banner == LiveBanner.SILENCED_BY_OS) {
            InfoCard(Icons.Default.VolumeOff, R.string.silenced_title, R.string.silenced_body, sem.warning)
        }
        if (ui.report?.region?.tier == RegionTier.STRICTER_RULES_COMMON) {
            InfoCard(Icons.Default.Gavel, R.string.region_title, R.string.region_body, sem.warning)
        }
        Spacer(Modifier.height(8.dp))
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            icon = { Icon(Icons.Default.Gavel, null) },
            title = { Text(stringResource(R.string.consent_title)) },
            text = { Text(stringResource(R.string.consent_body)) },
            confirmButton = { TextButton({ showConsent = false; vm.acknowledgeConsent(); startFlow() }) { Text(stringResource(R.string.consent_accept)) } },
            dismissButton = { TextButton({ showConsent = false }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

@Composable
private fun StatusBanner(banner: LiveBanner, preferred: CaptureSource, active: CaptureSource?) {
    val sem = LocalSemanticColors.current
    val scheme = MaterialTheme.colorScheme
    val tint = when (banner.severity) {
        Severity.GOOD -> sem.ready; Severity.WARN -> sem.warning; Severity.BAD -> scheme.error; Severity.NEUTRAL -> scheme.onSurfaceVariant
    }
    val icon = when (banner.severity) {
        Severity.GOOD -> Icons.Default.CheckCircle; Severity.WARN -> Icons.Default.Info
        Severity.BAD -> Icons.Default.Block; Severity.NEUTRAL -> Icons.Default.Sync
    }
    val (title, body) = when (banner) {
        LiveBanner.CHECKING -> R.string.banner_checking_t to R.string.banner_checking_b
        LiveBanner.READY -> R.string.banner_ready_t to R.string.banner_ready_b
        LiveBanner.READY_FALLBACK -> R.string.banner_ready_fb_t to R.string.banner_ready_fb_b
        LiveBanner.ACTIVE -> R.string.banner_active_t to R.string.banner_active_b
        LiveBanner.ACTIVE_FALLBACK -> R.string.banner_active_fb_t to R.string.banner_active_fb_b
        LiveBanner.SILENCED_BY_OS -> R.string.banner_silenced_t to R.string.banner_silenced_b
        LiveBanner.NEEDS_PERMISSION -> R.string.banner_perm_t to R.string.banner_perm_b
        LiveBanner.RESTRICTED_PREFERRED -> R.string.banner_restricted_t to R.string.banner_restricted_b
        LiveBanner.NO_SOURCE -> R.string.banner_nosource_t to R.string.banner_nosource_b
        LiveBanner.START_FAILED -> R.string.banner_failed_t to R.string.banner_failed_b
    }
    Card(shape = CardShape, border = BorderStroke(1.dp, tint.copy(alpha = 0.6f)),
        colors = CardDefaults.cardColors(containerColor = scheme.surfaceContainerHigh)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = tint)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
                Text(stringResource(body, stringResource(preferred.labelRes()), stringResource((active ?: CaptureSource.MIC).labelRes())),
                    style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        }
    }
}

@Composable
private fun InfoCard(icon: androidx.compose.ui.graphics.vector.ImageVector, title: Int, body: Int, tint: Color) {
    Card(shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Row(Modifier.padding(16.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(icon, null, tint = tint)
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
                Text(stringResource(body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
