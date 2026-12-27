// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.tiviate.ui.components.FocusSurface
import app.tiviate.ui.glass.*
import coil3.ImageLoader
import kotlinx.coroutines.*
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** Public catalogues supply discovery metadata. Only configured playback sources resolve episodes. */
internal enum class DiscoveryFeed(val label: String, val endpoint: String) {
    GOTAKU("Gotaku", "https://gotaku.to/api/v1/titles?limit=20"),
    REANIME("Re:ANIME", "https://reanime.cz/api/v1/search?limit=20")
}

internal data class Feature(
    val title: String, val poster: String, val banner: String, val info: String, val summary: String,
)

private fun JSONObject.field(key: String): String = if (isNull(key)) "" else optString(key).trim()
private fun String.art() = toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.username.isEmpty() && it.password.isEmpty()
}?.toString().orEmpty()

internal fun discoveryTitles(feed: DiscoveryFeed, raw: String): List<Feature> {
    val gotaku = feed == DiscoveryFeed.GOTAKU
    val rows = JSONObject(raw).optJSONArray(if (gotaku) "data" else "results") ?: return emptyList()
    return (0 until minOf(rows.length(), 40)).mapNotNull { index ->
        val entry = rows.optJSONObject(index) ?: return@mapNotNull null
        val rating = entry.field(if (gotaku) "age_rating" else "rating")
        if (entry.optBoolean("is_adult") || rating.startsWith("Rx", true) || rating.contains("hentai", true)) return@mapNotNull null
        val names = entry.optJSONObject("title")
        val title = if (gotaku) entry.field("name") else
            names?.field("english").orEmpty().ifBlank { names?.field("romaji").orEmpty() }
        val cover = entry.optJSONObject("cover_image")
        val poster = if (gotaku) entry.field("poster_url").art() else
            cover?.field("large").orEmpty().art().ifBlank { cover?.field("extra_large").orEmpty().art() }
        if (title.isBlank() || poster.isBlank()) return@mapNotNull null
        val genres = entry.optJSONArray("genres")
        val tags = (0 until minOf(3, genres?.length() ?: 0)).mapNotNull { i ->
            val name = if (gotaku) genres?.optJSONObject(i)?.field("name") else genres?.optString(i)
            name?.takeUnless { it.isBlank() || it == "null" }
        }
        if (tags.any { it.equals("Hentai", true) }) return@mapNotNull null
        val year = entry.field(if (gotaku) "year" else "season_year")
        val count = if (gotaku) entry.optJSONObject("episodes")?.optInt("latest_sub") ?: 0 else entry.optInt("episodes")
        val meta = listOf(entry.field("format"),year, if(count > 0) "$count episodes" else "",
            tags.joinToString(" · ")).filter { it.isNotBlank() }.joinToString("   ·   ")
        val banner = entry.field("backdrop_url").art().ifBlank { entry.field("banner_url").art() }
        val summary = entry.field("synopsis").take(600).replace(Regex("<[^>]*>"), " ").replace(Regex("\\s+"), " ").trim()
        Feature(title, poster, banner, meta, summary)
    }.distinctBy { it.title.lowercase() }
}

@Composable
internal fun rememberDiscovery(api: Sources, active: Boolean, low: Boolean): Map<DiscoveryFeed, List<Feature>> {
    val result = remember(api, low) { mutableStateMapOf<DiscoveryFeed, List<Feature>>() }
    LaunchedEffect(api, active, low) {
        if (!active) return@LaunchedEffect
        DiscoveryFeed.entries.filterNot { it in result }.forEach { feed ->
            launch {
                val titles = try {
                    withContext(Dispatchers.IO) {
                        val source = Source(feed.label, "builtin", feed.endpoint, id = feed.name)
                        discoveryTitles(feed, api.fetch(feed.endpoint, source)).take(if (low) 8 else 16)
                    }
                } catch (e: CancellationException) { throw e } catch (_: Exception) { emptyList() }
                if (titles.isNotEmpty()) result[feed] = titles
            }
        }
    }
    return result
}

@Composable
internal fun FeaturedAnime(item: Feature, loader: ImageLoader, compact: Boolean, search: (String) -> Unit) {
    Box(Modifier.fillMaxWidth().heightIn(min = if (compact) 168.dp else 210.dp)
        .clip(RoundedCornerShape(20.dp)).background(Midnight)) {
        Box(Modifier.matchParentSize()) {
            ProviderPoster(item.banner, loader, item.poster)
            HeroShade()
        }
        Column(Modifier.padding(if (compact) 16.dp else 22.dp).fillMaxWidth(if (compact) .82f else .58f),
            verticalArrangement = Arrangement.spacedBy(7.dp)) {
            Copy(item.title, if (compact) 23 else 33, weight = FontWeight.Bold, lines = 2)
            if (item.info.isNotEmpty()) Copy(item.info, if (compact) 13 else 15, colour = Mist, lines = 2)
            if (!compact && item.summary.isNotEmpty()) Copy(item.summary, 15, lines = 2)
            Pill("Find on my sources", Icons.Rounded.Search, true, true, Modifier.padding(top = 4.dp)) { search(item.title) }
        }
    }
}

@Composable
internal fun DiscoveryRow(feed: DiscoveryFeed, titles: List<Feature>, loader: ImageLoader,
                          select: (Feature) -> Unit, search: (String) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Copy("Discover · " + feed.label, 21, weight = FontWeight.SemiBold)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(14.dp), contentPadding = PaddingValues(5.dp, 6.dp)) {
            items(titles, key = { it.title }) { item ->
                FocusSurface(onClick = { search(item.title) }, modifier = Modifier.width(146.dp)
                    .onFocusChanged { if (it.hasFocus) select(item) }, container = Midnight,
                    shape = RoundedCornerShape(13.dp), scale = 1.04f) {
                    Column {
                        Box(Modifier.fillMaxWidth().height(193.dp)) { ProviderPoster(item.poster, loader) }
                        Column(Modifier.padding(10.dp).height(62.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Copy(item.title, 15, weight = FontWeight.SemiBold, lines = 2)
                            Copy(item.info.split("   ·   ").take(2).joinToString(" · "), 13, colour = Mist)
                        }
                    }
                }
            }
        }
    }
}
