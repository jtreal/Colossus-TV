// Colossus TV. GPL-3.0.
package app.tiviate.data.update

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import app.tiviate.BuildConfig
import app.tiviate.TiviateApp
import app.tiviate.TiviateActivity
import app.tiviate.R
import app.tiviate.ui.components.UpdatePrompt
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.first
import java.util.concurrent.TimeUnit

class ReleaseAlerts(private val ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params) {
    override suspend fun doWork():Result {
        val graph=(ctx.applicationContext as TiviateApp).graph
        val settings=graph.settings.settings.first()
        if(!BuildConfig.SELF_UPDATE || !settings.checkUpdates || !enabled(ctx)) return Result.success()
        val release=UpdateChecker.latest(graph.http) ?: return Result.success()
        val nm=ctx.getSystemService(NotificationManager::class.java)
        if(!enabled(ctx) || !graph.settings.latest.checkUpdates || !nm.areNotificationsEnabled() ||
            !UpdateChecker.shouldOffer(release.version,BuildConfig.VERSION_NAME,settings.skippedUpdate) ||
            prefs(ctx).getString("shown",null)==release.version) return Result.success()
        if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(NotificationChannel(NAME,"App updates",NotificationManager.IMPORTANCE_DEFAULT))
        val intent=Intent(ctx,TiviateActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        val launch=PendingIntent.getActivity(ctx,ID,intent,PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val notes=app.tiviate.ui.components.plainNotes(release.notes).take(600)
        val note=NotificationCompat.Builder(ctx,NAME).setSmallIcon(R.drawable.colossus_mark)
            .setContentTitle("Colossus TV ${release.version} available")
            .setContentText("Open to review and install").setStyle(NotificationCompat.BigTextStyle().bigText(notes))
            .setContentIntent(launch).setAutoCancel(true).build()
        try {
            nm.notify(ID,note)
            prefs(ctx).edit().putString("shown",release.version).putBoolean("pending",true).apply()
        } catch(_:SecurityException) { /* User disabled notifications during the check. */ }
        return Result.success()
    }

    companion object {
        private const val NAME="colossus-update-alerts"
        private const val ID=63812
        private fun prefs(c:Context)=c.getSharedPreferences(NAME,0)
        fun enabled(c:Context)=prefs(c).getBoolean("enabled",false)
        fun configure(c:Context,enabled:Boolean) {
            if(!BuildConfig.SELF_UPDATE) return
            prefs(c).edit().putBoolean("enabled",enabled).apply()
            val manager=WorkManager.getInstance(c)
            if(enabled) {
                val request=PeriodicWorkRequestBuilder<ReleaseAlerts>(1,TimeUnit.DAYS)
                    .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()).build()
                manager.enqueueUniquePeriodicWork(NAME,ExistingPeriodicWorkPolicy.KEEP,request)
            } else {
                manager.cancelUniqueWork(NAME)
                c.getSystemService(NotificationManager::class.java).cancel(ID)
                prefs(c).edit().remove("pending").remove("shown").apply()
            }
        }
        fun review(c:Context) {
            if(!BuildConfig.SELF_UPDATE || !enabled(c) || !prefs(c).getBoolean("pending",false)) return
            val graph=(c.applicationContext as TiviateApp).graph
            prefs(c).edit().remove("pending").apply()
            c.getSystemService(NotificationManager::class.java).cancel(ID)
            graph.appScope.launch {
                val s=graph.settings.settings.first()
                if(!s.checkUpdates) return@launch
                val release=UpdateChecker.latest(graph.http) ?: return@launch
                if(UpdateChecker.shouldOffer(release.version,BuildConfig.VERSION_NAME,s.skippedUpdate) && enabled(c))
                    withContext(Dispatchers.Main) {UpdatePrompt.release=release}
            }
        }
    }
}
