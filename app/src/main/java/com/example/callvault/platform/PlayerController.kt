package com.example.callvault.platform

import android.media.MediaPlayer
import com.example.callvault.domain.model.Recording
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.*

data class PlayerState(
    val recordingId: Long? = null,
    val title: String = "",
    val isPlaying: Boolean = false,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val speed: Float = 1f,
)

class PlayerController {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var player: MediaPlayer? = null
    private var ticker: Job? = null
    private val _state = MutableStateFlow(PlayerState())
    val state: StateFlow<PlayerState> = _state.asStateFlow()

    fun toggle(r: Recording) {
        if (_state.value.recordingId == r.id) { if (_state.value.isPlaying) pause() else resume() } else load(r)
    }

    fun load(r: Recording) {
        release()
        val p = MediaPlayer()
        try { p.setDataSource(r.filePath); p.prepare() } catch (e: Exception) { p.release(); return }
        p.setOnCompletionListener {
            ticker?.cancel(); it.seekTo(0)
            _state.update { s -> s.copy(isPlaying = false, positionMs = 0) }
        }
        player = p
        _state.value = PlayerState(r.id, r.title, false, 0, p.duration.toLong(), _state.value.speed)
        resume()
    }

    fun toggleCurrent() { if (_state.value.isPlaying) pause() else resume() }

    fun resume() {
        val p = player ?: return
        p.start(); applySpeed(p)
        _state.update { it.copy(isPlaying = true) }
        ticker?.cancel()
        ticker = scope.launch {
            while (isActive) { _state.update { it.copy(positionMs = p.currentPosition.toLong()) }; delay(100) }
        }
    }

    fun pause() {
        player?.takeIf { it.isPlaying }?.pause()
        ticker?.cancel()
        _state.update { it.copy(isPlaying = false, positionMs = player?.currentPosition?.toLong() ?: it.positionMs) }
    }

    fun seekTo(ms: Long) {
        val p = player ?: return
        p.seekTo(ms.coerceIn(0, _state.value.durationMs).toInt())
        _state.update { it.copy(positionMs = p.currentPosition.toLong()) }
    }

    fun skip(deltaMs: Long) = seekTo(_state.value.positionMs + deltaMs)

    fun setSpeed(speed: Float) {
        _state.update { it.copy(speed = speed) }
        // Setting PlaybackParams on a paused MediaPlayer can start playback on some versions, so only apply while playing.
        player?.takeIf { it.isPlaying }?.let { applySpeed(it) }
    }

    private fun applySpeed(p: MediaPlayer) { runCatching { p.playbackParams = p.playbackParams.setSpeed(_state.value.speed) } }

    fun closeIf(id: Long) { if (_state.value.recordingId == id) close() }
    fun close() { release(); _state.value = PlayerState(speed = _state.value.speed) }

    private fun release() { ticker?.cancel(); runCatching { player?.release() }; player = null }
}
