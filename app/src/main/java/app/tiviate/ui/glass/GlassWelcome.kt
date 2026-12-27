// Colossus TV, 26 December 2026. GPL-3.0.
package app.tiviate.ui.glass

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import app.tiviate.data.db.PlaylistType
import app.tiviate.ui.*
import app.tiviate.ui.components.Clock
import app.tiviate.ui.components.ActionButton

@Composable
internal fun GlassWelcome(first: FocusRequester, starting: Boolean, demo: () -> Unit, note: String?, restore: @Composable () -> Unit) {
    val nav = LocalNavigator.current
    var restoring by remember { mutableStateOf(false) }
    if (restoring) Dialog(onDismissRequest = { restoring = false }) {
        Column(Modifier.background(Midnight, RoundedCornerShape(20.dp)).verticalScroll(rememberScrollState()).padding(30.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Copy("Restore or sync", 24, weight = FontWeight.SemiBold)
            restore()
            note?.let { Copy(it, 16, lines = 3) }
            ActionButton(t("Cancel"), { restoring = false })
        }
    }
    BoxWithConstraints(Modifier.fillMaxSize().background(GlassBackdrop).testTag("welcome_screen")) {
        val width = maxWidth
        val height = maxHeight
        val compact = height < 680.dp || width < 1100.dp
        val tight = height < 530.dp || compact && androidx.compose.ui.platform.LocalDensity.current.fontScale > 1.15f
        val edge = width * .05f
        val tile = (height * .205f).coerceIn(if (compact) 124.dp else 156.dp, 206.dp)
        // Leave the provider row and its focus ring visible on short TV viewports.
        val spaceForSetup = tile + if (compact) 76.dp else 81.dp
        val hero = minOf(height * .67f, height - spaceForSetup)
            .coerceAtLeast(if (compact) 266.dp else 390.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
            Box(Modifier.fillMaxWidth().heightIn(min=hero)) {
                Cover(-1, null, Modifier.matchParentSize(), wide = true)
                HeroShade()
                Column(Modifier.fillMaxWidth().heightIn(min=hero).padding(horizontal=edge)) {
                    FlowRow(Modifier.fillMaxWidth().padding(vertical=if(tight) 9.dp else if(compact) 14.dp else 24.dp),
                        horizontalArrangement=Arrangement.spacedBy(18.dp),
                        verticalArrangement=Arrangement.spacedBy(14.dp)) {
                        Box(Modifier.align(Alignment.CenterVertically)) { Wordmark(compact) }
                        Pill("TV Series", Icons.Rounded.Tv, small=true,modifier=Modifier.heightIn(min=48.dp).testTag("tv_series")) { nav.library(true) }
                        Pill("Movies", Icons.Rounded.Movie, small=true,modifier=Modifier.heightIn(min=48.dp).testTag("movies")) { nav.library(false) }
                        Pill("Online Sources", Icons.Rounded.Public, small=true,modifier=Modifier.heightIn(min=48.dp).testTag("online_sources")) { nav.push(Screen.OnlineSources) }
                        if (width >= 960.dp) Box(Modifier.weight(1f).align(Alignment.CenterVertically),contentAlignment=Alignment.CenterEnd) {
                            Clock(TextStyle(fontSize=if(compact) 17.sp else 20.sp,fontWeight=FontWeight.Medium,color=Color.White))
                        }
                    }
                    Column(Modifier.widthIn(max=if(tight) 560.dp else if(compact) 510.dp else 700.dp).padding(top=if(tight) 2.dp else if(compact) 6.dp else 28.dp,bottom=if(tight) 14.dp else 24.dp)) {
                    Copy("Start watching", if(tight) 35 else if (compact) 46 else 68, weight = FontWeight.SemiBold, tracking = -1.9f)
                    Copy(if(tight) "Add your playlist or try the demo." else "Choose your playlist below or explore the guide with open films from Blender Studio.",
                        if (compact) 17 else 21, Modifier.widthIn(max = if (compact) 380.dp else 514.dp).padding(top = 12.dp),
                        colour = Mist, lines = 3)
                    FlowRow(Modifier.padding(top=if(tight) 12.dp else if(compact) 18.dp else 28.dp), horizontalArrangement=Arrangement.spacedBy(13.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
                        Pill(if (starting) "Opening…" else "Watch demo", Icons.Rounded.PlayArrow, true, compact, Modifier.testTag("welcome_demo"), demo)
                        Pill("Restore or sync", Icons.Rounded.Restore, small = compact, modifier = Modifier.testTag("colossus_restore")) { restoring = true }
                    }
                    if (!restoring) note?.let { Copy(it, 15, Modifier.padding(top = 10.dp), lines = 2) }
                }
            }
            }
            Column(Modifier.fillMaxWidth().background(Brush.verticalGradient(listOf(Midnight, Color(0xff112778), Color(0xff26145d))))
                .heightIn(min = (height - hero).coerceAtLeast(0.dp)).padding(horizontal = edge).padding(bottom = 24.dp)) {
                Row(Modifier.fillMaxWidth().padding(bottom = if (compact) 8.dp else 13.dp), verticalAlignment = Alignment.CenterVertically) {
                    Copy(t("Add playlist"), if (compact) 22 else 28, Modifier.weight(1f), FontWeight.Medium)
                    if (app.tiviate.BuildConfig.SELF_UPDATE) app.tiviate.ui.components.FocusSurface(
                        onClick = {
                            app.tiviate.ui.settings.settingsOpenSection("About", "about_check_updates")
                            nav.push(Screen.Settings)
                        }, container = Color.Transparent, focusedContainer = Pane
                    ) {
                        Row(Modifier.height(44.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            androidx.tv.material3.Icon(Icons.Rounded.SystemUpdate, null, Modifier.size(20.dp), tint = Mist)
                            Copy(t("Updates"), if (compact) 15 else 17, colour = Mist)
                        }
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 18.dp)) {
                    GlassTile(0, Icons.Rounded.Link, t("M3U link"), "Paste a playlist URL", Modifier.weight(1f).height(tile).focusRequester(first).testTag("welcome_m3u"), compact) { nav.push(Screen.AddPlaylist(PlaylistType.M3U_URL)) }
                    GlassTile(1, Icons.Rounded.Key, t("Xtream Codes"), "Sign in to your server", Modifier.weight(1f).height(tile).testTag("welcome_xtream"), compact) { nav.push(Screen.AddPlaylist(PlaylistType.XTREAM)) }
                    GlassTile(2, Icons.Rounded.Description, "Playlist file", "Open an M3U file", Modifier.weight(1f).height(tile).testTag("welcome_file"), compact) { nav.push(Screen.AddPlaylist(PlaylistType.M3U_FILE)) }
                    GlassTile(3, Icons.Rounded.Router, t("Stalker portal"), "Use a URL and MAC", Modifier.weight(1f).height(tile).testTag("welcome_stalker"), compact) { nav.push(Screen.AddPlaylist(PlaylistType.STALKER)) }
                }
            }
        }
    }
}

/** Movies and series before an IPTV subscription has been added. */
@Composable
internal fun SubscriptionSetup(series: Boolean) {
    val nav = LocalNavigator.current
    val tablet = app.tiviate.ui.LocalFormFactor.current == app.tiviate.ui.FormFactor.TABLET
    Column(Modifier.fillMaxSize().background(GlassBackdrop).verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)) {
        if (!tablet) TabletBack { nav.back() }
        Copy(if (series) "TV Series" else "Movies",30)
        Copy("Connect your IPTV subscription for Live TV, movies and TV series. Your provider determines which titles are available.",18,
            Modifier.widthIn(max = 660.dp),colour = Mist,lines = 5)
        val first = FocusRequester()
        Pill("Xtream Codes",Icons.Rounded.Dns,true,true,Modifier.focusRequester(first)) {
            nav.push(Screen.AddPlaylist(app.tiviate.data.db.PlaylistType.XTREAM))
        }
        Pill("M3U link",Icons.Rounded.Link,small=true) { nav.push(Screen.AddPlaylist(app.tiviate.data.db.PlaylistType.M3U_URL)) }
        Pill("Playlist file",Icons.Rounded.Folder,small=true) { nav.push(Screen.AddPlaylist(app.tiviate.data.db.PlaylistType.M3U_FILE)) }
        Pill("Stalker portal",Icons.Rounded.Tv,small=true) { nav.push(Screen.AddPlaylist(app.tiviate.data.db.PlaylistType.STALKER)) }
        if (app.tiviate.ui.LocalFormFactor.current == app.tiviate.ui.FormFactor.TV) {
            androidx.compose.runtime.LaunchedEffect(Unit) { runCatching { first.requestFocus() } }
        }
    }
}
