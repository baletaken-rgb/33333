package com.example.callvault.ui.screens

import android.content.Intent
import android.text.format.DateUtils
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.callvault.R
import com.example.callvault.domain.model.*
import com.example.callvault.domain.usecase.formatDuration
import com.example.callvault.platform.PlayerState
import com.example.callvault.ui.RecordingsViewModel
import com.example.callvault.ui.appViewModel
import com.example.callvault.ui.components.*
import com.example.callvault.ui.theme.*
import java.io.File

@Composable
fun RecordingsScreen(onGoLive: () -> Unit) {
    val vm = appViewModel { RecordingsViewModel(it.recordingRepository, it.player) }
    val state by vm.state.collectAsStateWithLifecycle()
    val player by vm.playerState.collectAsStateWithLifecycle()
    var renaming by remember { mutableStateOf<Recording?>(null) }
    var deleting by remember { mutableStateOf<Recording?>(null) }

    Column(Modifier.fillMaxSize()) {
        Text(stringResource(R.string.nav_recordings), style = MaterialTheme.typography.headlineMedium,
            modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 8.dp))
        OutlinedTextField(
            value = state.query, onValueChange = vm::onQuery, singleLine = true, shape = PillShape,
            placeholder = { Text(stringResource(R.string.search_hint)) },
            leadingIcon = { Icon(Icons.Default.Search, null) },
            trailingIcon = { if (state.query.isNotEmpty()) IconButton({ vm.onQuery("") }) { Icon(Icons.Default.Close, stringResource(R.string.clear)) } },
            keyboardOptions = KeyboardOptions(imeAction = androidx.compose.ui.text.input.ImeAction.Search),
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
        )
        LazyRow(contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(RecordingFilter.entries) { f ->
                FilterChip(
                    selected = state.filter == f, onClick = { vm.onFilter(f) }, shape = PillShape,
                    label = { Text(stringResource(f.labelRes())) },
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Box(Modifier.weight(1f)) {
            if (state.items.isEmpty()) {
                EmptyState(filtered = state.totalCount > 0, onGoLive = onGoLive)
            } else {
                LazyColumn(contentPadding = PaddingValues(start = 20.dp, end = 20.dp, bottom = 12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    items(state.items, key = { it.id }) { r ->
                        RecordingCard(
                            r, playing = player.recordingId == r.id && player.isPlaying,
                            onClick = { vm.open(r) }, onPlay = { vm.togglePlay(r) },
                            modifier = Modifier.animateItem(),
                        )
                    }
                }
            }
        }
        AnimatedVisibility(player.recordingId != null && state.selected == null) {
            MiniPlayer(player, onToggle = vm::toggleCurrent, onClose = vm::closePlayer)
        }
    }

    state.selected?.let { r ->
        PlayerSheet(
            recording = r, player = player, onDismiss = vm::dismiss,
            onToggle = { vm.togglePlay(r) }, onSeek = vm::seek, onSkip = vm::skip, onSpeed = vm::setSpeed,
            onStar = { vm.toggleStar(r) }, onRename = { renaming = r }, onDelete = { deleting = r },
        )
    }
    renaming?.let { r ->
        var text by remember(r.id) { mutableStateOf(r.title) }
        AlertDialog(
            onDismissRequest = { renaming = null }, title = { Text(stringResource(R.string.rename)) },
            text = { OutlinedTextField(text, { text = it }, singleLine = true) },
            confirmButton = { TextButton({ vm.rename(r.id, text); renaming = null }) { Text(stringResource(R.string.save)) } },
            dismissButton = { TextButton({ renaming = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
    deleting?.let { r ->
        AlertDialog(
            onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.delete_title)) },
            text = { Text(stringResource(R.string.delete_body, r.title)) },
            confirmButton = { TextButton({ vm.delete(r); deleting = null }) { Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error) } },
            dismissButton = { TextButton({ deleting = null }) { Text(stringResource(R.string.cancel)) } },
        )
    }
}

private fun RecordingFilter.labelRes() = when (this) {
    RecordingFilter.ALL -> R.string.filter_all
    RecordingFilter.INCOMING -> R.string.filter_incoming
    RecordingFilter.OUTGOING -> R.string.filter_outgoing
    RecordingFilter.MANUAL -> R.string.filter_manual
    RecordingFilter.STARRED -> R.string.filter_starred
}

@Composable
private fun RecordingCard(r: Recording, playing: Boolean, onClick: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val whenText = remember(r.startedAtMillis) {
        DateUtils.formatDateTime(ctx, r.startedAtMillis, DateUtils.FORMAT_SHOW_DATE or DateUtils.FORMAT_SHOW_TIME or DateUtils.FORMAT_ABBREV_MONTH)
    }
    Card(
        onClick = onClick, modifier = modifier.fillMaxWidth(), shape = CardShape,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            DirectionIcon(r.direction)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(r.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    if (r.starred) Icon(Icons.Default.Star, stringResource(R.string.filter_starred), Modifier.padding(start = 6.dp).size(16.dp), tint = LocalSemanticColors.current.warning)
                }
                if (r.contactName != null && r.number != null)
                    Text(r.number, style = NumericStyles.body, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Text(whenText, style = NumericStyles.body, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(formatDuration(r.durationMillis), style = NumericStyles.timerMedium)
                    SourceBadge(r.source)
                }
            }
            FilledTonalIconButton(onClick = onPlay, modifier = Modifier.size(48.dp)) {
                Icon(if (playing) Icons.Default.Pause else Icons.Default.PlayArrow,
                    stringResource(if (playing) R.string.pause else R.string.play))
            }
        }
    }
}

@Composable
private fun EmptyState(filtered: Boolean, onGoLive: () -> Unit) {
    Column(Modifier.fillMaxSize().padding(32.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Surface(shape = androidx.compose.foundation.shape.CircleShape, color = MaterialTheme.colorScheme.primaryContainer, modifier = Modifier.size(96.dp)) {
            Box(contentAlignment = Alignment.Center) {
                Icon(if (filtered) Icons.Default.SearchOff else Icons.Default.GraphicEq, null, Modifier.size(44.dp), tint = MaterialTheme.colorScheme.onPrimaryContainer)
            }
        }
        Spacer(Modifier.height(20.dp))
        Text(stringResource(if (filtered) R.string.empty_filtered_title else R.string.empty_title), style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(if (filtered) R.string.empty_filtered_body else R.string.empty_body),
            style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        if (!filtered) {
            Spacer(Modifier.height(24.dp))
            Button(onGoLive, shape = PillShape) { Icon(Icons.Default.Mic, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.empty_cta)) }
        }
    }
}

@Composable
private fun MiniPlayer(p: PlayerState, onToggle: () -> Unit, onClose: () -> Unit) {
    Surface(
        Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 6.dp), shape = CardShape,
        color = MaterialTheme.colorScheme.secondaryContainer, tonalElevation = 3.dp,
    ) {
        Column {
            Row(Modifier.padding(start = 16.dp, end = 4.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(p.title, Modifier.weight(1f), style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text("${formatDuration(p.positionMs)} / ${formatDuration(p.durationMs)}", style = NumericStyles.label)
                IconButton(onToggle) { Icon(if (p.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow, stringResource(if (p.isPlaying) R.string.pause else R.string.play)) }
                IconButton(onClose) { Icon(Icons.Default.Close, stringResource(R.string.close)) }
            }
            LinearProgressIndicator(progress = { if (p.durationMs > 0) p.positionMs.toFloat() / p.durationMs else 0f }, Modifier.fillMaxWidth())
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun PlayerSheet(
    recording: Recording, player: PlayerState, onDismiss: () -> Unit, onToggle: () -> Unit,
    onSeek: (Long) -> Unit, onSkip: (Long) -> Unit, onSpeed: (Float) -> Unit,
    onStar: () -> Unit, onRename: () -> Unit, onDelete: () -> Unit,
) {
    val ctx = LocalContext.current
    val mine = player.recordingId == recording.id
    val duration = if (mine) player.durationMs else recording.durationMillis
    val position = if (mine) player.positionMs else 0L
    val progress = if (duration > 0) position.toFloat() / duration else 0f

    ModalBottomSheet(onDismissRequest = onDismiss, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp).padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(recording.title, style = MaterialTheme.typography.titleLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                SourceBadge(recording.source)
                Text(android.text.format.Formatter.formatShortFileSize(ctx, recording.sizeBytes), style = NumericStyles.label, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Waveform(recording.waveform, progress, onSeek = { onSeek((it * duration).toLong()) })
            Ltr {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(formatDuration(position), style = NumericStyles.timerMedium)
                    Text(formatDuration(duration), style = NumericStyles.timerMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Center, verticalAlignment = Alignment.CenterVertically) {
                    IconButton({ onSkip(-10_000) }, Modifier.size(56.dp)) { Icon(Icons.Default.Replay10, stringResource(R.string.back_10)) }
                    Spacer(Modifier.width(16.dp))
                    FilledIconButton(onToggle, Modifier.size(72.dp)) {
                        Icon(if (mine && player.isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                            stringResource(if (mine && player.isPlaying) R.string.pause else R.string.play), Modifier.size(36.dp))
                    }
                    Spacer(Modifier.width(16.dp))
                    IconButton({ onSkip(10_000) }, Modifier.size(56.dp)) { Icon(Icons.Default.Forward10, stringResource(R.string.forward_10)) }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { s ->
                    FilterChip(player.speed == s, { onSpeed(s) }, { Text("${s}×", style = NumericStyles.label) }, shape = PillShape)
                }
            }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly) {
                SheetAction(if (recording.starred) Icons.Default.Star else Icons.Outlined.StarBorder, R.string.star, onStar)
                SheetAction(Icons.Default.Share, R.string.share) { share(ctx, recording) }
                SheetAction(Icons.Default.Edit, R.string.rename, onRename)
                SheetAction(Icons.Default.Delete, R.string.delete, onDelete, tint = MaterialTheme.colorScheme.error)
            }
        }
    }
}

@Composable
private fun SheetAction(icon: androidx.compose.ui.graphics.vector.ImageVector, label: Int, onClick: () -> Unit, tint: androidx.compose.ui.graphics.Color = androidx.compose.ui.graphics.Color.Unspecified) {
    Column(Modifier.clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Icon(icon, null, tint = if (tint == androidx.compose.ui.graphics.Color.Unspecified) LocalContentColor.current else tint)
        Text(stringResource(label), style = MaterialTheme.typography.labelMedium, color = if (tint == androidx.compose.ui.graphics.Color.Unspecified) LocalContentColor.current else tint)
    }
}

private fun share(ctx: android.content.Context, r: Recording) {
    val file = File(r.filePath)
    if (!file.exists()) return
    val uri = FileProvider.getUriForFile(ctx, "${ctx.packageName}.files", file)
    val mime = if (file.extension.equals("wav", true)) AudioContainer.WAV.mime else AudioContainer.M4A_AAC.mime
    val send = Intent(Intent.ACTION_SEND).setType(mime).putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    ctx.startActivity(Intent.createChooser(send, null))
}
