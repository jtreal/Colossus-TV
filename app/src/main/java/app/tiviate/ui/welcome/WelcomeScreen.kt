// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
package app.tiviate.ui.welcome

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.Tv
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Router
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Icon
import androidx.tv.material3.Text
import app.tiviate.APP_NAME
import app.tiviate.R
import app.tiviate.data.db.PlaylistType
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.Screen
import app.tiviate.ui.components.ActionButton
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.t
import app.tiviate.ui.theme.Tokens
import kotlinx.coroutines.launch

/** The first screen: pick how the provider's playlist comes in, or restore a backup (design 1, "Expressive split"). */
@Composable
fun WelcomeScreen() {
    val nav = LocalNavigator.current
    val first = remember { FocusRequester() }
    val graph = app.tiviate.ui.LocalGraph.current
    val context = LocalContext.current
    var note by remember { mutableStateOf<String?>(null) }
    // Back from a reinstall or a new TV: a backup brings the playlists and settings back (GitHub discussion #15).
    val latest by produceState<app.tiviate.data.backup.BackupFile?>(null) {
        value = runCatching { app.tiviate.data.backup.BackupFiles.list(context).firstOrNull() }.getOrNull()
    }
    val pick = androidx.activity.compose.rememberLauncherForActivityResult(androidx.activity.result.contract.ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) graph.restoreRequest.value = uri // the restore dialog asks before anything is replaced
    }
    val openPicker: () -> Unit = {
        runCatching { pick.launch(arrayOf("application/json", "text/plain", "application/octet-stream")) }.onFailure { note = t("This device can't pick a file.") }
    }
    var browsing by remember { mutableStateOf(false) }
    val onTv = app.tiviate.ui.LocalFormFactor.current == app.tiviate.ui.FormFactor.TV
    val restore: @Composable () -> Unit = {
        latest?.let { f ->
            ActionButton(t("Restore") + ": " + f.name.removePrefix("tiviate-backup-").removeSuffix(".json"), { graph.restoreRequest.value = f.uri }, tag = "welcome_restore_latest", icon = Icons.Rounded.Restore)
        }
        // TVs: Tiviate's own folders, which the remote can use (Reddit, Sir-3842: Fire TV's picker showed the file but couldn't select it).
        ActionButton(t("Restore a backup"), { if (onTv) browsing = true else openPicker() }, tag = "welcome_restore", icon = Icons.Rounded.Restore)
        // Reddit (NoAmoeba3464): set up one box, then sync the others, without adding a playlist on each first.
        ActionButton(t("Sync from another device"), { app.tiviate.ui.settings.settingsOpenSection("Sync"); nav.push(Screen.Settings) }, tag = "welcome_sync", icon = Icons.Rounded.Sync)
    }
    if (browsing) BackupBrowserDialog({ browsing = false; graph.restoreRequest.value = it }, { browsing = false }) { browsing = false; openPicker() }
    // Colossus TV: the tablet's landing page is usable in split screen and with a D-pad.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var more by remember { mutableStateOf(false) }
    var starting by remember { mutableStateOf(false) }
    val demo = {
        if (!starting) {
            starting = true
            scope.launch {
                try {
                    nav.push(Screen.Syncing(graph.playlists.addDemo(t("Demo: free open movies"))))
                } catch (e: java.io.IOException) {
                    note = "Could not open the demo. Please try again."
                } finally { starting = false }
            }
        }
    }
    val config = LocalConfiguration.current
    if (config.screenWidthDp >= 800 && config.screenWidthDp > config.screenHeightDp) {
        app.tiviate.ui.glass.GlassWelcome(first, starting, demo, note, restore)
        LaunchedEffect(Unit) { if (onTv) runCatching { first.requestFocus() } }
        return
    }
    val actions: @Composable () -> Unit = {
        FlowRow(
            modifier = Modifier.fillMaxWidth().padding(bottom = 24.dp),
            horizontalArrangement = Arrangement.spacedBy(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            ActionButton("TV Series", { nav.library(true) }, Modifier.heightIn(min = 52.dp),
                tag = "tv_series", icon = Icons.Rounded.Tv)
            ActionButton(t("Movies"), { nav.library(false) }, Modifier.heightIn(min = 52.dp),
                tag = "movies", icon = Icons.Rounded.Movie)
            ActionButton("Online Sources", { nav.push(Screen.OnlineSources) }, Modifier.heightIn(min = 52.dp),
                tag = "online_sources", icon = Icons.Rounded.Public)
        }
        Text(t("Add playlist"), style = TextStyle(color = Tokens.Text, fontSize = 33.sp, fontWeight = FontWeight.Bold, letterSpacing = (-.6).sp))
        Text("Choose the format from your TV provider.", Modifier.padding(top=7.dp, bottom=24.dp), style=TextStyle(color=Tokens.TextSecondary, fontSize=16.sp))
        Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
            ColossusSource(Icons.Rounded.Link, t("M3U link"), "Paste a playlist URL", Modifier.focusRequester(first).testTag("welcome_m3u"), true) { nav.push(Screen.AddPlaylist(PlaylistType.M3U_URL)) }
            ColossusSource(Icons.Rounded.Key, t("Xtream Codes"), "Enter your server and sign in", Modifier.testTag("welcome_xtream")) { nav.push(Screen.AddPlaylist(PlaylistType.XTREAM)) }
            ColossusSource(Icons.Rounded.Description, "Playlist file", "Open an M3U file on this device", Modifier.testTag("welcome_file")) { nav.push(Screen.AddPlaylist(PlaylistType.M3U_FILE)) }
            ColossusSource(Icons.Rounded.Router, t("Stalker portal"), "Use a portal URL and MAC address", Modifier.testTag("welcome_stalker")) { nav.push(Screen.AddPlaylist(PlaylistType.STALKER)) }
        }
        Box(Modifier.padding(top=18.dp)) {
            ActionButton(if (more) "Hide restore options" else "Restore or sync", { more = !more }, tag = "colossus_restore", icon = Icons.Rounded.Restore)
        }
        if (more) Column(Modifier.padding(top=12.dp), verticalArrangement=Arrangement.spacedBy(8.dp)) { restore() }
        note?.let { Text(it, Modifier.padding(top=12.dp), style=TextStyle(color=Tokens.Danger,fontSize=15.sp)) }
    }
    BoxWithConstraints(Modifier.fillMaxHeight().fillMaxWidth().background(Tokens.Background).testTag("welcome_screen")) {
        val pageWidth = maxWidth
        val pageHeight = maxHeight
        val wide = pageWidth >= 800.dp && pageWidth > pageHeight
        val masthead: @Composable (Modifier) -> Unit = { panel ->
            Box(panel) {
                app.tiviate.ui.Headland(Modifier.matchParentSize())
                Row(Modifier.align(Alignment.TopStart).padding(if(wide) 38.dp else 22.dp),verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(12.dp)) {
                    app.tiviate.ui.ColossusMark(Modifier.size(if(wide) 48.dp else 38.dp))
                    Text(APP_NAME,style=TextStyle(color=androidx.compose.ui.graphics.Color.White,fontSize=if(wide) 29.sp else 24.sp,fontWeight=FontWeight.Bold,letterSpacing=(-.5).sp))
                }
                Column(Modifier.align(Alignment.BottomStart).padding(if(wide) 38.dp else 20.dp),verticalArrangement=Arrangement.spacedBy(10.dp)) {
                    if(wide && pageHeight >= 575.dp) {
                        Text("Try the TV guide", style=TextStyle(color=Tokens.Text,fontSize=24.sp,fontWeight=FontWeight.SemiBold))
                        Text("Preview it with open films by Blender Studio.",style=TextStyle(color=Tokens.TextSecondary,fontSize=15.sp))
                    }
                    ActionButton(if(starting) "Opening…" else "Watch demo", { demo() }, tag="welcome_demo",icon=Icons.Rounded.PlayCircle)
                }
            }
        }
        if (wide) {
            Row(Modifier.fillMaxWidth().fillMaxHeight()) {
                masthead(Modifier.weight(.45f).fillMaxHeight())
                val height = pageHeight
                Column(Modifier.weight(.55f).fillMaxHeight().verticalScroll(rememberScrollState()).heightIn(min=height).padding(horizontal=if(pageWidth>1100.dp) 64.dp else 34.dp, vertical=26.dp),verticalArrangement=Arrangement.Center) { actions() }
            }
        } else {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                masthead(Modifier.fillMaxWidth().height(if(pageWidth>540.dp) 324.dp else 226.dp))
                Column(Modifier.align(Alignment.CenterHorizontally).widthIn(max=660.dp).fillMaxWidth().padding(24.dp)) { actions() }
            }
        }
    }
    LaunchedEffect(Unit) { if (onTv) runCatching { first.requestFocus() } }
}

