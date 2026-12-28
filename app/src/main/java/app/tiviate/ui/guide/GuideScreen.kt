// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
package app.tiviate.ui.guide

import androidx.compose.foundation.clickable
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag as semanticTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.foundation.layout.size
import app.tiviate.ui.player.backgroundWithHole
import app.tiviate.ui.player.VideoSlot
import android.text.format.DateUtils
import android.view.KeyEvent as AndroidKeyEvent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import kotlinx.coroutines.flow.collectLatest
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.sp
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.paging.compose.collectAsLazyPagingItems
import androidx.tv.material3.Text
import app.tiviate.data.AppSettings
import app.tiviate.data.Category
import app.tiviate.data.DisplayMode
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.LocalScreenActive
import app.tiviate.ui.Screen
import app.tiviate.ui.components.KeyAction
import app.tiviate.ui.components.HoldStepper
import app.tiviate.ui.organise.ChannelSheet
import app.tiviate.ui.organise.SheetTarget
import app.tiviate.ui.components.LongPressDetector
import app.tiviate.ui.components.Clock
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.components.ProgressLine
import app.tiviate.ui.components.progressOf
import app.tiviate.ui.components.minutesLeft
import androidx.compose.runtime.mutableLongStateOf
import app.tiviate.ui.player.VideoSurface
import app.tiviate.ui.player.categoryLabel
import app.tiviate.ui.player.focusSoon
import app.tiviate.ui.theme.Tokens
import app.tiviate.ui.components.RemoteImage
import kotlinx.coroutines.launch
import app.tiviate.ui.t
import app.tiviate.ui.tf

/** Spread routine time-label and progress updates over a few display frames.
 * A change of programme or time window remains atomic with the selection. */
internal class GuideClock(start: Long) {
    val header = mutableLongStateOf(start)
    private val groups = Array(4) { mutableLongStateOf(start) }

    fun rowTime(index: Int): Long = groups[index % groups.size].longValue

    suspend fun advance(time: Long, stagger: Boolean, nextFrame: suspend () -> Unit) {
        header.longValue = time
        for (group in groups) {
            if (stagger) nextFrame()
            group.longValue = time
        }
    }
}

