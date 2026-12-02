package com.github.chsiching.worddrill.update

import kotlinx.coroutines.flow.SharedFlow

/** What became of the install step once the package was handed to the system. */
sealed interface InstallEvent {
    /** The system wants the user before it installs; [open] shows the system's page. */
    data class NeedsUser(val open: () -> Unit) : InstallEvent

    /** The system refused the package. */
    data object Failed : InstallEvent

    /** Android 8 to 11: the system's installer page opened. The dialog closes; the page owns
     *  the outcome. */
    data object SystemPageOpened : InstallEvent
}

/**
 * The download and install edge consumed by [UpdateViewModel]. Fakes cover it in tests without
 * the network, the system downloader or the package installer.
 */
interface ApkInstaller {
    /** Whether the system lets this app install packages. */
    fun canInstallApk(): Boolean

    /** What the system reports about the install step, as it reports it. */
    val installEvents: SharedFlow<InstallEvent>

    /**
     * Downloads the APK through the system downloader and hands it to the system once the
     * download has finished. [onProgress] gets the downloaded share, `null` while the size is
     * unknown. [onInstalling] runs when the package goes to the system. [onFailed] runs when
     * the download fails. The install step reports through [installEvents].
     */
    fun downloadAndInstall(
        apkUrl: String,
        version: String,
        onProgress: (Float?) -> Unit,
        onInstalling: () -> Unit,
        onFailed: () -> Unit,
    )

    /** Removes a running download. Nothing more is reported for it. */
    fun cancelDownload()
}
