package app.tiviate.core.m3u

import okio.Buffer
import org.junit.Assert.*
import org.junit.Test

class M3uVodTest {
    private fun item(name: String, path: String, attrs: String=""): M3uVod.Item? {
        val parsed = mutableListOf<M3uEntry>()
        M3uParser.parse(Buffer().writeUtf8("#EXTM3U\n#EXTINF:-1 $attrs,$name\nhttps://example.org/$path\n")) { parsed += it }
        return M3uVod.classify(parsed.single())
    }

    @Test fun liveChannelsRemainLive() {
        assertNull(item("Movie Channel","live/3.ts","group-title=\"Films\""))
        assertNull(item("North","news.m3u8","tvg-id=\"news.tv\" group-title=\"TV Shows\""))
        assertNull(item("Cinema","stream.ts","group-title=\"Movies\""))
        assertNull(item("Series TV","movie/station.m3u8","tvg-type=\"live\""))
    }

    @Test fun videosAndSeriesAreRecognised() {
        assertEquals("Night",item("Night","movie/2.m3u8")?.title)
        assertEquals("Afternoon",item("Afternoon","some/file.MP4?token=fake")?.title)
        assertEquals("Pilot",item("Pilot","stream1","group-title=\"VOD\"")?.title)
        assertEquals(M3uVod.Item("North",2,13),item("North S02E13 Finale","series/title/13.mkv"))
        assertEquals(M3uVod.Item("South",3,7),item("South 3x07","other/ep.m3u8"))
    }
}
