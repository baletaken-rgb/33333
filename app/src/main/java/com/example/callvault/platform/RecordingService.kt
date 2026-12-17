package com.example.callvault.platform

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.example.callvault.CallVaultApp
import com.example.callvault.MainActivity
import com.example.callvault.R
import com.example.callvault.domain.model.*
import com.example.callvault.domain.usecase.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object RecordingServiceController {
    fun start(c: Context) = ContextCompat.startForegroundService(c, intent(c, RecordingService.ACTION_START))
    fun stop(c: Context) = send(c, RecordingService.ACTION_STOP)
    fun pause(c: Context) = send(c, RecordingService.ACTION_PAUSE)
    fun resume(c: Context) = send(c, RecordingService.ACTION_RESUME)
    private fun send(c: Context, action: String) { runCatching { c.startService(intent(c, action)) } }
    private fun intent(c: Context, action: String) = Intent(c, RecordingService::class.java).setAction(action)
}

/**
 * Microphone foreground service. Must be started from the visible UI (Android 14+ blocks starting
 * microphone-type foreground services from the background), which is why recording is always user-initiated.
 */
class RecordingService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val container get() = (application as CallVaultApp).container
    private val holder get() = container.sessionHolder

    private var engine: RecorderEngine? = null
    private var file: File? = null
    private var tick: Job? = null
    private var startedAt = 0L
    private var accumulated = 0L
    private var segmentStart = 0L
    private var paused = false
    private var source: CaptureSource = CaptureSource.MIC
    private var direction = CallDirection.MANUAL
    private val amplitudes = ArrayList<Int>()
    private val silence = SilenceDetector()
    private val levels = ArrayDeque<Float>()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startSession()
            ACTION_STOP -> scope.launch { finish() }
            ACTION_PAUSE -> pause()
            ACTION_RESUME -> resume()
            else -> stopSelf()
        }
        return START_NOT_STICKY
    }

    private fun startSession() {
        if (engine != null) return
        // Promote to foreground immediately (must happen within seconds of startForegroundService).
        try {
            ServiceCompat.startForeground(this, NOTIF_ID, notification(SessionPhase.RECORDING, 0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE)
        } catch (e: Exception) {
            fail(SessionError.START_FAILED); return
        }
        scope.launch {
            val settings = container.settingsRepository.settings.first()
            val report = container.capabilityProbe.run()
            when (val r = ResolveCaptureSourceUseCase()(report, settings.preferredSource, settings.fallbackEnabled)) {
                is SourceResolution.Unavailable -> fail(r.reason)
                is SourceResolution.Direct -> begin(r.source, settings.preferredSource, settings)
                is SourceResolution.Fallback -> begin(r.source, r.requested, settings)
            }
        }
    }

    private fun begin(chosen: CaptureSource, requested: CaptureSource, settings: AppSettings) {
        val out = File(container.recordingsDir(),
            "rec_${SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())}.${settings.container.extension}")
        val eng = if (settings.container == AudioContainer.WAV) WavRecorderEngine() else AacRecorderEngine(this)
        try {
            eng.start(out, chosen, settings.sampleRate)
        } catch (e: Exception) {
            runCatching { eng.release() }; fail(SessionError.START_FAILED); return
        }
        engine = eng; file = out; source = chosen
        startedAt = System.currentTimeMillis(); accumulated = 0; segmentStart = SystemClock.elapsedRealtime()
        paused = false; amplitudes.clear(); levels.clear(); silence.reset()
        container.callTracker.start()
        direction = container.callTracker.snapshot.value.let { if (it.phase == CallPhase.ACTIVE) it.direction ?: CallDirection.MANUAL else CallDirection.MANUAL }

        holder.value = LiveSession(SessionPhase.RECORDING, 0, chosen, requested)
        tick = scope.launch {
            var silenced = false
            while (isActive) {
                delay(TICK_MS)
                if (paused) continue
                val amp = eng.maxAmplitude()
                amplitudes += amp
                levels.addLast((amp / 12_000f).coerceIn(0f, 1f)); while (levels.size > LEVEL_BARS) levels.removeFirst()
                val inCall = container.callTracker.snapshot.value.phase == CallPhase.ACTIVE
                silenced = if (inCall) silence.onAmplitude(amp) else { silence.reset(); false }
                holder.update { it.copy(elapsedMillis = elapsed(), levels = levels.toList(), likelySilencedByOs = silenced) }
            }
        }
        notifyUpdate(SessionPhase.RECORDING)
    }

    private fun elapsed() = accumulated + if (paused) 0 else SystemClock.elapsedRealtime() - segmentStart

    private fun pause() {
        if (engine == null || paused) return
        runCatching { engine?.pause() }
        accumulated = elapsed(); paused = true
        holder.update { it.copy(phase = SessionPhase.PAUSED, elapsedMillis = accumulated) }
        notifyUpdate(SessionPhase.PAUSED)
    }

    private fun resume() {
        if (engine == null || !paused) return
        runCatching { engine?.resume() }
        segmentStart = SystemClock.elapsedRealtime(); paused = false
        holder.update { it.copy(phase = SessionPhase.RECORDING) }
        notifyUpdate(SessionPhase.RECORDING)
    }

    private suspend fun finish() {
        val eng = engine
        if (eng == null) { stopSelf(); return }
        tick?.cancel()
        val duration = elapsed()
        eng.stop(); engine = null
        val f = file
        if (f != null && f.exists() && f.length() > 0) {
            val endedAt = System.currentTimeMillis()
            val match = if (direction != CallDirection.MANUAL) container.callLog.findOverlapping(startedAt, endedAt) else null
            val name = match?.name; val number = match?.number
            val fmt = SimpleDateFormat("d MMM, HH:mm", Locale.getDefault()).format(Date(startedAt))
            container.recordingRepository.insert(
                Recording(
                    title = name ?: number ?: fmt,
                    number = number, contactName = name,
                    direction = match?.direction ?: direction,
                    startedAtMillis = startedAt, durationMillis = duration, source = source,
                    filePath = f.absolutePath, sizeBytes = f.length(),
                    waveform = downsampleWaveform(amplitudes),
                )
            )
        }
        holder.value = LiveSession()
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun fail(reason: SessionError) {
        holder.value = LiveSession(error = reason)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun notifyUpdate(phase: SessionPhase) {
        getSystemService(android.app.NotificationManager::class.java).notify(NOTIF_ID, notification(phase, elapsed()))
    }

    private fun notification(phase: SessionPhase, elapsedMs: Long): Notification {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        fun action(a: String, code: Int) = PendingIntent.getService(this, code,
            Intent(this, RecordingService::class.java).setAction(a), PendingIntent.FLAG_IMMUTABLE)
        val paused = phase == SessionPhase.PAUSED
        return NotificationCompat.Builder(this, CallVaultApp.CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(getString(if (paused) R.string.notif_paused else R.string.notif_recording))
            .setContentText(getString(R.string.notif_text))
            .setContentIntent(open)
            .setOngoing(true).setOnlyAlertOnce(true).setShowWhen(true)
            .setUsesChronometer(!paused).setWhen(System.currentTimeMillis() - elapsedMs)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .addAction(0, getString(if (paused) R.string.action_resume else R.string.action_pause),
                action(if (paused) ACTION_RESUME else ACTION_PAUSE, 1))
            .addAction(0, getString(R.string.action_stop), action(ACTION_STOP, 2))
            .build()
    }

    override fun onDestroy() {
        tick?.cancel(); engine?.release(); scope.cancel()
        if (holder.value.phase != SessionPhase.IDLE) holder.value = LiveSession()
        super.onDestroy()
    }

    companion object {
        const val ACTION_START = "com.example.callvault.START"
        const val ACTION_STOP = "com.example.callvault.STOP"
        const val ACTION_PAUSE = "com.example.callvault.PAUSE"
        const val ACTION_RESUME = "com.example.callvault.RESUME"
        private const val NOTIF_ID = 42
        private const val TICK_MS = 250L
        private const val LEVEL_BARS = 48
    }
}
