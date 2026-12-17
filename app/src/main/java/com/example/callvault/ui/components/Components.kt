package com.example.callvault.ui.components

import androidx.annotation.StringRes
import androidx.compose.animation.core.*
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.CallMade
import androidx.compose.material.icons.automirrored.filled.CallReceived
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.example.callvault.R
import com.example.callvault.domain.model.CallDirection
import com.example.callvault.domain.model.CaptureSource
import com.example.callvault.ui.theme.NumericStyles
import com.example.callvault.ui.theme.PillShape

/** Audio timelines read left-to-right in every language, so media widgets opt out of mirroring. */
@Composable
fun Ltr(content: @Composable () -> Unit) =
    CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr, content = content)

@StringRes
fun CaptureSource.labelRes(): Int = when (this) {
    CaptureSource.VOICE_CALL -> R.string.src_voice_call
    CaptureSource.VOICE_DOWNLINK -> R.string.src_voice_downlink
    CaptureSource.VOICE_UPLINK -> R.string.src_voice_uplink
    CaptureSource.MIC -> R.string.src_mic
    CaptureSource.VOICE_RECOGNITION -> R.string.src_voice_recognition
    CaptureSource.VOICE_COMMUNICATION -> R.string.src_voice_communication
    CaptureSource.UNPROCESSED -> R.string.src_unprocessed
}

@Composable
fun SourceBadge(source: CaptureSource, modifier: Modifier = Modifier) {
    Box(
        modifier.background(MaterialTheme.colorScheme.secondaryContainer, PillShape).padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        Text(stringResource(source.labelRes()), style = NumericStyles.label, color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

@Composable
fun DirectionIcon(direction: CallDirection, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    val (icon, desc) = when (direction) {
        CallDirection.INCOMING -> Icons.AutoMirrored.Filled.CallReceived to R.string.filter_incoming
        CallDirection.OUTGOING -> Icons.AutoMirrored.Filled.CallMade to R.string.filter_outgoing
        CallDirection.MANUAL -> Icons.Filled.Mic to R.string.filter_manual
    }
    Box(modifier.size(44.dp).background(scheme.primaryContainer, CircleShape), contentAlignment = Alignment.Center) {
        Icon(icon, stringResource(desc), tint = scheme.onPrimaryContainer)
    }
}

/** Static waveform with optional progress highlight and tap / drag scrubbing. */
@Composable
fun Waveform(
    bars: List<Int>,
    progress: Float,
    modifier: Modifier = Modifier,
    onSeek: ((Float) -> Unit)? = null,
) {
    val data = bars.ifEmpty { List(48) { 8 } }
    val active = MaterialTheme.colorScheme.primary
    val idle = MaterialTheme.colorScheme.outlineVariant
    Ltr {
        Canvas(
            modifier.fillMaxWidth().height(64.dp).let { m ->
                if (onSeek == null) m else m
                    .pointerInput(onSeek) { detectTapGestures { onSeek((it.x / size.width).coerceIn(0f, 1f)) } }
                    .pointerInput(onSeek) { detectHorizontalDragGestures { c, _ -> onSeek((c.position.x / size.width).coerceIn(0f, 1f)) } }
            }
        ) {
            val slot = size.width / data.size
            val barW = slot * 0.55f
            data.forEachIndexed { i, v ->
                val h = (size.height * (0.12f + 0.88f * v / 100f)).coerceAtMost(size.height)
                val x = i * slot + (slot - barW) / 2
                drawRoundRect(
                    color = if ((i + 0.5f) / data.size <= progress) active else idle,
                    topLeft = Offset(x, (size.height - h) / 2), size = Size(barW, h), cornerRadius = CornerRadius(barW / 2),
                )
            }
        }
    }
}

/** Live level meter + soft pulse ring while recording. */
@Composable
fun LiveWaveform(levels: List<Float>, color: Color, modifier: Modifier = Modifier, barCount: Int = 48) {
    val data = List(barCount) { i -> levels.getOrNull(levels.size - barCount + i) ?: 0f }
    Ltr {
        Canvas(modifier.fillMaxWidth().height(72.dp)) {
            val slot = size.width / barCount
            val barW = slot * 0.5f
            data.forEachIndexed { i, v ->
                val h = size.height * (0.06f + 0.94f * v)
                drawRoundRect(color.copy(alpha = 0.35f + 0.65f * v), Offset(i * slot + (slot - barW) / 2, (size.height - h) / 2),
                    Size(barW, h), CornerRadius(barW / 2))
            }
        }
    }
}

@Composable
fun PulseRing(active: Boolean, color: Color, modifier: Modifier = Modifier, content: @Composable BoxScope.() -> Unit) {
    val t = rememberInfiniteTransition(label = "pulse")
    val scale by t.animateFloat(1f, 1.12f, infiniteRepeatable(tween(1400, easing = FastOutSlowInEasing), RepeatMode.Reverse), label = "s")
    val alpha by t.animateFloat(0.35f, 0.08f, infiniteRepeatable(tween(1400), RepeatMode.Reverse), label = "a")
    Box(modifier, contentAlignment = Alignment.Center) {
        if (active) Box(Modifier.matchParentSize().scale(scale).graphicsLayer { this.alpha = alpha }.background(color, CircleShape))
        Box(Modifier.matchParentSize().padding(10.dp).background(MaterialTheme.colorScheme.surfaceContainerHigh, CircleShape), contentAlignment = Alignment.Center, content = content)
    }
}
