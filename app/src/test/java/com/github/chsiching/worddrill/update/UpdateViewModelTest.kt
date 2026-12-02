package com.github.chsiching.worddrill.update

import com.github.chsiching.worddrill.R
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Before
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class UpdateViewModelTest {

    private val dispatcher = StandardTestDispatcher()
    private val release = ReleaseInfo(
        version = "0.3.0",
        notes = "修复与改进",
        apkUrl = "https://example.com/worddrill-v0.3.0.apk",
    )

    private class FakeChecker(var result: UpdateCheckResult) : UpdateChecker {
        var calls = 0
        override suspend fun checkForUpdate(): UpdateCheckResult {
            calls++
            return result
        }
    }

    private class FakeInstaller(var canInstall: Boolean = true) : ApkInstaller {
        val downloads = mutableListOf<Pair<String, String>>()
        private val events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 4)
        var progressCallback: ((Float?) -> Unit)? = null
        var installingCallback: (() -> Unit)? = null
        var failedCallback: (() -> Unit)? = null
        var cancelled = 0

        override fun canInstallApk() = canInstall

        override val installEvents: SharedFlow<InstallEvent> get() = events

        override fun downloadAndInstall(
            apkUrl: String,
            version: String,
            onProgress: (Float?) -> Unit,
            onInstalling: () -> Unit,
            onFailed: () -> Unit,
        ) {
            downloads += apkUrl to version
            progressCallback = onProgress
            installingCallback = onInstalling
            failedCallback = onFailed
        }

        override fun cancelDownload() {
            cancelled++
        }

        /** The system reports something about the install step. */
        suspend fun systemReports(event: InstallEvent) {
            events.emit(event)
        }
    }

    @Before
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** Runs [block] with every event the view model emits collected into a list. */
    private suspend fun TestScope.withCollectedEvents(
        vm: UpdateViewModel,
        block: suspend (events: MutableList<UpdateEvent>) -> Unit,
    ) {
        val events = mutableListOf<UpdateEvent>()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) {
            vm.events.collect { events += it }
        }
        try {
            block(events)
        } finally {
            collector.cancel()
        }
    }

    /** A view model whose launch check has found [release]. */
    private suspend fun TestScope.viewModelWithUpdate(installer: FakeInstaller = FakeInstaller()): UpdateViewModel {
        val vm = UpdateViewModel(
            FakeChecker(UpdateCheckResult.UpdateAvailable(release)),
            installer,
            UpdateCheckCache(),
        )
        vm.checkForUpdate()
        advanceUntilIdle()
        return vm
    }

    @Test
    fun check_newerRelease_showsDialogState() = runTest {
        val vm = UpdateViewModel(FakeChecker(UpdateCheckResult.UpdateAvailable(release)), FakeInstaller(), UpdateCheckCache())
        vm.checkForUpdate()
        advanceUntilIdle()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Available(release))
    }

    @Test
    fun check_upToDate_staysIdle() = runTest {
        val vm = UpdateViewModel(FakeChecker(UpdateCheckResult.UpToDate), FakeInstaller(), UpdateCheckCache())
        vm.checkForUpdate()
        advanceUntilIdle()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Idle)
    }

    @Test
    fun check_failure_staysSilent() = runTest {
        val vm = UpdateViewModel(
            FakeChecker(UpdateCheckResult.CheckFailed(R.string.update_error_dns)),
            FakeInstaller(),
            UpdateCheckCache(),
        )
        vm.checkForUpdate()
        advanceUntilIdle()
        // Background check: no UI unless a newer release was found (spec).
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Idle)
    }

    @Test
    fun dismissDialog_staysDismissedForRestOfSession() = runTest {
        val vm = UpdateViewModel(
            FakeChecker(UpdateCheckResult.UpdateAvailable(release)),
            FakeInstaller(),
            UpdateCheckCache(),
        )
        vm.checkForUpdate()
        advanceUntilIdle()
        vm.dismissDialog()
        // A re-check within the same session (e.g. recomposition re-trigger) must not reopen.
        vm.checkForUpdate()
        advanceUntilIdle()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Idle)
    }

    @Test
    fun updateNow_withInstallPermission_showsDownloadingAndStartsTheDownload() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()

        assertThat(installer.downloads).containsExactly(release.apkUrl to release.version)
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Downloading(release, null))
    }

    @Test
    fun updateNow_withoutInstallPermission_showsThePermissionDialogAndNothingDownloads() = runTest {
        val installer = FakeInstaller(canInstall = false)
        val vm = viewModelWithUpdate(installer)
        withCollectedEvents(vm) { events ->
            vm.updateNow()
            advanceUntilIdle()

            assertThat(vm.state.value).isEqualTo(UpdateUiState.NeedInstallPermission)
            assertThat(installer.downloads).isEmpty()
            assertThat(events).isEmpty()
        }
    }

    @Test
    fun openInstallPermissionSettings_opensTheSystemPage() = runTest {
        val installer = FakeInstaller(canInstall = false)
        val vm = viewModelWithUpdate(installer)
        withCollectedEvents(vm) { events ->
            vm.updateNow()
            advanceUntilIdle()
            vm.openInstallPermissionSettings()
            advanceUntilIdle()

            assertThat(events).containsExactly(UpdateEvent.RequestInstallPermission)
            assertThat(vm.state.value).isEqualTo(UpdateUiState.NeedInstallPermission)
        }
    }

    @Test
    fun onInstallPermissionResult_withThePermission_downloads() = runTest {
        val installer = FakeInstaller(canInstall = false)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()
        // The user switched the system page on and came back.
        installer.canInstall = true
        vm.onInstallPermissionResult()
        advanceUntilIdle()

        assertThat(installer.downloads).containsExactly(release.apkUrl to release.version)
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Downloading(release, null))
    }

    @Test
    fun onInstallPermissionResult_withoutThePermission_showsTheUpdateDialogAgain() = runTest {
        val installer = FakeInstaller(canInstall = false)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()
        // The user came back without switching the page on.
        vm.onInstallPermissionResult()
        advanceUntilIdle()

        assertThat(installer.downloads).isEmpty()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Available(release))
    }

    @Test
    fun dismissPermissionDialog_returnsToIdleAndALateResultStartsNothing() = runTest {
        val installer = FakeInstaller(canInstall = false)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()
        vm.dismissDialog()
        advanceUntilIdle()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Idle)

        installer.canInstall = true
        vm.onInstallPermissionResult()
        advanceUntilIdle()
        assertThat(installer.downloads).isEmpty()
    }

    @Test
    fun downloadProgress_reportsThePercent() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()

        installer.progressCallback!!.invoke(0.456f)
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Downloading(release, 46))

        installer.progressCallback!!.invoke(null)
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Downloading(release, null))
    }

    @Test
    fun downloadFinished_showsInstalling() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()

        installer.installingCallback!!.invoke()

        assertThat(vm.state.value).isEqualTo(UpdateUiState.Installing)
    }

    @Test
    fun cancelDownload_removesTheDownloadAndShowsTheUpdateDialog() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()
        vm.cancelDownload()
        advanceUntilIdle()

        assertThat(installer.cancelled).isEqualTo(1)
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Available(release))
    }

    @Test
    fun systemNeedsTheUser_opensItsPageAndClosesTheDialog() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        withCollectedEvents(vm) { events ->
            vm.updateNow()
            advanceUntilIdle()
            var opened = 0
            installer.systemReports(InstallEvent.NeedsUser { opened++ })
            advanceUntilIdle()

            val event = events.single() as UpdateEvent.OpenInstallConfirmation
            event.open()
            assertThat(opened).isEqualTo(1)
            assertThat(vm.state.value).isEqualTo(UpdateUiState.Idle)
        }
    }

    @Test
    fun systemPageOpened_closesTheDialog() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()
        installer.installingCallback!!.invoke()
        installer.systemReports(InstallEvent.SystemPageOpened)
        advanceUntilIdle()

        assertThat(vm.state.value).isEqualTo(UpdateUiState.Idle)
    }

    @Test
    fun installFailure_showsTheInstallFailureNotice() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()
        installer.installingCallback!!.invoke()
        installer.systemReports(InstallEvent.Failed)
        advanceUntilIdle()

        assertThat(vm.state.value).isEqualTo(UpdateUiState.Notice(R.string.update_install_failed))
    }

    @Test
    fun downloadFailure_showsTheDownloadFailureNotice() = runTest {
        val installer = FakeInstaller(canInstall = true)
        val vm = viewModelWithUpdate(installer)
        vm.updateNow()
        advanceUntilIdle()
        installer.failedCallback!!.invoke()

        assertThat(vm.state.value).isEqualTo(UpdateUiState.Notice(R.string.update_download_failed))
    }

    // --- Manual check-update row (#59) ---

    @Test
    fun manualCheck_upToDate_showsUpToDateState() = runTest {
        val vm = UpdateViewModel(FakeChecker(UpdateCheckResult.UpToDate), FakeInstaller(), UpdateCheckCache())
        vm.manualCheck()
        advanceUntilIdle()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.UpToDate)
    }

    @Test
    fun manualCheck_updateAvailable_showsDialogState() = runTest {
        val vm = UpdateViewModel(
            FakeChecker(UpdateCheckResult.UpdateAvailable(release)),
            FakeInstaller(),
            UpdateCheckCache(),
        )
        vm.manualCheck()
        advanceUntilIdle()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Available(release))
    }

    @Test
    fun manualCheck_afterDismissal_showsDialogAgain() = runTest {
        val vm = UpdateViewModel(
            FakeChecker(UpdateCheckResult.UpdateAvailable(release)),
            FakeInstaller(),
            UpdateCheckCache(),
        )
        vm.checkForUpdate()
        advanceUntilIdle()
        vm.dismissDialog()

        // An explicit manual check overrides the launch dialog's dismissal.
        vm.manualCheck()
        advanceUntilIdle()

        assertThat(vm.state.value).isEqualTo(UpdateUiState.Available(release))
    }

    @Test
    fun manualCheck_failure_showsNoticeWithMappedMessage() = runTest {
        val vm = UpdateViewModel(
            FakeChecker(UpdateCheckResult.CheckFailed(R.string.update_error_dns)),
            FakeInstaller(),
            UpdateCheckCache(),
        )
        vm.manualCheck()
        advanceUntilIdle()

        assertThat(vm.state.value)
            .isEqualTo(UpdateUiState.Notice(R.string.update_error_dns))
    }

    // Reopened #59: the manual row always performs a real fetch, cached launch
    // result or not; a previous failure never blocks a retry.

    @Test
    fun manualCheck_afterAutomaticLaunchCheck_refetches() = runTest {
        val checker = FakeChecker(UpdateCheckResult.UpToDate)
        val cache = UpdateCheckCache()
        val launchVm = UpdateViewModel(checker, FakeInstaller(), cache)
        val meVm = UpdateViewModel(checker, FakeInstaller(), cache)
        launchVm.checkForUpdate()
        advanceUntilIdle()

        meVm.manualCheck()
        advanceUntilIdle()

        assertThat(checker.calls).isEqualTo(2)
        assertThat(meVm.state.value).isEqualTo(UpdateUiState.UpToDate)
    }

    @Test
    fun manualCheck_afterPreviousManualCheck_refetches() = runTest {
        val checker = FakeChecker(UpdateCheckResult.UpdateAvailable(release))
        val vm = UpdateViewModel(checker, FakeInstaller(), UpdateCheckCache())
        vm.manualCheck()
        advanceUntilIdle()
        vm.dismissDialog()

        vm.manualCheck()
        advanceUntilIdle()

        assertThat(checker.calls).isEqualTo(2)
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Available(release))
    }

    @Test
    fun manualCheck_afterFailure_refetches() = runTest {
        val checker = FakeChecker(UpdateCheckResult.CheckFailed(R.string.update_error_dns))
        val vm = UpdateViewModel(checker, FakeInstaller(), UpdateCheckCache())
        vm.manualCheck()
        advanceUntilIdle()
        assertThat(vm.state.value).isEqualTo(UpdateUiState.Notice(R.string.update_error_dns))

        // The failure was not cached; a retry fetches again and can recover.
        checker.result = UpdateCheckResult.UpToDate
        vm.manualCheck()
        advanceUntilIdle()

        assertThat(checker.calls).isEqualTo(2)
        assertThat(vm.state.value).isEqualTo(UpdateUiState.UpToDate)
    }
}
