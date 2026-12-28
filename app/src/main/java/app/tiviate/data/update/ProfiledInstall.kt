// Colossus TV. GPL-3.0.
package app.tiviate.data.update

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.content.pm.PackageInstaller.SessionParams
import android.os.Build
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import java.io.InputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.zip.ZipFile

/** Dex metadata belongs to the incoming APK, never to the version running the updater.
 * The hash, package name, version and signer have already been checked by UpdateChecker.
 */
internal object ProfiledInstall {
    private val path = Regex("""assets/colossus-profiles/([0-9]+)-([0-9]+)\.dm""")
    private val waiting = ConcurrentHashMap<Int, CompletableDeferred<Intent>>()

    internal fun metadata(apk: File, sdk: Int): ByteArray? {
        if (sdk < 28) return null
        return ZipFile(apk).use { zip ->
            val match = zip.entries().asSequence().singleOrNull { entry ->
                val parts = path.matchEntire(entry.name)?.groupValues ?: return@singleOrNull false
                val first = parts[1].toIntOrNull() ?: return@singleOrNull false
                val last = parts[2].toIntOrNull() ?: return@singleOrNull false
                sdk in first..last && first >= 28
            } ?: return null
            if (match.size !in 1L..2_097_152L) return null
            zip.getInputStream(match).use { input ->
                val bytes = ByteArray(match.size.toInt())
                java.io.DataInputStream(input).readFully(bytes)
                bytes.takeIf { input.read() == -1 }
            }
        }
    }

    internal fun deliver(intent: Intent) {
        val id = intent.getIntExtra(PackageInstaller.EXTRA_SESSION_ID, -1)
        if (intent.action != "app.tiviate.PROFILE_INSTALL.$id") return
        waiting[id]?.complete(intent)
    }

    private suspend fun write(session: PackageInstaller.Session, name: String, length: Long, input: InputStream) {
        val context = currentCoroutineContext()
        session.openWrite(name, 0, length).use { out ->
            val buffer = ByteArray(65536)
            var count = 0L
            while (true) {
                context.ensureActive()
                val n = input.read(buffer)
                if (n < 0) break
                out.write(buffer, 0, n)
                count += n
            }
            check(count == length)
            session.fsync(out)
        }
    }

    /** Wait for the first installer callback, not for the user to decide. The dialog
     * that started the install owns the confirmation, even on recent Android versions. */
    private enum class Outcome { OPENED, FALLBACK, DECLINED }

    private suspend fun stage(context: Context, apk: File, profile: ByteArray): Outcome {
        val installer = context.packageManager.packageInstaller
        val params = SessionParams(SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
            setSize(apk.length() + profile.size)
            if (Build.VERSION.SDK_INT >= 31) setRequireUserAction(SessionParams.USER_ACTION_REQUIRED)
        }
        val id = installer.createSession(params)
        val result = CompletableDeferred<Intent>()
        var handedOff = false
        try {
            waiting[id] = result
            // PackageInstaller supplies the status and the confirmation Intent. The
            // mutable callback is explicit, private to this app and unique per session.
            val callback = Intent(context, InstallStatusReceiver::class.java)
                .setAction("app.tiviate.PROFILE_INSTALL.$id")
                // The user is waiting for confirmation. A backed-up Fire OS background
                // broadcast queue can otherwise delay this callback past the timeout.
                .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            val flags = if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
            val reply = PendingIntent.getBroadcast(context, id, callback, flags)
            installer.openSession(id).use { session ->
                apk.inputStream().use { write(session, "base.apk", apk.length(), it) }
                profile.inputStream().use { write(session, "base.dm", profile.size.toLong(), it) }
                currentCoroutineContext().ensureActive()
                session.commit(reply.intentSender)
            }
            val status = withTimeoutOrNull(30_000) { result.await() } ?: return Outcome.FALLBACK
            return when (status.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
                PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                    @Suppress("DEPRECATION")
                    val prompt = status.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return Outcome.FALLBACK
                    withContext(Dispatchers.Main.immediate) {
                        context.startActivity(prompt.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        handedOff = true
                    }
                    Outcome.OPENED
                }
                PackageInstaller.STATUS_SUCCESS -> {
                    handedOff = true
                    Outcome.OPENED
                }
                // Never prompt a second time after cancellation or a policy decision.
                PackageInstaller.STATUS_FAILURE_ABORTED, PackageInstaller.STATUS_FAILURE_BLOCKED -> Outcome.DECLINED
                else -> Outcome.FALLBACK
            }
        } finally {
            waiting.remove(id)
            if (!handedOff) runCatching { installer.abandonSession(id) }
        }
    }

    /** False means the normal system APK installer should handle this device. */
    suspend fun tryInstall(context: Context, apk: File): Boolean {
        if (Build.VERSION.SDK_INT < 28) return false
        val outcome = try {
            withContext(Dispatchers.IO) {
                val profile = metadata(apk, Build.VERSION.SDK_INT) ?: return@withContext Outcome.FALLBACK
                stage(context, apk, profile)
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            Outcome.FALLBACK
        }
        check(outcome != Outcome.DECLINED)
        return outcome == Outcome.OPENED
    }
}

/** Only the OS callback for an outstanding session can wake the waiting update dialog. */
class InstallStatusReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = ProfiledInstall.deliver(intent)
}
