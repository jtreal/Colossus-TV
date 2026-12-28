// Colossus TV. GPL-3.0.
package app.tiviate.ui.guide

import android.graphics.Bitmap
import android.os.SystemClock
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.currentStateAsState
import androidx.tv.material3.Icon
import app.tiviate.data.AppSettings
import app.tiviate.data.Parental
import app.tiviate.data.db.ChannelEntity
import app.tiviate.player.DrmSupport
import app.tiviate.player.guideFrame
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.LocalScreenActive
import app.tiviate.ui.components.ChannelLogo
import app.tiviate.ui.components.RemoteImage
import app.tiviate.ui.t
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.collectLatest

/** Lives only while the guide is open. The cache is bounded and has no disk backing. */
internal class GuideStills {
    private data class Still(val image: Bitmap, val captured: Long)
    private val cache = android.util.LruCache<Pair<Long, String>, Still>(6)
    private var active: Job? = null

    fun stop() { active?.cancel() }

    suspend fun load(channel: ChannelEntity, fetch: suspend () -> Bitmap?): Bitmap? {
        val key = channel.playlistId to channel.stableKey
        val saved = cache.get(key)
        if (saved != null && SystemClock.elapsedRealtime() - saved.captured < 60_000L) return saved.image
        val job = currentCoroutineContext().job
        active = job
        try {
            delay(1_800)
            val result = fetch() ?: return null
            currentCoroutineContext().ensureActive()
            cache.put(key, Still(result, SystemClock.elapsedRealtime()))
            return result
        } finally {
            if (job === active) active = null
        }
    }
}

internal fun canFetchGuideFrame(channel: ChannelEntity, settings: AppSettings, unlocked: Boolean): Boolean {
    if (!settings.guideStills || settings.alwaysExternalPlayer || settings.guideOverlay || channel.hidden) return false
    if (!unlocked && Parental.locked(settings, channel)) return false
    if (channel.drmLicense != null || DrmSupport.unrecordable(channel)) return false
    return channel.streamUrl.startsWith("https://", true) || channel.streamUrl.startsWith("http://", true)
}

@Composable
internal fun IdleGuidePreview(
    channel: ChannelEntity?, block: FocusBlock?, settings: AppSettings, agent: String?,
    stills: GuideStills, permitted: Boolean, currentSelection: () -> Boolean
) {
    val graph = LocalGraph.current
    val context = LocalContext.current.applicationContext
    val lifecycle by LocalLifecycleOwner.current.lifecycle.currentStateAsState()
    val unlocked by graph.player.unlocked.collectAsState()
    val now = System.currentTimeMillis()
    val live = block == null || (block.startMs <= now && now < block.stopMs)
    val eligible = channel != null && live && permitted && LocalScreenActive.current &&
        lifecycle == Lifecycle.State.RESUMED && canFetchGuideFrame(channel, settings, unlocked)
    var frame by remember(channel?.id, channel?.streamUrl, eligible) { mutableStateOf<Bitmap?>(null) }
    var fetching by remember(channel?.id, eligible) { mutableStateOf(false) }
    val isCurrent by rememberUpdatedState(currentSelection)
    LaunchedEffect(channel?.id, channel?.streamUrl, eligible, agent) {
        if (channel == null || !eligible) return@LaunchedEffect
        snapshotFlow { isCurrent() }.collectLatest { selected ->
            if (!selected || frame != null) return@collectLatest
            try {
                frame = stills.load(channel) {
                    if (!isCurrent() || graph.player.playingKey != null || !graph.player.allowed(channel)) return@load null
                    fetching = true
                    guideFrame(context, graph.http, channel, channel.userAgent ?: agent ?: settings.defaultUserAgent)
                }
            } finally { fetching = false }
        }
    }
    val picture = frame
    val label = when {
        picture != null -> "Channel still"
        fetching -> "Loading channel still"
        !live -> "Programme preview"
        else -> "Channel logo"
    }
    Box(Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp))
        .background(Brush.linearGradient(listOf(Color(0xff153b76), Color(0xff06132e))))
        .semantics { stateDescription = label }.testTag("guide_idle_preview"),
        contentAlignment = Alignment.Center) {
        if (picture != null) {
            Image(picture.asImageBitmap(), "Channel still", Modifier.fillMaxSize(), contentScale = ContentScale.Fit)
        } else {
            channel?.let { ChannelLogo(it, 78.dp, decodeSize = 40.dp) }
            if (!live) RemoteImage(block?.programme?.iconUrl, Modifier.fillMaxSize())
        }
        Icon(Icons.Rounded.PlayArrow, t("Play"), Modifier.align(Alignment.BottomStart).padding(10.dp)
            .size(31.dp).background(Color(0x9204132b), RoundedCornerShape(9.dp)).padding(5.dp), tint = Color.White)
    }
}
