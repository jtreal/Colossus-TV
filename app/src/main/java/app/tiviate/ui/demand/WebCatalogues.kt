// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.json.JSONObject

/** Public metadata only. Playback stays on the provider's own HTTPS watch page. */
internal enum class DiscoveryFeed(val id: String, val label: String, val site: String, val path: String) {
    GOTAKU("gotaku", "Gotaku", "https://gotaku.to", "titles"),
    REANIME("reanime", "Re:ANIME", "https://reanime.cz", "search");

    val provider get() = Provider(id, label, "Anime · Web player", site)
    fun catalogue(term: String, page: Int) = "$site/api/v1/$path".toHttpUrl().newBuilder().apply {
        addQueryParameter("limit", "20")
        if (term.isNotBlank()) addQueryParameter("q", term.trim())
        if (page > 1) {
            if (this@DiscoveryFeed == GOTAKU) addQueryParameter("page", page.toString())
            else addQueryParameter("offset", ((page - 1) * 20).toString())
        }
    }.build().toString()

    fun details(slug: String): String {
        if (!validSlug(slug)) throw Problem("Reopen this title from $label.")
        return "$site/api/v1/" + (if (this == GOTAKU) "titles/" else "anime/") + slug
    }

    fun watch(slug: String, number: String): String {
        if (!validSlug(slug) || !episodeNumber.matches(number)) throw Problem("Invalid episode link.")
        return "$site/" + (if (this == GOTAKU) "title/" else "watch/") + slug + "?ep=" + number
    }

    fun allows(link: String): Boolean {
        val url = link.toHttpUrlOrNull() ?: return false
        val slug = url.pathSegments.lastOrNull() ?: return false
        val ep = url.queryParameter("ep") ?: return false
        return validSlug(slug) && episodeNumber.matches(ep) && link == watch(slug, ep)
    }
}

private val slugPattern = Regex("[a-zA-Z0-9_-]{1,240}")
private val episodeNumber = Regex("[0-9]{1,5}(?:[.][0-9]{1,3})?")
private fun validSlug(value: String) = slugPattern.matches(value)
private fun JSONObject.field(key: String): String = if (isNull(key)) "" else optString(key).trim()
private fun String.art() = toHttpUrlOrNull()?.takeIf {
    it.isHttps && it.username.isEmpty() && it.password.isEmpty()
}?.toString().orEmpty()

internal fun synopsis(text: String) = text.take(2400).replace(Regex("<[^>]*>"), " ")
    .replace(Regex("\\s+"), " ").trim().take(600)

internal fun discoveryTitles(feed: DiscoveryFeed, raw: String, page: Int = 1): List<Title> {
    val gotaku = feed == DiscoveryFeed.GOTAKU
    val json = JSONObject(raw)
    val rows = json.optJSONArray(if (gotaku) "data" else "results") ?: return emptyList()
    val titles = (0 until minOf(rows.length(), 40)).mapNotNull { index ->
        val entry = rows.optJSONObject(index) ?: return@mapNotNull null
        val id = entry.field(if (gotaku) "id" else "anime_id")
        if (!validSlug(id)) return@mapNotNull null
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
        val tags = (0 until minOf(64, genres?.length() ?: 0)).mapNotNull { i ->
            val name = if (gotaku) genres?.optJSONObject(i)?.field("name") else genres?.optString(i)
            name?.takeUnless { it.isBlank() || it == "null" }
        }
        if (tags.any { it.equals("Hentai", true) }) return@mapNotNull null
        val year = entry.field(if (gotaku) "year" else "season_year")
        val counts = entry.optJSONObject("episodes")
        val count = if (gotaku) maxOf(counts?.optInt("latest_sub") ?: 0, counts?.optInt("latest_dub") ?: 0)
            else entry.optInt("episodes")
        val meta = listOf(entry.field("format"), year, when {
            count == 1 -> "1 episode"
            count > 1 -> "$count episodes"
            else -> ""
        }, tags.take(3).joinToString(" · ")).filter { it.isNotBlank() }.joinToString("   ·   ")
        val banner = entry.field("backdrop_url").art().ifBlank { entry.field("banner_url").art() }
        Title(title, "show", id, meta, poster, source = feed.id, banner = banner, summary = synopsis(entry.field("synopsis")))
    }.distinctBy { it.link }
    val more = if (gotaku) json.optJSONObject("meta")?.optBoolean("has_more") == true else
        json.optInt("offset") + rows.length() < json.optInt("total")
    return if (more && titles.isNotEmpty()) titles + Title("Next page", "more", (page + 1).toString(), feed.label, source = feed.id)
        else titles
}

private fun DiscoveryFeed.episode(show: Title, number: String, name: String = "", image: String = "",
                                  languages: String = ""): Title {
    val label = "Episode $number" + if (name.isBlank()) "" else " · $name"
    return Title(label, "embed", watch(show.link, number),
        listOf(this.label, languages).filter { it.isNotBlank() }.joinToString(" · "),
        image.ifBlank { show.image }, source = id, order = number.substringBefore('.').toInt(),
        display = show.name + " · " + label)
}

internal fun webEpisodes(feed: DiscoveryFeed, show: Title, raw: String): List<Title> {
    if (show.kind != "show" || show.source != feed.id || !validSlug(show.link)) throw Problem("Reopen this show.")
    val json = JSONObject(raw)
    val result = if (feed == DiscoveryFeed.GOTAKU) {
        val info = json.optJSONObject("data")?.optJSONObject("title") ?: throw Problem("Gotaku returned no title details.")
        if (info.field("id") != show.link || info.optBoolean("is_adult")) throw Problem("This title is unavailable.")
        val counts = info.optJSONObject("episodes")
        val last = maxOf(counts?.optInt("latest_sub") ?: 0, counts?.optInt("latest_dub") ?: 0)
        // Gotaku publishes numbered watch links and high-water marks, not per-episode availability.
        if (last !in 1..5000 || info.field("watch_url") != "/title/${show.link}?ep=1") emptyList()
        else (1..last).map { feed.episode(show, it.toString()) }
    } else {
        val rows = json.optJSONArray("data")
        (0 until minOf(2000, rows?.length() ?: 0)).mapNotNull { i ->
            val ep = rows?.optJSONObject(i) ?: return@mapNotNull null
            if (!ep.optBoolean("playable")) return@mapNotNull null
            val n = ep.field("episode_number")
            if (!episodeNumber.matches(n)) return@mapNotNull null
            val langs = listOfNotNull("Sub".takeIf { ep.optBoolean("subbed") },
                "Dub".takeIf { ep.optBoolean("dubbed") }).joinToString(" / ")
            feed.episode(show, n, ep.field("title"), ep.field("thumbnail").art(), langs)
        }.distinctBy { it.link }.sortedBy { it.order }
    }
    return result.ifEmpty { throw Problem("${feed.label} currently lists no playable episodes for this title.") }
}

internal fun Sources.webCatalogue(source: Source, parent: Title?, term: String, page: Int): List<Title> {
    val feed = DiscoveryFeed.entries.first { it.id == source.id }
    if (parent == null) return discoveryTitles(feed, fetch(feed.catalogue(term, page), source), page)
    val url = feed.details(parent.link) + if (feed == DiscoveryFeed.REANIME) "/episodes?limit=2000" else ""
    return webEpisodes(feed, parent, fetch(url, source))
}
