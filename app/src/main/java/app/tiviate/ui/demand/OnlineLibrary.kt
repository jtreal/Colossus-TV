// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import android.app.ActivityManager
import android.content.Context
import android.os.SystemClock
import androidx.compose.foundation.lazy.grid.LazyGridState
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

internal fun JSONArray?.rows() = (0 until (this?.length() ?: 0)).mapNotNull { this?.optJSONObject(it) }
internal fun digest(value: String) = MessageDigest.getInstance("SHA-256").digest(value.toByteArray())
    .joinToString("") { "%02x".format(it) }

internal data class SaveOption(val label:String, val url:String, val subtitle:String = "") {
    fun json() = JSONObject().put("label",label).put("url",url).put("sub",subtitle)
    override fun toString() = "SaveOption"
}
internal fun explicitFiles(o:JSONObject, base:HttpUrl, link:String):List<SaveOption> {
    fun valid(path:String):String? = if(path.isBlank()) null else base.resolve(path)?.takeIf {
        it.username.isEmpty() && it.password.isEmpty() && (it.isHttps || !base.isHttps) &&
            !it.encodedPath.endsWith(".m3u8",true) && !it.encodedPath.endsWith(".mpd",true)
    }?.toString()
    if(o.optString("url").isBlank()) return emptyList()
    return buildList {
        if(o.optBoolean("download")) valid(link)?.let { add(SaveOption("Original",it,valid(o.optString("subtitle")).orEmpty())) }
        o.optJSONArray("downloads").rows().take(8).forEach { entry ->
            valid(entry.optString("url"))?.let {
                add(SaveOption(entry.optString("quality").ifBlank { "Original" }.take(32),it,
                    valid(entry.optString("subtitle")).orEmpty()))
            }
        }
    }.distinctBy { it.url }
}

internal fun storedTitle(j:JSONObject) = Title(j.getString("name"),j.getString("kind"),j.getString("link"),
    j.optString("detail"),j.optString("image"),j.optString("type"),j.optString("source"),
    options=j.optJSONArray("options").rows().map { SaveOption(it.getString("label"),it.getString("url"),it.optString("sub")) },
    order=j.optInt("order"),display=j.optString("display"),season=j.optString("season"))

internal data class ViewingOptions(
    val lowMemory:Boolean, val audio:String="en", val subtitles:String="en",
    val autoNext:Boolean=true, val failover:Boolean=true, val sync:Boolean=false,
    val wifi:Boolean=true, val limitGb:Int=8, val deleteWatched:Boolean=false,
    val quality:Int=0, val diagnostics:Boolean=false, val discovery:Boolean=true, val providerRows:Boolean=true
) {
    fun save(ctx:Context) {
        ctx.getSharedPreferences("online-options",0).edit().putBoolean("low",lowMemory)
            .putString("audio",audio).putString("text",subtitles).putBoolean("next",autoNext)
            .putBoolean("fallback",failover).putBoolean("sync",sync).putBoolean("wifi",wifi)
            .putInt("gb",limitGb).putBoolean("remove",deleteWatched).putInt("quality",quality)
            .putBoolean("diagnostics",diagnostics).putBoolean("discovery",discovery).putBoolean("providerRows",providerRows).apply()
    }
    companion object {
        fun load(ctx:Context):ViewingOptions {
            val am=ctx.getSystemService(ActivityManager::class.java)
            return with(ctx.getSharedPreferences("online-options",0)) {
                ViewingOptions(getBoolean("low",am.isLowRamDevice || am.memoryClass<=128),
                    getString("audio","en")!!,getString("text","en")!!,getBoolean("next",true),
                    getBoolean("fallback",true),getBoolean("sync",false),getBoolean("wifi",true),
                    getInt("gb",8),getBoolean("remove",false),getInt("quality",0),getBoolean("diagnostics",false),getBoolean("discovery",true),getBoolean("providerRows",true))
            }
        }
    }
}

internal val Title.key:String get() = "$source|$kind|$link|$type"
internal val Title.itemId:String? get() = link.substringAfter("/Videos/","").substringBefore("/")
    .takeIf { it.matches(Regex("[A-Za-z0-9_-]{1,90}")) }

internal data class Watch(val ref:Title,val pos:Long,val total:Long,val done:Boolean,val time:Long) {
    fun json()=JSONObject().put("ref",ref.json()).put("ms",pos).put("length",total).put("done",done).put("time",time)
}
internal class WatchStore(ctx:Context, profile:Long) {
    private val box=ShelfStore(ctx.applicationContext)
    private val slot="watch-v1-$profile"
    private fun read()=box.readPrivate(slot)?.optJSONArray("history").rows().map {
        Watch(storedTitle(it.getJSONObject("ref")),it.getLong("ms"),it.optLong("length"),it.optBoolean("done"),it.optLong("time"))
    }
    suspend fun load()=withContext(Dispatchers.IO) { read() }

    /** The connection is shared. Removing it forgets related resume points for every profile. */
    suspend fun forgetSources(ids: Set<String>) = withContext(Dispatchers.IO) {
        synchronized(lock) {
            for (key in box.historySlots()) {
                val rows = box.readPrivate(key)?.optJSONArray("history").rows()
                val kept = rows.filterNot { it.optJSONObject("ref")?.optString("source") in ids }
                if (kept.size < rows.size) {
                    box.writePrivate(key, JSONObject().put("history", JSONArray(kept)))
                }
            }
            changes.value++
        }
    }

