// Colossus TV. GPL-3.0.
package app.tiviate.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.focus.*
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupProperties
import androidx.tv.material3.Icon
import app.tiviate.data.AppSettings
import app.tiviate.data.Category
import app.tiviate.ui.*
import app.tiviate.ui.components.Clock
import app.tiviate.ui.player.focusSoon

private val Ice = Color(0xff74dfff)
private val Ink = Color(0xff081d42)
private val Pale = Color(0xffe1ecff)
private data class Destination(val label: String, val icon: ImageVector, val tag: String,
                               val active: Boolean = false, val go: () -> Unit)

/** Keep the selected section visible, even with larger text or long translated names.
 * Widths include padding. Reserve the overflow control only when there will be hidden entries. */
internal fun visibleTabs(widths: List<Int>, budget: Int, more: Int, selected: Int): List<Int> {
    if (widths.sum() <= budget) return widths.indices.toList()
    var left = budget - more
    val visible = mutableListOf<Int>()
    if (selected in widths.indices && widths[selected] <= left) {
        visible.add(selected)
        left -= widths[selected]
    }
    for (i in widths.indices) {
        if (i == selected) continue
        if (widths[i] > left) break
        left -= widths[i]
        visible.add(i)
    }
    return visible.sorted()
}

@Composable
private fun MenuButton(
    item: Destination, small: Boolean, modifier: Modifier = Modifier, icon: Boolean = true,
    text: Boolean = true, menu: Boolean = false
) {
    var focused by remember { mutableStateOf(false) }
    val tint = when { focused -> Ink; item.active -> Ice; else -> Pale }
    val pad = if (!text) 0.dp else if (small && !icon) 8.dp else if (small) 10.dp else 14.dp
    Box(modifier.height(if (small) 46.dp else 54.dp).then(if (!text) Modifier.width(if (small) 43.dp else 51.dp) else Modifier)
        .testTag(item.tag).onFocusChanged { focused = it.isFocused }
        .semantics { selected = item.active; if (!text) contentDescription = item.label }
        .clip(RoundedCornerShape(11.dp))
        .background(if (focused) Color(0xffe5f7ff) else Color.Transparent)
        .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = item.go)
        .padding(horizontal = pad), contentAlignment = if (menu) Alignment.CenterStart else Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (icon) Icon(item.icon, null, Modifier.size(if (small) 21.dp else 24.dp), tint = tint)
            if (text) Copy(item.label, if (small) 16 else 19, weight = FontWeight.SemiBold, colour = tint)
        }
        if (item.active && !focused && !menu) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 2.dp).size(25.dp, 3.dp)
                .background(Ice, RoundedCornerShape(2.dp)))
        }
    }
}

