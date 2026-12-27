// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import android.net.Uri
import android.view.View
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.media3.common.*
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.HttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.ui.PlayerView
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.glass.*
import kotlinx.coroutines.*
import java.util.UUID

internal data class PlayRequest(
    val owner:Source,val item:Title,val ref:Title=item,val series:List<Title> = emptyList(),
    val server:Title?=null,val alternatives:List<Title> = emptyList(),val offline:OfflineItem?=null,
    val resumeMs:Long?=null, val playOnOpen:Boolean=true, val subtitleChoice:String?=null
)
internal fun nextOf(ref:Title,series:List<Title>):Title? {
    if(ref.kind!="episode" && !(ref.order>0 && ref.kind=="play")) return null
    if(ref.kind=="play") {
        if(ref.season.isBlank()) return null
        return series.firstOrNull { it.source==ref.source && it.kind=="play" &&
            it.season==ref.season && it.order==ref.order+1 }
    }
    val i=series.indexOfFirst { it.key==ref.key }
    if(i<0) return null
    val step=if(series.last().order<series.first().order) -1 else 1
    return series.getOrNull(i+step)?.takeIf { it.source==ref.source && it.kind==ref.kind }
}
internal suspend fun Sources.resolveEpisode(s:Source,episode:Title,series:List<Title>,fallback:Boolean,dub:Boolean):PlayRequest {
    if(episode.kind=="play") return PlayRequest(s,episode,series=series)
    val hosts=browse(s,episode,dub=dub)
    if (s.id == "asiaflix" && hosts.firstOrNull()?.kind == "server") {
        val match = chooseServer(hosts.first(), hosts, fallback, true) { browse(s, it, dub = dub) }
        return PlayRequest(s, match.videos.first(), episode, series, match.host, hosts)
    }
    for(h in hosts.take(if(fallback) 6 else 1)) {
        if(h.kind=="play" || h.kind=="embed") return PlayRequest(s,h,episode,series,null,hosts)
        val file=try { browse(s,h,dub=dub).firstOrNull() }
        catch(e:CancellationException){throw e} catch(_:Exception){null}
        if(file!=null) return PlayRequest(s,file,episode,series,h,hosts)
    }
    throw Problem("No working video was returned. Try another episode or source.")
}

internal fun secondsLabel(ms:Long):String {
    val sec=ms.coerceAtLeast(0)/1000
    return if(sec>=3600) "%d:%02d:%02d".format(sec/3600,sec/60%60,sec%60) else "%d:%02d".format(sec/60,sec%60)
}

