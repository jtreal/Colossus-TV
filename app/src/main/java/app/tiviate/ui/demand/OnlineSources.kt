// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.demand

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.gestures.BringIntoViewSpec
import androidx.compose.foundation.gestures.LocalBringIntoViewSpec
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.BiasAlignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.paint
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.*
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import androidx.tv.material3.Icon
import app.tiviate.R
import app.tiviate.ui.*
import app.tiviate.ui.components.*
import app.tiviate.ui.glass.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private enum class Page { SOURCES, LIBRARY, JELLYFIN, ADD, PREVIEW, BROWSE, PROXY, FIND, DOWNLOADS, OPTIONS }

/** Keep the statue on the right as the viewport narrows, with a darker field behind the source list. */
@Composable
private fun Modifier.sourcesBackdrop(): Modifier {
    val shade = remember {
        Brush.horizontalGradient(0f to Color(0xe002133e), .55f to Color(0x86091e59), 1f to Color(0x33081b59))
    }
    val fade = remember {
        Brush.verticalGradient(0f to Color(0x66041238), .18f to Color.Transparent,
            .52f to Color(0x71091856), 1f to Color(0xa4071345))
    }
    return paint(
        painterResource(R.drawable.colossus_harbour), sizeToIntrinsics = false,
        alignment = BiasAlignment(.55f, -1f), contentScale = ContentScale.Crop,
    ).background(shade).background(fade)
}

