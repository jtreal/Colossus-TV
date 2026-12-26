// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.demand

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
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
import app.tiviate.ui.*
import app.tiviate.ui.components.*
import app.tiviate.ui.glass.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

private enum class Page { SOURCES, LIBRARY, JELLYFIN, ADD, PREVIEW, BROWSE, PROXY }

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

@Composable
fun OnlineSources() {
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
    val images = providerImages(api)
    var ready by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(Page.SOURCES) }
    var base by remember { mutableStateOf("") }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var choices by remember { mutableStateOf(emptyList<Source>()) }
    var selected by remember { mutableStateOf<Source?>(null) }
    var playing by remember { mutableStateOf<Pair<Source,Title>?>(null) }
    var query by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }
    var page by remember { mutableIntStateOf(1) }
    var latest by remember { mutableStateOf(false) }
    var dub by remember { mutableStateOf(false) }
    var retry by remember { mutableIntStateOf(0) }
    var removing by remember { mutableStateOf<Source?>(null) }
    var fromLibrary by remember { mutableStateOf(false) }
    val folders = remember { mutableStateListOf<Title>() }
    val demo = remember { Source("Open films","demo","",id = "open-films") }
    val sources = data.sources + demo + providers.map { it.row().copy(enabled=it.id !in data.disabled) }
    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = ""
        scope.launch {
            try { block() }
            catch (e: CancellationException) { throw e }
            catch (e: Problem) { problem = e.display }
            catch (_: Exception) { problem = "Could not complete that request. Check the source and try again." }
            finally { busy = false }
        }
    }
    suspend fun persist(s: Shelf) {
        store.write(s)
        data = s
    }
    fun toggleProvider(id: String) = work { persist(data.copy(disabled=data.disabled - id)) }
    fun show(p: Page) {
        problem = ""; query = ""; password = ""; removing = null; mode = p
        if (p == Page.SOURCES || p == Page.LIBRARY) {
            selected = null; folders.clear(); fromLibrary = false; search = ""; latest = false; page = 1; dub = false
            sessionProxy = false
        }
        if (p == Page.ADD || p == Page.JELLYFIN) { base = ""; username = "" }
    }
    fun back() {
        when {
            playing != null -> playing = null
            removing != null -> removing = null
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
        if (title?.kind == "play" || title?.kind == "embed") { playing = s to title; return }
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
    LaunchedEffect(Unit) {
        try { data = store.load(); ready = true }
        catch (_: Exception) { problem = "Could not unlock the local library on this device." }
    }
    BackHandler(enabled = LocalScreenActive.current) { back() }
    playing?.let { (source,title) ->
        if (title.kind == "embed") EmbeddedPlayer(routing,title) { playing=null }
        else DemandPlayer(api,source,title) { playing = null }
        return
    }
    val title = when (mode) {
        Page.SOURCES -> "Online Sources"
        Page.PROXY -> "Online Sources · Proxy"
        Page.LIBRARY -> "My library"
        Page.JELLYFIN -> "Connect Jellyfin"
        Page.ADD -> "Add a source or repository"
        Page.PREVIEW -> "Choose sources"
        Page.BROWSE -> folders.lastOrNull()?.name ?: selected?.name.orEmpty()
    }
    val compact = LocalConfiguration.current.screenWidthDp < 720
    val wide = LocalConfiguration.current.screenWidthDp >= 960
    Column(Modifier.fillMaxSize().background(GlassBackdrop).padding(horizontal = if (compact) 16.dp else 32.dp, vertical = 18.dp),
        verticalArrangement = Arrangement.spacedBy(15.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            TabletBack { back() }
            if (compact) Spacer(Modifier.weight(1f)) else Copy(title, 28, Modifier.weight(1f))
            if (mode == Page.SOURCES && ready && !compact) Pill("Proxy · ${data.proxy.mode.label}", Icons.Rounded.Tune, small=true) { show(Page.PROXY) }
            if (mode == Page.SOURCES && ready) Pill("My library", Icons.Rounded.Bookmarks, true, true) { show(Page.LIBRARY) }
            if (mode == Page.BROWSE) Pill("Refresh", Icons.Rounded.Refresh, small = true) { retry++ }
        }
        if (compact) Copy(title, 24, lines = 2)
        if (problem.isNotEmpty()) Copy(problem,16,colour = Color(0xffffd9bd),lines=3)
        if (busy || !ready) { if (problem.isEmpty()) Spinner(32.dp); return@Column }
        when (mode) {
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
                    Copy("Anime, cartoons & TV",21,Modifier.padding(top = 4.dp))
                }
                if (!compact) buttons()
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp),contentPadding=PaddingValues(bottom=24.dp)) {
                    if (compact) item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { buttons() } }
                    val columns = (if (compact) 1 else if (wide) 4 else 3)
                    items(providers.chunked(columns)) { group ->
                        ProviderRow(group,columns,data.disabled,{ open(it) },::toggleProvider)
                    }
                    item { Copy("Your sources",21,Modifier.padding(top = 8.dp)) }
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
                                        else -> s.kind.uppercase() + if (s.enabled) "  ·  Enabled" else "  ·  Disabled"
                                    },14,colour=Mist)
                                }
                            }
                            if (repo) Pill("Browse sources",Icons.Rounded.List,small=true) { inspect(s.address) }
                            else if (s.enabled) Pill("Browse",Icons.Rounded.ChevronRight,small=true) { open(s) }
                            if (s.kind != "demo") {
                                if (!repo) ActionButton(if (s.enabled) "Disable" else "Enable", {
                                    work { persist(data.copy(sources = data.sources.map { if (it.id == s.id) it.copy(enabled = !s.enabled) else it })) }
                                })
                                if (removing == s) {
                                    ActionButton("Confirm removal", { work {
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
                            password = ""
                            val source = api.signIn(base,username,secret)
                            persist(data.copy(sources=data.sources+source))
                            show(Page.SOURCES)
                            open(source)
                        }
                    }
                    if (!login) Copy("For an IPTV subscription, use Add playlist. Its channels appear in Live TV and its films and series in On Demand.",15,colour=Mist,lines=3)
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
                val builtin = source?.kind == "builtin"
                val root = builtin && parent == null
                val request = listOf(parent,source,retry,search,page,latest,dub,api)
                var titles by remember(request) { mutableStateOf<List<Title>?>(null) }
                LaunchedEffect(request) {
                    problem = ""
                    if (source != null) try {
                        titles = kotlinx.coroutines.withTimeoutOrNull(75000) {
                            api.browse(source,parent,search,page,latest,dub)
                        } ?: throw Problem("The source timed out. Try another server or check your proxy settings.")
                    }
                    catch(e: CancellationException) { throw e }
                    catch(e: Exception) { problem=(e as? Problem)?.display ?: "Could not load these titles. Check the source and choose Refresh."; titles=emptyList() }
                }
                val list = if (mode == Page.LIBRARY) data.saved.filter { entry -> sources.any { it.id==entry.source && it.enabled } } else titles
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
                        TvTextField("Search",query,{query=it},Modifier.weight(1f),hint="Search ${source?.name}",
                            keyboardType=KeyboardType.Text,clearable=true,pill=true,
                            imeAction=androidx.compose.ui.text.input.ImeAction.Search,onSearch=submit)
                        Pill("Find",Icons.Rounded.Search,true,true,action=submit)
                    }
                    Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),horizontalArrangement=Arrangement.spacedBy(10.dp),
                        verticalAlignment=Alignment.CenterVertically) {
                        Pill("Popular",Icons.Rounded.Whatshot,!latest && search.isBlank(),true) { latest=false; page=1; query=""; search="" }
                        if (source?.id != "wcostream") Pill("Latest",Icons.Rounded.Schedule,latest && search.isBlank(),true) {
                            latest=true; page=1; query=""; search=""
                        }
                        if (page > 1) Pill("Previous",Icons.AutoMirrored.Rounded.ArrowBack,small=true) { page-- }
                        if (page > 1) Copy("Page $page",15,colour=Mist)
                        Pill("Disable source",Icons.Rounded.VisibilityOff,small=true) {
                            work { persist(data.copy(disabled=data.disabled + checkNotNull(source).id)); show(Page.SOURCES) }
                        }
                    }
                } else if (parent?.kind !in listOf("episode","server")) {
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        TvTextField("Search",query,{query=it},Modifier.weight(1f),hint=if (parent?.kind=="show") "Filter episodes" else "Filter these titles",
                            keyboardType=KeyboardType.Text,clearable=true,pill=true)
                        if (parent?.kind=="show" && source?.id=="kaa")
                            Pill(if (dub) "English first" else "Japanese first",Icons.Rounded.Translate,small=true) { dub=!dub; query="" }
                    }
                }
                if (list == null) Spinner(34.dp) else {
                    val filtered = if (root) list else list.filter { it.name.contains(query,true) || it.detail.contains(query,true) }
                    if (filtered.isEmpty() && problem.isEmpty()) Copy(when {
                        root && search.isNotBlank() -> "No matches for this search."
                        query.isNotBlank() -> "No matches on this page."
                        mode==Page.LIBRARY -> "Save a title with the bookmark button. Only enabled sources appear here."
                        else -> "No video titles available here."
                    },18,colour=Mist,lines=3)
                    key(parent,source,if (root) search else query,page,latest) {
                        LazyVerticalGrid(columns=GridCells.Adaptive(if (root) 148.dp else 224.dp), horizontalArrangement=Arrangement.spacedBy(16.dp),
                            verticalArrangement=Arrangement.spacedBy(16.dp),contentPadding=PaddingValues(5.dp,6.dp,5.dp,26.dp)) {
                            items(filtered) { item ->
                                val owner = sources.firstOrNull { it.id==item.source } ?: return@items
                                val saved = data.saved.any { it.same(item) }
                                Column(Modifier.background(Pane,RoundedCornerShape(14.dp))) {
                                    val poster = owner.kind == "builtin" && item.kind == "show"
                                    FocusSurface(onClick = { open(owner,item) },modifier=Modifier.fillMaxWidth().aspectRatio(if (poster) .78f else 1.78f)) {
                                        Box(Modifier.fillMaxSize()) {
                                            if (owner.kind == "builtin" || owner.kind == "jellyfin" && data.proxy.jellyfin)
                                                ProviderPoster(item.image,images)
                                            else Cover(-1,item.image.takeIf { it.isNotBlank() },Modifier.fillMaxSize())
                                            Icon(if (item.kind in listOf("play","embed","episode","server")) Icons.Rounded.PlayCircle else Icons.Rounded.Folder,
                                                null,Modifier.align(Alignment.BottomStart).padding(12.dp).size(34.dp),tint=Color.White)
                                        }
                                    }
                                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment=Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f).clickable { open(owner,item) }) {
                                            Copy(item.name,17,lines=2)
                                            Copy(item.detail.ifBlank { owner.name },14,colour=Mist)
                                        }
                                        if (owner.kind!="builtin" || item.kind=="show" || item.kind=="episode") FocusSurface(onClick={ work {
                                            val updated = if (saved) data.saved.filterNot { it.same(item) } else listOf(item)+data.saved
                                            persist(data.copy(saved=updated))
                                        } },modifier=Modifier.size(46.dp)) {
                                            Icon(if(saved) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                                if(saved) "Remove bookmark" else "Save to library",Modifier.align(Alignment.Center),tint=Color.White)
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

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
private fun DemandPlayer(api: Sources, source: Source, title: Title, leave: () -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf(false) }
    var controls by remember { mutableStateOf(true) }
    var proxyRetry by remember { mutableStateOf(false) }
    val client = remember(api,proxyRetry) {
        if (proxyRetry) Sources(context.applicationContext,api.parent,api.proxy.copy(mode=RouteMode.MANUAL)) else api
    }
    val player = remember(source,title,client) {
        val factory = client.dataSource(source,title)
        ExoPlayer.Builder(context).setMediaSourceFactory(DefaultMediaSourceFactory(factory)).build().apply {
            addListener(object : Player.Listener {
                override fun onPlayerError(e: PlaybackException) { error = true }
            })
            trackSelectionParameters = trackSelectionParameters.buildUpon().setPreferredTextLanguage("en").build()
            setMediaItem(title.asMediaItem())
            prepare()
            playWhenReady = true
        }
    }
    DisposableEffect(player) { onDispose { player.release() } }
    LifecycleStartEffect(player) { onStopOrDispose { player.pause() } }
    Box(Modifier.fillMaxSize().background(Color.Black)) {
        AndroidView(factory={ c -> PlayerView(c).apply {
            this.player = player
            keepScreenOn = true
            setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { controls = it == android.view.View.VISIBLE })
            setShowSubtitleButton(true)
        } },update={ it.player=player },modifier=Modifier.fillMaxSize())
        if (controls || error) Row(Modifier.fillMaxWidth().background(Color.Black.copy(.72f)).padding(15.dp),
            verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(15.dp)) {
            TabletBack(action = leave)
            Copy(title.name,20,Modifier.weight(1f))
        }
        if (error) Column(Modifier.align(Alignment.Center).background(Midnight,RoundedCornerShape(12.dp)).padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Copy("This video could not play directly.",20)
            if (source.kind=="builtin" && !proxyRetry && api.proxy.mode!=RouteMode.MANUAL && api.proxy.address.isNotBlank())
                Pill("Try proxy",Icons.Rounded.SwapHoriz,small=true) { error=false; proxyRetry=true }
            Pill("Try again",Icons.Rounded.Refresh,small=true) { error=false; player.prepare(); player.play() }
        }
    }
}
