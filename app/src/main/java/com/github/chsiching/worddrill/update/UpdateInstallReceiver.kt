package com.github.chsiching.worddrill.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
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
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val page = intent.getParcelableExtra<Intent>(EXTRA_INTENT) ?: return
                val appContext = context.applicationContext
                val open = { appContext.startActivity(page.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                // The flow drops an event nobody collects, for example when the system delivered
                // this broadcast into a fresh process. Then the page opens from here.
                if (InstallResults.events.subscriptionCount.value == 0) {
                    open()
                } else {
                    InstallResults.events.tryEmit(InstallEvent.NeedsUser(open))
                }
            }

            PackageInstaller.STATUS_SUCCESS -> Unit

            else -> InstallResults.events.tryEmit(InstallEvent.Failed)
        }
    }

    companion object {
        const val ACTION = "com.github.chsiching.worddrill.UPDATE_INSTALL_RESULT"

        /** `PackageInstaller.EXTRA_INTENT`, which the SDK does not expose. It carries the page the
         *  user has to see. */
        private const val EXTRA_INTENT = "android.content.pm.extra.INTENT"
    }
}
