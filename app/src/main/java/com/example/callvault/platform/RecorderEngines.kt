package com.example.callvault.platform

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import com.example.callvault.domain.model.CaptureSource
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.concurrent.thread

interface RecorderEngine {
    fun start(file: File, source: CaptureSource, sampleRate: Int)
    fun pause()
    fun resume()
    fun stop()
    /** Peak amplitude (0..32767) since the previous call. */
    fun maxAmplitude(): Int
    fun release()
}

class AacRecorderEngine(private val context: Context) : RecorderEngine {
    private var recorder: MediaRecorder? = null
    private var target: File? = null

    override fun start(file: File, source: CaptureSource, sampleRate: Int) {
        val mr = MediaRecorder(context)
        try {
            mr.setAudioSource(source.androidId())
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioEncodingBitRate(128_000)
            mr.setAudioSamplingRate(sampleRate)
            mr.setAudioChannels(1)
            mr.setOutputFile(file.absolutePath)
            mr.prepare()
            mr.start()
        } catch (e: Exception) {
            runCatching { mr.release() }; file.delete(); throw e
        }
        recorder = mr; target = file
    }

    override fun pause() { recorder?.pause() }
    override fun resume() { recorder?.resume() }
    override fun maxAmplitude(): Int = runCatching { recorder?.maxAmplitude ?: 0 }.getOrDefault(0)

    override fun stop() {
        val r = recorder ?: return
        try { r.stop() } catch (_: RuntimeException) { target?.delete() }   // stop() throws if no audio was captured
        runCatching { r.release() }
        recorder = null
    }
    override fun release() { runCatching { recorder?.release() }; recorder = null }
}

/** Uncompressed 16-bit mono PCM in a WAV container, written by a reader thread. */
class WavRecorderEngine : RecorderEngine {
    private var record: AudioRecord? = null
    private var worker: Thread? = null
    private var out: RandomAccessFile? = null
    private var rate = 44_100
    @Volatile private var running = false
    @Volatile private var paused = false
    @Volatile private var peak = 0
    @Volatile private var dataBytes = 0L

    @SuppressLint("MissingPermission")
    override fun start(file: File, source: CaptureSource, sampleRate: Int) {
        rate = sampleRate
        val min = AudioRecord.getMinBufferSize(sampleRate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val bufBytes = maxOf(min, sampleRate)   // ~0.5 s of audio
        val ar = AudioRecord(source.androidId(), sampleRate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, bufBytes)
        check(ar.state == AudioRecord.STATE_INITIALIZED) { "AudioRecord not initialized" }
        val raf = RandomAccessFile(file, "rw").apply { setLength(0); write(ByteArray(44)) }
        ar.startRecording()
        check(ar.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "AudioRecord did not start" }
        record = ar; out = raf; running = true; dataBytes = 0
        worker = thread(name = "wav-writer") {
            val shorts = ShortArray(bufBytes / 2)
            while (running) {
                val n = ar.read(shorts, 0, shorts.size)
                if (n <= 0) continue
                var p = 0
                for (i in 0 until n) { val v = kotlin.math.abs(shorts[i].toInt()); if (v > p) p = v }
                if (p > peak) peak = p
                if (!paused) {
                    val bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                    bb.asShortBuffer().put(shorts, 0, n)
                    raf.write(bb.array()); dataBytes += n * 2L
                }
            }
        }
    }

    override fun pause() { paused = true }
    override fun resume() { paused = false }
    override fun maxAmplitude(): Int { val p = peak; peak = 0; return p }

    override fun stop() {
        running = false
        worker?.join(1500)
        runCatching { record?.stop() }
        runCatching { record?.release() }
        out?.let { raf ->
            runCatching {
                raf.seek(0); raf.write(header(dataBytes, rate)); raf.close()
            }
        }
        record = null; out = null; worker = null
    }
    override fun release() = stop()

    private fun header(data: Long, sampleRate: Int): ByteArray =
        ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray()); putInt((36 + data).toInt()); put("WAVE".toByteArray())
            put("fmt ".toByteArray()); putInt(16); putShort(1); putShort(1)
            putInt(sampleRate); putInt(sampleRate * 2); putShort(2); putShort(16)
            put("data".toByteArray()); putInt(data.toInt())
        }.array()
}
