// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import androidx.test.ext.junit.runners.AndroidJUnit4
import app.tiviate.data.db.PlaylistType
import app.tiviate.ui.Navigator
import app.tiviate.ui.Screen
import okhttp3.HttpUrl.Companion.toHttpUrl
import org.json.JSONObject
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class OnlineFeaturesTest {
    @Test
    fun failedSetupRetainsOnlyTheCurrentForm() {
        val form = Screen.AddPlaylist(PlaylistType.XTREAM)
        val nav = Navigator(form)
        form.draft.server.value = "https://example.invalid"
        form.draft.password.value = "fixture"
        nav.push(Screen.Syncing(1L))
        check(nav.back())
        val restored = nav.current as Screen.AddPlaylist
        check(restored.draft.server.value == "https://example.invalid")
        check(restored.draft.password.value == "fixture")
        check(!restored.toString().contains("fixture"))
        check(Screen.AddPlaylist(PlaylistType.XTREAM).draft.password.value.isEmpty())
    }

    @Test
    fun nextEpisodeRequiresTheSameSeasonAndSource() {
        val episode = Title("First", "play", "one", source = "a", season = "s1", order = 1)
        val next = episode.copy(link = "two", order = 2)
        val others = listOf(next.copy(season = "s2"), next.copy(source = "b"), next.copy(order = 3))
        check(nextOf(episode, others + episode) == null)
        check(nextOf(episode, others + next + episode) == next)
        check(storedTitle(next.json()).season == "s1")
        val a = episode.copy(kind = "episode")
        val b = next.copy(kind = "episode")
        check(nextOf(a, listOf(a, b)) == b)
        check(nextOf(a, listOf(b, a)) == b)
        check(nextOf(b, listOf(b, a)) == null)
    }

    @Test
    fun onlyOfferedCatalogueFilesAreDownloadable() {
        val base = "https://example.invalid/list.json".toHttpUrl()
        val row = JSONObject("""{"url":"video.mp4"}""")
        check(explicitFiles(row, base, "video.mp4").isEmpty())
        row.put("download", true)
        check(explicitFiles(row, base, "stream.m3u8").isEmpty())
        check(explicitFiles(row, base, "stream.mpd").isEmpty())
        check(explicitFiles(row, base, "http://example.invalid/video.mp4").isEmpty())
        val files = explicitFiles(row, base, "video.mp4")
        check(files.single().url == "https://example.invalid/video.mp4")
        val source = Source("Example", "catalog", base.toString())
        val title = Title("Film", "play", "video.mp4", options = files)
        check(storedTitle(title.json()).downloadsFor(source) == files)
        check(title.downloadsFor(source.copy(kind = "builtin")).isEmpty())
        check(title.copy(kind = "embed").downloadsFor(source).isEmpty())
    }
}
