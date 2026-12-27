// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.glass

import androidx.activity.compose.BackHandler
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.paging.LoadState
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.Icon
import app.tiviate.data.*
import app.tiviate.data.db.ChannelEntity
import app.tiviate.data.db.ProgrammeEntity
import app.tiviate.ui.*
import app.tiviate.ui.components.*
import app.tiviate.ui.theme.ThemeState
import kotlinx.coroutines.launch

private data class CoverKey(val genre: Int, val url: String?)

// Prefer guide artwork. The genre illustrations are generic placeholders, never catalogue entries.
private fun cover(c: ChannelEntity?, p: ProgrammeEntity?): CoverKey {
    val text = listOfNotNull(p?.category, c?.groupName, c?.name, p?.title).joinToString(" ").lowercase()
    val genre = when {
        listOf("racing", "race day", "motorsport", "paddock", "circuit", "grand prix", "formula 1").any { it in text } -> 0
        listOf("football", "soccer", "sport", "league", "match centre").any { it in text } -> 4
        listOf("orbit", "astronomy", "space", "astronaut", "galaxy").any { it in text } -> 5
        listOf("cook", "chef", "food", "kitchen", "recipe").any { it in text } -> 6
        listOf("music", "concert", "festival", "live lounge", "stage").any { it in text } -> 7
        listOf("animal", "nature", "wild", "document", "discovery").any { it in text } -> 1
        listOf("movie", "cinema", "drama", "entertain", "series", "film").any { it in text } -> 2
        listOf("news", "world", "science", "space", "weather").any { it in text } -> 3
        else -> -1
    }
    return CoverKey(genre, p?.iconUrl)
}

