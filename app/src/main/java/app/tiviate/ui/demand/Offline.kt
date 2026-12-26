// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.*
import app.tiviate.R
import app.tiviate.TiviateApp
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

internal data class OfflineItem(
    val id:String,val profile:Long,val ref:Title,val option:SaveOption,val generation:String,
    val state:String="Queued",val bytes:Long=0,val total:Long=-1,val validator:String="",val note:String=""
) {
    fun json()=JSONObject().put("id",id).put("profile",profile).put("ref",ref.json()).put("file",option.json())
        .put("generation",generation).put("state",state).put("bytes",bytes).put("total",total)
        .put("validator",validator).put("note",note)
    fun file(ctx:Context,ext:String="media")=File(File(ctx.filesDir,"offline"),"$id.$ext")
    val active get()=state=="Queued" || state=="Downloading" || state=="Waiting for Wi-Fi"
    val ready get()=state=="Downloaded"
    override fun toString()="OfflineItem($state)"
}

internal fun Title.downloadsFor(s:Source):List<SaveOption> = when {
    kind!="play" -> emptyList()
    s.kind=="jellyfin" && itemId!=null -> listOf(SaveOption("Original",""))
    s.kind=="catalog" -> options
    else -> emptyList()
}

/** Only opaque ids go in WorkManager. Titles, account references and URLs stay in the encrypted index. */
internal class Offline(private val ctx:Context) {
    private val box=ShelfStore(ctx)
    private val slot="offline-v1"
    private val wm get()=WorkManager.getInstance(ctx)
    private fun read()=box.readPrivate(slot)?.optJSONArray("files").rows().map { j ->
        val o=j.getJSONObject("file")
        OfflineItem(j.getString("id"),j.getLong("profile"),storedTitle(j.getJSONObject("ref")),
            SaveOption(o.getString("label"),o.getString("url"),o.optString("sub")),
            j.getString("generation"),j.getString("state"),j.getLong("bytes"),j.getLong("total"),
            j.optString("validator"),j.optString("note"))
    }
    private fun write(rows:List<OfflineItem>) {
        box.writePrivate(slot,JSONObject().put("files",JSONArray(rows.map{it.json()})))
        changes.value++
    }
    suspend fun all()=withContext(Dispatchers.IO){synchronized(lock){read()}}
    suspend fun enqueue(profile:Long,ref:Title,choice:SaveOption) = withContext(Dispatchers.IO) {
        val id=digest("$profile|${ref.key}")
        val item=synchronized(lock) {
            val rows=read()
            val old=rows.find {it.id==id}
            if(old?.active==true || old?.ready==true) return@withContext
            if(old!=null && old.option!=choice) old.file(ctx,"part").delete()
            val next=OfflineItem(id,profile,ref,choice,UUID.randomUUID().toString(),
                bytes=old?.takeIf{it.option==choice}?.bytes ?: 0,validator=old?.takeIf{it.option==choice}?.validator.orEmpty())
            write(rows.filterNot {it.id==id}+next)
            next
        }
        val req=OneTimeWorkRequestBuilder<OfflineWorker>().setConstraints(Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED).setRequiresStorageNotLow(true).build())
            .setInputData(workDataOf("id" to id,"generation" to item.generation))
            .addTag("offline-$id").build()
        wm.enqueueUniqueWork("offline-queue",ExistingWorkPolicy.APPEND_OR_REPLACE,req)
        Unit
    }
    /** Pausing a single row must never cancel the rest of the queue. */
    suspend fun stop(item:OfflineItem,delete:Boolean)=withContext(Dispatchers.IO) {
        synchronized(lock) {
            val rows=read()
            val current=rows.find { it.id==item.id && it.generation==item.generation } ?: return@synchronized
            if(!delete && !current.active) return@synchronized
            if(delete) {
                listOf("media","part","vtt","tmp").forEach { item.file(ctx,it).delete() }
                write(rows.filterNot { it.id==item.id })
            } else write(rows.map{if(it.id==item.id) current.copy(state="Paused") else it})
            activeCalls.remove(item.generation)?.cancel()
        }
    }
    suspend fun removeSource(id:String) {
        all().filter { it.ref.source==id }.forEach { stop(it,true) }
    }
    suspend fun deleteWatched(profile:Long,ref:Title) {
        all().firstOrNull { it.profile==profile && it.ref.key==ref.key && it.ready }?.let { stop(it,true) }
    }
    fun change(item:OfflineItem,commit:()->Unit={})=synchronized(lock) {
        val rows=read()
        val i=rows.indexOfFirst { it.id==item.id && it.generation==item.generation && it.active }
        if(i<0) false else {
            commit()
            write(rows.toMutableList().also{it[i]=item})
            true
        }
    }
    companion object {
        val changes=MutableStateFlow(0L)
        val activeCalls=java.util.concurrent.ConcurrentHashMap<String,okhttp3.Call>()
        private val lock=Any()
        val serial=Mutex()
    }
}

