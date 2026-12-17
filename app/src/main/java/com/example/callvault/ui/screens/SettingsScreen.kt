package com.example.callvault.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.callvault.R
import com.example.callvault.domain.model.*
import com.example.callvault.platform.isGranted
import com.example.callvault.platform.manifestName
import com.example.callvault.ui.SettingsViewModel
import com.example.callvault.ui.appViewModel
import com.example.callvault.ui.components.labelRes
import com.example.callvault.ui.theme.*

@Composable
fun SettingsScreen() {
    val ctx = LocalContext.current
    val vm = appViewModel { SettingsViewModel(it.settingsRepository, it.capabilityProbe) }
    val ui by vm.state.collectAsStateWithLifecycle()
    val st = ui.settings
    var permTick by remember { mutableIntStateOf(0) }

    // Re-check permissions and re-probe when returning from system settings or a permission dialog.
    LifecycleResumeEffect(Unit) { permTick++; vm.runProbe(); onPauseOrDispose { } }
    val permLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permTick++; vm.runProbe() }

    LazyColumn(contentPadding = PaddingValues(20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item { Text(stringResource(R.string.nav_settings), style = MaterialTheme.typography.headlineMedium) }

        item { CompatibilityCard(ui.report, ui.probing, vm::runProbe) }

        item {
            Group(R.string.group_theme) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val modes = listOf(ThemeMode.TECH_DARK to R.string.theme_dark, ThemeMode.LIGHT to R.string.theme_light, ThemeMode.SYSTEM to R.string.theme_system)
                    modes.forEachIndexed { i, (m, label) ->
                        SegmentedButton(st.themeMode == m, { vm.update { it.copy(themeMode = m) } },
                            SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(stringResource(label)) }
                    }
                }
                SwitchRow(R.string.dynamic_color, R.string.dynamic_color_desc, st.dynamicColor, enabled = Build.VERSION.SDK_INT >= 31) { c -> vm.update { it.copy(dynamicColor = c) } }
            }
        }

        item {
            Group(R.string.group_mode) {
                Text(stringResource(R.string.mode_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ChipFlow(
                    options = listOf(CaptureSource.MIC, CaptureSource.VOICE_RECOGNITION, CaptureSource.VOICE_COMMUNICATION, CaptureSource.UNPROCESSED, CaptureSource.VOICE_CALL),
                    selected = st.preferredSource, label = { stringResource(it.labelRes()) },
                ) { s -> vm.update { it.copy(preferredSource = s) } }
                SwitchRow(R.string.fallback, R.string.fallback_desc, st.fallbackEnabled) { c -> vm.update { it.copy(fallbackEnabled = c) } }
            }
        }

        item {
            Group(R.string.group_format) {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    val fmts = listOf(AudioContainer.M4A_AAC to "M4A · AAC", AudioContainer.WAV to "WAV")
                    fmts.forEachIndexed { i, (f, label) ->
                        SegmentedButton(st.container == f, { vm.update { it.copy(container = f) } }, SegmentedButtonDefaults.itemShape(i, fmts.size)) { Text(label) }
                    }
                }
                Text(stringResource(R.string.sample_rate), style = MaterialTheme.typography.labelLarge)
                ChipFlow(listOf(16_000, 44_100, 48_000), st.sampleRate, { "${it / 1000f} kHz" }) { r -> vm.update { it.copy(sampleRate = r) } }
            }
        }

        item {
            Group(R.string.group_storage) {
                Text(stringResource(R.string.storage_desc), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(stringResource(R.string.cleanup), style = MaterialTheme.typography.labelLarge)
                ChipFlow(listOf<Int?>(null, 30, 90, 180), st.autoCleanupDays, { d -> if (d == null) stringResource(R.string.cleanup_off) else stringResource(R.string.cleanup_days, d) }) { d -> vm.update { it.copy(autoCleanupDays = d) } }
                Text(stringResource(R.string.cleanup_note), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        item {
            Group(R.string.group_permissions) {
                val grantedMap = remember(permTick) { AppPermission.entries.associateWith { ctx.isGranted(it) } }
                AppPermission.entries.forEach { p ->
                    val granted = grantedMap[p] == true
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (granted) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked, null,
                            tint = if (granted) LocalSemanticColors.current.ready else MaterialTheme.colorScheme.onSurfaceVariant)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(stringResource(p.titleRes()), style = MaterialTheme.typography.titleSmall)
                            Text(stringResource(p.descRes()), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        if (!granted) TextButton({ permLauncher.launch(p.manifestName()) }) { Text(stringResource(R.string.grant)) }
                    }
                }
                TextButton({
                    ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
                }) { Text(stringResource(R.string.open_app_settings)) }
            }
        }
        item { Text(stringResource(R.string.legal_disclaimer), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
    }
}

private fun AppPermission.titleRes() = when (this) {
    AppPermission.RECORD_AUDIO -> R.string.perm_mic_t
    AppPermission.POST_NOTIFICATIONS -> R.string.perm_notif_t
    AppPermission.READ_PHONE_STATE -> R.string.perm_phone_t
    AppPermission.READ_CALL_LOG -> R.string.perm_log_t
}
private fun AppPermission.descRes() = when (this) {
    AppPermission.RECORD_AUDIO -> R.string.perm_mic_d
    AppPermission.POST_NOTIFICATIONS -> R.string.perm_notif_d
    AppPermission.READ_PHONE_STATE -> R.string.perm_phone_d
    AppPermission.READ_CALL_LOG -> R.string.perm_log_d
}

@Composable
private fun CompatibilityCard(report: CapabilityReport?, probing: Boolean, onRerun: () -> Unit) {
    val sem = LocalSemanticColors.current
    Card(shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.compat_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.compat_intro, Build.VERSION.RELEASE, Build.VERSION.SDK_INT), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (report == null) LinearProgressIndicator(Modifier.fillMaxWidth()) else {
                report.sources.forEach { p ->
                    val (color, label) = when (p.status) {
                        SourceStatus.AVAILABLE -> sem.ready to R.string.status_ready
                        SourceStatus.NEEDS_PERMISSION -> sem.warning to R.string.status_permission
                        SourceStatus.BLOCKED_BY_OS -> sem.warning to R.string.status_blocked
                        SourceStatus.UNSUPPORTED -> MaterialTheme.colorScheme.onSurfaceVariant to R.string.status_unsupported
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(stringResource(p.source.labelRes()), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium)
                        Text(stringResource(label), style = MaterialTheme.typography.labelLarge, color = color)
                    }
                }
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(stringResource(if (report.directCallCaptureAvailable) R.string.compat_direct_yes else R.string.compat_direct_no),
                    style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(if (report.region.tier == RegionTier.STRICTER_RULES_COMMON) R.string.compat_region_strict else R.string.compat_region_standard),
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            FilledTonalButton(onRerun, enabled = !probing, shape = PillShape) {
                Icon(Icons.Default.Refresh, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.rerun_probe))
            }
        }
    }
}

@Composable
private fun Group(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Card(shape = CardShape, colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
            content()
        }
    }
}

@Composable
private fun SwitchRow(title: Int, desc: Int, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(stringResource(title), style = MaterialTheme.typography.titleSmall)
            Text(stringResource(desc), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked, onChange, enabled = enabled)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> ChipFlow(options: List<T>, selected: T, label: @Composable (T) -> String, onSelect: (T) -> Unit) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { o -> FilterChip(selected == o, { onSelect(o) }, { Text(label(o)) }, shape = PillShape) }
    }
}