@Composable
internal fun GlassHome() {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val s by graph.settings.screenSettings.collectAsStateWithLifecycle(graph.settings.latest)
    val id = s.activePlaylistId
    if (id == null) {
        LaunchedEffect(Unit) { nav.replaceAll(Screen.Welcome) }
        return
    }
    val kids by graph.profiles.kidsOn.collectAsStateWithLifecycle(true)
    val playlist by produceState<app.tiviate.data.db.PlaylistEntity?>(null, id) { value = graph.playlists.get(id) }
    val groups by remember(id) { graph.channels.groups(id) }.collectAsStateWithLifecycle(emptyList())
    val stars by remember(id) { graph.channels.favoriteKeys(id) }.collectAsStateWithLifecycle(emptySet())
    val now = rememberNow()
    val version by remember { graph.channels.guideVersion() }.collectAsStateWithLifecycle(0L)
    var saved by rememberSaveable(id) { mutableStateOf(nav.homeGroup?.let { Category.remember(it) }) }
    LaunchedEffect(Unit) {
        nav.homeGroup?.let { saved = Category.remember(it); nav.homeGroup = null }
    }
    val category = if (s.favoritesOnly) Category.Favorites else Category.restore(saved)
    val scope = rememberCoroutineScope()
    val scroller = rememberScrollState()
    val first = remember { FocusRequester() }
    val onTv = LocalFormFactor.current == FormFactor.TV
    val input = LocalInputModeManager.current
    val touch = !onTv && input.inputMode == InputMode.Touch
    val context = LocalContext.current
    val activity = context as? android.app.Activity
    var upcoming by remember(id) { mutableStateOf<Pair<ChannelEntity, ProgrammeEntity>?>(null) }
    val row = rememberLazyListState()
    var picked by rememberSaveable(id) { mutableStateOf<String?>(null) }
    val channels = remember(id, category) { graph.channels.page(id, category) }.collectAsLazyPagingItems()
    // Home only asks for the visible collection. Paging still handles the full provider list in the guide.
    val line = channels.itemSnapshotList.items.take(24)
    val refs = line.mapNotNull { it.epgRef }
    val schedule by produceState<Map<String, NowNext>>(emptyMap(), refs, now, version) {
        value = if (refs.isEmpty()) emptyMap() else graph.channels.nowNext(refs)
    }
    val channel = line.firstOrNull { it.stableKey == picked } ?: line.firstOrNull()
    val listing = channel?.epgRef?.let { schedule[it] }
    val live = listing?.now
    val title = when (category) {
        Category.Favorites -> t("Favourites")
        Category.Recent -> t("Recent")
        is Category.Group -> groups.firstOrNull { it.name == category.name }?.shownName ?: category.name
        else -> "On now"
    }
    fun choose(group: Category) {
        picked = null
        saved = Category.remember(group)
        scope.launch {
            row.scrollToItem(0)
            scroller.animateScrollTo(0)
        }
    }
    fun guide() {
        app.tiviate.ui.guide.GuideLaunch.startGroup = category
        nav.push(Screen.Guide)
    }
    fun play(c: ChannelEntity) {
        if (s.alwaysExternalPlayer && activity != null) {
            app.tiviate.player.ExternalPlayer.open(activity, c.streamUrl, c.name, useRemembered = true)
        } else {
            graph.player.tune(c, playlist?.userAgent)
            nav.push(Screen.Player)
        }
    }
    BackHandler(enabled = LocalScreenActive.current && upcoming == null && (saved != null || scroller.value > 0)) {
        choose(Category.All)
    }
    LaunchedEffect(id) {
        graph.playlists.refreshGuideIfRunningOut(id)
    }
    val primaryReady = channel != null || channels.loadState.refresh !is LoadState.Loading
    LaunchedEffect(primaryReady, channel != null) {
        if (!touch && primaryReady) {
            if (onTv) input.requestInputMode(InputMode.Keyboard)
            app.tiviate.ui.player.focusSoon(first)
        }
    }
    Covers {
        BoxWithConstraints(Modifier.fillMaxSize().background(GlassBackdrop).testTag("colossus_home")) {
            val width = maxWidth
            val height = maxHeight
            val small = width < 1100.dp || height < 680.dp
            val edge = width * .047f
            val header = if (small) 63.dp else 86.dp
            val depth = (height * .56f).coerceIn(if (small) 332.dp else 458.dp, 610.dp)
                .let { if (small) minOf(it, (height - 220.dp).coerceAtLeast(265.dp)) else it }
            val gap = if (small) 13.dp else 18.dp
            val card = (width * .204f).coerceIn(192.dp, 342.dp)
            // Keep the scroll container below the fixed header so both focus regions have distinct bounds.
            Column(Modifier.fillMaxSize().padding(top = header).verticalScroll(scroller)) {
                Box(Modifier.fillMaxWidth().height(depth - header)) {
                    Crossfade(cover(channel, live), animationSpec = tween(if (ThemeState.animations) 300 else 0),
                        modifier = Modifier.matchParentSize(), label = "Programme cover") { art ->
                        Box(Modifier.fillMaxSize()) {
                            Cover(art.genre, art.url, Modifier.fillMaxSize(), wide = true)
                            HeroShade()
                        }
                    }
                    Column(Modifier.align(Alignment.CenterStart).padding(start = edge).width(if (width < 820.dp) width * .86f else width * .54f),
                        verticalArrangement = Arrangement.spacedBy(if (small) 10.dp else 15.dp)) {
                        if (channel != null) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Copy("LIVE", if (small) 11 else 13, Modifier.background(Color(0xffcd184c), RoundedCornerShape(4.dp))
                                    .padding(horizontal = 8.dp, vertical = 4.dp), FontWeight.Bold, tracking = .8f)
                                Copy(channel.name, if (small) 16 else 20, Modifier.widthIn(max = width * .23f), FontWeight.Medium)
                                if (live != null) Copy(formatTime(live.startMs) + " – " + formatTime(live.stopMs),
                                    if (small) 14 else 17, colour = Mist)
                            }
                            Copy(live?.title ?: channel.name, if (small) 39 else 54, weight = FontWeight.SemiBold, tracking = -1.4f,
                                lines = if (small) 1 else 2)
                            val detail = live?.description?.takeIf { it.isNotBlank() } ?: live?.subtitle ?: listing?.next?.let {
                                "Next  ·  " + formatTime(it.startMs) + "   " + it.title
                            } ?: channel.groupName
                            detail?.let { Copy(it, if (small) 16 else 19, Modifier.fillMaxWidth(.91f), colour = Mist, lines = 2) }
                            Row(Modifier.padding(top = 5.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                Pill("Watch now", Icons.Rounded.PlayArrow, true, small, Modifier.focusRequester(first).testTag("home_watch")) { play(channel) }
                                if (!kids && s.showFavoritesGroup) {
                                    val favourite = channel.stableKey in stars
                                    Pill(if (favourite) "In favourites" else "Add to favourites",
                                        if (favourite) Icons.Rounded.Check else Icons.Rounded.Add, small = small) {
                                        scope.launch { graph.channels.toggleFavorite(id, channel.stableKey) }
                                    }
                                }
                            }
                        } else {
                            val loading = channels.loadState.refresh is LoadState.Loading
                            Copy(if (loading) "Loading channels…" else when (category) {
                                Category.Favorites -> "No favourites yet"
                                Category.Recent -> "No recent channels"
                                else -> "No channels here"
                            }, if (small) 32 else 44, weight = FontWeight.Medium)
                            if (!loading) {
                                if (category != Category.All && !s.favoritesOnly)
                                    Pill("All channels", Icons.Rounded.LiveTv, true, small, Modifier.focusRequester(first)) { choose(Category.All) }
                                else Pill(t("TV guide"), Icons.Rounded.LiveTv, true, small, Modifier.focusRequester(first)) { guide() }
                            }
                        }
                    }
                }
                Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(
                    listOf(Midnight, Color(0xff0f2580), Color(0xff26145e)))).heightIn(min = (height - depth).coerceAtLeast(0.dp))) {
                    if (line.isNotEmpty()) {
                        Row(Modifier.fillMaxWidth().padding(horizontal = edge), verticalAlignment = Alignment.CenterVertically) {
                            Copy(title, if (small) 21 else 27, Modifier.weight(1f), FontWeight.Medium, tracking = -.4f)
                            FocusSurface(onClick = { guide() }, container = Color.Transparent, focusedContainer = Pane) {
                                Row(Modifier.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Copy("Full guide", if (small) 15 else 17, colour = Mist)
                                    Icon(Icons.Rounded.ChevronRight, null, Modifier.size(20.dp), tint = Mist)
                                }
                            }
                        }
                        LazyRow(state = row, horizontalArrangement = Arrangement.spacedBy(gap),
                            contentPadding = PaddingValues(horizontal = edge, vertical = 12.dp)) {
                            items(line, key = { it.id }) { c ->
                                val selected = channel?.id == c.id
                                ProgrammeCard(c, c.epgRef?.let { schedule[it]?.now }, now, selected, card, small,
                                    focus = { if (!touch) picked = c.stableKey },
                                    click = {
                                        if (selected || !touch) play(c) else {
                                            picked = c.stableKey
                                            scope.launch { scroller.animateScrollTo(0) }
                                        }
                                    })
                            }
                        }
                    }
                    if (!s.favoritesOnly) {
                        Copy("Browse channels", if (small) 21 else 27,
                            Modifier.padding(start = edge, top = if (small) 10.dp else 20.dp), FontWeight.Medium)
                        LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(gap)) {
                            item {
                                GlassTile(0, Icons.Rounded.LiveTv, "All channels", "Live TV", Modifier.width(card).height(126.dp), true) { choose(Category.All) }
                            }
                            if (s.showRecentGroup) item {
                                GlassTile(1, Icons.Rounded.History, t("Recent"), "Recently watched", Modifier.width(card).height(126.dp), true) { choose(Category.Recent) }
                            }
                            items(groups.size) { i ->
                                val g = groups[i]
                                GlassTile(i + 2, Icons.Rounded.Tv, g.shownName.orEmpty(), if (g.count == 1) "1 channel" else "${g.count} channels",
                                    Modifier.width(card).height(126.dp), true) { g.name?.let { choose(Category.Group(it)) } }
                            }
                        }
                    }
                    if (line.any { it.epgRef?.let { key -> schedule[key]?.next } != null }) {
                        Copy("Up next", if (small) 21 else 27, Modifier.padding(start = edge, top = 12.dp), FontWeight.Medium)
                        LazyRow(contentPadding = PaddingValues(horizontal = edge, vertical = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(gap)) {
                            items(line) { c ->
                                val next = c.epgRef?.let { schedule[it]?.next }
                                if (next != null) FocusSurface(onClick = { upcoming = c to next }, container = Color(0x30237aff)) {
                                    Column(Modifier.width(card).padding(17.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                        Copy(formatTime(next.startMs), 15, colour = Mist)
                                        Copy(next.title, 19, weight = FontWeight.Medium)
                                        Copy(c.name, 15, colour = Mist)
                                    }
                                }
                            }
                        }
                    }
                    if (!kids) app.tiviate.ui.demand.HomeOnline(s.activeProfileId ?: 0,edge)
                    Spacer(Modifier.height(34.dp))
                }
            }
            GlassNavigation(s, kids, category, null, first.takeIf { primaryReady }, ::choose, ::guide)
        }
    }
    // This sheet draws in the screen's parent Box, so it must be placed above the scrolling content.
    BackHandler(enabled = LocalScreenActive.current && upcoming != null) { upcoming = null }
    upcoming?.let { (c, next) ->
        app.tiviate.ui.guide.UpcomingChoices(c, next, onClose = { upcoming = null }, onMessage = { message ->
            android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
        }) {
            upcoming = null
            play(c)
        }
    }
}