@Composable
fun GuideScreen() {
    val store = LocalGraph.current.settings
    val settings by store.screenSettings.collectAsStateWithLifecycle(store.latest)
    GuideTextSize(settings) { GuideScreenBody(settings) }
}

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
private fun GuideScreenBody(settings: AppSettings) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    val activity = androidx.compose.ui.platform.LocalContext.current as? android.app.Activity
    val vm: GuideViewModel = viewModel(factory = GuideViewModel.factory(graph))
    val scope = rememberCoroutineScope()

    val ready by vm.ready.collectAsStateWithLifecycle()
    val category by vm.category.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val current by graph.player.current.collectAsStateWithLifecycle()
    val reminders = remember(settings.reminders) { app.tiviate.data.Reminders.keys(settings) }
    val recordings by remember { graph.db.recordings().observeActive() }.collectAsStateWithLifecycle(emptyList())
    val items = vm.channels.collectAsLazyPagingItems()

    // Read the time in the header and rows that display it. A tick should not
    // rebuild the screen, the input callbacks or the paging collector.
    val tablet = app.tiviate.ui.LocalFormFactor.current == app.tiviate.ui.FormFactor.TABLET
    val clock = remember { GuideClock(System.currentTimeMillis()) }
    val now by clock.header
    val state = remember(tablet) {
        GuideState(System.currentTimeMillis(), windowMs = (if (tablet) 3L else 2L) * 3_600_000L)
    }
    val changes = remember(state) { mutableIntStateOf(0) }
    var tick by changes
    // The time window changes much less often than the cursor. Vertical steps should not
    // restart programme loading or rebuild the entire guide.
    val viewStart by remember(state) {
        derivedStateOf(structuralEqualityPolicy()) { changes.intValue; state.viewStartMs }
    }
    var initialised by remember(category) { mutableStateOf(false) }
    LaunchedEffect(ready) { if (!ready) initialised = false }
    var details by remember { mutableStateOf<FocusBlock?>(null) }
    // Opened from the playing video: Back returns to it instead of asking to exit (GitHub #63).
    val backToVideo = remember { GuideLaunch.fromVideo }
    LaunchedEffect(Unit) { GuideLaunch.fromVideo = false }
    // Back from Movies & Series (opened from the menu) comes back to the menu, on Movies & Series (a viewer's email).
    var side by remember { mutableStateOf(if (GuideLaunch.menuOnLibrary || GuideLaunch.openMenu) SideNav.RAIL else SideNav.GRID) }
    var railStart by remember { mutableStateOf(if (GuideLaunch.menuOnLibrary) RailItem.LIBRARY else RailItem.TV) }
    LaunchedEffect(Unit) { GuideLaunch.menuOnLibrary = false; GuideLaunch.openMenu = false }
    LaunchedEffect(side) { if (side == SideNav.GRID) railStart = RailItem.TV }
    val playlists by vm.playlists.collectAsStateWithLifecycle()
    val playlist by vm.playlist.collectAsStateWithLifecycle()
    val showCatchup = rememberShowCatchup(playlist?.id, settings.showCatchupGroup)
    val archiveDays by remember(playlist?.id) { playlist?.id?.let { graph.db.channels().archiveDays(it) } ?: kotlinx.coroutines.flow.flowOf(0) }
        .collectAsStateWithLifecycle(0)
    LaunchedEffect(settings.epgPastDays, archiveDays) { state.pastDays = maxOf(settings.epgPastDays, archiveDays) }
    val libraryCount by remember(playlist?.id) { graph.library.shownCount(playlist?.id) }
        .collectAsStateWithLifecycle(0)
    // Profiles: a kids profile has no Movies & Series here; the side menu names who is watching.
    val kids by graph.profiles.kidsOn.collectAsStateWithLifecycle(false)
    val profileList by graph.profiles.observe().collectAsStateWithLifecycle(emptyList())
    val activeProfile = profileList.firstOrNull { it.id == settings.activeProfileId }
    val hasGuide by remember(playlist?.id) { playlist?.id?.let { graph.db.channels().hasGuide(it) } ?: kotlinx.coroutines.flow.flowOf(false) }
        .collectAsStateWithLifecycle(false)
    val leftPress = remember { LongPressDetector() }
    val okPress = remember { LongPressDetector() }
    // "This channel" (GitHub issue #5): the tabs above the guide (Up from the top row) and one channel's programmes.
    var tabsFocused by remember { mutableStateOf(false) }
    var listView by remember { mutableStateOf(false) }
    var listChannel by remember { mutableStateOf<app.tiviate.data.db.ChannelEntity?>(null) }
    var listIndex by remember { mutableIntStateOf(-1) }
    var archiveStart by remember { mutableStateOf(false) }
    val programmeList = rememberLazyListState()
    var sheet by remember { mutableStateOf<SheetTarget?>(null) }
    // GitHub #70: the side menu's playlist entry opens the playlists to choose from.
    var pickingPlaylist by remember { mutableStateOf(false) }
    // OK on a show still to come: a small card to be reminded, record it, or watch the channel now.
    var upcoming by remember { mutableStateOf<Pair<app.tiviate.data.db.ChannelEntity, app.tiviate.data.db.ProgrammeEntity>?>(null) }
    val customGroups by vm.customGroups.collectAsStateWithLifecycle()
    FollowCustomGroup(category, customGroups) { vm.selectCategory(it) }
    val listState = if (tablet) rememberLazyListState() else rememberLazyListState(
        prefetchStrategy = remember(scope) { GuideRowPrefetch(scope) }
    )
    val stills = remember { GuideStills() }
    val gridFocus = remember { FocusRequester() }
    var browsing by remember { mutableStateOf<Category?>(null) }

    /** Leaving the groups column right after moving: show (and keep) the group the viewer stopped on. */
    fun commitBrowse() {
        val c = browsing ?: return
        browsing = null
        if (c != category) {
            vm.selectCategory(c)
            state.focusRow(0, emptyList())
            scope.launch { listState.scrollToItem(0) }
            tick++
        }
    }
    // Every start (first open, or back from the TV home screen) refreshes the guide and its preview.
    val appContext = androidx.compose.ui.platform.LocalContext.current.applicationContext
    val logoPx = with(androidx.compose.ui.platform.LocalDensity.current) {
        (if (app.tiviate.ui.theme.ThemeState.bigLogos) 48.dp else 40.dp).roundToPx() * 2
    }
    // Warm nearby logos from the existing paging snapshot. Fetching the entire playlist
    // to take the first 600 allocated thousands of unused channels on every cold open.
    LaunchedEffect(items, listState, playlist?.id, category, logoPx, tablet) {
        val batchStart = derivedStateOf(structuralEqualityPolicy()) {
            (listState.firstVisibleItemIndex / 10 * 10 - 3).coerceAtLeast(0)
        }
        snapshotFlow {
            val start = batchStart.value
            (start until minOf(items.itemCount, start + 36)).mapNotNull { items.peek(it) }
        }.collectLatest { batch ->
            if (batch.isNotEmpty()) app.tiviate.ui.components.prefetchLogos(appContext, batch, logoPx, warmNearby = !tablet)
        }
    }
    LifecycleStartEffect(Unit) {
        vm.open(GuideLaunch.startGroup)
        GuideLaunch.startGroup = null
        state.backToNow(System.currentTimeMillis(), (if (state.row < items.itemCount) items.peek(state.row) else null)?.epgRef?.let { vm.programmes[it] }.orEmpty())
        tick++
        onStopOrDispose { }
    }
    fun visibleRows() = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(1)

    fun channelAt(row: Int) = if (row in 0 until items.itemCount) items.peek(row) else null
    fun rowProgrammes(row: Int) = channelAt(row)?.epgRef?.let { vm.programmes[it] }.orEmpty()

    fun keepRowVisible() {
        val first = listState.firstVisibleItemIndex
        // Fully visible rows only: the last one on screen is usually cut off.
        val fullyVisible = listState.layoutInfo.visibleItemsInfo.count { it.offset + it.size <= listState.layoutInfo.viewportEndOffset }.coerceAtLeast(1)
        val target = when {
            state.row < first -> state.row
            state.row >= first + fullyVisible -> state.row - fullyVisible + 1
            else -> return
        }
        // Scroll during the next measure pass. A forced measure inside the input callback
        // would lay out the grid twice, once before the selection has even moved.
        listState.requestScrollToItem(target.coerceAtLeast(0))
    }

    // An empty group (no favourites yet, Recent cleared, a group gone after a refresh) still gets the
    // focus, so the remote works: Left opens the groups, OK and Menu respond.
    val loadedEmpty = ready && items.itemCount == 0 &&
        items.loadState.refresh is androidx.paging.LoadState.NotLoading && items.loadState.append.endOfPaginationReached
    LaunchedEffect(loadedEmpty, category) {
        if (loadedEmpty && !initialised) {
            initialised = true
            if (side == SideNav.GRID) focusSoon(gridFocus)
        }
    }

    // Open on the playing channel with the programme on air focused.
    LaunchedEffect(ready, items.itemCount, category) {
        if (!ready || items.itemCount == 0 || initialised) return@LaunchedEffect
        val row = vm.initialRow.coerceIn(0, items.itemCount - 1)
        state.focusRow(row, rowProgrammes(row))
        listState.scrollToItem((row - 2).coerceAtLeast(0))
        initialised = true
        tick++
        if (side == SideNav.GRID) focusSoon(gridFocus) // while browsing groups the focus stays there
    }

    // Observe movement outside composition. Four-row batches also cover the previous
    // screen edge and keep new EPG lookups off most vertical navigation steps.
    LaunchedEffect(vm, items, listState, viewStart, state.windowMs) {
        snapshotFlow {
            val first = listState.firstVisibleItemIndex / 4 * 4
            val size = listState.layoutInfo.visibleItemsInfo.size.coerceAtLeast(6)
            val end = minOf(first + size + 10, items.itemCount)
            ((first - 4).coerceAtLeast(0) until end).mapNotNull { channelAt(it)?.epgRef }
        }.collect { refs ->
            vm.ensureProgrammes(refs, viewStart, viewStart + state.windowMs)
        }
    }

    // Resolve a placeholder if the programmes arrive after the cursor. Observing just that
    // case avoids subscribing the screen to every row change.
    LaunchedEffect(state, items, initialised) {
        if (!initialised) return@LaunchedEffect
        snapshotFlow {
            changes.intValue
            if (state.focused?.programme != null) null
            else channelAt(state.row)?.epgRef?.let { ref -> vm.programmes[ref]?.let { state.row to it } }
        }.collect { pending ->
            if (pending != null && pending.first == state.row && state.focused?.programme == null) {
                val before = state.focused
                state.focusRow(state.row, pending.second)
                if (state.focused != before) tick++
            }
        }
    }

    // Another playlist: the focus starts again on its first channel. It kept the last playlist's show, which the header
    // then showed beside the new playlist's channel.
    val shownPlaylist = playlist?.id
    val lastPlaylist = remember { arrayOfNulls<Long>(1) }
    LaunchedEffect(shownPlaylist) {
        val before = lastPlaylist[0]
        lastPlaylist[0] = shownPlaylist
        if (before == null || shownPlaylist == null || before == shownPlaylist || !initialised) return@LaunchedEffect
        state.focusRow(0, emptyList())
        listState.scrollToItem(0)
        tick++
    }

    // A guide left open keeps up with the clock (until the viewer moves in time).
    LaunchedEffect(state) {
        while (true) {
            val time = System.currentTimeMillis()
            kotlinx.coroutines.delay(30_000L - time % 30_000L)
            val updated = System.currentTimeMillis()
            val roll = initialised && state.keepUpWith(updated, rowProgrammes(state.row))
            if (roll) tick++
            clock.advance(updated, stagger = !roll && !tablet) { androidx.compose.runtime.withFrameNanos { } }
        }
    }

    // Holding Up/Down steps on its own, faster the longer it is held (same pace as the timeshift
    // panel). The remote's uneven repeats were what made a long scroll stutter. At the top the
    // hold just stops (a single Up there goes to the tabs, but a hold shouldn't jump into them).
    val guideHold = remember { HoldStepper { delta ->
        val rows = items.itemCount
        // An empty group (or the list still loading): nothing to step through (95 crash reports, 0.8.0).
        if (rows == 0 || (delta < 0 && state.row == 0)) return@HoldStepper
        state.keepUpWith(System.currentTimeMillis(), rowProgrammes(state.row))
        state.moveRow(delta, rows, rowProgrammes((state.row + delta).coerceIn(0, rows - 1)))
        keepRowVisible()
        tick++
    } }

    fun openSheet() {
        val pid = playlist?.id ?: return
        sheet = SheetTarget(channelAt(state.row)?.playlistId ?: pid, channelAt(state.row), category, state.focused?.programme?.title, state.focused?.programme?.startMs, state.focused?.programme?.stopMs)
    }

    fun fullscreen() {
        vm.leavingForPlayer()
        nav.openGuidePlayer()
    }

    /** OK on [block] of [channel]: what aired plays from the archive, fullscreen (true); otherwise the channel live. */
    fun okOn(channel: app.tiviate.data.db.ChannelEntity, block: FocusBlock?): Boolean {
        stills.stop()
        val nowMs = System.currentTimeMillis()
        // A programme that already aired plays from the channel's archive (catch-up), fullscreen.
        // (Also where the guide has no information: that half hour of the archive.)
        if (block != null && block.stopMs <= nowMs && !settings.alwaysExternalPlayer && vm.playCatchup(channel, block)) {
            fullscreen()
            return true
        }
        // Other programmes play the channel live; a programme's description is in the long-OK menu.
        when {
            channel.stableKey == current?.stableKey -> fullscreen() // already playing: go fullscreen, no reconnect
            settings.alwaysExternalPlayer -> app.tiviate.player.ExternalPlayer.open(activity ?: return false, channel.streamUrl, channel.name, useRemembered = true)
            else -> vm.tune(channel) // preview it here; a second OK goes fullscreen
        }
        return false
    }

    fun onOk() {
        val channel = channelAt(state.row) ?: return
        val block = state.focused
        val nowMs = System.currentTimeMillis()
        // A show still to come (the owner: OK played what was on instead of offering a reminder).
        block?.programme?.takeIf { it.startMs > nowMs }?.let { upcoming = channel to it; return }
        val live = block == null || (block.startMs <= nowMs && nowMs < block.stopMs)
        if (okOn(channel, block)) return
        if (!live) {
            state.backToNow(nowMs, rowProgrammes(state.row))
            tick++
        }
    }

    val listProgrammes = if (listView) rememberChannelProgrammes(listChannel, settings.epgPastDays, now, settings.catchupGuess)
        else emptyList()
    // The list starts on what is on now and keeps the selected programme in view.
    LaunchedEffect(listProgrammes) {
        if (listView && listIndex < 0 && listProgrammes.isNotEmpty()) {
            val onAir = onAirIndex(listProgrammes, System.currentTimeMillis())
            listIndex = if (archiveStart) (onAir - 1).coerceAtLeast(0) else onAir // the archive opens on what aired last
        }
    }
    LaunchedEffect(listIndex, listView) { if (listView && listIndex >= 0) runCatching { programmeList.animateScrollToItem((listIndex - 2).coerceAtLeast(0)) } /* report #156 */ }

    fun openList(channel: app.tiviate.data.db.ChannelEntity? = channelAt(state.row)) {
        listChannel = channel
        listIndex = -1
        listView = true
    }

    // Player options → Archive: straight to the playing channel's programmes.
    LaunchedEffect(Unit) {
        val key = GuideLaunch.archiveOf ?: return@LaunchedEffect
        GuideLaunch.archiveOf = null
        graph.player.current.value?.takeIf { it.stableKey == key }?.let { tabsFocused = false; archiveStart = true; openList(it) }
    }

    fun listSheet() {
        val p = listProgrammes.getOrNull(listIndex)
        val ch = listChannel ?: return
        sheet = SheetTarget(ch.playlistId, ch, category, p?.title, p?.startMs, p?.stopMs)
    }

    // The tabs above the guide and "This channel": Up and Down move, OK plays (what aired from the archive), long OK: menu.
    fun handleListKey(native: AndroidKeyEvent): Boolean {
        val code = native.keyCode
        if (!tabsFocused && (code == AndroidKeyEvent.KEYCODE_DPAD_CENTER || code == AndroidKeyEvent.KEYCODE_ENTER)) {
            when (okPress.onKey(native)) {
                KeyAction.Short -> listProgrammes.getOrNull(listIndex)?.let { p -> listChannel?.let { okOn(it, FocusBlock(p.startMs, p.stopMs, p)) } }
                KeyAction.Long -> listSheet()
                KeyAction.None -> Unit
            }
            return true
        }
        if (native.action != AndroidKeyEvent.ACTION_DOWN) return false
        when (code) {
            AndroidKeyEvent.KEYCODE_DPAD_UP -> when {
                tabsFocused -> Unit
                listIndex <= 0 -> tabsFocused = true
                else -> listIndex--
            }
            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> when {
                tabsFocused -> tabsFocused = false
                listIndex < listProgrammes.lastIndex -> listIndex++
            }
            AndroidKeyEvent.KEYCODE_DPAD_CENTER, AndroidKeyEvent.KEYCODE_ENTER -> tabsFocused = false
            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> if (tabsFocused) listView = false
            // The tabs sit above the top row: This channel is the one in the preview (GitHub issue #7), not that row's.
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> if (tabsFocused && !listView) openList(current ?: channelAt(state.row))
            AndroidKeyEvent.KEYCODE_MENU -> if (!tabsFocused) listSheet()
            AndroidKeyEvent.KEYCODE_GUIDE -> if (listView) nav.back() else openList()
            else -> return false
        }
        tick++
        return true
    }

    fun handleKey(native: AndroidKeyEvent): Boolean {
        if (tabsFocused || listView) return handleListKey(native)
        // Left on the programme on air opens the groups column; a long Left (or Left elsewhere) moves in time.
        if (native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_LEFT) {
            state.keepUpWith(System.currentTimeMillis(), rowProgrammes(state.row)) // what is on air right now, as for Right
            if (!state.leftOpensGroups(System.currentTimeMillis())) {
                if (native.action == AndroidKeyEvent.ACTION_DOWN) {
                    state.moveTime(-1, rowProgrammes(state.row))
                    keepRowVisible()
                    tick++
                }
                return true
            }
            // "Left goes back to aired programmes" (Settings): on a channel with an archive, a long Left opens the groups.
            val toArchive = settings.leftToArchive &&
                channelAt(state.row)?.let { app.tiviate.core.catchup.Catchup.supported(app.tiviate.core.catchup.Catchup.effectiveType(it.catchupType, it.catchupSource, settings.catchupGuess), it.catchupSource) } == true
            val back = { state.moveTime(-1, rowProgrammes(state.row)); keepRowVisible(); tick++ }
            when (leftPress.onKey(native)) {
                KeyAction.Short -> if (toArchive) back() else { side = SideNav.GROUPS }
                KeyAction.Long -> if (toArchive) { side = SideNav.GROUPS } else back()
                KeyAction.None -> Unit
            }
            return true
        }
        // OK: preview / fullscreen / details; long OK: the channel and programme menu.
        if (native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_CENTER || native.keyCode == AndroidKeyEvent.KEYCODE_ENTER) {
            when (okPress.onKey(native)) {
                KeyAction.Short -> onOk()
                KeyAction.Long -> openSheet()
                KeyAction.None -> Unit
            }
            return true
        }
        // Repeats of a held Up/Down are ignored: the hold below steps on its own (faster and
        // smoother than the remote's uneven repeats, which restarted the scroll each time).
        if (native.action == AndroidKeyEvent.ACTION_UP &&
            (native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_UP || native.keyCode == AndroidKeyEvent.KEYCODE_DPAD_DOWN)) {
            guideHold.stop()
            return true
        }
        if (native.action != AndroidKeyEvent.ACTION_DOWN) return false
        val rows = items.itemCount
        state.keepUpWith(System.currentTimeMillis(), rowProgrammes(state.row)) // Up/Down land on what is on now
        when (native.keyCode) {
            // Up on the top row: the tabs above the guide.
            // Up on the top row: the tabs above the guide (GitHub #5); a hold that reaches the top just stops there.
            AndroidKeyEvent.KEYCODE_DPAD_UP -> if (native.repeatCount == 0) { if (state.row == 0) tabsFocused = true else guideHold.start(-1, scope); return true }
            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> if (native.repeatCount == 0) {
                // "Loop lists": Down on the last row goes back to the first (Up on the first stays the tabs' key, GitHub #5).
                if (settings.wrapLists && rows > 1 && state.row == rows - 1) {
                    state.focusRow(0, rowProgrammes(0))
                    scope.launch { listState.scrollToItem(0) }
                } else { guideHold.start(+1, scope); return true }
            }
            AndroidKeyEvent.KEYCODE_CHANNEL_UP, AndroidKeyEvent.KEYCODE_PAGE_UP ->
                visibleRows().let { n -> state.moveRow(-n, rows, rowProgrammes((state.row - n).coerceAtLeast(0))) }
            AndroidKeyEvent.KEYCODE_CHANNEL_DOWN, AndroidKeyEvent.KEYCODE_PAGE_DOWN ->
                visibleRows().let { n -> state.moveRow(n, rows, rowProgrammes((state.row + n).coerceAtMost(rows - 1))) }
            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> state.moveTime(+1, rowProgrammes(state.row))
            AndroidKeyEvent.KEYCODE_MEDIA_FAST_FORWARD, AndroidKeyEvent.KEYCODE_MEDIA_NEXT -> state.jumpHours(2, rowProgrammes(state.row))
            AndroidKeyEvent.KEYCODE_MEDIA_REWIND, AndroidKeyEvent.KEYCODE_MEDIA_PREVIOUS -> state.jumpHours(-2, rowProgrammes(state.row))
            AndroidKeyEvent.KEYCODE_MENU -> { openSheet(); return true }
            // The Guide key: this channel's programmes; again: back to the video.
            AndroidKeyEvent.KEYCODE_GUIDE -> { openList(); tick++; return true }
            else -> return false
        }
        keepRowVisible()
        tick++
        return true
    }

    // Back closes what is open; on the bare guide it leaves the app (after a second press unless turned off).
    var lastBackAt by remember { mutableStateOf(0L) }
    var toast by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(toast) { if (toast != null) { kotlinx.coroutines.delay(2_000); toast = null } }
    fun leave() {
        when {
            // "Back in the TV guide returns to the channel" (Settings, GitHub #63): Back goes between the video and the guide.
            settings.guideBackToVideo && current != null -> nav.replaceAll(app.tiviate.ui.Screen.Player)
            !settings.confirmExit || System.currentTimeMillis() - lastBackAt < 2_000 -> activity?.finish()
            else -> {
                lastBackAt = System.currentTimeMillis()
                toast = t("Press Back again to exit")
            }
        }
    }
    // "Back opens the menus" (Settings, GitHub #198): Back walks out the way Left goes in, guide → groups → side menu → out.
    val backOut = settings.backThroughMenus
    BackHandler(enabled = LocalScreenActive.current) {
        stills.stop()
        when {
            upcoming != null -> upcoming = null
            sheet != null -> sheet = null
            pickingPlaylist -> pickingPlaylist = false
            details != null -> details = null
            side == SideNav.RAIL -> { if (backOut) leave() else side = SideNav.GROUPS }
            side == SideNav.GROUPS -> { if (backOut) side = SideNav.RAIL else { commitBrowse(); side = SideNav.GRID } }
            listView || tabsFocused -> { listView = false; tabsFocused = false; tick++ }
            // Moved back (or ahead) in time: Back returns to what is on now first.
            !state.followsNow -> { state.backToNow(System.currentTimeMillis(), rowProgrammes(state.row)); tick++ }
            // A first OK tunes only the preview. Back closes it without discarding the grid cursor.
            nav.previous == Screen.Home && current != null && !backToVideo -> {
                graph.player.stop()
                graph.player.clearScreenResume()
            }
            backOut -> side = SideNav.GROUPS
            backToVideo || nav.previous is Screen.Library -> nav.back()
            nav.entries.firstOrNull() == Screen.Home -> nav.replaceAll(Screen.Home)
            else -> leave()
        }
    }
    LaunchedEffect(details, side, sheet, upcoming) { if (details == null && sheet == null && upcoming == null && side == SideNav.GRID && initialised) focusSoon(gridFocus) }
    // The group browsed to is saved once the groups column closes (not on every move).
    LaunchedEffect(side) { if (side == SideNav.GRID) vm.rememberGroup() }

    // Overlay mode: the guide sits over the full-screen video instead of next to a preview window.
    if (settings.guideOverlay && current != null) {
        VideoSlot(settings.displayModeFor(current?.let { "${it.playlistId}:${it.stableKey}" }), settings.zoomPercent, Modifier.fillMaxSize())
    }
    var previewRect by remember { mutableStateOf<androidx.compose.ui.geometry.Rect?>(null) }
    // The preview's bounds are on-screen; the guide column starts further right while the groups are open.
    var guideOrigin by remember { mutableStateOf(androidx.compose.ui.geometry.Offset.Zero) }
    // Moving through the groups shows that group's channels after a short pause (no OK needed).
    LaunchedEffect(browsing) {
        val c = browsing ?: return@LaunchedEffect
        kotlinx.coroutines.delay(300)
        if (c != category) {
            vm.selectCategory(c, save = false)
            state.focusRow(0, emptyList())
            listState.scrollToItem(0)
            tick++
        }
    }
    // The side menu and groups sit beside the guide and push it right, so the channels stay in view.
    LaunchedEffect(side == SideNav.RAIL || side == SideNav.GROUPS) {
        if (side != SideNav.GRID) playlist?.id?.let { pid -> graph.channels.warmSportsAndRadar(pid, settings.showSports && hasGuide, settings.showRadar && hasGuide && !kids) }
    }
    if (tablet && side != SideNav.GRID) {
        app.tiviate.ui.glass.TabletBack(Modifier.padding(start=12.dp,top=5.dp)) { side=SideNav.GRID }
    }
    Row(Modifier.fillMaxSize().padding(top=if (tablet && side != SideNav.GRID) 57.dp else 0.dp)) {
    if (tablet && side == SideNav.GRID) {
        ColossusRail(
            favourite = category == Category.Favorites, allowGroups = !settings.favoritesOnly && settings.showFavoritesGroup,
            kids = kids,
            onMenu = { side = SideNav.RAIL },
            onGroups = { side = SideNav.GROUPS },
            onStars = {
                listView = false
                tabsFocused = false
                browsing = null
                vm.selectCategory(if (category == Category.Favorites) Category.All else Category.Favorites)
                state.backToNow(System.currentTimeMillis(), emptyList())
                state.focusRow(0, emptyList())
                scope.launch { listState.scrollToItem(0) }
                tick++
            }
        )
    }
    if (side != SideNav.GRID) {
        Row(Modifier.fillMaxHeight().background(Tokens.Background)) {
            if (side == SideNav.RAIL) {
                NavRail(
                    onSearch = { side = SideNav.GRID; nav.push(Screen.Search) },
                    onTv = { side = SideNav.GROUPS },
                    onSettings = { side = SideNav.GRID; nav.push(Screen.Settings) },
                    onOnlineSources = if (!kids) ({ side = SideNav.GRID; nav.push(Screen.OnlineSources) }) else null,
                    onLibrary = if (!kids) ({ series -> side = SideNav.GRID; GuideLaunch.menuOnLibrary = true; nav.library(series) }) else null,
                    onRecordings = { side = SideNav.GRID; nav.push(Screen.Recordings) },
                    onSports = if (settings.showSports && (hasGuide || settings.sports.sportsScores)) ({ side = SideNav.GRID; nav.push(Screen.Sports) }) else null,
                    onRadar = if (settings.showRadar && hasGuide && !kids) ({ side = SideNav.GRID; nav.push(Screen.Radar) }) else null,
                    onAssistant = if (!kids && settings.assistantShown) ({ side = SideNav.GRID; nav.push(Screen.Assistant) }) else null,
                    playlistName = playlist?.name,
                    onPlaylists = if (playlists.count { it.enabled } > 1) ({ pickingPlaylist = true }) else null,
                    profileName = if (settings.profiles) activeProfile?.name ?: t("Profiles") else null,
                    onProfile = { graph.askProfile.value = true },
                    focusFirst = railStart,
                    order = settings.menuEntries, hidden = settings.hiddenMenuEntries,
                )
            }
            GroupsColumn(
                playlistName = playlist?.name,
                playlistKind = when (playlist?.type) {
                    app.tiviate.data.db.PlaylistType.M3U_URL -> t("M3U link")
                    app.tiviate.data.db.PlaylistType.M3U_FILE -> t("Local file")
                    app.tiviate.data.db.PlaylistType.XTREAM -> t("Xtream Codes")
                    app.tiviate.data.db.PlaylistType.STALKER -> t("Stalker portal")
                    null -> null
                },
                entries = remember(groups, playlists, playlist?.id, customGroups, settings.showAllChannels, settings.showFavoritesGroup, settings.showRecentGroup, settings.favoritesOnly, showCatchup, settings.allPlaylistsChannels, settings.playlistSections) {
                    groupEntries(groups, playlists, playlist?.id, customGroups, settings.showAllChannels, settings.showFavoritesGroup, settings.showRecentGroup, settings.favoritesOnly, showCatchup, allPlaylistsChannels = settings.allPlaylistsChannels)
                        .let { if (settings.playlistSections) groupTree(it, playlists, playlist?.id) else it }
                },
                selected = category,
                onPick = { picked ->
                    browsing = null
                    side = SideNav.GRID
                    if (picked != category) {
                        vm.selectCategory(picked)
                        state.focusRow(0, emptyList())
                        scope.launch { listState.scrollToItem(0) }
                        tick++
                    }
                },
                onSwitch = { p -> browsing = null; side = SideNav.GRID; vm.switchPlaylist(p.id) },
                onLeft = { side = SideNav.RAIL },
                onRight = { commitBrowse(); side = SideNav.GRID },
                onBrowse = { browsing = it },
                onHold = { c -> playlist?.id?.let { sheet = SheetTarget(it, null, c) } },
                active = side == SideNav.GROUPS,
            )
        }
    }
    Column(
        Modifier.weight(1f).fillMaxHeight()
            .onGloballyPositioned { guideOrigin = it.positionInRoot() }
            .then(
                // Report 248: Settings → Panel transparency reaches the guide over the video too (0 % keeps it as it was).
                if (settings.guideOverlay) Modifier.background(Tokens.Background.copy(alpha = 0.82f * (1f - app.tiviate.ui.theme.ThemeState.transparency / 100f)))
                else Modifier.backgroundWithHole(Tokens.Background, { previewRect?.translate(-guideOrigin) }, cornerRadius = 10.dp),
            )
            .testTag("guide_screen"),
    ) {
        // The clock shares the tab bar, leaving the full width below for the preview and synopsis.
        BoxWithConstraints(Modifier.fillMaxWidth().background(Color(0xb2092050)).testTag("guide_top_bar")) {
            val wide = maxWidth >= 680.dp
            val jumps = tablet && !listView && side == SideNav.GRID
            val inline = maxWidth >= 760.dp
            val showDate = wide && (!jumps || maxWidth >= 850.dp)
            val timeControls: @Composable () -> Unit = {
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    TimeJump("−2 h") { state.jumpHours(-2, rowProgrammes(state.row)); tick++ }
                    TimeJump(t("Now")) { state.backToNow(System.currentTimeMillis(), rowProgrammes(state.row)); tick++ }
                    TimeJump("+2 h") { state.jumpHours(2, rowProgrammes(state.row)); tick++ }
                }
            }
            Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).height(if (tablet) 52.dp else 44.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (wide) app.tiviate.ui.ColossusMark(Modifier.size(26.dp))
                    GuideTabs(listView, tabsFocused) { list ->
                        if (!list) listView = false else if (!listView) openList(current ?: channelAt(state.row))
                        tabsFocused = false
                        tick++
                    }
                    androidx.compose.foundation.layout.Spacer(Modifier.weight(1f))
                    if (jumps && inline) timeControls()
                    if (showDate && !app.tiviate.ui.theme.ThemeState.clockShowDate) {
                        val day = remember(now) { java.text.SimpleDateFormat("EEE, d MMM", java.util.Locale.getDefault()).format(java.util.Date(now)) }
                        Text(day, style = TextStyle(color = Tokens.TextSecondary, fontSize = 15.sp))
                    }
                    Clock(TextStyle(color = Tokens.Text, fontSize = if (tablet) 21.sp else 18.sp,
                        fontWeight = FontWeight.SemiBold), Modifier.testTag("guide_clock"))
                }
                if (jumps && !inline) timeControls()
            }
        }
        // Top: live preview of the playing channel and details of the focused programme.
        // "Smaller video preview in the TV guide" leaves more rows of the guide in view (Reddit, 5 Dec 2026).
        val top = if (settings.guideSmallPreview) 0.25f else if (tablet) 0.325f else 0.4f
        GuideHeaderFocus(state, changes, immediate = tablet || listView) { headerRow, headerBlock ->
            val focusedChannel = if (listView) listChannel else channelAt(headerRow)
            Row(Modifier.fillMaxWidth().weight(top).padding(start = Tokens.SafeMargin, end = Tokens.SafeMargin, top = 10.dp, bottom = 10.dp), horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                if (!settings.guideOverlay) Box(Modifier.fillMaxHeight().aspectRatio(16f / 9f).testTag("guide_preview")
                    .then(if (tablet) Modifier.focusProperties { canFocus=false }.clickable {
                        if (current != null) {
                            fullscreen()
                        } else channelAt(state.row)?.let { okOn(it, null) }
                    } else Modifier), contentAlignment = Alignment.Center) {
                    val playback by graph.player.engine.state.collectAsStateWithLifecycle()
                    // The still decoder has its own offscreen surface. Registering a
                    // video slot here would inflate Media3's entire player while idle.
                    if (current != null || playback.channelKey != null) {
                        VideoSlot(DisplayMode.FIT, 100, Modifier.fillMaxSize(), onBounds = { previewRect = it })
                    }
                    when {
                        playback.channelKey == null -> {
                            val owner = playlists.firstOrNull { it.id == focusedChannel?.playlistId }
                            IdleGuidePreview(focusedChannel, headerBlock, settings, owner?.userAgent, stills,
                                permitted = ready && initialised && current == null && !listView && !tabsFocused &&
                                    side == SideNav.GRID && sheet == null && upcoming == null && details == null &&
                                    !pickingPlaylist && !graph.demo && owner?.enabled == true &&
                                    recordings.none { it.playlistId == owner.id && it.status == app.tiviate.data.db.RecordingStatus.RECORDING }
                            ) {
                                changes.intValue
                                state.row == headerRow && state.focused == headerBlock
                            }
                        }
                        playback.issue != null -> Text(t(playback.issue!!.title), modifier = Modifier.padding(16.dp), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                        playback.isBuffering -> app.tiviate.ui.components.Spinner(32.dp)
                    }
                    // Discussion #107: the playing channel's picture quality, as the info bar shows it.
                    if (playback.videoHeight > 0 && playback.issue == null) {
                        Text(
                            app.tiviate.ui.player.resolutionLabel(playback.videoHeight, playback.videoWidth),
                            modifier = Modifier.align(Alignment.BottomEnd).padding(8.dp).background(Tokens.Scrim, Tokens.SmallShape)
                                .padding(horizontal = 8.dp, vertical = 2.dp).testTag("guide_preview_quality"),
                            style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize, fontWeight = FontWeight.SemiBold),
                        )
                    }
                }
                val listed = listProgrammes.getOrNull(listIndex)?.takeIf { listView }
                FocusDetails(listed?.let { FocusBlock(it.startMs, it.stopMs, it) } ?: headerBlock.takeIf { !listView }, focusedChannel, now, Modifier.weight(1f))
            }

        }

        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f - top).padding(horizontal = 12.dp)
                // One holder takes the keys for the grid and "This channel" alike (the guide's own key handling).
                .focusRequester(gridFocus).focusable().onKeyEvent { handleKey(it.nativeKeyEvent) },
        ) {
            val stripWidth = maxWidth - GUIDE_CHANNEL_WIDTH
            Column(Modifier.fillMaxSize()) {
                if (listView) {
                    ChannelProgrammes(listChannel, listProgrammes, now, listIndex.takeIf { !tabsFocused }, programmeList, guessCatchup = settings.catchupGuess, modifier = Modifier.fillMaxSize()) { p ->
                        val i = listProgrammes.indexOf(p)
                        if (i == listIndex && !tabsFocused) listChannel?.let { okOn(it, FocusBlock(p.startMs, p.stopMs, p)) } else listIndex = i
                        tabsFocused = false
                        tick++
                    }
                    return@Column
                }
                GuideHeader(viewStart, state.windowMs, state.slotMs, stripWidth, dayLabel(viewStart, now) + "  ·  " + categoryLabel(category), nowMs = now)
                // Touch screens (a tablet held sideways) and pointers (an air mouse on a TV box, TOX3 report #70; TVs once
                // ignored them): drag sideways through time, up and down through channels; a click picks, a second plays.
                val stripPx = with(androidx.compose.ui.platform.LocalDensity.current) { stripWidth.toPx() }
                val channelPx = with(androidx.compose.ui.platform.LocalDensity.current) { GUIDE_CHANNEL_WIDTH.toPx() }
                Box(
                    Modifier.fillMaxSize().then(
                        Modifier.pointerInput(stripPx) {
                            var pending = 0f
                            detectHorizontalDragGestures(onDragEnd = { pending = 0f }) { change, dx ->
                                change.consume()
                                pending += dx
                                val ms = (-pending / stripPx * state.windowMs).toLong()
                                if (kotlin.math.abs(ms) >= 2 * 60_000L) { // a redraw per 2 minutes, not per frame
                                    pending = 0f
                                    state.panBy(ms)
                                    tick++
                                }
                            }
                        },
                    ),
                ) {
                    val windowMs = state.windowMs
                    if (tablet && loadedEmpty) {
                        Box(Modifier.fillMaxSize(),contentAlignment=Alignment.Center) {
                            Text(if (category == Category.Favorites) "Long-press a channel in the guide to add a favourite." else "No channels in this group.",
                                style=TextStyle(color=Tokens.TextSecondary,fontSize=Tokens.BodySize))
                        }
                    }
                    NowLine(viewStart, state.windowMs, now, stripWidth) // under the rows: shows between tiles, behind no words
                    BoxWithConstraints(Modifier.fillMaxSize()) {
                    val rowHeight = wholeRowHeight(maxHeight, usual = guideRowHeight(guideScale(settings)), smallest = 48.dp * guideScale(settings).coerceAtLeast(1f))
                    LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                    ) {
                        items(count = items.itemCount, key = { i -> channelAt(i)?.id ?: -i.toLong() - 1 }, contentType = { "row" }) { i ->
                            val channel = items[i]
                            val rowNow = clock.rowTime(i)
                            val cursor = remember(i, state) {
                                derivedStateOf(structuralEqualityPolicy()) {
                                    changes.intValue
                                    if (i == state.row) state.focused else null
                                }
                            }
                            // Avoid rebuilding programme text and logos on ordinary vertical moves.
                            // Short clustered shows, gaps and touch retain full row selection.
                            val selected by remember(cursor, tablet, stripWidth, windowMs, rowNow) {
                                derivedStateOf(structuralEqualityPolicy()) {
                                    cursor.value?.takeUnless { !tablet && it.liveCursor(rowNow, stripWidth, windowMs) }
                                }
                            }
                            // One EPG batch changes the shared map. Only rows with changed
                            // programmes should need to recompose and measure their tiles.
                            val ref = channel?.epgRef
                            val schedule by remember(vm, ref) {
                                derivedStateOf(structuralEqualityPolicy()) { ref?.let { vm.programmes[it] } }
                            }
                            val rowList = schedule.orEmpty()
                            val guideLoaded = ref == null || schedule != null
                            val empty = remember(rowList, viewStart, windowMs) { state.emptyBlocks(rowList, viewStart, viewStart + windowMs) }
                            Box(
                                Modifier.pointerInput(i, viewStart, rowList) {
                                    // A tap selects the programme under the finger; tapping it again plays (like OK).
                                    detectTapGestures(onLongPress = { pos ->
                                        val ch = channel ?: return@detectTapGestures
                                        val at = if (pos.x < channelPx) System.currentTimeMillis()
                                            else viewStart + ((pos.x - channelPx) / stripPx * windowMs).toLong()
                                        state.tapAt(i, at, rowList)
                                        tick++
                                        val p = state.focused?.programme
                                        sheet = SheetTarget(ch.playlistId, ch, category, p?.title, p?.startMs, p?.stopMs)
                                    }) { pos ->
                                        if (tablet && pos.x < channelPx) {
                                            tabsFocused = false
                                            state.focusRow(i, rowList)
                                            state.backToNow(System.currentTimeMillis(), rowList)
                                            tick++
                                            channel?.let { okOn(it, null) }
                                            return@detectTapGestures
                                        }
                                        val at = viewStart + ((pos.x - channelPx).coerceAtLeast(0f) / stripPx * windowMs).toLong()
                                        val block = state.blockAt(rowList, at)
                                        tabsFocused = false
                                        if (i == state.row && state.focused == block) onOk() else { state.tapAt(i, at, rowList); tick++ }
                                    }
                                },
                            ) {
                            GuideRow(
                                channel = channel,
                                programmes = rowList,
                                emptyBlocks = empty,
                                viewStartMs = viewStart,
                                windowMs = state.windowMs,
                                nowMs = rowNow,
                                stripWidth = stripWidth,
                                isPlaying = channel != null && channel.stableKey == current?.stableKey,
                                showNumber = settings.showChannelNumbers,
                                focused = selected,
                                highlight = settings.guideHighlight,
                                reminders = reminders,
                                recordings = recordings,
                                guessCatchup = settings.catchupGuess,
                                number = if (app.tiviate.data.numbersFromOne(category, settings.numberEachGroup, settings.numberFavorites)) i + 1 else null,
                                rowHeight = rowHeight,
                                genreColours = settings.genreColours,
                                guideLoaded = guideLoaded,
                                liveSelection = if (tablet) null else cursor,
                            )
                            if (!tablet) LiveCursor(cursor, rowNow, viewStart, windowMs, stripWidth, Modifier.matchParentSize())
                            }
                        }
                    }
                    }
                }
            }
        }
    }
    }
    details?.let { ProgrammeDetailsDialog(it) { details = null } }
    upcoming?.let { (ch, p) ->
        UpcomingChoices(ch, p, onClose = { upcoming = null }, onMessage = { toast = it }) {
            upcoming = null
            // Watch now: what OK did before, the channel live, and the guide back on now.
            if (!okOn(ch, FocusBlock(p.startMs, p.stopMs, p))) { state.backToNow(System.currentTimeMillis(), rowProgrammes(state.row)); tick++ }
        }
    }
    if (pickingPlaylist) {
        app.tiviate.ui.player.ChoiceDialog(
            t("Playlists"),
            playlists.filter { it.enabled }.map { p ->
                app.tiviate.ui.player.Choice(p.name, p.id == playlist?.id) {
                    pickingPlaylist = false
                    side = SideNav.GRID
                    if (p.id != playlist?.id) { browsing = null; vm.switchPlaylist(p.id) }
                }
            },
            tag = "playlist_picker", onDismiss = { pickingPlaylist = false },
        )
    }
    sheet?.let { t ->
        ChannelSheet(
            t, onClose = { sheet = null }, onDescription = state.focused?.let { b -> { details = b } }, onMessage = { toast = it },
            // Any channel's programmes as a list (GitHub issue #7).
            onProgrammes = t.channel?.let { c -> { tabsFocused = false; openList(c) } },
            onStartedOver = { fullscreen() }, // fullscreen, as for a programme from the archive
        )
    }
    toast?.let { app.tiviate.ui.player.Toast(it) }
}

