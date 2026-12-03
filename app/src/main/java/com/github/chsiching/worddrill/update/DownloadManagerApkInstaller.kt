package com.github.chsiching.worddrill.update

import android.app.DownloadManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.github.chsiching.worddrill.R
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.withContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.io.File
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Real [ApkInstaller]. The DownloadManager fetches the APK into the app's external files dir,
 * where no storage permission is needed, and reports progress in its notification. While it
 * runs, the downloaded share is polled for the update dialog. When the download has finished,
 * the APK is written into a PackageInstaller session and committed, which the system honours
 * without asking for an app that updates itself with the install permission, except on
 * HyperOS, which asks first (ADR 0007).
 */
@Singleton
class DownloadManagerApkInstaller @Inject constructor(
    @ApplicationContext private val context: Context,
) : ApkInstaller {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override val installEvents: SharedFlow<InstallEvent> = InstallResults.events

    private var downloadId: Long = -1
    private var completionReceiver: BroadcastReceiver? = null
    private var progressJob: Job? = null
    private var callbacks: Callbacks? = null

    private class Callbacks(
        val onProgress: (Float?) -> Unit,
        val onInstalling: () -> Unit,
        val onFailed: () -> Unit,
    )

    override fun canInstallApk(): Boolean = context.packageManager.canRequestPackageInstalls()

    override fun downloadAndInstall(
        apkUrl: String,
        version: String,
        onProgress: (Float?) -> Unit,
        onInstalling: () -> Unit,
        onFailed: () -> Unit,
    ) {
        cancelDownload()
        val request = DownloadManager.Request(Uri.parse(apkUrl))
            .setTitle(context.getString(R.string.update_notification_title, version))
            .setMimeType(APK_MIME)
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(
                context,
                Environment.DIRECTORY_DOWNLOADS,
                "worddrill-$version.apk",
            )
        val manager = context.getSystemService(DownloadManager::class.java) ?: return onFailed()
        val id = manager.enqueue(request)
        downloadId = id
        callbacks = Callbacks(onProgress, onInstalling, onFailed)

        val receiver = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                if (intent.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
                if (intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) != id) return
                unregisterCompletionReceiver()
                progressJob?.cancel()
                val current = callbacks
                // The status read and the session run off the main thread; the callbacks only
                // set state, which is safe from any thread.
                scope.launch(Dispatchers.IO) {
                    val apk = localFileOf(id)
                    if (current != null && apk != null && queryStatus(id) == DownloadManager.STATUS_SUCCESSFUL) {
                        current.onProgress(1f)
                        current.onInstalling()
                        // Android 12 and later install the session without asking; older
                        // versions get the system's own installer page.
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) installSession(apk)
                        else openInstallerPage(apk)
                    } else {
                        current?.onFailed()
                    }
                }
            }
        }
        completionReceiver = receiver
        // The completion broadcast comes from the download provider, another uid, so the
        // receiver has to be exported. Registered not exported, the system drops the broadcast
        // without a word on Android 14 and later: the download finishes and nothing happens.
        ContextCompat.registerReceiver(
            context,
            receiver,
            IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE),
            ContextCompat.RECEIVER_EXPORTED,
        )
        progressJob = scope.launch {
            while (isActive) {
                val share = withContext(Dispatchers.IO) { downloadedShare(id) }
                callbacks?.onProgress(share)
                delay(PROGRESS_PERIOD_MS)
            }
        }
    }

    override fun cancelDownload() {
        progressJob?.cancel()
        progressJob = null
        unregisterCompletionReceiver()
        if (downloadId != -1L) {
            context.getSystemService(DownloadManager::class.java)?.remove(downloadId)
            downloadId = -1L
        }
        callbacks = null
    }

    /** Writes the downloaded package into an install session and commits it. The system
     *  replaces the app when it succeeds and reports through [UpdateInstallReceiver] when it
     *  refuses. Android 12 and later carry the session out without asking, because this app
     *  updates itself and holds the install permission. */
    private fun installSession(apk: File) {
        val installer = context.packageManager.packageInstaller
        var sessionId = -1
        try {
            val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
            params.setAppPackageName(context.packageName)
            if (installsWithoutAsking(Build.MANUFACTURER, Build.VERSION.SDK_INT)) {
                params.setRequireUserAction(PackageInstaller.SessionParams.USER_ACTION_NOT_REQUIRED)
            }
            sessionId = installer.createSession(params)
            installer.openSession(sessionId).use { session ->
                session.openWrite("apk", 0, apk.length()).use { out ->
                    apk.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val result = Intent(context, UpdateInstallReceiver::class.java)
                    .setAction(UpdateInstallReceiver.ACTION)
                // Before Android 12 a PendingIntent is mutable without the flag, and the flag
                // bit does not exist there: passing it throws.
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                    (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0)
                val sender = PendingIntent.getBroadcast(
                    context,
                    sessionId,
                    result,
                    flags,
                )
                session.commit(sender.intentSender)
            }
        } catch (e: Exception) {
            android.util.Log.e("WordDrillUpdate", "install session failed", e)
            // A session left open would hold its staged bytes until the device restarts.
            if (sessionId != -1) runCatching { installer.abandonSession(sessionId) }
            InstallResults.events.tryEmit(InstallEvent.Failed)
        }
    }

    /** The Android 8 to 11 install path: the system's own installer page, opened on the
     *  downloaded file. This is the standard mechanism before the install session could skip
     *  the confirmation, and the page's Update button replaces the app. */
    private fun openInstallerPage(apk: File) {
        try {
            val contentUri = androidx.core.content.FileProvider.getUriForFile(
                context, FILE_PROVIDER_AUTHORITY, apk,
            )
            context.startActivity(
                Intent(Intent.ACTION_VIEW)
                    .setDataAndType(contentUri, APK_MIME)
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    // Broadcast context: the install page must not need our task stack.
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            )
            InstallResults.events.tryEmit(InstallEvent.SystemPageOpened)
        } catch (e: Exception) {
            android.util.Log.e("WordDrillUpdate", "opening the installer page failed", e)
            InstallResults.events.tryEmit(InstallEvent.Failed)
        }
    }

    private fun queryStatus(id: Long): Int {
        val manager = context.getSystemService(DownloadManager::class.java)
        val query = DownloadManager.Query().setFilterById(id)
        manager?.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                return cursor.getInt(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
            }
        }
        return DownloadManager.STATUS_FAILED
    }

    private fun localFileOf(id: Long): File? {
        val manager = context.getSystemService(DownloadManager::class.java)
        val query = DownloadManager.Query().setFilterById(id)
        manager?.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val uri = Uri.parse(
                    cursor.getString(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_LOCAL_URI))
                )
                return File(uri.path ?: return null)
            }
        }
        return null
    }

    /** The downloaded share of the running download, or null while the size is unknown. */
    private fun downloadedShare(id: Long): Float? {
        val manager = context.getSystemService(DownloadManager::class.java) ?: return null
        val query = DownloadManager.Query().setFilterById(id)
        manager.query(query)?.use { cursor ->
            if (cursor.moveToFirst()) {
                val done = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_BYTES_DOWNLOADED_SO_FAR))
                val total = cursor.getLong(cursor.getColumnIndexOrThrow(DownloadManager.COLUMN_TOTAL_SIZE_BYTES))
                if (total > 0) return (done.toDouble() / total).toFloat().coerceIn(0f, 1f)
            }
        }
        return null
    }

    private fun unregisterCompletionReceiver() {
        completionReceiver?.let { context.unregisterReceiver(it) }
        completionReceiver = null
    }

    companion object {
        private const val APK_MIME = "application/vnd.android.package-archive"

        /** The authority the manifest declares for the installer's file provider, used below Android 12. */
        private const val FILE_PROVIDER_AUTHORITY = "com.github.chsiching.worddrill.fileprovider"
        private const val PROGRESS_PERIOD_MS = 500L

        /** Intent for the unknown-app-sources settings page of this app. */
        fun installPermissionIntent(context: Context): Intent =
            Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}"),
            )
    }
}

/**
 * Whether the system carries the install out without asking the user. HyperOS fails a session
 * committed that way by an installer it has not allowlisted, with INSTALL_FAILED_ABORTED from
 * PKMSImpl.assertCallerAndPackage, so there the system asks first (ADR 0007, amendment of
 * 2026-12-03).
 */
internal fun installsWithoutAsking(manufacturer: String, sdkInt: Int): Boolean =
    sdkInt >= Build.VERSION_CODES.S && !manufacturer.equals("Xiaomi", ignoreCase = true)
