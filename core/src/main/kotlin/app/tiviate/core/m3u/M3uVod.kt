// Colossus TV. GPL-3.0.
package app.tiviate.core.m3u

/** Keep ambiguous entries in Live TV. A 24-hour film channel is not a film. */
object M3uVod {
    data class Item(val title: String, val season: Int? = null, val episode: Int? = null)
    private val episode = Regex("""(?i)(?:^|[\s.\-_])(?:S(\d{1,3})[ ._-]*E(\d{1,5})|(\d{1,3})x(\d{1,4}))(?:\b|_)""")
    private val moviePath = Regex("""(?i)/(movies?|films?|vod)/""")
    private val showPath = Regex("""(?i)/(series|tvshows?|episodes?)/""")
    private val movieFile = Regex("""(?i)\.(mp4|mkv|m4v|mov|avi|webm|mpg|mpeg)$""")
    private val filmGroup = Regex("""(?i)(^|[|:/ -])(vod|movies?|films?)([|:/ -]|$)""")
    private val seriesGroup = Regex("""(?i)(^|[|:/ -])(series|tv ?shows?|episodes?)([|:/ -]|$)""")
    fun classify(e: M3uEntry): Item? {
        val type = (e.attrs["tvg-type"] ?: e.attrs["type"] ?: e.attrs["stream-type"]).orEmpty().lowercase()
        if (type in setOf("live","tv","radio","channel") || e.catchup != null || (e.catchupDays ?: 0) > 0 ||
            e.drmScheme != null || e.headers.isNotEmpty() || e.referrer != null || e.userAgent != null) return null
        if (!e.url.startsWith("http://",true) && !e.url.startsWith("https://",true)) return null
        val path = "/" + e.url.substringAfter("://").substringAfter('/',"").substringBefore('?').substringBefore('#')
        if (path.startsWith("/live/",true)) return null
        val name = e.name.trim()
        val group = e.groupTitle.orEmpty()
        val file = movieFile.containsMatchIn(path)
        val movie = type in setOf("movie","vod","film") || moviePath.containsMatchIn(path)
        val series = type in setOf("series","episode","tvshow") || showPath.containsMatchIn(path)
        val marker = episode.find(name)
        if (!movie && !series && !file && (!e.tvgId.isNullOrBlank() ||
            path.endsWith(".ts",true) && marker == null)) return null
        if (marker != null || series || !movie && seriesGroup.containsMatchIn(group)) {
            val n = marker?.groupValues.orEmpty()
            fun field(a: Int,b: Int) = n.getOrNull(a)?.toIntOrNull() ?: n.getOrNull(b)?.toIntOrNull()
            val title = e.attrs["series-name"] ?: marker?.let {
                name.take(it.range.first).trim(' ','.','_','-').takeIf(String::isNotBlank)
            } ?: name
            return Item(title,field(1,3) ?: e.attrs["season"]?.toIntOrNull() ?: 1,
                field(2,4) ?: e.attrs["episode"]?.toIntOrNull())
        }
        return if (movie || file || filmGroup.containsMatchIn(group)) Item(name) else null
    }
}