/** OK on a show still to come (the guide, Radar): be reminded, record it (not on a kids profile), or watch the channel now. */
@Composable
internal fun UpcomingChoices(
    ch: app.tiviate.data.db.ChannelEntity, p: app.tiviate.data.db.ProgrammeEntity,
    onClose: () -> Unit, onMessage: (String) -> Unit, onWatch: () -> Unit,
) {
    val graph = LocalGraph.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val settings by graph.settings.settings.collectAsState(initial = app.tiviate.data.AppSettings())
    val kids by graph.profiles.kidsOn.collectAsState(initial = false)
    val active by remember { graph.db.recordings().observeActive() }.collectAsState(initial = emptyList())
    val now = System.currentTimeMillis()
    val reminded = app.tiviate.data.Reminders.key(ch.playlistId, ch.stableKey, p.startMs) in app.tiviate.data.Reminders.keys(settings)
    val booked = active.firstOrNull { it.playlistId == ch.playlistId && it.stableKey == ch.stableKey && it.stopMs >= p.stopMs && it.title == p.title }
    val choices = buildList {
        add(app.tiviate.ui.player.Choice(if (reminded) t("Cancel reminder") else t("Remind me"), false) {
            onClose()
            graph.appScope.launch {
                val set = app.tiviate.data.Reminders.toggle(context, graph.settings, ch, p.title, p.startMs)
                onMessage(if (set) tf("Reminder set for %s", dayLabel(p.startMs, now) + " " + android.text.format.DateFormat.getTimeFormat(context).format(java.util.Date(p.startMs))) else t("Reminder cancelled"))
            }
        })
        if (settings.recordingAllowed && !kids) add(app.tiviate.ui.player.Choice(if (booked != null) t("Cancel recording") else t("Record"), false) {
            onClose()
            graph.appScope.launch {
                if (booked != null) {
                    app.tiviate.data.record.Recordings.stop(context, booked.id)
                    onMessage(t("Recording cancelled"))
                } else {
                    app.tiviate.data.record.Recordings.schedule(context, ch, p.title, p.startMs, p.stopMs + app.tiviate.data.record.Recordings.lateMs(settings))
                    onMessage(t("Recording scheduled"))
                }
            }
        })
        add(app.tiviate.ui.player.Choice(t("Watch now"), false, onClick = onWatch))
    }
    app.tiviate.ui.player.ChoiceDialog(
        p.title, choices, tag = "upcoming_choices", onDismiss = onClose,
        message = dayLabel(p.startMs, now) + " · " + guideTime(p.startMs) + " – " + guideTime(p.stopMs) + " · " + ch.name,
    )
}

