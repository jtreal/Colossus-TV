// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import app.tiviate.ui.Navigator
import app.tiviate.ui.Screen
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], manifest = Config.NONE, application = android.app.Application::class)
class DiscoveryTest {
    @Test fun gotakuArtworkAndFilters() {
        val page = """{"data":[
            {"name":"Harbour","year":2025,"format":"TV","poster_url":"https://covers.example/one",
             "backdrop_url":"https://covers.example/wide","synopsis":"Sea <b>voyage</b>",
             "genres":[{"name":"Adventure"}],"episodes":{"latest_sub":14}},
            {"name":"Harbour","poster_url":"https://covers.example/two"},
            {"name":"Blocked","poster_url":"https://covers.example/adult","is_adult":true},
            {"name":"Invalid","poster_url":"file:///private"}
        ]}"""
        val entry = discoveryTitles(DiscoveryFeed.GOTAKU, page).single()
        assertEquals("Harbour", entry.title)
        assertEquals("https://covers.example/wide", entry.banner)
        assertTrue(entry.info.contains("14 episodes"))
        assertTrue(entry.info.contains("2025"))
        assertEquals("Sea voyage", entry.summary)
    }

    @Test fun reanimeMetadataDoesNotRequirePlayback() {
        val page = """{"results":[{"title":{"english":null,"romaji":"Test"},"can_watch":false,
            "cover_image":{"extra_large":"https://images.example/cover"},"season_year":2024,"genres":["Drama"]}]}"""
        val entry = discoveryTitles(DiscoveryFeed.REANIME,page).single()
        assertEquals("Test", entry.title)
        assertEquals("https://images.example/cover", entry.poster)
        assertTrue(entry.info.contains("Drama"))
        assertFalse(entry.info.contains("null"))
    }

    @Test fun jellyfinUsesLocalArtBeforeSeriesFallback() {
        val base = "https://private.example/media"
        val row = JSONObject("""{"Id":"item","SeriesId":"series"}""")
        assertEquals("$base/Items/series/Images/Primary?maxWidth=360", jellyfinArt(base,row))
        row.put("ImageTags",JSONObject("""{"Thumb":"thumb"}"""))
        assertEquals("$base/Items/item/Images/Thumb?maxWidth=360", jellyfinArt(base,row))
        row.put("Id","../escape")
        assertTrue(jellyfinArt(base,row).isEmpty())
    }

    @Test fun switchingSectionsKeepsTheOriginalReturnScreen() {
        val nav = Navigator(Screen.Home)
        nav.library(true)
        nav.library(false)
        nav.push(Screen.MovieDetails(2,3))
        nav.back()
        assertEquals(Screen.Library(false), nav.current)
        nav.back()
        assertEquals(Screen.Home, nav.current)
    }
}
