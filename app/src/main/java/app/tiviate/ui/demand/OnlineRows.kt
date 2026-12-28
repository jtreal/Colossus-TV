// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import coil3.ImageLoader
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.tiviate.ui.*
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.glass.*
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

@Composable
internal fun rememberRecent(api:Sources,sources:List<Source>,enabled:Boolean):List<Title> {
    val jelly=sources.filter{it.kind=="jellyfin" && it.enabled}
    var rows by remember(api,jelly){mutableStateOf<List<Title>>(emptyList())}
    var fetched by remember(api,jelly){mutableLongStateOf(0L)}
    LaunchedEffect(api,jelly,enabled) {
        if(!enabled || (fetched>0 && android.os.SystemClock.elapsedRealtime()-fetched<180000)) return@LaunchedEffect
        val semaphore=Semaphore(2)
        val fresh=jelly.map { s -> async(Dispatchers.IO) {
            try {semaphore.withPermit {api.jellyfinPage(s,null,recent=true).filter{it.kind=="play"}}}
            catch(e:CancellationException){throw e} catch(_:Exception){emptyList()}
        }}.awaitAll().flatten()
        rows=fresh.distinctBy{it.key}.take(24)
        if(rows.isNotEmpty()) fetched=android.os.SystemClock.elapsedRealtime()
    }
    return rows
}

@Composable
internal fun watchRows(profile:Long):List<Watch> {
    val ctx=LocalContext.current.applicationContext
    val changes by WatchStore.changes.collectAsState()
    var rows by remember(profile){mutableStateOf(emptyList<Watch>())}
    LaunchedEffect(profile,changes){ rows=runCatching { WatchStore(ctx,profile).load() }.getOrDefault(emptyList()) }
    return rows
}

/** Reuse one in-memory loader per Jellyfin server. Its credentials stay scoped to that server. */
internal class OnlineArt(val public: ImageLoader, private val privateLoaders: Map<String, ImageLoader>) {
    fun forItem(ref: Title) = privateLoaders[ref.source] ?: public
}

@Composable
internal fun rememberOnlineArt(api: Sources, low: Boolean, sources: List<Source>): OnlineArt {
    val public = providerImages(api, low)
    val privateLoaders = mutableMapOf<String, ImageLoader>()
    sources.filter { it.kind == "jellyfin" && it.enabled }.forEach { source ->
        key(source.id) { privateLoaders[source.id] = providerImages(api, low, source) }
    }
    return remember(public, privateLoaders) { OnlineArt(public, privateLoaders) }
}

@Composable
internal fun OnlineStrip(label:String,rows:List<Title>,progress:Map<String,Watch>,art: OnlineArt,open:(Title)->Unit) {
    if(rows.isEmpty()) return
    Column(verticalArrangement=Arrangement.spacedBy(5.dp)) {
        Copy(label,21)
        LazyRow(horizontalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(4.dp,6.dp)) {
            items(rows,key={it.key}) { ref ->
                val w=progress[ref.key]
                FocusSurface(modifier=Modifier.width(302.dp).height(120.dp),onClick={open(ref)},
                    container=Color(0xbb12285e),scale=1.025f,shape=RoundedCornerShape(15.dp)) {
                    Row(Modifier.fillMaxSize(), verticalAlignment=Alignment.CenterVertically) {
                        Box(Modifier.width(86.dp).fillMaxHeight().clip(RoundedCornerShape(12.dp))) {
                            ProviderPoster(ref.image, art.forItem(ref))
                        }
                        Column(Modifier.weight(1f).padding(12.dp),verticalArrangement=Arrangement.spacedBy(5.dp)) {
                            Copy(ref.display.ifBlank{ref.name},16,Modifier.weight(1f),lines=2)
                            Copy(when {
                                w?.done == true -> "Watched"
                                w != null -> "Resume · "+secondsLabel(w.pos)
                                else -> ref.detail.ifBlank{"Play"}
                            },14,colour=Mist)
                            if(w!=null && w.total>0 && !w.done) Box(Modifier.fillMaxWidth().height(3.dp).background(Pane)) {
                                Box(Modifier.fillMaxHeight().fillMaxWidth((w.pos.toFloat()/w.total).coerceIn(0f,1f)).background(Mist))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun HomeOnline(profile:Long,edge:androidx.compose.ui.unit.Dp) {
    val graph=LocalGraph.current
    val nav=LocalNavigator.current
    val ctx=LocalContext.current.applicationContext
    val here=LocalScreenActive.current
    val history=watchRows(profile)
    var data by remember {mutableStateOf(Shelf())}
    LaunchedEffect(here) {if(here) data=runCatching {ShelfStore(ctx).load()}.getOrDefault(Shelf())}
    val options = remember(here) { ViewingOptions.load(ctx) }
    val present = data.sources.filter { it.enabled }.map { it.id } + providers.map { it.id }.filterNot { it in data.disabled } +
        listOfNotNull(DiscoveryFeed.REANIME.id.takeIf { options.discovery && it !in data.disabled })
    val resume=history.filter{it.pos>0 && !it.done && it.ref.source in present}.take(12).map{it.ref}
    val api=remember(data.proxy){Sources(ctx,graph.http,data.proxy)}
    val recent=rememberRecent(api,data.sources,here)
    if(resume.isNotEmpty() || recent.isNotEmpty()) {
        val art=rememberOnlineArt(api,options.lowMemory,data.sources)
        val select:(Title)->Unit={ref-> nav.onlineTarget=ref; nav.push(Screen.OnlineSources)}
        Column(Modifier.fillMaxWidth().padding(horizontal=edge,vertical=12.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            val map=history.associateBy{it.ref.key}
            OnlineStrip("Continue watching",resume,map,art,select)
            OnlineStrip("Recently added · Jellyfin",recent,map,art,select)
        }
    }
}
