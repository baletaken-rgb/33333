package com.example.callvault.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.callvault.domain.model.*
import com.example.callvault.domain.repo.RecordingRepository
import com.example.callvault.domain.repo.SettingsRepository
import com.example.callvault.domain.usecase.*
import com.example.callvault.platform.CallStateTracker
import com.example.callvault.platform.CapabilityProbe
import com.example.callvault.platform.PlayerController
import kotlinx.coroutines.flow.*
import kotlinx.coroutines.launch

// ---------------- Recordings ----------------
data class RecordingsUiState(
    val items: List<Recording> = emptyList(),
    val query: String = "",
    val filter: RecordingFilter = RecordingFilter.ALL,
    val totalCount: Int = 0,
    val selected: Recording? = null,
)

class RecordingsViewModel(
    private val repo: RecordingRepository,
    private val player: PlayerController,
    private val filterUseCase: FilterRecordingsUseCase = FilterRecordingsUseCase(),
) : ViewModel() {
    private val query = MutableStateFlow("")
    private val filter = MutableStateFlow(RecordingFilter.ALL)
    private val selectedId = MutableStateFlow<Long?>(null)

    val state: StateFlow<RecordingsUiState> =
        combine(repo.observeAll(), query, filter, selectedId) { all, q, f, sel ->
            RecordingsUiState(filterUseCase(all, q, f), q, f, all.size, all.firstOrNull { it.id == sel })
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RecordingsUiState())

    val playerState = player.state

    fun onQuery(q: String) { query.value = q }
    fun onFilter(f: RecordingFilter) { filter.value = f }
    fun open(r: Recording) { selectedId.value = r.id }
    fun dismiss() { selectedId.value = null }
    fun togglePlay(r: Recording) = player.toggle(r)
    fun toggleCurrent() = player.toggleCurrent()
    fun seek(ms: Long) = player.seekTo(ms)
    fun skip(ms: Long) = player.skip(ms)
    fun setSpeed(s: Float) = player.setSpeed(s)
    fun closePlayer() = player.close()
    fun rename(id: Long, title: String) { if (title.isNotBlank()) viewModelScope.launch { repo.rename(id, title) } }
    fun toggleStar(r: Recording) { viewModelScope.launch { repo.setStarred(r.id, !r.starred) } }
    fun delete(r: Recording) {
        player.closeIf(r.id); selectedId.value = null
        viewModelScope.launch { repo.delete(r.id) }
    }
}

// ---------------- Live ----------------
data class LiveUiState(
    val session: LiveSession = LiveSession(),
    val call: CallSnapshot = CallSnapshot(),
    val report: CapabilityReport? = null,
    val settings: AppSettings = AppSettings(),
    val banner: LiveBanner = LiveBanner.CHECKING,
)

class LiveViewModel(
    sessionFlow: StateFlow<LiveSession>,
    callTracker: CallStateTracker,
    private val probe: CapabilityProbe,
    private val settingsRepo: SettingsRepository,
) : ViewModel() {
    private val report = MutableStateFlow<CapabilityReport?>(null)

    val state: StateFlow<LiveUiState> = combine(sessionFlow, callTracker.snapshot, report, settingsRepo.settings) { s, c, r, st ->
        LiveUiState(s, c, r, st, LiveBannerResolver.resolve(r, st, s))
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LiveUiState())

    init { refresh() }
    fun refresh() { viewModelScope.launch { report.value = probe.run() } }
    fun acknowledgeConsent() { viewModelScope.launch { settingsRepo.update { it.copy(consentAcknowledged = true) } } }
}

// ---------------- Settings ----------------
data class SettingsUiState(
    val settings: AppSettings = AppSettings(),
    val report: CapabilityReport? = null,
    val probing: Boolean = false,
)

class SettingsViewModel(
    private val repo: SettingsRepository,
    private val probe: CapabilityProbe,
) : ViewModel() {
    private val report = MutableStateFlow<CapabilityReport?>(null)
    private val probing = MutableStateFlow(false)

    val state: StateFlow<SettingsUiState> = combine(repo.settings, report, probing) { s, r, p -> SettingsUiState(s, r, p) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), SettingsUiState())

    init { runProbe() }

    fun runProbe() {
        viewModelScope.launch { probing.value = true; report.value = probe.run(); probing.value = false }
    }
    fun update(transform: (AppSettings) -> AppSettings) { viewModelScope.launch { repo.update(transform) } }
}
