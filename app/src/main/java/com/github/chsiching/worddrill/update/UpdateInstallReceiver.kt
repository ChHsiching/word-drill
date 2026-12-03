package com.github.chsiching.worddrill.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.util.Log
import kotlinx.coroutines.flow.MutableSharedFlow

/**
 * Install results on their way from [UpdateInstallReceiver] to the view model. The system
 * creates the receiver, so it cannot be injected and posts here instead.
 */
object InstallResults {
    val events = MutableSharedFlow<InstallEvent>(extraBufferCapacity = 4)
}

/**
 * Takes the result of the install session. Declared in the manifest and started by the system
 * with the status of the session this app committed. On success the app is being replaced and
 * nothing is left to do.
 */
class UpdateInstallReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)
        when (status) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                // Intent.EXTRA_INTENT carries the page the user has to see. Any other key
                // reads null and the update waits at 正在安装 for ever (ADR 0007).
                val page = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT)
                if (page == null) {
                    Log.w(TAG, "the system asked for the user but sent no page")
                    InstallResults.events.tryEmit(InstallEvent.Failed)
                    return
                }
                val appContext = context.applicationContext
                val open: () -> Unit = {
                    try {
                        appContext.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                    } catch (e: Exception) {
                        // An OEM installer without the confirmation page (MIUI before 12.5 had
                        // none) leaves the update failed rather than crashing here.
                        Log.w(TAG, "the install confirmation page did not open", e)
                        InstallResults.events.tryEmit(InstallEvent.Failed)
                    }
                }
                // The flow drops an event nobody collects, for example when the system delivered
                // this broadcast into a fresh process. Then the page opens from here.
                if (InstallResults.events.subscriptionCount.value == 0) {
                    open()
                } else {
                    InstallResults.events.tryEmit(InstallEvent.NeedsUser(open))
                }
            }

            PackageInstaller.STATUS_SUCCESS -> Unit

            else -> {
                // The status message says why, for example HyperOS's
                // INSTALL_FAILED_ABORTED: Permission denied.
                Log.w(
                    TAG,
                    "install failed: status=$status message=" +
                        intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE),
                )
                InstallResults.events.tryEmit(InstallEvent.Failed)
            }
        }
    }

    companion object {
        private const val TAG = "WordDrillUpdate"

        const val ACTION = "com.github.chsiching.worddrill.UPDATE_INSTALL_RESULT"
    }
}
