// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import app.tiviate.ui.FormFactor
import app.tiviate.ui.LocalFormFactor
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.glass.*
import coil3.ImageLoader
import kotlinx.coroutines.*
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit

internal val Source.startsLatest get() = id == "wcosub" || id == "wcodub"

/** Limit previews to visible shelves. Listings share the cache used by full source pages. */
internal class ShelfPreviews(private val visit: Visit, private val low: Boolean, private val dub: Boolean) {
    val rows = mutableStateMapOf<String, List<Title>>()
    private val permits = Semaphore(if (low) 1 else 2)

    suspend fun load(source: Source) {
        if (!source.enabled || source.id in rows) return
        permits.withPermit {
            if (source.id in rows) return
            val titles = try {
                visit.list(Listing(source, null, latest = source.startsLatest, dub = dub))
                    .filter { it.kind == "show" }.take(if (low) 8 else 16)
            } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
            rows[source.id] = titles
        }
    }
}

@Composable
internal fun FeaturedAnime(item: Title, source: Source, visit: Visit, dub: Boolean, loader: ImageLoader,
                          compact: Boolean, open: (Title) -> Unit) {
    var detail by remember(item, visit, dub) { mutableStateOf(item) }
    LaunchedEffect(item, visit, dub) {
        if (item.summary.isBlank() || item.image.isBlank()) {
            try { detail = visit.feature(source, item, dub) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) { /* An optional synopsis must never block navigation. */ }
        }
    }
    Box(Modifier.fillMaxWidth().heightIn(min = if (compact) 168.dp else 210.dp)
        .clip(RoundedCornerShape(20.dp)).background(Midnight)) {
        Box(Modifier.matchParentSize()) {
            if (detail.banner.isNotBlank()) ProviderPoster(detail.banner, loader, detail.image)
            else Box(Modifier.align(Alignment.CenterEnd).fillMaxHeight().fillMaxWidth(.48f)) {
                ProviderPoster(detail.image, loader)
                Box(Modifier.matchParentSize().background(Brush.horizontalGradient(
                    0f to Midnight, .40f to Color.Transparent)))
            }
            HeroShade()
        }
        Column(Modifier.padding(if (compact) 16.dp else 22.dp).fillMaxWidth(if (compact) .94f else .58f),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Copy(item.name, if (compact) 23 else 33, weight = FontWeight.Bold, lines = 2)
            val meta = detail.detail.takeUnless { it.isBlank() || it == source.name }
                ?: providers.firstOrNull { it.id == source.id }?.description.orEmpty()
            if (meta.isNotEmpty()) Copy(meta, if (compact) 13 else 15, colour = Mist, lines = 2)
            if (!compact && detail.summary.isNotEmpty()) Copy(detail.summary, 15, lines = 2)
            Pill("Episodes · " + source.name, Icons.Rounded.VideoLibrary, true, true, Modifier.padding(top = 4.dp)) {
                open(item)
            }
        }
    }
}

/** Keep D-pad focus immediate. Only the visible banner observes changes in the selection. */
@Composable
internal fun settledTitle(selection: State<Title?>, initial: Title, scroll: LazyListState, index: Int): Title {
    if (LocalFormFactor.current != FormFactor.TV) return selection.value ?: initial
    var banner by remember(selection) { mutableStateOf(selection.value ?: initial) }
    // LazyColumn may keep the banner composed above the viewport. Don't fetch or decode
    // new artwork for an offscreen banner. Resume with the last focus when it reappears.
    val visible by remember(scroll, index) { derivedStateOf { scroll.firstVisibleItemIndex <= index } }
    if (visible) {
        val focused = selection.value ?: initial
        LaunchedEffect(focused) {
            if (focused != banner) {
                delay(180)
                banner = focused
            }
        }
    }
    return banner
}

