// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test

class ProviderNavigationTest {
    private val preferred = Title("One", "server", "one")
    private val alternate = Title("Two", "server", "two")
    private val options = listOf(preferred, alternate)
    private val video = Title("Choice", "play", "video")
    private val english = Title("11", "episode", "show/ep-11-english", source = "kaa")
    private val japanese = english.copy(link = "show/ep-11-japanese")
    private val special = japanese.copy(link = "show/ep-11.5-special")

    @Test fun abbreviatedSearch() {
        assertEquals("Dr. Stone", alternateQuery("dr stone"))
        assertEquals("Dr. STONE", alternateQuery("Dr.STONE"))
        assertNull(alternateQuery("Dr. Stone"))
        assertNull(alternateQuery("Dragon Ball"))
    }

    @Test fun softCaptionLabelsMapToTrackLanguages() {
        assertEquals("en", languageCode("English [CC]"))
        assertEquals("ja", languageCode("Japanese (forced)"))
        assertEquals("ja", languageCode("日本語"))
        assertEquals("ja", languageCode("jpn"))
        assertEquals("fr", languageCode("Français"))
        assertEquals("pt-br", languageCode("pt-BR"))
        assertNull(languageCode("und"))
        assertNull(languageCode("Subtitle 4"))
    }

    @Test fun displayedProjectMatchesTheUpdateFeed() {
        val project = app.tiviate.data.update.UpdateChecker.REPOSITORY
        assertEquals("jtreal/Colossus-TV", project)
        assertEquals("https://api.github.com/repos/$project/releases/latest",
            app.tiviate.data.update.UpdateChecker.LATEST_URL)
        assertEquals("https://api.github.com/repos/$project/releases?per_page=10",
            app.tiviate.data.update.UpdateChecker.RELEASES_URL)
    }

    @Test fun languageMatchIsExact() {
        val wrongSeason = japanese.copy(link = "sequel/ep-11-japanese")
        val wrongSource = japanese.copy(source = "other")
        assertEquals(japanese, matchingEpisode(english, listOf(special, wrongSeason, wrongSource, japanese)))
        assertNull(matchingEpisode(special, listOf(english)))
        assertNull(matchingEpisode(english, listOf(japanese, japanese)))
        assertNull(matchingEpisode(english.copy(link = "unrecognised"), listOf(japanese)))
    }

    @Test fun manualSelectionAndRefusalsStop() = runBlocking {
        for ((automatic, message) in listOf(false to "No video", true to "HTTP 401", true to "HTTP 403",
            true to "HTTP 429", true to "Subscription required")) {
            val tried = mutableListOf<Title>()
            val error = runCatching {
                chooseServer(preferred, options, automatic, true) {
                    tried += it
                    throw Problem(message)
                }
            }.exceptionOrNull()
            assertEquals(message, error?.message)
            assertEquals(listOf(preferred), tried)
        }
    }

    @Test fun failedServerTriedOnce() = runBlocking {
        val tried = mutableListOf<Title>()
        val answer = chooseServer(preferred, options, true, false) {
            tried += it
            if (it == preferred) throw Problem("No video")
            listOf(video)
        }
        assertEquals(options, tried)
        assertEquals(ResolvedChoice(alternate, listOf(video)), answer)
    }

    @Test fun slowLookupCancelledAfterBackupWins() = runBlocking {
        var stopped = false
        val answer = withTimeout(6000) {
            chooseServer(preferred, options, true, true) {
                if (it == preferred) try { awaitCancellation() } finally { stopped = true }
                listOf(video)
            }
        }
        assertTrue(stopped)
        assertEquals(alternate, answer.host)
    }
}
