package com.example.callvault.platform

import android.content.Context
import android.provider.CallLog
import android.telephony.TelephonyCallback
import android.telephony.TelephonyManager
import com.example.callvault.domain.model.*
import com.example.callvault.domain.usecase.CallPhaseReducer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext

/** Observes ringing / active / idle (READ_PHONE_STATE). Works only while the app process is alive. */
class CallStateTracker(private val context: Context) {
    private val _snapshot = MutableStateFlow(CallSnapshot())
    val snapshot: StateFlow<CallSnapshot> = _snapshot.asStateFlow()
    private var callback: TelephonyCallback? = null

    fun start() {
        if (callback != null || !context.isGranted(AppPermission.READ_PHONE_STATE)) return
        val tm = context.getSystemService(TelephonyManager::class.java) ?: return
        val cb = object : TelephonyCallback(), TelephonyCallback.CallStateListener {
            override fun onCallStateChanged(state: Int) {
                val raw = when (state) {
                    TelephonyManager.CALL_STATE_RINGING -> RawCallState.RINGING
                    TelephonyManager.CALL_STATE_OFFHOOK -> RawCallState.OFFHOOK
                    else -> RawCallState.IDLE
                }
                _snapshot.update { CallPhaseReducer.reduce(it, raw) }
            }
        }
        try { tm.registerTelephonyCallback(context.mainExecutor, cb); callback = cb } catch (_: SecurityException) { }
    }
}

data class CallLogMatch(val number: String?, val name: String?, val direction: CallDirection?)

/** Best-effort metadata from the call log (READ_CALL_LOG). Uses the cached name, so no contacts permission. */
class CallLogLookup(private val context: Context) {
    suspend fun findOverlapping(startMillis: Long, endMillis: Long): CallLogMatch? = withContext(Dispatchers.IO) {
        if (!context.isGranted(AppPermission.READ_CALL_LOG)) return@withContext null
        runCatching {
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE,
                    CallLog.Calls.DATE, CallLog.Calls.DURATION),
                "${CallLog.Calls.DATE} >= ?", arrayOf((startMillis - SIX_HOURS).toString()),
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                var match: CallLogMatch? = null
                var n = 0
                while (match == null && n++ < 10 && c.moveToNext()) {
                    val date = c.getLong(3); val dur = c.getLong(4) * 1000
                    if (date <= endMillis && date + dur >= startMillis - 5_000) {
                        match = CallLogMatch(
                            number = c.getString(0)?.takeIf { it.isNotBlank() },
                            name = c.getString(1)?.takeIf { it.isNotBlank() },
                            direction = when (c.getInt(2)) {
                                CallLog.Calls.INCOMING_TYPE, CallLog.Calls.MISSED_TYPE -> CallDirection.INCOMING
                                CallLog.Calls.OUTGOING_TYPE -> CallDirection.OUTGOING
                                else -> null
                            },
                        )
                    }
                }
                match
            }
        }.getOrNull()
    }
    private companion object { const val SIX_HOURS = 6 * 3_600_000L }
}