    suspend fun save(ref:Title,ms:Long,total:Long,done:Boolean,stamp:Long=System.currentTimeMillis())=withContext(Dispatchers.IO) {
        synchronized(lock) {
            val entries=read()
            val old=entries.firstOrNull { it.ref.key==ref.key }
            if(old==null || old.time<=stamp) {
                val list=(listOf(Watch(ref.copy(media=null),ms.coerceAtLeast(0),total.coerceAtLeast(0),done,stamp)) +
                    entries.filterNot { it.ref.key==ref.key }).take(300)
                box.writePrivate(slot,JSONObject().put("history",JSONArray(list.map { it.json() })))
                changes.value++
            }
        }
    }
    companion object {
        private val lock=Any()
        val changes=MutableStateFlow(0L)
    }
}

internal data class Listing(val source:Source,val parent:Title?,val term:String="",val page:Int=1,val latest:Boolean=false,val dub:Boolean=false)

/** Listings last three minutes. Keep only the last few successful player choices for
 * quick Back navigation, in memory for at most 45 seconds. Refresh always bypasses them. */
internal class Visit(val api:Sources,private val low:Boolean) {
    private data class Page(val at:Long,val rows:List<Title>)
    private val pages=LinkedHashMap<Listing,Page>(12,0.75f,true)
    private val grids=LinkedHashMap<Listing,LazyGridState>(12,0.75f,true)
    private val count=if(low) 4 else 12
    val health=androidx.compose.runtime.mutableStateMapOf<String,String>()
    fun grid(k:Listing):LazyGridState {
        val state=grids.getOrPut(k){LazyGridState()}
        if(grids.size>count*2) grids.remove(grids.keys.first())
        return state
    }
    private val features = LinkedHashMap<String, Title>(12, .75f, true)
    fun clear(){ pages.clear(); grids.clear(); features.clear() }
    suspend fun feature(source: Source, title: Title, dub: Boolean): Title {
        val key = title.key + "|" + dub
        features[key]?.let { return it }
        delay(450) // Skip detail requests while the remote is moving across a row.
        val item = api.feature(source, title, dub)
        currentCoroutineContext().ensureActive()
        features[key] = item
        if (features.size > count * 2) features.remove(features.keys.first())
        return item
    }
    suspend fun list(k:Listing,refresh:Boolean=false):List<Title> {
        val short = k.parent?.kind in listOf("episode", "server")
        val cacheable = k.parent?.kind != "streams" && (!short || k.source.kind == "builtin")
        if (refresh) pages.remove(k)
        if (cacheable) pages[k]?.let {
            if (SystemClock.elapsedRealtime() - it.at < (if (short) 45_000L else 180_000L)) return it.rows
            pages.remove(k)
        }
        val rows=try {
            withTimeoutOrNull(45000) { api.browse(k.source,k.parent,k.term,k.page,k.latest,k.dub) }
                ?: throw Problem("Timed out. Try another server or check your connection.")
        } catch(ex:CancellationException){throw ex}
        catch(ex:Exception){health[k.source.id]=if(short) "Player unavailable" else "Unavailable";throw ex}
        currentCoroutineContext().ensureActive()
        health[k.source.id]=if(rows.isEmpty()) "No results" else "Responding"
        if(cacheable && rows.isNotEmpty() && rows.size<=if(low) 600 else 2400) {
            pages[k]=Page(SystemClock.elapsedRealtime(),rows)
            if(pages.size>count) pages.remove(pages.keys.first())
        }
        return rows
    }
    suspend fun search(sources:List<Source>,term:String,partial:(List<Title>,Int)->Unit) = supervisorScope {
        val active=sources.filter { it.enabled && it.kind!="repository" && it.kind!="demo" }
        val permits=Semaphore(if(low) 2 else 4)
        val result=mutableListOf<Title>()
        var remaining=active.size
        active.map { s -> launch {
            val found=try {
                permits.withPermit {
                    withTimeoutOrNull(18000) {
                        val wco=s.id=="wcosub" || s.id=="wcodub"
                        val batch=list(Listing(s,null,if(s.kind in setOf("builtin","web","jellyfin") && !wco) term else ""))
                        val extra=if(wco) list(Listing(s,null,latest=true)) else emptyList()
                        (batch+extra).asSequence().filter { it.kind!="more" && it.name!="More titles" }
                            .filter { !wco && s.kind in setOf("builtin","web","jellyfin") || it.name.contains(term,true) || it.detail.contains(term,true) }
                            .distinctBy { it.key }.take(50).toList()
                    } ?: emptyList()
                }
            } catch(e:CancellationException){throw e} catch(_:Exception){emptyList()}
            result.addAll(found)
            partial(result.toList(),--remaining)
        }}.joinAll()
    }
}
internal fun friendly(ex:Throwable):String = when {
    ex is Problem -> ex.display
    ex is java.net.UnknownHostException -> "Server name could not be resolved. Check the network and address."
    ex is java.net.SocketTimeoutException -> "The server took too long to respond."
    ex is javax.net.ssl.SSLException -> "Could not verify this secure connection."
    ex.message?.contains("403")==true -> "Access denied by the server. Try a different source."
    ex.message?.contains("404")==true -> "This title is no longer available."
    else -> "Could not load this item. Try another server or refresh."
}