/** TV needs a visible cursor, not a series of scale and colour animations for every repeat. */
@Composable
private fun PosterButton(modifier: Modifier, item: Title, select: (Title) -> Unit, open: (Title) -> Unit,
                         content: @Composable () -> Unit) {
    val shape = RoundedCornerShape(13.dp)
    if (LocalFormFactor.current != FormFactor.TV) {
        FocusSurface(onClick = { open(item) }, modifier = modifier
            .onFocusChanged { if (it.hasFocus) select(item) }, container = Midnight,
            shape = shape, scale = 1.04f) { content() }
        return
    }
    // Read focus only while drawing. The poster, labels and neighbouring rows stay composed.
    val focused = remember { mutableStateOf(false) }
    Box(modifier.onFocusChanged {
        focused.value = it.isFocused
        if (it.isFocused) select(item)
    }.clip(shape).drawWithContent {
        val active = focused.value
        drawRect(if (active) Color(0xff205db5) else Midnight)
        drawContent()
        if (active) {
            val w = 3.dp.toPx()
            drawRoundRect(Color(0xff83d9ff), Offset(w/2, w/2), Size(size.width-w, size.height-w),
                CornerRadius(13.dp.toPx()-w/2), style = Stroke(w))
        }
    }.clickable(interactionSource = null, indication = null) { open(item) }) { content() }
}

@Composable
internal fun DiscoveryRow(label: String, titles: List<Title>, loader: ImageLoader, select: (Title) -> Unit,
                          open: (Title) -> Unit, target: String? = null, focus: FocusRequester? = null,
                          browse: (() -> Unit)? = null) {
    val index = titles.indexOfFirst { it.key == target }.coerceAtLeast(0)
    val state = rememberLazyListState(initialFirstVisibleItemIndex = index)
    LaunchedEffect(focus, target) {
        if (focus != null && state.layoutInfo.visibleItemsInfo.none { it.index == index }) state.scrollToItem(index)
    }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Copy(label, 21, Modifier.weight(1f), weight = FontWeight.SemiBold)
            if (browse != null) Pill("Browse", Icons.Rounded.ChevronRight, small = true, action = browse)
        }
        LazyRow(state = state, horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(5.dp, 6.dp)) {
            itemsIndexed(titles, key = { _, it -> it.key }) { i, item ->
                val entry = if (focus != null && i == index) Modifier.focusRequester(focus) else Modifier
                PosterButton(entry.width(146.dp), item, select, open) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(193.dp)) {
                            ProviderPoster(item.image, loader)
                        }
                        Column(Modifier.padding(10.dp).height(62.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Copy(item.name, 15, weight = FontWeight.SemiBold, lines = 2)
                            Copy(item.detail.split("   ·   ").take(2).joinToString(" · "), 13, colour = Mist)
                        }
                    }
                }
            }
        }
    }
}

/** The root view keeps provider order and page boundaries, including the existing Next page action. */
@Composable
internal fun ProviderGallery(source: Source, visit: Visit, titles: List<Title>, latest: Boolean, dub: Boolean,
                            loader: ImageLoader, compact: Boolean, positions: BrowseFocus, open: (Title) -> Unit) {
    val rows = remember(titles) { titles.filter { it.kind == "show" }.chunked(12) }
    if (rows.isEmpty()) return
    val first = remember(titles) { titles.find { it.key == positions.galleryCard && it.kind == "show" } ?: rows.first().first() }
    val selected = remember(titles) { mutableStateOf<Title?>(first) }
    val focus = remember(titles) { FocusRequester() }
    val rowIndex = rows.indexOfFirst { first in it }
    val scroll = rememberLazyListState(if (rowIndex > 0) rowIndex + 1 else 0)
    focusWhenShown(focus) {
        if (rowIndex > 0 && scroll.layoutInfo.visibleItemsInfo.none { it.index == rowIndex + 1 })
            scroll.scrollToItem(rowIndex + 1)
    }
    fun choose(item: Title) {
        positions.galleryCard = item.key
        open(item)
    }
    LazyColumn(state = scroll, verticalArrangement = Arrangement.spacedBy(12.dp), contentPadding = PaddingValues(bottom = 24.dp)) {
        item { FeaturedAnime(settledTitle(selected, first, scroll, 0), source, visit, dub, loader, compact, ::choose) }
        itemsIndexed(rows) { index, row ->
            val name = if (latest) "Latest" else "Popular"
            val label = if (rows.size == 1) name else "$name   ·   ${index * 12 + 1}–${index * 12 + row.size}"
            DiscoveryRow(label, row, loader, { selected.value = it }, ::choose, first.key, focus.takeIf { index == rowIndex })
        }
        titles.lastOrNull()?.takeIf { it.kind == "more" }?.let { more ->
            item { Pill("Next page", Icons.Rounded.ChevronRight, small = true) { open(more) } }
        }
    }
}