private fun playbackError(e:PlaybackException):String {
    val code=generateSequence<Throwable>(e){ it.cause }.take(8)
        .filterIsInstance<HttpDataSource.InvalidResponseCodeException>().firstOrNull()?.responseCode
    return when {
        code==401 || code==403 -> "Access denied. Check your account or choose a different source."
        code==404 || code==410 -> "That link has expired. Reopen the episode or choose another server."
        code!=null -> "Server returned HTTP $code. Try another server."
        e.errorCode in 4001..4999 -> "This device cannot decode this video. Choose a different quality."
        e.errorCode in 3001..3999 -> "Unsupported stream format. Choose a different server."
        e.errorCode==PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> "The offline file is missing. Download it again."
        else -> "Playback interrupted. Check the connection or choose another server."
    }
}

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
@Composable
internal fun OnlinePlayer(
    original:Sources,request:PlayRequest,options:ViewingOptions,history:WatchStore,previous:Watch?,
    profile:Long,dub:Boolean,onReplace:(PlayRequest)->Unit,leave:()->Unit
) {
    val ctx=LocalContext.current
    val graph=LocalGraph.current
    val scope=rememberCoroutineScope()
    val source=request.owner
    val anchor=request.ref
    val local=request.offline
    val jellyId=anchor.itemId?.takeIf { source.kind=="jellyfin" && local==null }
    val sync=options.sync && jellyId!=null
    val session=remember { UUID.randomUUID().toString() }
    val next=remember(request){nextOf(anchor,request.series)}
    var selected by remember {mutableStateOf(request.item)}
    var server by remember {mutableStateOf(request.server)}
    var via by remember {mutableStateOf(false)}
    val api=remember(via,original) {if(via) Sources(ctx.applicationContext,original.parent,original.proxy.copy(mode=RouteMode.MANUAL)) else original}
    var showTracks by remember { mutableStateOf(false) }
    val subLanguage = request.subtitleChoice ?: options.subtitles
    var controls by remember {mutableStateOf(true)}
    var details by remember {mutableStateOf(options.diagnostics)}
    var stats by remember {mutableStateOf("")}
    var issue by remember {mutableStateOf<PlaybackException?>(null)}
    var status by remember {mutableStateOf("")}
    var busy by remember {mutableStateOf(false)}
    var countdown by remember {mutableIntStateOf(-1)}
    var stopped by remember {mutableStateOf(false)}
    var marker by remember {mutableStateOf<Marker?>(null)}
    var markers by remember {mutableStateOf(emptyList<Marker>())}
    var ready by remember {mutableStateOf(!sync)}
    var startAt by remember {mutableLongStateOf(request.resumeMs ?: if(previous?.done==true) 0 else previous?.pos ?: if(anchor.watched) 0 else anchor.position)}
    val tried=remember {mutableSetOf<String>()}
    val reports=remember {kotlinx.coroutines.channels.Channel<Triple<String,Long,Boolean>>(16)}
    val ctxApp=ctx.applicationContext
    if(selected.kind=="embed") {
        val feed = DiscoveryFeed.entries.find { source.id == it.id }
        if (source.kind == "web" && feed?.allows(selected.link) != true) {
            Column(Modifier.padding(18.dp)) {
                TabletBack(action = leave)
                Copy("Reopen the episode from its source.", 16)
            }
            return
        }
        val index = request.series.indexOfFirst { it.key == selected.key }
        val nextEpisode = if (feed != null && index >= 0) request.series.getOrNull(index + 1) else null
        EmbeddedPlayer(api.proxy, selected, feed, nextEpisode?.let { ep ->
            { onReplace(PlayRequest(source, ep, series = request.series)) }
        }, leave)
        return
    }
    LaunchedEffect(jellyId) {
        if(jellyId!=null) {
            launch { try {markers=original.markers(source,jellyId)} catch(e:CancellationException){throw e} catch(_:Exception){} }
            if(sync) {
                val value=withTimeoutOrNull(2500L) {
                    try { original.serverProgress(source,jellyId) } catch(e:CancellationException){throw e} catch(_:Exception){null}
                }
                if(value!=null) startAt=if(value.second) 0 else value.first
                ready=true
            }
        }
    }
    DisposableEffect(session) {
        if(sync) graph.appScope.launch {
            for((event,pos,pause) in reports) {
                val ok=runCatching { original.report(source,requireNotNull(jellyId),event,pos,pause,session) }.getOrDefault(false)
                if(!ok) status="Jellyfin sync unavailable · progress saved locally"
            }
        }
        onDispose { reports.close() }
    }
    if(!ready) {
        Box(Modifier.fillMaxSize().background(Color.Black)) {
            TabletBack(Modifier.padding(18.dp),leave)
            Copy("Checking resume point…",18,Modifier.align(Alignment.Center))
        }
        return
    }
    val player=remember(api,selected) {
        val factory=DefaultDataSource.Factory(ctx,api.dataSource(source,selected))
        ExoPlayer.Builder(ctx).setMediaSourceFactory(DefaultMediaSourceFactory(factory)).build().apply {
            trackSelectionParameters=trackSelectionParameters.buildUpon()
                .setPreferredAudioLanguage(options.audio.takeIf{it!="auto"})
                .setPreferredTextLanguage(subLanguage.takeIf{it!="off"})
                .setTrackTypeDisabled(C.TRACK_TYPE_TEXT,subLanguage=="off")
                .apply { if(options.quality>0) setMaxVideoSize(Int.MAX_VALUE,options.quality) }.build()
            val sub=local?.file(ctx,"vtt")?.takeIf{it.exists()}
            val media=if(sub==null) selected.asMediaItem() else selected.asMediaItem().buildUpon()
                .setSubtitleConfigurations(listOf(MediaItem.SubtitleConfiguration.Builder(Uri.fromFile(sub))
                    .setMimeType(MimeTypes.TEXT_VTT).setSelectionFlags(C.SELECTION_FLAG_DEFAULT).build())).build()
            setMediaItem(media,startAt)
        }
    }
    fun record(done:Boolean=false) {
        val pos=player.currentPosition.coerceAtLeast(0)
        val duration=player.duration.coerceAtLeast(0)
        if(!done && (stopped || pos<1000)) return
        val stamp=System.currentTimeMillis()
        graph.appScope.launch {
            runCatching {
                history.save(anchor,if(done) 0 else pos,duration,done,stamp)
                if(done && options.deleteWatched) Offline(ctxApp).deleteWatched(profile,anchor)
            }
        }
    }
    fun advance() {
        if(next==null || busy) return
        countdown=-1
        busy=true
        scope.launch {
            try {
                if(local!=null) {
                    val file=Offline(ctxApp).all().find{it.profile==profile && it.ref.key==next.key && it.ready}
                    if(file!=null) onReplace(file.request(ctxApp,source,request.series)) else status="Next episode is not downloaded"
                } else onReplace(api.resolveEpisode(source,next,request.series,options.failover,dub))
            } catch(e:CancellationException){throw e} catch(e:Exception){status=friendly(e)}
            finally {busy=false}
        }
    }
    DisposableEffect(player) {
        var reported=false
        val listener=object:Player.Listener {
            override fun onPlayerError(error:PlaybackException){issue=error}
            override fun onIsPlayingChanged(isPlaying:Boolean) {
                if(isPlaying) {
                    if(stopped) { stopped=false; countdown=-1 }
                    if(sync && !reported) {
                        reports.trySend(Triple("",player.currentPosition,false))
                        reported=true
                    }
                } else if(player.playbackState!=Player.STATE_ENDED) {
                    record()
                    if(reported && !player.playWhenReady && !stopped)
                        reports.trySend(Triple("/Progress",player.currentPosition,true))
                }
            }
            override fun onPlaybackStateChanged(state:Int) {
                if(state==Player.STATE_ENDED && !stopped) {
                    stopped=true
                    record(true)
                    if(reported) {
                        reports.trySend(Triple("/Stopped",player.currentPosition,true))
                        reported=false
                    }
                    if(options.autoNext && next!=null) countdown=8
                }
            }
        }
        player.addListener(listener)
        player.prepare()
        player.playWhenReady=request.playOnOpen
        onDispose {
            record()
            if(reported) reports.trySend(Triple("/Stopped",player.currentPosition,true))
            player.removeListener(listener)
            player.release()
        }
    }
    LifecycleStartEffect(player){ onStopOrDispose { player.pause() } }
    LaunchedEffect(countdown) {
        if(countdown>0){ delay(1000);countdown-- }
        else if(countdown==0) advance()
    }
    LaunchedEffect(player,details) {
        var ticks=0
        while(isActive) {
            val pos=player.currentPosition
            marker=markers.firstOrNull{pos>=it.start && pos<it.stop}
            if(details) {
                val f=player.videoFormat
                val rate=f?.bitrate?.takeIf{it>0}?.let{"%.1f Mb/s".format(it/1e6)} ?: "Bitrate unavailable"
                stats="${player.videoSize.width} × ${player.videoSize.height} · ${f?.codecs ?: f?.sampleMimeType ?: "Loading"} · $rate · ${player.totalBufferedDuration/1000}s buffered"
            }
            if(++ticks%15==0 && player.isPlaying) {
                record()
                if(sync) reports.trySend(Triple("/Progress",pos,false))
            }
            delay(1000)
        }
    }
    LaunchedEffect(issue) {
        val failure=issue ?: return@LaunchedEffect
        if(!options.failover || source.kind!="builtin" || local!=null || request.alternatives.isEmpty()) return@LaunchedEffect
        if(generateSequence<Throwable>(failure){it.cause}.take(8).any{it is HttpDataSource.InvalidResponseCodeException && it.responseCode in setOf(401,403)}) return@LaunchedEffect
        tried.add(server?.link ?: selected.link)
        busy=true
        val resume=player.currentPosition.coerceAtLeast(startAt)
        try {
            for(h in request.alternatives.filterNot{it.link in tried}.take(4)) {
                tried.add(h.link)
                status="Trying another server · ${h.name}"
                val item=if(h.kind=="server") try {api.browse(source,h,dub=dub).firstOrNull()}
                    catch(e:CancellationException){throw e} catch(_:Exception){null} else h
                if(item!=null && item.kind=="play" && item.link!=selected.link) {
                    startAt=resume
                    issue=null
                    selected=item
                    server=h
                    status="Switched to ${h.name}"
                    return@LaunchedEffect
                }
            }
            status="No more working servers for this episode"
        } finally {busy=false}
    }
    val narrow = LocalConfiguration.current.screenWidthDp < 560
    if (showTracks) {
        val edition = anchor.type.takeIf { source.id == "kaa" && it in listOf("Japanese", "English") }
        val alternate = if (local == null && edition != null && anchor.kind == "episode")
            (if (edition == "English") "Japanese" else "English") else null
        OnlineTrackPicker(player, edition, alternate, switch = {
            val other = api.alternateEdition(request, options.failover)
            currentCoroutineContext().ensureActive()
            val subtitles = if (C.TRACK_TYPE_TEXT in player.trackSelectionParameters.disabledTrackTypes) "off"
                else player.currentTracks.choices(C.TRACK_TYPE_TEXT).firstOrNull { it.selected }?.let {
                    it.group.getTrackFormat(it.index).language
                } ?: subLanguage
            onReplace(other.copy(resumeMs = player.currentPosition.coerceAtLeast(0),
                playOnOpen = player.playWhenReady, subtitleChoice = subtitles))
        }, dismiss = { showTracks = false })
    }
    Box(Modifier.fillMaxSize().background(Color.Black).onPreviewKeyEvent { event ->
        val key = event.nativeKeyEvent
        if (key.keyCode == android.view.KeyEvent.KEYCODE_CAPTIONS) {
            if (key.action == android.view.KeyEvent.ACTION_UP) showTracks = true
            true
        } else false
    }) {
        AndroidView(factory={ c-> PlayerView(c).apply {
            keepScreenOn=true
            setShowSubtitleButton(false)
            setControllerVisibilityListener(PlayerView.ControllerVisibilityListener { controls=it==View.VISIBLE })
        } },update={it.player=player},modifier=Modifier.fillMaxSize())
        if(controls || issue!=null || busy || stopped) Column(Modifier.fillMaxWidth().background(Color.Black.copy(.8f)).padding(12.dp)) {
            Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                TabletBack(action=leave)
                if (!narrow) Copy(anchor.display.ifBlank { anchor.name },18,Modifier.weight(1f),lines=2)
                else Spacer(Modifier.weight(1f))
                Pill("Tracks",Icons.Rounded.Translate,small=true,modifier=Modifier.testTag("online_tracks")) { showTracks=true }
                if (!narrow) Pill("Info",Icons.Rounded.Info,details,true){details=!details}
                if(next!=null) Pill("Next",Icons.Rounded.SkipNext,small=true){advance()}
            }
            if(narrow) Copy(anchor.display.ifBlank { anchor.name },15,lines=1)
            if(status.isNotEmpty()) Copy(status,15,colour=Mist,lines=2)
        }
        if(details) Copy(stats,15,Modifier.align(Alignment.TopStart).padding(top=if(controls) 100.dp else 12.dp).background(Color.Black.copy(.7f)).padding(10.dp),lines=2)
        marker?.let { m ->
            Pill(if(m.intro) "Skip intro" else "Skip credits",Icons.Rounded.FastForward,true,true,
                Modifier.align(Alignment.BottomEnd).padding(end=20.dp,bottom=100.dp)) { player.seekTo(m.stop) }
        }
        if(countdown>0) Row(Modifier.align(Alignment.Center).background(Midnight).padding(16.dp),horizontalArrangement=Arrangement.spacedBy(12.dp)) {
            Pill("Next in $countdown",Icons.Rounded.SkipNext,true,true){advance()}
            Pill("Cancel",Icons.Rounded.Close,small=true){countdown=-1}
        }
        issue?.let { e ->
            if(!busy) Column(Modifier.align(Alignment.Center).background(Midnight).padding(20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                Copy(playbackError(e),18,lines=3)
                Pill("Try again",Icons.Rounded.Refresh,true,true){ issue=null;player.prepare();player.play() }
                if(!via && source.kind=="builtin" && original.proxy.mode!=RouteMode.MANUAL && original.proxy.address.isNotBlank()) {
                    Pill("Try proxy",Icons.Rounded.SwapHoriz,small=true) {startAt=player.currentPosition;issue=null;via=true}
                }
            }
        }
    }
}