internal fun FocusBlock.liveCursor(now: Long, width: Dp, window: Long): Boolean =
    programme != null && startMs <= now && now < stopMs && stopMs - startMs >= 36f / width.value * window

// A D-pad step invalidates only the old and new cursor layers. No new boxes,
// borders, clipping paths or text measurements for the ordinary on-air selection.
@Composable
private fun LiveCursor(cursor: State<FocusBlock?>, now: Long, start: Long, window: Long, width: Dp, modifier: Modifier) {
    Canvas(modifier.padding(vertical = 2.dp).graphicsLayer().semantics {
        if (cursor.value?.liveCursor(now, width, window) == true) semanticTag = "guide_selected_row"
    }) {
        val block = cursor.value?.takeIf { it.liveCursor(now, width, window) } ?: return@Canvas
        val place = blockPlace(block.startMs, block.stopMs, start, window)
        val radius = CornerRadius(4.dp.toPx())
        val rowStroke = 1.dp.toPx()
        val tileStroke = 1.5.dp.toPx()
        val left = GUIDE_CHANNEL_WIDTH.toPx() + width.toPx() * place.start.coerceAtLeast(0f)
        val tile = (width.toPx() * place.visible - 3.dp.toPx()).coerceAtLeast(tileStroke)
        drawRoundRect(Color(0x382572ff), size = Size((GUIDE_CHANNEL_WIDTH - 4.dp).toPx(), size.height), cornerRadius = radius)
        drawRoundRect(Color(0x40398aff), Offset(left, 0f), Size(tile, size.height), radius)
        drawRoundRect(Tokens.Selector, Offset(rowStroke / 2, rowStroke / 2),
            Size(size.width - rowStroke, size.height - rowStroke), radius, style = Stroke(rowStroke))
        drawRoundRect(Tokens.Selector, Offset(left + tileStroke / 2, tileStroke / 2),
            Size(tile - tileStroke, size.height - tileStroke), radius, style = Stroke(tileStroke))
    }
}