/** The same destinations stay in reach while browsing either half of the IPTV library. */
@Composable
internal fun GlassNavigation(
    s: AppSettings, kids: Boolean, category: Category?, series: Boolean?, first: FocusRequester?,
    choose: (Category) -> Unit, guide: () -> Unit,
) {
    val nav = LocalNavigator.current
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val small = maxWidth < 1100.dp || maxHeight < 680.dp
        val narrow = maxWidth < 960.dp
        val edge = maxWidth * (if (narrow) .025f else .047f)
        Row(Modifier.fillMaxWidth().height(if (small) 63.dp else 86.dp)
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                if (first != null && key.action == android.view.KeyEvent.ACTION_DOWN &&
                    key.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN) {
                    first.requestFocus()
                } else false
            }
            .background(Color(0xff041442)).padding(horizontal = edge),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(if (small) 9.dp else 18.dp)) {
            if (series != null && LocalFormFactor.current == FormFactor.TABLET) TabletBack { nav.back() }
            if (!narrow) Wordmark(small) else ColossusMark(Modifier.size(32.dp))
            val tabs = rememberScrollState()
            Row(Modifier.weight(1f).drawWithContent {
                drawContent()
                val edgeWidth = 30.dp.toPx()
                val bar = Color(0xff041442)
                if (tabs.canScrollForward) drawRect(Brush.horizontalGradient(
                    listOf(Color.Transparent, bar), startX = size.width - edgeWidth, endX = size.width))
                if (tabs.canScrollBackward) drawRect(Brush.horizontalGradient(
                    listOf(bar, Color.Transparent), endX = edgeWidth))
            }.horizontalScroll(tabs), verticalAlignment = Alignment.CenterVertically) {
                Tab("Live TV", series == null && (category == Category.All || s.favoritesOnly), small) { choose(Category.All) }
                Tab(t("TV guide"), false, small) { guide() }
                if (!kids) {
                    Tab("TV Series", series == true, small) { nav.library(true) }
                    Tab(t("Movies"), series == false, small) { nav.library(false) }
                    Tab("Online Sources", false, small) { nav.push(Screen.OnlineSources) }
                }
                if (s.showFavoritesGroup && !s.favoritesOnly) Tab(t("Favourites"), category == Category.Favorites, small) { choose(Category.Favorites) }
                if (!kids) {
                    Tab(t("Recordings"), false, small) { nav.push(Screen.Recordings) }
                    Tab(t("Multi-view"), false, small) { nav.push(Screen.MultiView) }
                }
                if (s.showSports) Tab(t("Sports"), false, small) { nav.push(Screen.Sports) }
            }
            Utility(Icons.Rounded.Search, t("Search")) { nav.push(Screen.Search) }
            if (!kids) Utility(Icons.Rounded.Settings, t("Settings")) { nav.push(Screen.Settings) }
            if (!narrow) Clock(TextStyle(color = Color.White, fontWeight = FontWeight.Medium, fontSize = if (small) 16.sp else 20.sp))
        }
    }
}

