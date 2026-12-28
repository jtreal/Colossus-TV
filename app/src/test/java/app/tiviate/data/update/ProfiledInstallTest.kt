package app.tiviate.data.update

import android.app.Application
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class ProfiledInstallTest {
    @get:Rule val folder = TemporaryFolder()
    private val app: Application get() = ApplicationProvider.getApplicationContext()

    private fun apk(vararg profiles: Pair<String, ByteArray>): File = folder.newFile().also { file ->
        ZipOutputStream(file.outputStream()).use { out ->
            for ((name, content) in profiles) {
                out.putNextEntry(ZipEntry("assets/colossus-profiles/$name"))
                out.write(content)
                out.closeEntry()
            }
        }
    }

    @Test fun usesTheIncomingApksApiRange() {
        val p = byteArrayOf(10)
        val s = byteArrayOf(15)
        val input = apk("28-30.dm" to p, "31-2147483647.dm" to s)
        for (api in 24..27) assertNull(ProfiledInstall.metadata(input, api))
        for (api in 28..30) assertArrayEquals(p, ProfiledInstall.metadata(input, api))
        for (api in 31..36) assertArrayEquals(s, ProfiledInstall.metadata(input, api))
    }

    @Test fun missingAmbiguousAndOversizedMetadataFallBackToNormalInstallation() {
        val valid = byteArrayOf(10)
        assertNull(ProfiledInstall.metadata(apk(), 30))
        assertNull(ProfiledInstall.metadata(apk("28-30.dm" to valid, "30-31.dm" to valid), 30))
        assertNull(ProfiledInstall.metadata(apk("28-30.dm" to byteArrayOf()), 30))
        assertNull(ProfiledInstall.metadata(apk("28-30.dm" to ByteArray(2_097_153)), 30))
        assertNull(ProfiledInstall.metadata(apk("../28-30.dm" to valid, "28-30.dm.zip" to valid), 30))
    }

    @Test fun legacyAndBrokenApksDoNotCreateSessions() = runBlocking {
        val installer = app.packageManager.packageInstaller
        val before = installer.mySessions.size
        assertFalse(ProfiledInstall.tryInstall(app, apk()))
        assertFalse(ProfiledInstall.tryInstall(app, folder.newFile()))
        assertEquals(before, installer.mySessions.size)
    }

    private fun simulateCallback(status: Int, prompt: Intent? = null): Result<Boolean> = runBlocking {
        val installer = app.packageManager.packageInstaller
        val before = installer.mySessions.map { it.sessionId }
        val input = apk("31-2147483647.dm" to byteArrayOf(15))
        val job = async { runCatching { ProfiledInstall.tryInstall(app, input) } }
        val id = withTimeout(5000) {
            while (installer.mySessions.none { it.sessionId !in before }) {
                check(!job.isCompleted) { "No session created" }
                delay(10)
            }
            installer.mySessions.first { it.sessionId !in before }.sessionId
        }
        val callback = Intent("app.tiviate.PROFILE_INSTALL.${id+1}")
            .putExtra(PackageInstaller.EXTRA_SESSION_ID, id)
            .putExtra(PackageInstaller.EXTRA_STATUS, status)
        if (prompt != null) callback.putExtra(Intent.EXTRA_INTENT, prompt)
        val receiver = InstallStatusReceiver()
        receiver.onReceive(app, callback)
        delay(80)
        assertFalse(job.isCompleted)
        receiver.onReceive(app, callback.setAction("app.tiviate.PROFILE_INSTALL.$id"))
        withTimeout(5000) {
            while (!job.isCompleted) {
                shadowOf(Looper.getMainLooper()).idle()
                delay(10)
            }
            job.await()
        }
    }

    @Test fun onlyTheMatchingSessionCanCompleteTheRequest() {
        assertTrue(simulateCallback(PackageInstaller.STATUS_SUCCESS).getOrThrow())
    }

    @Test fun installerCallbackUsesTheForegroundQueue() {
        assertTrue(simulateCallback(PackageInstaller.STATUS_SUCCESS).getOrThrow())
        // Check the PendingIntent actually supplied to PackageInstaller, not a synthetic reply.
        val sent = shadowOf(app).broadcastIntents.single {
            it.component?.className == InstallStatusReceiver::class.java.name
        }
        assertEquals(app.packageName, sent.component?.packageName)
        assertTrue(sent.flags and Intent.FLAG_RECEIVER_FOREGROUND != 0)
    }

    @Test fun opensTheSystemConfirmationExactlyOnce() {
        val prompt = Intent("test.confirm.install")
        assertTrue(simulateCallback(PackageInstaller.STATUS_PENDING_USER_ACTION, prompt).getOrThrow())
        val started = shadowOf(app).nextStartedActivity
        assertEquals(prompt.action, started.action)
        assertTrue(started.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        assertNull(shadowOf(app).nextStartedActivity)
    }

    @Test fun malformedPromptAllowsFallbackButBlockedInstallDoesNotRetry() {
        assertFalse(simulateCallback(PackageInstaller.STATUS_PENDING_USER_ACTION).getOrThrow())
        assertTrue(simulateCallback(PackageInstaller.STATUS_FAILURE_BLOCKED).exceptionOrNull() is IllegalStateException)
        assertNull(shadowOf(app).nextStartedActivity)
    }
}
