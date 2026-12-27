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
            {"id":"h1","name":"Harbour","year":2025,"format":"TV","poster_url":"https://covers.example/one",
             "backdrop_url":"https://covers.example/wide","synopsis":"Sea <b>voyage</b>",
             "genres":[{"name":"Adventure"}],"episodes":{"latest_sub":14}},
            {"id":"h1","name":"Harbour","poster_url":"https://covers.example/two"},
            {"id":"h2","name":"Blocked","poster_url":"https://covers.example/adult","is_adult":true},
            {"id":"h3","name":"Invalid","poster_url":"file:///private"}
        ]}"""
        val entry = discoveryTitles(DiscoveryFeed.GOTAKU, page).single()
        assertEquals("Harbour", entry.name)
        assertEquals("https://covers.example/wide", entry.banner)
        assertTrue(entry.detail.contains("14 episodes"))
        assertTrue(entry.detail.contains("2025"))
        assertEquals("Sea voyage", entry.summary)
    }

    @Test fun reanimeMetadataDoesNotRequirePlayback() {
        val page = """{"results":[{"anime_id":"test-1","title":{"english":null,"romaji":"Test"},"can_watch":false,
            "cover_image":{"extra_large":"https://images.example/cover"},"season_year":2024,"genres":["Drama"]}]}"""
        val entry = discoveryTitles(DiscoveryFeed.REANIME,page).single()
        assertEquals("Test", entry.name)
        assertEquals("https://images.example/cover", entry.image)
        assertTrue(entry.detail.contains("Drama"))
        assertFalse(entry.detail.contains("null"))
    }

    @Test fun gotakuOpensNumberedEpisodesOnItsOwnHost() {
        val feed = DiscoveryFeed.GOTAKU
        val title = Title("Harbour", "show", "h1", source = feed.id)
        val raw = """{"data":{"title":{"id":"h1","watch_url":"/title/h1?ep=1",
            "episodes":{"latest_sub":3,"latest_dub":2,"total":44}}}}"""
        val episodes = webEpisodes(feed, storedTitle(title.json()), raw)
        assertEquals(3, episodes.size)
        assertEquals("https://gotaku.to/title/h1?ep=2", episodes[1].link)
        assertTrue(episodes.all { it.kind == "embed" && it.source == feed.id && feed.allows(it.link) })
        assertFalse(DiscoveryFeed.REANIME.allows(episodes[0].link))
        for (invalid in listOf(raw.replace("3,", "50001,"), raw.replace("h1?ep", "wrong?ep"),
                raw.replace("latest_sub", "total_sub").replace("latest_dub", "total_dub"))) {
            assertTrue(runCatching { webEpisodes(feed, title, invalid) }.exceptionOrNull() is Problem)
        }
    }

    @Test fun reanimePlaysOnlyAvailableEpisodesWithNoExternalMetadataLinks() {
        val feed = DiscoveryFeed.REANIME
        val show = Title("Harbour", "show", "harbour-1", source = feed.id)
        val raw = """{"data":[
            {"episode_number":2,"title":"Ocean","playable":true,"subbed":true,"dubbed":true,
             "url":"https://other.example/film","thumbnail":"https://images.example/scene"},
            {"episode_number":1,"playable":false},{"episode_number":3,"playable":true,"subbed":true},
            {"episode_number":"../4","playable":true},{"episode_number":2,"playable":true}]}"""
        val rows = webEpisodes(feed, show, raw)
        assertEquals(2, rows.size)
        assertEquals("https://reanime.cz/watch/harbour-1?ep=2", rows.first().link)
        assertEquals("https://images.example/scene", rows.first().image)
        assertTrue(rows.first().detail.contains("Sub / Dub"))
        assertTrue(rows.all { it.source == feed.id && it.kind == "embed" && feed.allows(it.link) })
        assertTrue(runCatching { webEpisodes(feed, show, """{"data":[]}""") }.exceptionOrNull() is Problem)
    }

    @Test fun webPlayerRejectsExternalAndMalformedLinks() {
        for (feed in DiscoveryFeed.entries) {
            val link = feed.watch("show-2", "2.5")
            assertTrue(feed.allows(link))
            for (bad in listOf(link.replace("https:", "http:"), link + "&url=bad", link + "#x",
                link.replace("show-2", "../bad"), link.replace("://", "://example.com/"),
                link.replace("://", "://guest@"), link.replace("2.5", "null"))) {
                assertFalse(feed.allows(bad))
            }
            assertEquals("web", feed.provider.row().kind)
            assertEquals(feed.id, feed.provider.row().id)
        }
    }

    @Test fun titleSearchAndPaginationRemainOnTheSelectedSource() {
        val query = "Summer & winter"
        val g = android.net.Uri.parse(DiscoveryFeed.GOTAKU.catalogue(query, 3))
        val r = android.net.Uri.parse(DiscoveryFeed.REANIME.catalogue(query, 3))
        assertEquals("gotaku.to", g.host)
        assertEquals("reanime.cz", r.host)
        assertEquals("3", g.getQueryParameter("page"))
        assertEquals("40", r.getQueryParameter("offset"))
        assertEquals(query, g.getQueryParameter("q"))
        assertEquals(query, r.getQueryParameter("q"))
        val raw = """{"data":[{"id":"w1","name":"A","poster_url":"https://img.example/a"},
            {"id":"../bad","name":"B","poster_url":"https://img.example/b"}],"meta":{"has_more":true}}"""
        val rows = discoveryTitles(DiscoveryFeed.GOTAKU, raw)
        assertEquals(listOf("show","more"), rows.map { it.kind })
        assertEquals("gotaku", rows.first().source)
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