/** Let narrow windows show all source actions without a hidden horizontal swipe. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun SourceActions(compact: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val gap = Arrangement.spacedBy(12.dp)
    if (compact) {
        FlowRow(modifier.fillMaxWidth(), horizontalArrangement = gap, verticalArrangement = gap) { content() }
    } else {
        Row(modifier.horizontalScroll(rememberScrollState()), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = gap) { content() }
    }
}

// A remote step should move the shelf once. Avoid queuing an entire spring animation for
// each card on a TV. The touch layout retains the standard fling and bring-into-view policy.
@OptIn(ExperimentalFoundationApi::class)
private object TvShelfScroll : BringIntoViewSpec {
    @Suppress("OVERRIDE_DEPRECATION")
    override val scrollAnimationSpec = androidx.compose.animation.core.snap<Float>()
    override fun calculateScrollDistance(offset: Float, size: Float, containerSize: Float): Float =
        app.tiviate.ui.theme.comfortScroll(offset, size, containerSize)
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun OnlineSources() {
    if (LocalFormFactor.current == FormFactor.TV) {
        CompositionLocalProvider(LocalBringIntoViewSpec provides TvShelfScroll) { SourcesContent() }
    } else SourcesContent()
}

@Composable
private fun SourcesContent() {
    val app = LocalContext.current.applicationContext
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val scope = rememberCoroutineScope()

    val store = remember { ShelfStore(app) }
    var data by remember { mutableStateOf(Shelf()) }
    var sessionProxy by remember { mutableStateOf(false) }
    val routing = if (sessionProxy) data.proxy.copy(mode=RouteMode.MANUAL) else data.proxy
    val api = remember(routing) { Sources(app,graph.http,routing) }
    val usedFallback by api.usedFallback.collectAsState()
    var opts by remember {mutableStateOf(ViewingOptions.load(app))}
    val art = rememberOnlineArt(api, opts.lowMemory, data.sources)
    val visit = remember(api,opts.lowMemory){Visit(api,opts.lowMemory)}
    val settings by graph.settings.screenSettings.collectAsState(initial=graph.settings.latest)
    val profile=settings.activeProfileId ?: 0L
    val history=remember(profile){WatchStore(app,profile)}
    val watched=watchRows(profile)
    val progress=remember(watched){watched.associateBy{it.ref.key}}
    val offline=remember{Offline(app)}
    val changes by Offline.changes.collectAsState()
    var files by remember { mutableStateOf<List<OfflineItem>>(emptyList()) }
    var filesLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(changes) {
        files=runCatching { offline.all() }.getOrDefault(emptyList())
        filesLoaded=true
    }
    var saving by remember {mutableStateOf<Pair<Source,List<Title>>?>(null)}
    var optionsFrom by remember {mutableStateOf(Page.SOURCES)}
    var find by remember {mutableStateOf("")}
    var findTerm by remember {mutableStateOf("")}
    var findRows by remember {mutableStateOf<List<Title>>(emptyList())}
    var findCount by remember {mutableIntStateOf(0)}
    var fromFind by remember {mutableStateOf(false)}
    var fromShelf by remember { mutableStateOf(false) }
    var gallery by remember { mutableStateOf(true) }
    var episodes by remember {mutableStateOf<List<Title>>(emptyList())}
    var hosts by remember {mutableStateOf<List<Title>>(emptyList())}
    var resolvedHost by remember {mutableStateOf<Title?>(null)}
    var refreshed by remember {mutableIntStateOf(0)}
    val positions = remember { BrowseFocus() }
    val sourcesScroll=androidx.compose.foundation.lazy.rememberLazyListState()
    val libraryGrid=androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    val findGrid=androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(Page.SOURCES) }
    var base by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var choices by remember { mutableStateOf(emptyList<Source>()) }
    var selected by remember { mutableStateOf<Source?>(null) }
    var playing by remember { mutableStateOf<PlayRequest?>(null) }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    var latest by remember { mutableStateOf(false) }
    var dub by remember { mutableStateOf(opts.audio=="en") }
    var retry by remember { mutableIntStateOf(0) }
    var removing by remember { mutableStateOf<Source?>(null) }
    var fromLibrary by remember { mutableStateOf(false) }
    val folders = remember { mutableStateListOf<Title>() }
    val demo = remember { Source("Open films","demo","",id = "open-films") }
    val directory = remember(opts.discovery) {
        (if (opts.discovery) DiscoveryFeed.entries.map { it.provider } else emptyList()) + providers
    }
    val sources = remember(data.sources, data.disabled, directory) {
        data.sources + demo + directory.map { it.row().copy(enabled = it.id !in data.disabled) }
    }
    val enabled=remember(sources){sources.filter{it.enabled}.associateBy{it.id}}
    val recent=rememberRecent(api,data.sources,ready && mode==Page.SOURCES && playing==null)
    val previews = remember(visit, opts.audio, directory, data.disabled, opts.providerRows) {
        ShelfPreviews(visit, opts.lowMemory, opts.audio == "en")
    }
    val highlighted = remember(previews) { mutableStateOf<Title?>(null) }
    val resume=remember(watched,enabled){watched.filter{it.pos>0 && !it.done && it.ref.source in enabled}.take(14).map{it.ref}}
    val bookmarkKeys=remember(data.saved){data.saved.mapTo(hashSetOf()){it.key}}
    LaunchedEffect(findTerm,sources,visit) {
        if(findTerm.isNotBlank()) {
            findRows=emptyList()
            findCount=enabled.size
            visit.search(sources,findTerm){results,left-> findRows=results;findCount=left}
            findCount=0
        }
    }
    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = ""
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Problem) { problem = e.display }
            catch (e: Exception) { problem = friendly(e) }
            finally { busy = false }
        }
    }
    suspend fun persist(s: Shelf) {
        val removed=data.sources.map{it.id}.toSet()-s.sources.map{it.id}.toSet()
        if(removed.isNotEmpty()) {
            visit.clear()
            removed.forEach { offline.removeSource(it) }
            history.forgetSources(removed)
            findTerm=""
            findRows=emptyList()
        }
        store.write(s)
        data = s
    }
    fun toggleProvider(id: String) = work { persist(data.copy(disabled=data.disabled - id)) }
    fun show(p: Page) {
        problem = ""; query = ""; password = ""; removing = null; mode = p
        if (p == Page.SOURCES || p == Page.LIBRARY || p==Page.FIND) {
            selected = null; folders.clear(); fromLibrary = false; search = ""; latest = false; page = 1; dub = opts.audio=="en";fromFind=false;episodes=emptyList();hosts=emptyList()
            sessionProxy = false
            fromShelf = false
            gallery = true
        }
        if (p == Page.ADD || p == Page.JELLYFIN) { base = ""; username = "" }
    }
    fun back() {
        when {
            playing != null -> playing = null
            saving!=null -> saving=null
            mode==Page.OPTIONS -> show(optionsFrom)
            mode==Page.BROWSE && fromFind && folders.size<=1 -> show(Page.FIND)
            removing != null -> removing = null
            mode == Page.BROWSE && fromShelf && folders.size <= 1 -> show(Page.SOURCES)
            mode == Page.BROWSE && folders.isNotEmpty() && !(fromLibrary && folders.size == 1) -> {
                folders.removeAt(folders.lastIndex); query = if (folders.isEmpty()) search else ""
                problem = ""
            }
            mode == Page.BROWSE && fromLibrary -> show(Page.LIBRARY)
            mode == Page.BROWSE && page > 1 -> { page--; problem = "" }
            mode == Page.BROWSE && search.isNotBlank() -> { search = ""; query = ""; problem = "" }
            mode == Page.SOURCES -> nav.back()
            else -> show(Page.SOURCES)
        }
    }
    fun open(s: Source, title: Title? = null) {
        if (title?.kind == "play" || title?.kind == "embed") {
            val anchor=folders.lastOrNull{it.kind=="episode"} ?: title
            playing=PlayRequest(s,title,anchor,episodes,resolvedHost,hosts)
            return
        }
        if (title == null) {
            positions.source = s.id
            positions.homeCard = null
            positions.galleryCard = null
            latest = s.startsLatest
        }
        if(title==null || title.kind=="show" || title.kind=="folder") {
            hosts=emptyList(); episodes=emptyList(); resolvedHost=null

        }
        if(mode==Page.FIND) fromFind=true
        if (title?.kind == "more") { page++; return }
        if (mode == Page.LIBRARY) fromLibrary = true
        if (title == null) folders.clear() else folders.add(title)
        selected = s
        show(Page.BROWSE)
    }
    fun inspect(url: String) = work {
        val found = api.inspect(url)
        if (found.size > 1 && data.sources.none { it.address == url && it.kind == "repository" }) {
            val host = android.net.Uri.parse(url).host ?: "Repository"
            persist(data.copy(sources = data.sources + Source(host,"repository",url)))
        }
        choices = found
        show(Page.PREVIEW)
    }
    fun openWatch(ref:Title) {
        val owner=enabled[ref.source] ?: return
        val saved=files.find{it.profile==profile && it.ref.key==ref.key && it.ready && it.file(app).isFile}
        if(saved!=null) playing=saved.request(app,owner,emptyList())
        else if(ref.kind=="episode") work {playing=api.resolveEpisode(owner,ref,emptyList(),opts.failover,dub)}
        else if(ref.kind=="play") playing=PlayRequest(owner,ref)
        else open(owner,ref)
    }
    LaunchedEffect(ready,enabled,filesLoaded) {
        if(ready && filesLoaded) nav.onlineTarget?.let { nav.onlineTarget=null;openWatch(it) }
    }
    LaunchedEffect(Unit) {
        try { data = store.load(); ready = true }
        catch (_: Exception) { problem = "Could not unlock the local library on this device." }
    }
    BackHandler(enabled = LocalScreenActive.current) { back() }
    playing?.let { request ->
        key(profile,request) {
            OnlinePlayer(api,request,opts,history,progress[request.ref.key],profile,dub,{ replacement ->
                if (replacement.owner.id == "kaa" && replacement.ref.kind == "episode") {
                    dub = replacement.ref.type == "English"
                    val episodeIndex = folders.indexOfLast { it.kind == "episode" }
                    if (episodeIndex >= 0) {
                        while (folders.lastIndex > episodeIndex) folders.removeAt(folders.lastIndex)
                        folders[episodeIndex] = replacement.ref
                        episodes = replacement.series
                        hosts = replacement.alternatives
                    }
                }
                playing = replacement
            }) {playing=null}
        }
        return
    }
    val title = when (mode) {
        Page.SOURCES -> "Streaming"
        Page.DOWNLOADS -> "Downloads"
        Page.FIND -> "Search Streaming"
        Page.OPTIONS -> "Viewing options"
        Page.PROXY -> "Streaming · Proxy"
        Page.LIBRARY -> "My library"
        Page.JELLYFIN -> "Connect Jellyfin"
        Page.ADD -> "Add a source or repository"
        Page.PREVIEW -> "Choose sources"
        Page.BROWSE -> folders.lastOrNull()?.name ?: selected?.name.orEmpty()
    }
    val compact = LocalConfiguration.current.screenWidthDp < 720
    val wide = LocalConfiguration.current.screenWidthDp >= 960
    val sharedMenu = !compact && mode == Page.SOURCES && saving == null
    Column(Modifier.fillMaxSize().sourcesBackdrop()) {
        if (sharedMenu) {
            val kids by graph.profiles.kidsOn.collectAsState(initial = true)
            GlassNavigation(settings, kids, null, null, null,
                choose = {}, guide = { nav.showLiveGuide() }, streaming = true,
                proxy = if (ready) ({ show(Page.PROXY) }) else null,
                myLibrary = if (ready) ({ show(Page.LIBRARY) }) else null)
        }
    Column(Modifier.fillMaxSize().padding(horizontal = if (compact) 16.dp else 32.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        if (!sharedMenu) Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TabletBack { back() }
            if (compact) Spacer(Modifier.weight(1f)) else Copy(if(saving!=null) "Download" else title, 28, Modifier.weight(1f))
            if (mode == Page.SOURCES && ready && !compact) Pill("Proxy · ${data.proxy.mode.label}", Icons.Rounded.Tune, small=true) { show(Page.PROXY) }
            if (mode == Page.SOURCES && ready) Pill("My library", Icons.Rounded.Bookmarks, true, true) { show(Page.LIBRARY) }
            if (mode == Page.BROWSE && saving==null) Pill("Refresh", Icons.Rounded.Refresh, small = true) { retry++ }
        }
        if (compact) Copy(if(saving!=null) "Download" else title, 24, lines = 2)
        if (problem.isNotEmpty()) Copy(problem,16,colour = Color(0xffffd9bd),lines=3)
        if (busy || !ready) { if (problem.isEmpty()) Spinner(32.dp); return@Column }
        saving?.let { (src,target) ->
            DownloadChoice(target,src) { selectedItems,choice ->
                work {
                    val batch=selectedItems.toMutableList()
                    if(selectedItems.size>1 && src.kind=="jellyfin") {
                        var next=batch.lastOrNull()?.takeIf {it.name=="More titles"}
                        while(next!=null && batch.size<2000) {
                            val group=api.browse(src,next)
                            batch.addAll(group)
                            next=group.lastOrNull()?.takeIf{it.name=="More titles" && it.type!=next?.type}
                        }
                    }
                    batch.filter{it.kind=="play"}.distinctBy{it.key}.forEach { offline.enqueue(profile,it,choice) }
                    saving=null
                    show(Page.DOWNLOADS)
                }
            }
            return@Column
        }
        when (mode) {
            Page.DOWNLOADS -> DownloadPage(app,opts.limitGb,opts.wifi,profile,files,sources,offline,
                {optionsFrom=mode;show(Page.OPTIONS)}, {playing=it},::work)
            Page.OPTIONS -> OptionPage(opts) { opts=it; it.save(app);dub=it.audio=="en" }
            Page.FIND -> {
                Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    val submit={findTerm=find.trim();Unit}
                    Box(Modifier.weight(1f)) {
                        TvTextField("Search",find,{find=it},hint="Films, shows and episodes",clearable=true,pill=true,
                            keyboardType=KeyboardType.Text,imeAction=androidx.compose.ui.text.input.ImeAction.Search,onSearch=submit)
                    }
                    Pill("Find",Icons.Rounded.Search,true,true,action=submit)
                }
                Copy(when {
                    findTerm.isBlank() -> "Search enabled sources and Jellyfin. WCO and custom catalogues filter their available listings."
                    findCount>0 -> "${findRows.size} results · checking $findCount more"
                    else -> "${findRows.size} results · ${visit.health.values.count{it=="Unavailable"}} unavailable"
                },15,colour=Mist,lines=3)
                val entry = gridEntry(positions, findGrid, findRows, findTerm)
                LazyVerticalGrid(columns=GridCells.Adaptive(236.dp),state=findGrid,horizontalArrangement=Arrangement.spacedBy(12.dp),
                    verticalArrangement=Arrangement.spacedBy(12.dp),contentPadding=PaddingValues(6.dp)) {
                    itemsIndexed(findRows,key={_,item->item.key}) { index,result->
                        val owner=enabled[result.source] ?: return@itemsIndexed
                        FocusSurface(onClick={positions.cards[findGrid] = result.key; open(owner,result)},container=Pane,scale=1.025f,modifier=entry(index, result).height(106.dp)) {
                            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.width(74.dp).fillMaxHeight().clip(RoundedCornerShape(10.dp))) {
                                    ProviderPoster(result.image, art.forItem(result))
                                }
                                Column(Modifier.padding(10.dp)) {
                                    Copy(result.display.ifBlank{result.name},16,lines=2)
                                    Copy(owner.name,14,colour=Mist)
                                    if (result.detail.isNotBlank() && result.detail != owner.name) Copy(result.detail,13,colour=Mist)
                                }
                            }
                        }
                    }
                }
            }
            Page.PROXY -> ProxyForm(data.proxy,compact) { updated ->
                work { persist(data.copy(proxy=updated)); show(Page.SOURCES) }
            }
            Page.SOURCES -> {
                val buttons: @Composable () -> Unit = {
                    SourceActions(compact) {
                        if (compact) Pill("Proxy · ${data.proxy.mode.label}", Icons.Rounded.Tune,small=true) { show(Page.PROXY) }
                        Pill("Add Jellyfin",Icons.Rounded.Dns,true,true) { show(Page.JELLYFIN) }
                        Pill("Add repository",Icons.Rounded.Add,small=true) { show(Page.ADD) }
                        Pill("Add catalogue or add-on",Icons.Rounded.Link,small=true) { show(Page.ADD) }
                    }

                }
                val feeds = directory.mapNotNull { enabled[it.id] }.filter { it.kind == "web" || opts.providerRows }
                val card = remember { positions.homeCard?.takeIf { saved -> feeds.any { it.id == saved.source } } }
                val origin = remember { positions.source?.takeIf { it in enabled && card == null } }
                val feature = feeds.firstNotNullOfOrNull { previews.rows[it.id]?.firstOrNull() }
                fun discover(item: Title) {
                    val owner = enabled[item.source] ?: return
                    positions.homeCard = item
                    positions.source = null
                    highlighted.value = item
                    fromShelf = true
                    open(owner, item)
                }
                val firstSource = remember { FocusRequester() }
                val columns = if (compact) 1 else if (wide) 4 else 3
                val groups = directory.chunked(columns)
                val providerIndex = groups.indexOfFirst { group -> group.any { it.id == origin } }
                val offset = 2 + (if (feature != null) 1 else 0) + feeds.size + (if (resume.isNotEmpty()) 1 else 0) + (if (recent.isNotEmpty()) 1 else 0)
                val sourceRow = if (providerIndex >= 0) offset + providerIndex else
                    offset + groups.size + 2 + (data.sources + demo).indexOfFirst { it.id == origin }.coerceAtLeast(0)
                focusWhenShown(firstSource) {
                    val row = if (card != null) offset - 1 - feeds.size + feeds.indexOfFirst { it.id == card.source }
                        else if (origin != null) sourceRow else 0
                    if (sourcesScroll.layoutInfo.visibleItemsInfo.none { it.index == row }) sourcesScroll.scrollToItem(row)
                }
                LazyColumn(state=sourcesScroll,verticalArrangement=Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=24.dp)) {
                    item(key = "actions") { SourceActions(compact) {
                        Pill("Search all",Icons.Rounded.Search,true,true,if (origin == null && card == null) Modifier.focusRequester(firstSource) else Modifier){show(Page.FIND)}
                        Pill("Providers", Icons.Rounded.List, small=true) {
                            scope.launch { sourcesScroll.scrollToItem(offset - 1) }
                        }
                        Pill("Downloads",Icons.Rounded.Download,small=true){show(Page.DOWNLOADS)}
                        Pill("Viewing options",Icons.Rounded.Tune,small=true){optionsFrom=mode;show(Page.OPTIONS)}
                    } }
                    if (feature != null) item(key = "feature") {
                        val banner = settledTitle(highlighted, feature, sourcesScroll, 1)
                        enabled[banner.source]?.let { FeaturedAnime(banner, it, visit, dub, art.public, compact, ::discover) }
                    }
                    if(resume.isNotEmpty()) item(key = "resume") {OnlineStrip("Continue watching",resume,progress,art,::openWatch)}
                    if(recent.isNotEmpty()) item(key = "recent") {OnlineStrip("Recently added · Jellyfin",recent,progress,art,::openWatch)}
                    items(feeds, key = { "shelf-" + it.id }) { feed ->
                        LaunchedEffect(previews, feed) { previews.load(feed) }
                        val titles = previews.rows[feed.id]
                        val restore = firstSource.takeIf { card?.source == feed.id }
                        when {
                            titles == null -> Row(Modifier.fillMaxWidth().height(320.dp),
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Spinner(26.dp)
                                Copy("Loading " + feed.name + "…", 18, colour = Mist)
                            }
                            titles.isEmpty() -> Pill("Browse " + feed.name, Icons.Rounded.ChevronRight, small = true,
                                modifier = if (restore == null) Modifier else Modifier.focusRequester(restore)) {
                                previews.rows.remove(feed.id)
                                open(feed)
                            }
                            else -> DiscoveryRow(feed.name, titles, art.public, { highlighted.value = it }, ::discover,
                                card?.key, restore, browse = { open(feed) })
                        }
                    }
                    item(key = "providers") {Copy("Anime, cartoons & TV",21,Modifier.padding(top=5.dp))}
                    items(groups) { group ->
                        ProviderRow(group,columns,data.disabled,visit.health,{ open(it) },::toggleProvider) { id ->
                            if (origin == id) Modifier.focusRequester(firstSource) else Modifier
                        }
                    }
                    item { Copy("Your sources",21,Modifier.padding(top = 8.dp)) }
                    item {buttons()}
                    items(data.sources + demo,key = { it.id }) { s ->
                        val repo = s.kind == "repository"
                        SourceActions(compact, Modifier.fillMaxWidth().background(Pane,RoundedCornerShape(14.dp)).padding(16.dp)) {
                            Row(if (compact) Modifier.fillMaxWidth() else Modifier, verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Icon(if (repo) Icons.Rounded.Folder else Icons.Rounded.Movie, null, Modifier.size(32.dp), tint=Mist)
                                Column(if (compact) Modifier.weight(1f) else Modifier.width(280.dp)) {
                                    Copy(s.name,19)
                                    Copy(when {
                                        repo -> "Repository"
                                        s.kind == "demo" -> "Blender Studio  ·  Demo"
                                        else -> s.kind.uppercase() + "  ·  " + if(s.enabled) visit.health[s.id] ?: "Enabled" else "Disabled"
                                    },14,colour=Mist)
                                }
                            }
                            if (repo) Pill("Browse sources",Icons.Rounded.List,small=true) { inspect(s.address) }
                            else if (s.enabled) Pill("Browse",Icons.Rounded.ChevronRight,small=true,
                                modifier=if (origin == s.id) Modifier.focusRequester(firstSource) else Modifier) { open(s) }
                            if (s.kind != "demo") {
                                if (!repo) ActionButton(if (s.enabled) "Disable" else "Enable", {
                                    work { persist(data.copy(sources = data.sources.map { if (it.id == s.id) it.copy(enabled = !s.enabled) else it })) }
                                })
                                if (removing == s) {
                                    ActionButton(if(files.any{it.ref.source==s.id}) "Remove and delete downloads" else "Confirm removal", { work {
                                        persist(data.copy(sources=data.sources.filterNot { it.id == s.id },saved=data.saved.filterNot { it.source == s.id }))
                                        removing = null
                                    } },danger=true)
                                    ActionButton("Cancel", { removing = null })
                                } else ActionButton("Remove", { removing = s })
                            }
                        }
                    }
                }
            }
            Page.JELLYFIN, Page.ADD -> {
                val login = mode == Page.JELLYFIN
                Column(Modifier.widthIn(max=790.dp).fillMaxWidth().verticalScroll(rememberScrollState()).imePadding(),
                    verticalArrangement=Arrangement.spacedBy(13.dp)) {
                    Copy(if (login) "Sign in to your Jellyfin server. Colossus TV keeps a session token on this device." else
                        "Paste a Colossus repository or catalogue URL, a Stremio manifest.json address, or an on-demand M3U link.",
                        17,colour=Mist,lines=4)
                    TvTextField(if (login) "Server address" else "Source address", base, { base=it },
                        hint=if (login) "https://media.example.org" else "https://example.org/repository.json")
                    if (login) {
                        TvTextField("Username", username,{username=it}, keyboardType=KeyboardType.Text)
                        TvTextField("Password", password,{password=it}, keyboardType=KeyboardType.Password, password=true)
                        if (base.trim().startsWith("http://",true)) Copy("HTTP sends login details without encryption. Use HTTPS where possible.",15,colour=Color(0xffffd9bd),lines=2)
                    }
                    Pill(if (login) "Connect" else "Find sources",Icons.Rounded.Add,true,true) {
                        if (!login) inspect(base.trim())
                        else work {
                            val secret = password
                            val source = api.signIn(base,username,secret)
                            password = ""
                            persist(data.copy(sources=data.sources+source))
                            show(Page.SOURCES)
                            open(source)
                        }
                    }
                    if (!login) Copy("For an IPTV subscription, use Add playlist. Its channels appear in Live TV and its films and shows in Movies and TV Series.",15,colour=Mist,lines=3)
                }
            }
            Page.PREVIEW -> {
                Copy("Choose the sources to add to this device.",17,colour=Mist)
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(choices) { s ->
                        val installed = data.sources.any { it.address == s.address && it.kind == s.kind }
                        Row(Modifier.fillMaxWidth().background(Pane,RoundedCornerShape(14.dp)).padding(18.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Copy(s.name,20)
                                Copy(s.kind.uppercase()+"  ·  "+android.net.Uri.parse(s.address).host,15,colour=Mist)
                            }
                            if (installed) Copy("Added",17) else Pill("Add",Icons.Rounded.Add,true,true) {
                                work { persist(data.copy(sources=data.sources+s)) }
                            }
                        }
                    }
                    item { Pill("Done",Icons.Rounded.Check,small=true) { show(Page.SOURCES) } }
                }
            }
            Page.BROWSE, Page.LIBRARY -> {
                val parent = folders.lastOrNull()
                val source = selected
                val builtin = source?.kind == "builtin" || source?.kind == "web"
                val root = builtin && parent == null
                val listing=source?.let { Listing(it,parent,if(parent==null) search else "",if(parent==null)page else 1,latest,dub) }
                val grid=if(listing!=null) visit.grid(listing) else libraryGrid
                val request=listOf(listing,retry,api,visit)
                var titles by remember(request){mutableStateOf<List<Title>?>(null)}
                var usedAlternate by remember(request){mutableStateOf(false)}
                LaunchedEffect(request) {
                    problem=""
                    if(listing==null) return@LaunchedEffect
                    val force=retry!=refreshed
                    refreshed=retry
                    resolvedHost=if(parent?.kind=="server") parent else null
                    try {
                        val wco=source.id=="wcosub" || source.id=="wcodub"
                        val rows = when {
                            wco && root && search.isNotBlank() -> coroutineScope {
                                val latestPage = async { visit.list(listing.copy(term="",latest=true),force) }
                                val popular = visit.list(listing.copy(term="",latest=false),force)
                                (latestPage.await()+popular).distinctBy{it.key}.filter{it.name.contains(search,true)}
                            }
                            builtin && parent?.kind == "episode" -> {
                                val mirrors = visit.list(listing, force)
                                hosts = mirrors
                                // One server is just a wrapper around the mirror or quality choices.
                                val only = mirrors.singleOrNull()?.takeIf { it.kind == "server" }
                                if (only == null) mirrors else {
                                    resolvedHost = only
                                    visit.list(listing.copy(parent = only), force)
                                }
                            }
                            parent?.kind == "server" -> {
                                val choice = chooseServer(parent, hosts, opts.failover, source.id == "asiaflix") { host ->
                                    visit.list(listing.copy(parent=host), force)
                                }
                                resolvedHost = choice.host
                                usedAlternate = choice.host.link != parent.link
                                choice.videos
                            }
                            else -> visit.list(listing,force)
                        }
                        if (parent?.kind == "show" || source.kind == "jellyfin") episodes = rows.filter {
                            it.kind == "episode" || it.kind == "play" && it.order > 0 || source.kind == "web" && it.kind == "embed"
                        }
                        if (root && force && search.isEmpty() && page == 1 && latest == source.startsLatest) {
                            previews.rows[source.id] = rows.filter { it.kind == "show" }.take(if (opts.lowMemory) 8 else 16)
                            if (highlighted.value?.source == source.id) highlighted.value = null
                        }
                        if(!builtin && parent?.kind=="episode") hosts=rows
                        titles=rows
                    } catch(e:CancellationException){throw e}
                    catch(e:Exception){problem=friendly(e);titles=emptyList()}
                }
                // Resolve the exact same episode from a refreshed listing. Never reuse an English
                // episode URL for the Japanese track (or vice versa).
                if (source?.id == "kaa" && parent?.kind == "episode" && problem.isNotEmpty()) {
                    val wantEnglish = parent.type.contains("Japanese", ignoreCase = true)
                    val targetLanguage = if (wantEnglish) "English" else "Japanese"
                    var lookup by remember(request) { mutableStateOf<Boolean?>(null) }
                    LaunchedEffect(lookup) {
                        val language = lookup ?: return@LaunchedEffect
                        val seriesLink = parent.link.substringBeforeLast("/ep-", "")
                        if (seriesLink.isBlank()) {
                            problem = "Reopen the show and select an episode."
                            lookup = null
                            return@LaunchedEffect
                        }
                        val show = folders.lastOrNull { it.kind == "show" } ?: Title(
                            parent.detail.substringAfter(" · "), "show", seriesLink, source.name, parent.image, source=source.id
                        )
                        try {
                            val fresh = visit.list(Listing(source, show, dub=language), true)
                            val newEpisode = matchingEpisode(parent, fresh)
                            if (newEpisode == null || (language == wantEnglish && (newEpisode.link == parent.link || newEpisode.type != targetLanguage))) {
                                problem = "No matching episode in ${if (language) "English" else "Japanese"}. Try another source."
                            } else if (newEpisode == parent) {
                                retry++
                            } else if (folders.lastOrNull() == parent) {
                                hosts = emptyList()
                                episodes = fresh
                                dub = language
                                folders[folders.lastIndex] = newEpisode
                                problem = ""
                            }
                        } catch (e: CancellationException) { throw e }
                        catch (e: Exception) { problem = friendly(e) }
                        finally { lookup = null }
                    }
                    if (lookup == null) SourceActions(compact) {
                        Pill("Try $targetLanguage audio", Icons.Rounded.Translate, true, true) { lookup = wantEnglish }
                        Pill("Reload episode list", Icons.Rounded.Refresh, small=true) {
                            lookup = !wantEnglish
                        }
                    } else Copy("Looking for this episode…", 16, colour = Mist)
                }
                val list=if(mode==Page.LIBRARY) data.saved.filter{it.source in enabled} else titles
                if(usedAlternate) Copy("Using ${resolvedHost?.name} · first server unavailable",15,colour=Mist)
                if(source?.kind=="jellyfin" && list!=null && parent?.detail?.substringBefore(" · ")=="Season" && list.count{it.kind=="play" && it.order>0}>1 &&
                    list.all{it.kind=="play" && it.order>0 || it.name=="More titles"} && parent.name!="More titles") {
                    Pill("Download season",Icons.Rounded.Download,small=true){saving=source to list}
                }
                if (parent?.kind == "show" && source?.kind == "web") {
                    Copy(if (source.id == "gotaku") "Gotaku · Episode shortcuts use the latest published number. Availability can vary."
                        else "Re:ANIME · Choose audio and subtitles in the web player.", 15, colour = Mist, lines = 2)
                }
                if (builtin && (problem.isNotBlank() || sessionProxy || usedFallback)) {
                    SourceActions(compact) {
                        if (usedFallback || sessionProxy) Copy(if (sessionProxy) "Using proxy for this visit" else "Proxy fallback used",14,colour=Mist)
                        if (!sessionProxy && data.proxy.address.isNotBlank() && data.proxy.mode != RouteMode.MANUAL) {
                            Pill("Try proxy",Icons.Rounded.SwapHoriz,small=true) { sessionProxy=true }
                        }
                    }
                }
                if (root) {
                    val submit = { search=query.trim(); page=1; retry++; Unit }
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                        Box(Modifier.weight(1f)) {
                            TvTextField("Search",query,{query=it},hint=if(source?.id in setOf("wcosub","wcodub")) "Filter Latest and Popular" else "Search ${source?.name}",
                                keyboardType=KeyboardType.Text,clearable=true,pill=true,
                                imeAction=androidx.compose.ui.text.input.ImeAction.Search,onSearch=submit)
                        }
                        Pill("Find",Icons.Rounded.Search,true,true,action=submit)
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Pill("Popular",Icons.Rounded.Whatshot,!latest && search.isBlank(),true) { latest=false; page=1; query=""; search="" }
                        if (source?.kind == "builtin" && source.id != "wcostream") Pill("Latest",Icons.Rounded.Schedule,latest && search.isBlank(),true) {
                            latest=true; page=1; query=""; search=""
                        }
                        if (search.isBlank()) Pill(if (gallery) "Grid" else "Highlights",
                            if (gallery) Icons.Rounded.GridView else Icons.Rounded.ViewCarousel, small = true) { gallery = !gallery }
                        if (page > 1) Pill("Previous",Icons.AutoMirrored.Rounded.ArrowBack,small=true) { page-- }
                        if (page > 1) Copy("Page $page",15,colour=Mist)
                        Pill("Disable source",Icons.Rounded.VisibilityOff,small=true) {
                            work { persist(data.copy(disabled=data.disabled + checkNotNull(source).id)); show(Page.SOURCES) }
                        }
                    }
                } else if (parent?.kind !in listOf("episode","server")) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        Box(Modifier.weight(1f)) {
                            TvTextField("Search",query,{query=it},hint=if (parent?.kind=="show") "Filter episodes" else "Filter these titles",
                                keyboardType=KeyboardType.Text,clearable=true,pill=true)
                        }
                        if (parent?.kind == "show" && builtin && (!compact || source?.id != "kaa")) {
                            val saved = parent.key in bookmarkKeys
                            Pill(if (saved) "Saved" else "Save", if (saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder, small = true) {
                                work {
                                    val updated = if (saved) data.saved.filterNot { it.same(parent) } else listOf(parent) + data.saved
                                    persist(data.copy(saved = updated))
                                }
                            }
                        }
                        if (parent?.kind=="show" && source?.id=="kaa")
                            Pill(if (dub) "English first" else "Japanese first",Icons.Rounded.Translate,small=true) { dub=!dub; query="" }
                    }
                }
                if (list == null) {
                    var seconds by remember(request) { mutableIntStateOf(0) }
                    LaunchedEffect(request) { while (true) { delay(1000); seconds++ } }
                    Row(verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(14.dp)) {
                        Spinner(32.dp)
                        val action = when(parent?.kind) {
                            "episode", "server" -> "Finding video options"
                            "show" -> "Loading episodes"
                            else -> "Loading titles"
                        }
                        Copy("$action · ${source?.name.orEmpty()}" + if(seconds > 1) " · ${seconds}s" else "",
                            17, Modifier.weight(1f), colour=Mist, lines=2)
                        if(seconds >= 3) Pill("Cancel",Icons.Rounded.Close,small=true) { back() }
                    }
                } else {
                    if (root && gallery && search.isBlank() && list.any { it.kind == "show" }) {
                        val owner = checkNotNull(source)
                        key(owner.id, page, latest) {
                            ProviderGallery(owner, visit, list, latest, dub, art.public, compact, positions) { open(owner, it) }
                        }
                        return@Column
                    }
                    val filtered=remember(list,root,query) {
                        if(root || query.isBlank()) list else list.filter {
                            if (source?.kind == "web" && query.trim().toIntOrNull() != null) it.order == query.trim().toInt()
                            else it.name.contains(query,true)||it.detail.contains(query,true)||it.display.contains(query,true)
                        }
                    }
                    if (filtered.isEmpty() && problem.isEmpty()) Copy(when {
                        root && search.isNotBlank() -> "No matches for this search."
                        query.isNotBlank() -> "No matches on this page."
                        mode==Page.LIBRARY -> "Save a title with the bookmark button. Only enabled sources appear here."
                        else -> "No video titles available here."
                    },18,colour=Mist,lines=3)
                    val shortcuts = parent?.kind == "show" && source?.id == DiscoveryFeed.GOTAKU.id
                    val entry = gridEntry(positions, grid, filtered, request)
                    key(parent,source,if (root) search else query,page,latest) {
                        LazyVerticalGrid(state=grid,columns=GridCells.Adaptive(if (root) 148.dp else 224.dp), horizontalArrangement=Arrangement.spacedBy(16.dp),
                            verticalArrangement=Arrangement.spacedBy(16.dp),contentPadding=PaddingValues(5.dp,6.dp,5.dp,26.dp)) {
                            itemsIndexed(filtered) { index, item ->
                                val owner=enabled[item.source] ?: return@itemsIndexed
                                val saved=item.key in bookmarkKeys
                                val watch=progress[item.key]
                                val done=watch?.done ?: item.watched
                                val pos=watch?.pos ?: item.position
                                val canWatch=item.kind=="episode" || owner.kind=="web" && item.kind=="embed" || item.kind=="play" && item.media==null
                                val downloadable=item.downloadsFor(owner).isNotEmpty()
                                Column(Modifier.background(Pane,RoundedCornerShape(14.dp))) {
                                    val poster = owner.kind in listOf("builtin","web") && item.kind == "show"
                                    val choose = { positions.cards[grid] = item.key; open(owner, item) }
                                    if (shortcuts) {
                                        FocusSurface(onClick = choose, modifier = entry(index, item).fillMaxWidth().height(66.dp)) {
                                            Row(Modifier.align(Alignment.CenterStart).padding(horizontal = 14.dp),
                                                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                                Icon(Icons.Rounded.PlayCircle, null, Modifier.size(29.dp), tint = Color.White)
                                                Copy(item.name, 18)
                                            }
                                        }
                                    } else FocusSurface(onClick = choose, modifier = entry(index, item).fillMaxWidth().aspectRatio(if (poster) .78f else 1.78f)) {
                                        Box(Modifier.fillMaxSize()) {
                                            ProviderPoster(item.image, art.forItem(item))
                                            Icon(if (item.kind in listOf("play","embed","episode","server")) Icons.Rounded.PlayCircle else Icons.Rounded.Folder,
                                                null,Modifier.align(Alignment.BottomStart).padding(12.dp).size(34.dp),tint=Color.White)
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment=Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).clickable {
                                            if (shortcuts) work { history.save(item, 0, item.duration, !done) } else choose()
                                        }) {
                                            if (!shortcuts) Copy(item.name,17,lines=2)
                                            Copy(when {done -> "Watched"; shortcuts -> "Mark watched"; pos>0 -> "Resume · "+secondsLabel(pos); else -> item.detail.ifBlank{owner.name}},14,colour=Mist)
                                        }
                                        if (shortcuts) FocusSurface(onClick = { work { history.save(item, 0, item.duration, !done) } },
                                            modifier = Modifier.size(46.dp)) {
                                            Icon(if (done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                if (done) "Mark unwatched" else "Mark watched", Modifier.align(Alignment.Center), tint = Color.White)
                                        }
                                        if (owner.kind!="builtin" || item.kind=="show" || item.kind=="episode") FocusSurface(onClick={ work {
                                            val updated = if (saved) data.saved.filterNot { it.same(item) } else listOf(item)+data.saved
                                            persist(data.copy(saved=updated))
                                        } },modifier=Modifier.size(46.dp)) {
                                            Icon(if(saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                                if(saved) "Remove bookmark" else "Save to library",Modifier.align(Alignment.Center),tint=Color.White)
                                        }
                                    }
                                    if(!shortcuts && (canWatch || downloadable)) Row(Modifier.fillMaxWidth().padding(start=8.dp,end=8.dp,bottom=8.dp),
                                        verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                                        if(canWatch) FocusSurface(onClick={work{
                                            history.save(item,0,item.duration,!done)
                                        }},modifier=Modifier.size(44.dp)) {
                                            Icon(if(done) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                                                if(done)"Mark unwatched" else "Mark watched",Modifier.align(Alignment.Center),tint=Color.White)
                                        }
                                        if(downloadable) {
                                            val existing=files.firstOrNull{it.profile==profile && it.ref.key==item.key}
                                            FocusSurface(onClick={
                                                if(existing!=null) show(Page.DOWNLOADS)
                                                else saving=owner to listOf(item)
                                            },modifier=Modifier.weight(1f).height(44.dp)) {
                                                Row(Modifier.align(Alignment.Center),verticalAlignment=Alignment.CenterVertically) {
                                                    Icon(Icons.Rounded.Download,null,Modifier.size(20.dp),tint=Color.White)
                                                    Copy(existing?.state ?: "Download",14)
                                                }
                                            }
                                        }
                                    }

                                }
                            }
                        }
                    }
                }
            }
        }
    }
    }
}
