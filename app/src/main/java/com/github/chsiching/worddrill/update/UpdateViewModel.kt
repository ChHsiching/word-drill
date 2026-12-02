package com.github.chsiching.worddrill.update

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.github.chsiching.worddrill.R
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface UpdateUiState {
    /** Checking, up to date, or dismissed — nothing on screen. */
    data object Idle : UpdateUiState

    data class Available(val release: ReleaseInfo) : UpdateUiState

    /** 立即更新 was tapped and the system does not let this app install packages yet. */
    data object NeedInstallPermission : UpdateUiState

    /** The download runs. `percent` is null while the size is unknown. */
    data class Downloading(val release: ReleaseInfo, val percent: Int?) : UpdateUiState

    /** The package is with the system, which installs it now. The app closes when it is done. */
    data object Installing : UpdateUiState

    /** Manual check found nothing newer: result dialog in the Me tab. */
    data object UpToDate : UpdateUiState

    /** Check, download or install failure. It shows as a dialog in the Me tab and as a banner
     *  from the launch gate. */
    data class Notice(val messageRes: Int) : UpdateUiState
}

sealed interface UpdateEvent {
    /** The install-packages permission is missing; the UI must open system settings. */
    data object RequestInstallPermission : UpdateEvent

    /** The system wants the user before it installs; [open] shows the system's page. */
    data class OpenInstallConfirmation(val open: () -> Unit) : UpdateEvent
}

@HiltViewModel
class UpdateViewModel @Inject constructor(
    private val checker: UpdateChecker,
    private val installer: ApkInstaller,
    private val cache: UpdateCheckCache,
) : ViewModel() {

    private val _state = MutableStateFlow<UpdateUiState>(UpdateUiState.Idle)
    val state: StateFlow<UpdateUiState> = _state.asStateFlow()

    private val _events = MutableSharedFlow<UpdateEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<UpdateEvent> = _events.asSharedFlow()

    private var checkStarted = false
    private var dismissed = false
    private var pendingDownload: ReleaseInfo? = null

    init {
        viewModelScope.launch {
            installer.installEvents.collect { event ->
                when (event) {
                    is InstallEvent.NeedsUser -> {
                        // The system's page owns the outcome from here.
                        _state.value = UpdateUiState.Idle
                        _events.tryEmit(UpdateEvent.OpenInstallConfirmation(event.open))
                    }

                    InstallEvent.Failed ->
                        if (_state.value is UpdateUiState.Downloading || _state.value is UpdateUiState.Installing) {
                            _state.value = UpdateUiState.Notice(R.string.update_install_failed)
                        }

                    InstallEvent.SystemPageOpened -> _state.value = UpdateUiState.Idle
                }
            }
        }
    }

    /** Launch check (post-splash). Rotation re-triggers this; it must run only once. */
    fun checkForUpdate() {
        if (checkStarted) return
        checkStarted = true
        viewModelScope.launch {
            when (val result = cache.getOrFetch(checker)) {
                is UpdateCheckResult.UpdateAvailable ->
                    if (!dismissed) _state.value = UpdateUiState.Available(result.release)
                UpdateCheckResult.UpToDate -> Unit // completely silent
                // Background check: no UI unless a newer release was found (spec).
                is UpdateCheckResult.CheckFailed -> Unit
            }
        }
    }

    /**
     * Me tab's check-update row (R.string.me_setting_check_update). Always performs
     * a real fetch — the launch check's cached result is never replayed and a
     * failure is never cached, so every tap (and every retry after a failure) hits
     * the network again. Unlike the silent launch check, every outcome is surfaced.
     */
    fun manualCheck() {
        viewModelScope.launch {
            when (val result = checker.checkForUpdate()) {
                is UpdateCheckResult.UpdateAvailable -> {
                    // An explicit check overrides an earlier dialog dismissal.
                    dismissed = false
                    _state.value = UpdateUiState.Available(result.release)
                }
                UpdateCheckResult.UpToDate -> _state.value = UpdateUiState.UpToDate
                is UpdateCheckResult.CheckFailed ->
                    _state.value = UpdateUiState.Notice(result.messageRes)
            }
        }
    }

    /** Update now (R.string.update_action_now). */
    fun updateNow() {
        val release = (_state.value as? UpdateUiState.Available)?.release ?: return
        if (!installer.canInstallApk()) {
            pendingDownload = release
            _state.value = UpdateUiState.NeedInstallPermission
            return
        }
        startDownload(release)
    }

    /** 去设置 on the install permission dialog. The UI opens the system's page. */
    fun openInstallPermissionSettings() {
        if (_state.value != UpdateUiState.NeedInstallPermission) return
        _events.tryEmit(UpdateEvent.RequestInstallPermission)
    }

    /** Called when the user returns from the unknown-app-sources settings screen. */
    fun onInstallPermissionResult() {
        val release = pendingDownload ?: return
        pendingDownload = null
        if (installer.canInstallApk()) {
            startDownload(release)
        } else {
            _state.value = UpdateUiState.Available(release)
        }
    }

    /** Later (R.string.update_action_later), Back on the update dialog, or 取消 on the
     *  install permission dialog. The dialog stays away until the next launch or the next
     *  manual check. */
    fun dismissDialog() {
        if (_state.value is UpdateUiState.Available) dismissed = true
        pendingDownload = null
        _state.value = UpdateUiState.Idle
    }

    /** 取消 while the download runs: the download is removed and the update dialog returns. */
    fun cancelDownload() {
        val state = _state.value as? UpdateUiState.Downloading ?: return
        installer.cancelDownload()
        _state.value = UpdateUiState.Available(state.release)
    }

    /** Scrim tap or 关闭 on the failure banner: gone until the next launch. */
    fun dismissNotice() {
        dismissed = true
        _state.value = UpdateUiState.Idle
    }

    private fun startDownload(release: ReleaseInfo) {
        _state.value = UpdateUiState.Downloading(release, null)
        installer.downloadAndInstall(
            release.apkUrl,
            release.version,
            onProgress = { share ->
                if (_state.value is UpdateUiState.Downloading) {
                    _state.value = UpdateUiState.Downloading(release, percentOf(share))
                }
            },
            onInstalling = {
                if (_state.value is UpdateUiState.Downloading) _state.value = UpdateUiState.Installing
            },
            onFailed = {
                _state.value = UpdateUiState.Notice(R.string.update_download_failed)
            },
        )
    }

    private fun percentOf(share: Float?): Int? = share?.let { Math.round(it * 100).coerceIn(0, 100) }
}