@Composable
private fun MoreMenu(entries: List<Destination>, small: Boolean) {
    var open by remember { mutableStateOf(false) }
    val anchor = remember { FocusRequester() }
    val first = remember { FocusRequester() }
    val density = LocalDensity.current
    Box {
        MenuButton(Destination(t("More"), Icons.Rounded.MoreHoriz, "top_more", entries.any { it.active }) {
            open = true
        }, small, Modifier.focusRequester(anchor), text = false)
        if (open) {
            Popup(alignment = Alignment.TopEnd, offset = IntOffset(0, with(density) { (if (small) 50.dp else 59.dp).roundToPx() }),
                properties = PopupProperties(focusable = true), onDismissRequest = { open = false; anchor.requestFocus() }) {
                Column(Modifier.width(272.dp).heightIn(max = 412.dp).background(Color(0xff102956), RoundedCornerShape(17.dp))
                    .verticalScroll(rememberScrollState()).padding(10.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                    entries.forEachIndexed { i, entry ->
                        MenuButton(entry.copy(go = { open = false; anchor.requestFocus(); entry.go() }), small,
                            Modifier.fillMaxWidth().then(if (i == 0) Modifier.focusRequester(first) else Modifier), menu = true)
                    }
                }
                LaunchedEffect(Unit) { focusSoon(first) }
            }
        }
    }
}

/** Shared top bar for Live TV, both library sections and first-run setup. */
@Composable
internal fun GlassNavigation(
    s: AppSettings, kids: Boolean, category: Category?, series: Boolean?, first: FocusRequester?,
    choose: (Category) -> Unit, guide: () -> Unit, welcome: Boolean = false,
    streaming: Boolean = false, proxy: (() -> Unit)? = null, myLibrary: (() -> Unit)? = null,
) {
    val nav = LocalNavigator.current
    val demo = LocalGraph.current.demo
    val host = LocalContext.current as? android.app.Activity
    val setup = welcome || s.activePlaylistId == null
    val back = (series != null || streaming) && LocalFormFactor.current == FormFactor.TABLET
    val destinations = buildList {
        add(Destination("TV Guide", Icons.Rounded.CalendarMonth, "tv_guide",
            !setup && !streaming && series == null && (category == Category.All || s.favoritesOnly)) {
            if (setup && !welcome) host?.startActivity(android.content.Intent(host, app.tiviate.DemoActivity::class.java))
            else guide()
        })
        if (!kids) {
            add(Destination(t("Movies"), Icons.Rounded.Movie, "movies", series == false) { nav.library(false) })
            add(Destination("TV Series", Icons.Rounded.Tv, "tv_series", series == true) { nav.library(true) })
            add(Destination("Streaming", Icons.Rounded.Public, "online_sources", streaming) { nav.streaming() })
        }
    }
    val extra = buildList {
        if (!setup && !streaming && !kids) {
            add(Destination(t("Recordings"), Icons.Rounded.FiberManualRecord, "recordings") { nav.push(Screen.Recordings) })
            add(Destination(t("Multi-view"), Icons.Rounded.GridView, "multi_view") { nav.push(Screen.MultiView) })
        }
        if (!setup && !streaming && s.showSports) add(Destination(t("Sports"), Icons.Rounded.SportsSoccer, "sports") { nav.push(Screen.Sports) })
    }
    val tools = buildList {
        if (streaming) {
            proxy?.let { add(Destination("Proxy", Icons.Rounded.Tune, "top_proxy", go = it)) }
            myLibrary?.let { add(Destination("My library", Icons.Rounded.Bookmarks, "top_my_library", go = it)) }
        } else if (!setup) {
            if (s.showFavoritesGroup && !s.favoritesOnly) add(Destination(t("Favourites"), Icons.Rounded.FavoriteBorder,
                "top_favourites", category == Category.Favorites) { choose(Category.Favorites) })
            add(Destination(t("Search"), Icons.Rounded.Search, "top_search") { nav.push(Screen.Search) })
            if (demo) add(Destination("Exit demo", Icons.AutoMirrored.Rounded.Logout, "top_exit_demo") { host?.finish() })
        }
        if (!demo && !kids) add(Destination(t("Settings"), Icons.Rounded.Settings, "top_settings") {
            if (setup) app.tiviate.ui.settings.settingsOpenSection("Appearance", "setting_home_particles")
            nav.push(Screen.Settings)
        })
    }
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val small = maxWidth < 1100.dp || maxHeight < 680.dp
        val density = LocalDensity.current
        val brand = maxWidth >= 875.dp && density.fontScale <= 1.12f
        val clock = !streaming && (welcome || !demo) && maxWidth >= 950.dp && density.fontScale <= 1.12f
        val libraryLabel = streaming && maxWidth >= 900.dp && density.fontScale <= 1.12f
        val exitLabel = !streaming && demo && maxWidth >= 900.dp && density.fontScale <= 1.12f
        val spacing = if (small) 3.dp else 5.dp
        val cell = (if (small) 43.dp else 51.dp) + spacing
        val edge = maxWidth * (if (small) .034f else .038f)
        val measurer = rememberTextMeasurer()
        val style = TextStyle(fontSize = if (small) 16.sp else 19.sp, fontWeight = FontWeight.SemiBold)
        val widths = destinations.map { tab ->
            val label = measurer.measure(tab.label, style, maxLines = 1).size.width
            with(density) { label + ((if (small) 17.dp else 30.dp) + spacing).roundToPx() }
        }
        val fixed = edge * 2 + (if (brand) (if (small) 172.dp else 218.dp) else 52.dp) +
            (if (back) 54.dp else 0.dp) + (if (clock) 78.dp else 0.dp) +
            (if (exitLabel) 84.dp else if (libraryLabel) 98.dp else 0.dp) + cell * tools.size + 12.dp
        val budget = with(density) { (maxWidth - fixed).roundToPx() }
        val iconPx = with(density) { (if (small) 33.dp else 32.dp).roundToPx() }
        val morePx = with(density) { cell.roundToPx() }
        val icons = maxWidth >= 1100.dp && widths.sum() + iconPx * widths.size + (if (extra.isEmpty()) 0 else morePx) <= budget
        val indices = visibleTabs(widths.map { if (icons) it + iconPx else it },
            budget - if (extra.isEmpty()) 0 else morePx, if (extra.isEmpty()) morePx else 0,
            destinations.indexOfFirst { it.active })
        val hidden = destinations.filterIndexed { i, _ -> i !in indices } + extra
        // A translucent wash and fine edge keep the picture continuous. No
        // backdrop capture or per-frame blur is needed on older TV hardware.
        Row(Modifier.fillMaxWidth().height(if (small) 63.dp else 86.dp)
            .drawWithCache {
                val tint = Brush.verticalGradient(0f to Color(0x8a04132e),
                    .65f to Color(0x64091c40), 1f to Color(0x52183259))
                val rim = Brush.horizontalGradient(listOf(Color(0x18cceaff), Color(0x54d7edff), Color(0x18cceaff)))
                val y = size.height - .5f
                onDrawBehind {
                    drawRect(tint)
                    drawLine(rim, Offset(0f, y), Offset(size.width, y), strokeWidth = 1f)
                }
            }
            .onPreviewKeyEvent { event ->
                val key = event.nativeKeyEvent
                first != null && key.action == android.view.KeyEvent.ACTION_DOWN &&
                    key.keyCode == android.view.KeyEvent.KEYCODE_DPAD_DOWN && first.requestFocus()
            }.padding(horizontal = edge),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(spacing)) {
            if (back) TabletBack { nav.back() }
            if (brand) Wordmark(small) else ColossusMark(Modifier.size(32.dp))
            Box(Modifier.padding(horizontal = if (brand) 10.dp else 4.dp).size(1.dp, 24.dp).background(Color(0x40c8defe)))
            indices.forEach { i -> key(destinations[i].tag) { MenuButton(destinations[i], small, icon = icons) } }
            if (hidden.isNotEmpty()) MoreMenu(hidden, small)
            Spacer(Modifier.weight(1f))
            tools.forEach { item -> MenuButton(item, small, text = exitLabel && item.tag == "top_exit_demo" || libraryLabel && item.tag == "top_my_library") }
            if (clock) Clock(TextStyle(color = Pale, fontWeight = FontWeight.Medium, fontSize = if (small) 16.sp else 20.sp),
                Modifier.padding(start = 10.dp))
        }
    }
}