@Composable
private fun ColossusSource(icon: ImageVector, title: String, hint: String, modifier: Modifier, primary: Boolean = false, action: () -> Unit) {
    val strong = primary && LocalInputModeManager.current.inputMode == InputMode.Touch
    FocusSurface(modifier=modifier.fillMaxWidth(),onClick=action,shape=RoundedCornerShape(10.dp),
        container=if(strong) androidx.compose.ui.graphics.Color(0xff185abc) else Tokens.Surface, focusedContainer=androidx.compose.ui.graphics.Color(0xff185abc),scale=1.015f) {
        Row(Modifier.fillMaxWidth().heightIn(min=78.dp).padding(horizontal=19.dp, vertical=13.dp), verticalAlignment=Alignment.CenterVertically, horizontalArrangement=Arrangement.spacedBy(17.dp)) {
            Icon(icon,contentDescription=null,tint=if(strong) Tokens.Text else Tokens.Cyan,modifier=Modifier.size(26.dp))
            Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(3.dp)){
                Text(title,style=TextStyle(color=Tokens.Text,fontSize=17.sp,fontWeight=FontWeight.SemiBold))
                Text(hint,style=TextStyle(color=if(strong) androidx.compose.ui.graphics.Color(0xffe1edff) else Tokens.TextSecondary,fontSize=14.sp,lineHeight=18.sp))
            }
            Icon(Icons.AutoMirrored.Rounded.ArrowForward,contentDescription=null,tint=Tokens.Text,modifier=Modifier.size(21.dp))
        }
    }
}

/**
 * "Welcome to Tiviate" → "Welcome to\nTiviate", and where the app's name starts (-1: not found), for the accent colour.
 * The name goes on its own line only when the sentence ends with it; languages that put it first keep one line.
 */
internal fun brandTitle(text: String, name: String): Pair<String, Int> {
    val at = text.lastIndexOf(name)
    if (at <= 0 || text.substring(at + name.length).any { it.isLetter() }) return text to at
    val head = text.substring(0, at).trimEnd()
    return "$head\n${text.substring(at)}" to head.length + 1
}