@Composable
private fun Tab(name: String, chosen: Boolean, small: Boolean, click: () -> Unit) {
    FocusSurface(onClick = click, container = Color.Transparent, focusedContainer = Pane, scale = 1.02f) {
        Column(Modifier.padding(horizontal = if (small) 12.dp else 17.dp, vertical = 11.dp).width(IntrinsicSize.Max)) {
            Copy(name, if (small) 16 else 19, weight = if (chosen) FontWeight.Bold else FontWeight.Normal,
                colour = if (chosen) Color.White else Mist)
            Spacer(Modifier.height(6.dp))
            Box(Modifier.fillMaxWidth().height(3.dp).background(if (chosen) Color(0xff6eeaff) else Color.Transparent))
        }
    }
}

@Composable
private fun Utility(icon: ImageVector, label: String, onClick: () -> Unit) {
    FocusSurface(onClick = onClick, modifier = Modifier.size(44.dp), container = Color.Transparent, focusedContainer = Pane) {
        Icon(icon, label, Modifier.align(Alignment.Center).size(26.dp), tint = Color.White)
    }
}

@Composable
private fun ProgrammeCard(c: ChannelEntity, p: ProgrammeEntity?, now: Long, selected: Boolean, width: Dp,
                          small: Boolean, focus: () -> Unit, click: () -> Unit) {
    val art = cover(c, p)
    val shape = RoundedCornerShape(11.dp)
    FocusSurface(onClick = click, modifier = Modifier.width(width).onFocusChanged { if (it.isFocused) focus() }
        .then(if (selected) Modifier.border(2.dp, Color.White, shape) else Modifier),
        container = Color(0x382155ae), shape = shape, scale = 1.03f) {
        Column {
            Box(Modifier.fillMaxWidth().aspectRatio(1.88f).clip(shape)) {
                Cover(art.genre, art.url, Modifier.matchParentSize())
                Box(Modifier.matchParentSize().background(Brush.verticalGradient(
                    0f to Color(0x38051544), .48f to Color.Transparent, 1f to Color(0xad010928))))
                ChannelLogo(c, if (small) 30.dp else 38.dp, Modifier.align(Alignment.BottomStart).padding(10.dp))
                if (p != null) ProgressLine(progressOf(p.startMs, p.stopMs, now), Modifier.align(Alignment.BottomCenter),
                    height = 4.dp, color = Color(0xff56e5ff))
            }
            Column(Modifier.padding(horizontal = 13.dp, vertical = if (small) 9.dp else 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Copy(p?.title ?: c.name, if (small) 16 else 19, weight = FontWeight.Medium)
                Copy(if (p != null) c.name + "  ·  " + minutesLeft(p.stopMs, now) + " min left" else c.groupName ?: "Live TV",
                    if (small) 13 else 15, colour = Mist)
            }
        }
    }
}