class OfflineWorker(private val ctx:Context,params:WorkerParameters):CoroutineWorker(ctx,params) {
    private val files=Offline(ctx)
    private fun foreground():ForegroundInfo {
        val nm=ctx.getSystemService(NotificationManager::class.java)
        if(Build.VERSION.SDK_INT>=26) nm.createNotificationChannel(NotificationChannel("offline","Downloads",NotificationManager.IMPORTANCE_LOW))
        val note=NotificationCompat.Builder(ctx,"offline").setSmallIcon(R.drawable.colossus_mark)
            .setContentTitle("Colossus TV").setContentText("Saving a video for offline viewing")
            .setProgress(0,0,true).setOngoing(true).build()
        return if(Build.VERSION.SDK_INT>=29) ForegroundInfo(63002,note,ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            else ForegroundInfo(63002,note)
    }

    override suspend fun doWork():Result=withContext(Dispatchers.IO) {
        val id=inputData.getString("id")
        val generation=inputData.getString("generation")
        Offline.serial.withLock {
            val row=files.all().find {it.id==id && it.generation==generation && it.active} ?: return@withLock Result.success()
            try {
                if(ViewingOptions.load(ctx).wifi && !onWifi()) {
                    files.change(row.copy(state="Waiting for Wi-Fi"))
                    return@withLock Result.retry()
                }
                setForeground(foreground())
                transfer(row)
                Result.success()
            } catch(e:CancellationException){ throw e }
            catch(e:Exception) {
                val wifi=ViewingOptions.load(ctx).wifi && !onWifi()
                val retry=wifi || (e is java.io.IOException && e !is Problem && runAttemptCount<2)
                val latest=files.all().firstOrNull {it.generation==generation} ?: return@withLock Result.success()
                val updated=files.change(latest.copy(state=when {wifi->"Waiting for Wi-Fi"; retry->"Queued"; else->"Failed"},
                    note=if(retry) "" else if(e is Problem) e.display else "Transfer interrupted. Check storage and connection, then retry."))
                if(updated && retry) Result.retry() else Result.success()
            } finally { Offline.activeCalls.remove(row.generation)?.cancel() }
        }
    }

    private fun onWifi():Boolean {
        val manager=ctx.getSystemService(ConnectivityManager::class.java)
        return manager.getNetworkCapabilities(manager.activeNetwork)?.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)==true
    }
    private suspend fun transfer(item:OfflineItem) {
        val shelf=ShelfStore(ctx).load()
        val s=shelf.sources.firstOrNull {it.enabled && it.id==item.ref.source} ?: throw Problem("Enable the original source to retry.")
        val opts=ViewingOptions.load(ctx)
        val api=Sources(ctx,(ctx.applicationContext as TiviateApp).graph.http,shelf.proxy)
        val client=api.playerClient(s)
        val jelly=s.kind=="jellyfin"
        if(item.option !in item.ref.downloadsFor(s)) throw Problem("The source does not offer this file.")
        val url=if(jelly) "${s.address}/Items/${item.ref.itemId}/Download" else item.option.url
        val file=item.file(ctx,"part")
        val dir=checkNotNull(file.parentFile)
        dir.mkdirs()
        val budget=opts.limitGb*1024L*1024*1024-(dir.listFiles()?.filter { it!=file }?.sumOf{it.length()} ?: 0L)
        val offset=if(item.validator.isNotBlank()) file.length() else 0L
        val req=Request.Builder().url(url).header("Accept-Encoding","identity")
        if(offset>0) req.header("Range","bytes=$offset-").header("If-Range",item.validator)
        val call=client.newCall(req.build())
        Offline.activeCalls[item.generation]=call
        if(!files.change(item.copy(state="Downloading"))) return
        var current=item
        call.execute().use { r ->
            if(r.code==416) {
                file.delete()
                throw Problem("The file changed. Choose Retry to start again.")
            }
            if(r.code==403 || r.code==401) throw Problem("Your account does not have permission to download this file.")
            if(r.code !in listOf(200,206)) throw Problem("Download failed (HTTP ${r.code}).")
            val mime=r.header("Content-Type").orEmpty().lowercase()
            if(mime.startsWith("text/") || listOf("json","mpegurl","dash+xml","xml").any {it in mime})
                throw Problem("This is not a downloadable video file.")
            val append=r.code==206 && offset>0
            val start=if(append) offset else 0L
            val range=r.header("Content-Range").orEmpty()
            if(r.code==206 && !range.startsWith("bytes $start-")) throw Problem("Invalid file range.")
            val total=if(r.code==206) range.substringAfterLast('/').toLongOrNull() ?: throw Problem("Missing file size.") else r.body.contentLength()
            if(total>budget || total-start>dir.usableSpace-64L*1024*1024) throw Problem("Not enough free space or download allowance.")
            val validator=r.header("ETag")?.takeUnless {it.startsWith("W/")} ?: r.header("Last-Modified").orEmpty()
            if(append && validator.isNotBlank() && validator!=item.validator) {
                file.delete()
                throw Problem("The file changed. Choose Retry to start again.")
            }
            var bytes=start
            var last=0L
            current=item.copy(state="Downloading",bytes=start,total=total,validator=validator)
            if(!files.change(current)) return
            val data=ByteArray(65536)
            r.body.byteStream().use { input ->
                java.io.FileOutputStream(file,append).use { out ->
                    while(true) {
                        currentCoroutineContext().ensureActive()
                        val n=input.read(data)
                        if(n<0) break
                        if(bytes+n>budget || dir.usableSpace<64L*1024*1024) throw Problem("Free up space or raise the storage limit.")
                        out.write(data,0,n)
                        bytes+=n
                        val now=android.os.SystemClock.elapsedRealtime()
                        if(now-last>850) {
                            if(ViewingOptions.load(ctx).wifi && !onWifi()) throw java.io.IOException("network")
                            current=current.copy(bytes=bytes)
                            if(!files.change(current)) return
                            last=now
                        }
                    }
                }
            }
            if(bytes<=0 || total>=0 && bytes!=total) throw java.io.IOException("incomplete")
            current=current.copy(bytes=bytes,total=bytes)
        }
        // Embedded tracks travel with the original. Fetch a matching external text track if offered.
        val tmp=item.file(ctx,"tmp")
        tmp.delete()
        var subtitleFailed=false
        try {
            val urlSub=if(jelly) api.jellySubtitle(s,requireNotNull(item.ref.itemId),opts.subtitles) else item.option.subtitle
            if(!urlSub.isNullOrBlank() && opts.subtitles!="off") {
                val callSub=client.newCall(Request.Builder().url(urlSub).build())
                Offline.activeCalls[item.generation]=callSub
                callSub.execute().use { res ->
                    val source=res.body.source()
                    if(!res.isSuccessful || source.request(4L*1024*1024)) throw java.io.IOException()
                    val content=source.readUtf8().trimStart('\uFEFF',' ','\n','\r')
                    if(!content.startsWith("WEBVTT") || content.toByteArray().size+current.bytes>budget) throw java.io.IOException()
                    tmp.writeText(content)
                }
            }
        } catch(e:CancellationException){ throw e } catch(_:Exception){ subtitleFailed=true;tmp.delete() }
        currentCoroutineContext().ensureActive()
        val saved=files.change(current.copy(state="Downloaded",note=if(subtitleFailed) "External subtitles unavailable" else "")) {
            if(!file.renameTo(item.file(ctx))) throw java.io.IOException()
            if(tmp.exists()) tmp.renameTo(item.file(ctx,"vtt"))
        }
        if(!saved) tmp.delete()
    }
}
