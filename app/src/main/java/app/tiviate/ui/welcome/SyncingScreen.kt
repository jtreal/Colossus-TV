// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
package app.tiviate.ui.welcome

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text
import app.tiviate.data.SyncProgress
import app.tiviate.data.GuideOutcome
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import app.tiviate.ui.player.focusSoon
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.LocalNavigator
import app.tiviate.ui.Screen
import app.tiviate.ui.components.ActionButton
import app.tiviate.ui.theme.Tokens
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import app.tiviate.ui.t
import app.tiviate.ui.tf

/** Keep setup open through import and channel matching. An unavailable guide never loses the playlist. */
@Composable
fun SyncingScreen(playlistId: Long, isEdit: Boolean = false) {
    val graph = LocalGraph.current
    val nav = LocalNavigator.current
    var channels by remember { mutableIntStateOf(0) }
    var failure by remember { mutableStateOf<String?>(null) }
    var attempt by remember(playlistId) { mutableIntStateOf(0) }
    var guideOnly by remember(playlistId) { mutableStateOf(false) }
    var progress by remember(playlistId) { mutableStateOf<SyncProgress.Guide?>(null) }
    var guideIssue by remember(playlistId) { mutableStateOf<GuideOutcome?>(null) }
    var open by remember(playlistId) { mutableStateOf(false) }
    val primary = remember { FocusRequester() }

    fun correct() {
        if ((nav.current as? Screen.Syncing)?.playlistId != playlistId) return
        if (!isEdit) graph.appScope.launch { graph.playlists.delete(playlistId) }
        nav.back()
    }
    androidx.activity.compose.BackHandler(enabled = !open) { correct() }
    val form = app.tiviate.ui.LocalFormFactor.current
    val portrait = androidx.compose.ui.platform.LocalConfiguration.current.orientation == android.content.res.Configuration.ORIENTATION_PORTRAIT
    LaunchedEffect(playlistId, attempt) {
        failure = null
        guideIssue = null
        progress = if (guideOnly) SyncProgress.Guide(0, queued = true) else null
        graph.playlists.sync(playlistId, guideOnly).collect { p ->
            when (p) {
                is SyncProgress.Channels -> channels = p.count
                is SyncProgress.Guide -> progress = p
                is SyncProgress.Failed -> failure = p.message
                is SyncProgress.Done -> {
                    if (p.guide == GuideOutcome.READY) open = true else guideIssue = p.guide
                }
            }
        }
    }
    LaunchedEffect(open) {
        if (open && (nav.current as? Screen.Syncing)?.playlistId == playlistId) {
            graph.settings.update { it.copy(activePlaylistId = playlistId, lastChannelKey = null, lastGroup = null) }
            graph.player.stop()
            nav.replaceAll(Screen.Player)
            if (graph.settings.settings.first().let { !it.startFullscreen && it.guideScreen }) {
                if (app.tiviate.ui.usesPhoneLayout(form, portrait)) nav.push(Screen.Guide)
                else nav.replaceAll(Screen.Home)
            }
        }
    }

    Column(
        Modifier.fillMaxSize().padding(Tokens.SafeMargin).testTag("syncing_screen"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val f = failure
        val issue = guideIssue
        val g = progress
        if (issue != null) {
            val note = when (issue) {
                GuideOutcome.NO_SOURCE -> "This playlist has no guide source. You can add one in Settings."
                GuideOutcome.EMPTY -> "The guide returned no programmes for this playlist."
                GuideOutcome.UNMATCHED -> "No current or upcoming programmes matched these channels."
                else -> "The guide update failed. Any previously saved listings are still available."
            }
            Text("Channels loaded", style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
            Text(note, style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize),
                modifier = Modifier.padding(vertical = 20.dp).testTag("guide_import_notice"))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActionButton("Continue", onClick = { open = true }, modifier = Modifier.focusRequester(primary),
                    primary = true, tag = "continue_without_guide")
                if (issue != GuideOutcome.NO_SOURCE) ActionButton("Retry guide", onClick = {
                    guideOnly = true
                    attempt++
                }, tag = "retry_guide")
                ActionButton(t("Change details"), onClick = ::correct)
            }
            LaunchedEffect(issue) { focusSoon(primary) }
        } else if (g != null && f == null) {
            val count = g.programmes
            val percent = g.percent?.let { "  ·  $it%" }.orEmpty()
            val status = when {
                g.queued -> "Waiting for the current guide update…"
                count > 0 -> "$count programmes$percent"
                else -> "Reading programme listings…$percent"
            }
            Text("Loading TV Guide…", style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold),
                modifier = Modifier.testTag("syncing_guide"))
            Text("$channels channels  ·  $status", style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize),
                modifier = Modifier.padding(top = 10.dp))
        } else if (f == null) {
            Text(t("Loading your channels…"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
            Text(if (channels > 0) tf("%d channels so far", channels) else t("Connecting to your provider"), style = TextStyle(color = Tokens.TextSecondary, fontSize = Tokens.BodySize), modifier = Modifier.padding(top = 10.dp))
        } else {
            Text(t("Couldn't load the playlist"), style = TextStyle(color = Tokens.Text, fontSize = Tokens.TitleSize, fontWeight = FontWeight.SemiBold))
            Text(f, style = TextStyle(color = Tokens.Danger, fontSize = Tokens.BodySize), modifier = Modifier.padding(top = 10.dp, bottom = 24.dp).testTag("sync_error"))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                ActionButton(t("Try again"), onClick = { attempt++ }, primary = true)
                ActionButton(t("Change details"), onClick = ::correct)
            }
        }
    }
}
