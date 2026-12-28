// Colossus TV. GPL-3.0.
package app.tiviate.data.update

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.profileinstaller.ProfileInstaller
import app.tiviate.TiviateApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/** Ordinary APK viewers do not pass a .dm file. Stage the profile on update even
 * if the UI stays closed. AndroidX also handles first launch and retries, using
 * the package update time to skip work already completed for this version. */
class ProfileUpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        val app = context.applicationContext as? TiviateApp ?: return
        val pending = goAsync()
        app.graph.appScope.launch(Dispatchers.IO) {
            try {
                ProfileInstaller.writeProfile(app, { it.run() }, object : ProfileInstaller.DiagnosticsCallback {
                    override fun onDiagnosticReceived(code: Int, data: Any?) = Unit
                    override fun onResultReceived(code: Int, data: Any?) {
                        Log.i("ColossusProfile", "Profile installer result $code")
                    }
                })
            } catch (_: Exception) {
                Log.w("ColossusProfile", "Profile staging deferred to startup")
            }
        }.invokeOnCompletion { pending.finish() }
    }
}
