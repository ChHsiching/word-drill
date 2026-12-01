package com.github.chsiching.worddrill.update

import android.content.Context
import android.os.Environment
import androidx.core.content.FileProvider
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The installer hands the downloaded APK to the system through the FileProvider the manifest
 *  declares. The authority is spelled in the manifest and in the code, and on 0.3.0 and 0.3.1
 *  the two spellings differed, so every in-app update crashed once the download had finished.
 *  This test runs the real lookup against the installed manifest and path list. */
@RunWith(AndroidJUnit4::class)
class ApkFileProviderTest {

    @Test
    fun downloadedApk_getsAContentUriUnderTheManifestAuthority() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val apk = File(context.getExternalFilesDir(Environment.DIRECTORY_DOWNLOADS), "worddrill-probe.apk")

        val uri = FileProvider.getUriForFile(context, FILE_PROVIDER_AUTHORITY, apk)

        assertThat(uri.scheme).isEqualTo("content")
        assertThat(uri.authority).isEqualTo(FILE_PROVIDER_AUTHORITY)
    }
}