/** Keep the cursor instant. Only load the last preview and synopsis when holding Up or Down. */
@Composable
private fun GuideHeaderFocus(
    state: GuideState, changes: State<Int>, immediate: Boolean, content: @Composable (Int, FocusBlock?) -> Unit
) {
    var shown by remember(state) { mutableStateOf(state.row to state.focused) }
    LaunchedEffect(state, immediate) {
        snapshotFlow { changes.value; state.row to state.focused }.collectLatest { target ->
            if (!immediate && target != shown && shown.second != null) kotlinx.coroutines.delay(90)
            shown = target
        }
    }
    content(shown.first, shown.second)
}

internal fun dayLabel(ms: Long, now: Long): String = when {
    DateUtils.isToday(ms) -> t("Today")
    DateUtils.isToday(ms - DateUtils.DAY_IN_MILLIS) -> t("Tomorrow")
    DateUtils.isToday(ms + DateUtils.DAY_IN_MILLIS) -> t("Yesterday")
    else -> java.text.SimpleDateFormat("EEE d MMM", java.util.Locale.getDefault()).format(java.util.Date(ms))
}

/** Reserve space for a logo only when the synopsis has at least 240 dp left. */
internal fun guideLogoWidth(width: Dp, height: Dp, tablet: Boolean): Dp? {
    val slot = (height * 0.87f).coerceAtMost(184.dp)
    return slot.takeIf { !tablet && it > 0.dp && width - it - 20.dp >= 240.dp }
}

