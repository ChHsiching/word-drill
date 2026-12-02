package com.github.chsiching.worddrill.update

import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.runBlocking

/** The installer edge for instrumented tests. It records the download, keeps the callbacks so a
 *  test can play the download's progress, and lets a test report as the system would. */
class FakeApkInstaller(var canInstall: Boolean = true) : ApkInstaller {
    val downloads = mutableListOf<Pair<String, String>>()
    private val events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 4)
    var onProgress: ((Float?) -> Unit)? = null
    var onInstalling: (() -> Unit)? = null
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
        this.onProgress = onProgress
        this.onInstalling = onInstalling
    }

    override fun cancelDownload() {
        cancelled++
    }

    /** The system reports something about the install step. */
    fun systemReports(event: InstallEvent) = runBlocking { events.emit(event) }
}
