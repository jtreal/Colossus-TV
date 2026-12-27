// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.media3.common.*
import androidx.tv.material3.Icon
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.glass.*
import java.util.Locale
import kotlinx.coroutines.launch

internal fun languageCode(label: String): String? {
    val value = label.trim().lowercase(Locale.ROOT)
    return when (value.substringBefore(" ").substringBefore("(").substringBefore("[").trim()) {
        "english", "eng", "en" -> "en"
        "japanese", "jpn", "ja", "日本語" -> "ja"
        "spanish", "español", "spa" -> "es"
        "french", "français", "fre", "fra" -> "fr"
        "german", "deutsch", "ger", "deu" -> "de"
        "portuguese", "português", "por" -> "pt"
        "korean", "kor" -> "ko"
        "chinese", "chi", "zho" -> "zh"
        else -> value.takeIf { it.matches(Regex("[a-z]{2,3}(-[a-z0-9]{2,8})*")) && it != "und" }
    }
}

/** Only show tracks the current renderer can play. Keep the two selection types independent. */
internal data class StreamTrack(val group: Tracks.Group, val index: Int, val name: String) {
    val selected get() = group.isTrackSelected(index)
}

internal fun Tracks.choices(type: Int, fallback: String? = null): List<StreamTrack> = buildList {
    for (g in groups) {
        if (g.type != type) continue
        for (i in 0 until g.length) {
            if (!g.isTrackSupported(i)) continue
            val f = g.getTrackFormat(i)
            val locale = f.language?.takeUnless { it == "und" }?.let { Locale.forLanguageTag(it) }
            val lang = locale?.displayName?.takeIf { it.isNotBlank() }
            val label = f.label?.takeIf { it.isNotBlank() && "://" !in it }
            val name = listOfNotNull(lang, label).distinctBy { it.lowercase() }.joinToString(" · ")
                .ifBlank { fallback ?: "Track ${size + 1}" }
            val extra = if (type == C.TRACK_TYPE_AUDIO) when (f.channelCount) {
                1 -> "Mono"; 2 -> "Stereo"; 6 -> "5.1"; 8 -> "7.1"; else -> null
            } else when {
                f.selectionFlags and C.SELECTION_FLAG_FORCED != 0 -> "Forced"
                f.roleFlags and C.ROLE_FLAG_CAPTION != 0 -> "CC"
                else -> null
            }
            val title = listOfNotNull(name, extra).joinToString(" · ")
            add(StreamTrack(g, i, if (any { it.name == title }) "$title · ${size + 1}" else title))
        }
    }
}

internal fun TrackSelectionParameters.pick(type: Int, track: StreamTrack?): TrackSelectionParameters {
    require(type == C.TRACK_TYPE_AUDIO || type == C.TRACK_TYPE_TEXT)
    val builder = buildUpon().clearOverridesOfType(type)
        .setTrackTypeDisabled(type, type == C.TRACK_TYPE_TEXT && track == null)
    if (track != null) {
        require(track.group.type == type)
        builder.setOverrideForType(TrackSelectionOverride(track.group.mediaTrackGroup, track.index))
    }
    return builder.build()
}

@Composable
private fun TrackButton(name: String, active: Boolean, modifier: Modifier = Modifier, click: () -> Unit) {
    FocusSurface(onClick = click, modifier = modifier.fillMaxWidth().heightIn(min = 48.dp),
        scale = 1.015f, container = if (active) Color(0xff075e94) else Pane) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Icon(if (active) Icons.Rounded.CheckCircle else Icons.Rounded.RadioButtonUnchecked,
                if (active) "Selected" else null, tint = Color.White)
            Copy(name, 16, Modifier.weight(1f), lines = 2)
        }
    }
}

@Composable
internal fun OnlineTrackPicker(
    player: Player, edition: String?, alternate: String?, switch: suspend () -> Unit, dismiss: () -> Unit
) {
    var tracks by remember(player) { mutableStateOf(player.currentTracks) }
    var params by remember(player) { mutableStateOf(player.trackSelectionParameters) }
    val scope = rememberCoroutineScope()
    var loading by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf("") }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onTracksChanged(t: Tracks) { tracks = t }
            override fun onTrackSelectionParametersChanged(p: TrackSelectionParameters) { params = p }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }
    val audio = remember(tracks) { tracks.choices(C.TRACK_TYPE_AUDIO, edition) }
    val subs = remember(tracks) { tracks.choices(C.TRACK_TYPE_TEXT) }
    val off = C.TRACK_TYPE_TEXT in params.disabledTrackTypes
    Dialog(onDismissRequest = dismiss) {
        val first = remember { FocusRequester() }
        val current = audio.indexOfFirst { it.selected }.coerceAtLeast(0)
        focusWhenShown(first)
        Column(Modifier.widthIn(max = 480.dp).fillMaxWidth().fillMaxHeight(.88f)
            .background(Midnight, RoundedCornerShape(24.dp)).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Copy("Audio & subtitles", 21, Modifier.weight(1f), lines = 2)
                Pill("Done", Icons.Rounded.Check, small = true,
                    modifier = if (audio.isEmpty()) Modifier.focusRequester(first) else Modifier, action = dismiss)
            }
            Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 4.dp, vertical = 6.dp),
                verticalArrangement = Arrangement.spacedBy(9.dp)) {
                Copy("Audio", 18, colour = Mist)
                audio.forEachIndexed { i, track ->
                    val row = if (i == current) Modifier.focusRequester(first) else Modifier
                    TrackButton(track.name, track.selected, row.testTag("online_audio_$i")) {
                        player.trackSelectionParameters = player.trackSelectionParameters.pick(C.TRACK_TYPE_AUDIO, track)
                    }
                }
                if (audio.isEmpty()) Copy("No selectable audio track", 15, colour = Mist)
                if (alternate != null) {
                    Pill(if (loading) "Checking…" else "Try $alternate audio", Icons.Rounded.Translate, small = true,
                        modifier = Modifier.testTag("online_switch_audio")) {
                        if (!loading) scope.launch {
                            loading = true
                            problem = ""
                            try { switch() }
                            catch (e: kotlinx.coroutines.CancellationException) { throw e }
                            catch (_: Exception) { problem = "No playable $alternate version of this episode. Your current stream is unchanged." }
                            finally { loading = false }
                        }
                    }
                    if (problem.isNotBlank()) Copy(problem, 15, colour = Color(0xffffd9bd), lines = 4)
                }
                Spacer(Modifier.height(2.dp))
                Copy("Subtitles", 18, colour = Mist)
                TrackButton("Off", off || subs.none { it.selected }, Modifier.testTag("online_text_off")) {
                    player.trackSelectionParameters = player.trackSelectionParameters.pick(C.TRACK_TYPE_TEXT, null)
                }
                subs.forEachIndexed { i, track ->
                    TrackButton(track.name, !off && track.selected, Modifier.testTag("online_text_$i")) {
                        player.trackSelectionParameters = player.trackSelectionParameters.pick(C.TRACK_TYPE_TEXT, track)
                    }
                }
                if (subs.isEmpty()) Copy("No separate subtitle tracks. Captions drawn into the video cannot be changed.",
                    15, colour = Mist, lines = 4)
            }
        }
    }
}