@Composable
private fun FocusDetails(block: FocusBlock?, channel: app.tiviate.data.db.ChannelEntity?, now: Long, modifier: Modifier) {
    val p = block?.programme
    val live = block != null && block.startMs <= now && now < block.stopMs
    BoxWithConstraints(modifier.fillMaxHeight()) {
        val tablet = app.tiviate.ui.LocalFormFactor.current == app.tiviate.ui.FormFactor.TABLET
        val logoWidth = if (channel == null) null else guideLogoWidth(maxWidth, maxHeight, tablet)
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(20.dp)) {
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                channel?.let { Text(if (p == null) it.groupName ?: t("Live TV") else it.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Cyan, fontSize = if (tablet) 15.sp else Tokens.CaptionSize, fontWeight = FontWeight.SemiBold)) }
                Text(p?.title ?: channel?.name ?: t("TV guide"), maxLines = 2, overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = if (tablet) 25.sp else Tokens.HeadingSize, fontWeight = FontWeight.SemiBold))
                if (tablet && p == null && channel != null) {
                    Text("Tap the channel name to preview. Tap the preview to watch full screen.",
                        style=TextStyle(color=Tokens.TextSecondary,fontSize=15.sp,lineHeight=22.sp))
                }
                if (block != null && (p != null || !tablet)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("${guideTime(block.startMs)} – ${guideTime(block.stopMs)}" + (p?.episode?.let { "  ·  $it" } ?: ""), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
                        if (p?.isNew == true) app.tiviate.ui.components.NewBadge()
                    }
                    // Compact layouts keep the progress line under the times.
                    if (live && logoWidth == null) {
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            ProgressLine(progressOf(block.startMs, block.stopMs, now), Modifier.weight(1f))
                            Text(tf("%d min left", minutesLeft(block.stopMs, now)), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.CaptionSize))
                        }
                    }
                }
                // Discussion #132 (dav-hofmann): as much of it as the space below holds, not four lines with room left under them.
                p?.description?.let { Text(it, modifier = Modifier.weight(1f, fill = false).testTag("guide_description"), overflow = TextOverflow.Ellipsis, style = TextStyle(color = Tokens.Text, fontSize = Tokens.CaptionSize)) }
            }
            if (channel != null && logoWidth != null) {
                // The guide grid already shows time left. Keep the station visible
                // when moving between current, upcoming and unlisted programmes.
                Box(Modifier.width(logoWidth).fillMaxHeight(), contentAlignment = Alignment.Center) {
                    app.tiviate.ui.components.ChannelLogo(
                        channel, logoWidth * .82f, Modifier.testTag("guide_channel_logo"), unframed = true
                    )
                }
            }
        }
    }
}

