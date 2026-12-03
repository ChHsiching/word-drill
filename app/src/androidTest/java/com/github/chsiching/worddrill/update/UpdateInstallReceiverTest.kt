package com.github.chsiching.worddrill.update

import android.content.Intent
import android.content.pm.PackageInstaller
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.common.truth.Truth.assertThat
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeoutOrNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The system's install-result broadcast, sent as the system sends it. A
 * STATUS_PENDING_USER_ACTION broadcast carries the page in Intent.EXTRA_INTENT; read under any
 * other key the page is null and the update waits at 正在安装 for ever, which is what a HyperOS
 * phone did on 2026-12-03 (ADR 0007).
 */
@RunWith(AndroidJUnit4::class)
class UpdateInstallReceiverTest {

    private val context = InstrumentationRegistry.getInstrumentation().targetContext

    private fun eventAfter(
        matches: (InstallEvent) -> Boolean,
        send: () -> Unit,
    ): InstallEvent? = runBlocking {
        val seen = CompletableDeferred<InstallEvent>()
        val collector = launch(Dispatchers.Default) {
            InstallResults.events.collect { if (matches(it)) seen.complete(it) }
        }
        InstallResults.events.subscriptionCount.first { it > 0 }
        send()
        val event = withTimeoutOrNull(5_000) { seen.await() }
        collector.cancel()
        event
    }

    private fun sendResult(vararg extras: Pair<String, Any>) {
        val intent = Intent(context, UpdateInstallReceiver::class.java)
            .setAction(UpdateInstallReceiver.ACTION)
        extras.forEach { (key, value) ->
            when (value) {
                is Int -> intent.putExtra(key, value)
                is String -> intent.putExtra(key, value)
                is Intent -> intent.putExtra(key, value)
            }
        }
        context.sendBroadcast(intent)
    }

    @Test
    fun pendingUserAction_thePageTheSystemSentReachesTheApp() {
        val page = Intent("android.content.pm.action.CONFIRM_INSTALL").setPackage(context.packageName)
        val event = eventAfter({ it is InstallEvent.NeedsUser }) {
            sendResult(
                PackageInstaller.EXTRA_STATUS to PackageInstaller.STATUS_PENDING_USER_ACTION,
                Intent.EXTRA_INTENT to page,
            )
        }
        assertThat(event).isInstanceOf(InstallEvent.NeedsUser::class.java)
    }

    @Test
    fun pendingUserActionWithoutAPage_failsInsteadOfWaiting() {
        val event = eventAfter({ it is InstallEvent.Failed }) {
            sendResult(PackageInstaller.EXTRA_STATUS to PackageInstaller.STATUS_PENDING_USER_ACTION)
        }
        assertThat(event).isEqualTo(InstallEvent.Failed)
    }

    @Test
    fun failure_reachesTheAppAsFailed() {
        val event = eventAfter({ it is InstallEvent.Failed }) {
            sendResult(
                PackageInstaller.EXTRA_STATUS to PackageInstaller.STATUS_FAILURE,
                PackageInstaller.EXTRA_STATUS_MESSAGE to "INSTALL_FAILED_ABORTED: Permission denied",
            )
        }
        assertThat(event).isEqualTo(InstallEvent.Failed)
    }
}
