package com.example.callvault.platform

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Build
import android.telephony.TelephonyManager
import androidx.core.content.ContextCompat
import com.example.callvault.domain.model.*
import com.example.callvault.domain.usecase.CapabilityEvaluator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.Locale

fun CaptureSource.androidId(): Int = when (this) {
    CaptureSource.VOICE_CALL -> MediaRecorder.AudioSource.VOICE_CALL
    CaptureSource.VOICE_DOWNLINK -> MediaRecorder.AudioSource.VOICE_DOWNLINK
    CaptureSource.VOICE_UPLINK -> MediaRecorder.AudioSource.VOICE_UPLINK
    CaptureSource.MIC -> MediaRecorder.AudioSource.MIC
    CaptureSource.VOICE_RECOGNITION -> MediaRecorder.AudioSource.VOICE_RECOGNITION
    CaptureSource.VOICE_COMMUNICATION -> MediaRecorder.AudioSource.VOICE_COMMUNICATION
    CaptureSource.UNPROCESSED -> MediaRecorder.AudioSource.UNPROCESSED
}

fun Context.isGranted(p: AppPermission): Boolean = ContextCompat.checkSelfPermission(this, p.manifestName()) ==
    PackageManager.PERMISSION_GRANTED

fun AppPermission.manifestName(): String = when (this) {
    AppPermission.RECORD_AUDIO -> Manifest.permission.RECORD_AUDIO
    AppPermission.POST_NOTIFICATIONS -> Manifest.permission.POST_NOTIFICATIONS
    AppPermission.READ_PHONE_STATE -> Manifest.permission.READ_PHONE_STATE
    AppPermission.READ_CALL_LOG -> Manifest.permission.READ_CALL_LOG
}

/**
 * Runtime Capability & Source Probe.
 * It only *constructs and releases* an AudioRecord per source (it never records), so it is safe to
 * run any time RECORD_AUDIO is granted. "Initialized" means the OS accepted the source; it does not
 * guarantee non-silent audio during a call, which is why the service also watches for silence.
 */
class CapabilityProbe(private val context: Context, private val clock: () -> Long = System::currentTimeMillis) {

    suspend fun run(): CapabilityReport = withContext(Dispatchers.Default) {
        val granted = AppPermission.entries.filter { context.isGranted(it) }.toSet()
        val hasMic = AppPermission.RECORD_AUDIO in granted
        val outcomes = CaptureSource.entries.associateWith { if (hasMic) tryInit(it) else InitOutcome.NOT_TRIED }
        CapabilityEvaluator.evaluate(
            ProbeFacts(Build.VERSION.SDK_INT, granted, outcomes, detectRegion(), clock())
        )
    }

    @SuppressLint("MissingPermission")
    private fun tryInit(source: CaptureSource): InitOutcome = try {
        val rate = 16_000
        val min = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = AudioRecord(source.androidId(), rate, AudioFormat.CHANNEL_IN_MONO,
            AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 4096))
        val ok = rec.state == AudioRecord.STATE_INITIALIZED
        rec.release()
        if (ok) InitOutcome.INITIALIZED else InitOutcome.FAILED
    } catch (e: SecurityException) {
        InitOutcome.SECURITY_DENIED
    } catch (e: Exception) {            // UnsupportedOperationException / IllegalArgumentException from the constructor
        InitOutcome.FAILED
    }

    private fun detectRegion(): String? {
        val tm = context.getSystemService(TelephonyManager::class.java)
        val iso = tm?.networkCountryIso?.takeIf { it.isNotBlank() } ?: tm?.simCountryIso?.takeIf { it.isNotBlank() }
        return iso ?: Locale.getDefault().country.takeIf { it.isNotBlank() }
    }
}