@Composable
private fun ProgrammeDetailsDialog(block: FocusBlock, onClose: () -> Unit) = ProgrammeDetailsDialog(block.programme, block.startMs, block.stopMs, onClose)

/** A programme's picture, title, times and whole description, over the screen; also the channel list's Right (GitHub #127). */
@Composable
internal fun ProgrammeDetailsDialog(p: app.tiviate.data.db.ProgrammeEntity?, startMs: Long, stopMs: Long, onClose: () -> Unit) {
    val first = remember { FocusRequester() }
    LaunchedEffect(Unit) { focusSoon(first) }
    Box(Modifier.fillMaxSize().background(Tokens.Scrim).testTag("programme_details"), contentAlignment = Alignment.Center) {
        Column(Modifier.width(620.dp).background(Tokens.Surface, Tokens.Shape).padding(28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            p?.iconUrl?.let { RemoteImage(it, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxWidth().height(240.dp).background(Tokens.Raised, Tokens.SmallShape)) }
            Text(p?.title ?: t("No programme information"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("${guideTime(startMs)} – ${guideTime(stopMs)}", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize))
                if (p?.isNew == true) app.tiviate.ui.components.NewBadge()
            }
            p?.description?.let { Text(it, style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize)) }
            FocusSurface(onClick = onClose, modifier = Modifier.focusRequester(first), container = Tokens.Raised) {
                Text(t("Close"), modifier = Modifier.padding(horizontal = 22.dp, vertical = 12.dp), style = TextStyle(color = Tokens.Text, fontSize = Tokens.BodySize, fontWeight = FontWeight.SemiBold))
            }
        }
    }
}

/** A one-shot request from the player: open the guide on this channel's archive ("This channel", what aired last). */
object GuideLaunch {
    var startGroup: Category? = null
    var archiveOf: String? = null
    /** The guide was opened from the playing video (not by backing out of it): Back returns there. */
    var fromVideo = false

    /** Movies & Series was opened from the side menu: coming back opens the menu on it. */
    var menuOnLibrary = false

    /** Left past the channel list's groups (GitHub #198): the guide opens with its side menu open, on TV. */
    var openMenu = false
}
