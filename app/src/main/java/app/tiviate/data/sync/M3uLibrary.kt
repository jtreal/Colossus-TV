// Colossus TV. GPL-3.0.
package app.tiviate.data.sync

import app.tiviate.core.m3u.M3uEntry
import app.tiviate.core.m3u.M3uVod
import app.tiviate.core.xtream.XtreamDetails
import app.tiviate.core.xtream.XtreamEpisode
import app.tiviate.core.xtream.XtreamSeriesInfo
import app.tiviate.data.LibraryRepository
import app.tiviate.data.db.*
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest
import java.nio.ByteBuffer

/** The panel API supplies the library for Xtream links. Plain playlists supply their own item URLs.
 * As with portal commands, the extension field stores the playback target for these non-Xtream rows.
 * Episode pages share the existing metadata table, in bounded chunks under a dedicated namespace. */
internal class M3uLibrary(private val p: PlaylistEntity, private val stamp: Long) {
    private val direct = isPlain(p)
    private val movies = mutableListOf<MovieEntity>()
    private val shows = linkedMapOf<Long,SeriesEntity>()
    private val episodes = mutableMapOf<Long,MutableList<XtreamEpisode>>()
    private val hash = MessageDigest.getInstance("SHA-256")
    private fun id(key: String) = ByteBuffer.wrap(hash.digest(key.toByteArray())).long and Long.MAX_VALUE
    var found = 0
        private set

    fun consume(entry: M3uEntry): Boolean {
        val item = M3uVod.classify(entry) ?: return false
        found++
        if (!direct) return true
        val group = entry.groupTitle
        val streamId = id("${entry.name}|${entry.url.substringBefore('?').takeUnless { it.endsWith(".php") } ?: entry.url}")
        if (item.season == null) {
            if (p.loadMovies) movies += MovieEntity(p.id,streamId,item.title,group,entry.tvgLogo,null,entry.url,null,movies.size,stamp)
        } else if (p.loadSeries) {
            val showId = id("$group|${item.title}")
            shows.getOrPut(showId) {
                SeriesEntity(p.id,showId,item.title,group,entry.tvgLogo,null,null,null,null,shows.size,stamp,lastModified=stamp)
            }
            val list = episodes.getOrPut(showId) { mutableListOf() }
            list += XtreamEpisode(streamId,requireNotNull(item.season),item.episode ?: (list.size+1),
                entry.name,entry.url,null,entry.tvgLogo,null)
        }
        return true
    }

    fun commit(db: TiviateDatabase) {
        if (!direct) return
        val dao = db.vod()
        db.runInTransaction {
            val current = db.playlists().getBlocking(p.id) ?: return@runInTransaction
            if (current.url != p.url || !isPlain(current)) return@runInTransaction
            movies.chunked(400).forEach(dao::upsertMoviesBlocking)
            shows.values.chunked(400).forEach(dao::upsertSeriesBlocking)
            dao.deleteStaleMoviesBlocking(p.id,stamp)
            dao.deleteStaleSeriesBlocking(p.id,stamp)
            dao.clearM3uEpisodes(p.id.toString()+"|")
            for ((show,items) in episodes) {
                var index = 0
                var page = JSONArray()
                var bytes = 0
                fun writePage() {
                    if (page.length() != 0) dao.putM3uPage(MetaCacheEntity(KIND,"${p.id}|$show|${index++}",page.toString(),stamp))
                    page = JSONArray()
                    bytes = 0
                }
                for (ep in items.distinctBy { it.id }) {
                    val row = JSONObject().put("id",ep.id).put("season",ep.season).put("number",ep.episode)
                        .put("name",ep.title).put("url",ep.extension).put("image",ep.image)
                    val size = row.toString().toByteArray().size
                    if (bytes+size > 512_000) writePage()
                    page.put(row)
                    bytes+=size+1
                }
                writePage()
            }
            LibraryRepository.markAdult(db,p.id,emptySet(),emptySet(),stamp)
        }
    }

    companion object {
        const val KIND = "m3u_episodes"
        fun isPlain(p: PlaylistEntity) = p.type == PlaylistType.M3U_FILE ||
            (p.type == PlaylistType.M3U_URL && LibraryRepository.libraryCreds(p) == null)
        suspend fun series(db: TiviateDatabase, pid: Long, id: Long): XtreamSeriesInfo {
            val result = mutableListOf<XtreamEpisode>()
            var page = 0
            while (true) {
                val data = db.vod().cached(KIND,"$pid|$id|${page++}") ?: break
                val rows = JSONArray(data.json)
                for (i in 0 until rows.length()) {
                    val r = rows.getJSONObject(i)
                    result += XtreamEpisode(r.getLong("id"),r.getInt("season"),r.getInt("number"),r.getString("name"),
                        r.getString("url"),null,r.optString("image").ifBlank { null },null)
                }
            }
            return XtreamSeriesInfo(XtreamDetails(),result.sortedWith(compareBy({it.season},{it.episode})))
        }
    }
}
