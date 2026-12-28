package app.tiviate.ui.welcome

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import app.tiviate.AppGraph
import app.tiviate.populateDemo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class DemoSessionTest {
    @Test fun imageBackgroundIsDefaultAndParticlesRequireOptIn() = runBlocking {
        val prefs = app.tiviate.data.SettingsStore.temporary()
        assertFalse(prefs.latest.homeParticles)
        assertFalse(prefs.settings.first().homeParticles)
        prefs.update { it.copy(homeParticles = true) }
        assertTrue(prefs.settings.first().homeParticles)
        prefs.update { it.copy(homeParticles = false) }
        assertFalse(prefs.settings.first().homeParticles)
    }

    @Test fun demoHasCurrentAndUpcomingListingsAndCannotChangeTheMainPlaylist() = runBlocking(Dispatchers.IO) {
        val ctx = ApplicationProvider.getApplicationContext<Application>()
        val main = AppGraph(ctx)
        try {
            val saved = main.playlists.addM3uUrl("Test subscription", "https://example.invalid/test.m3u", null, null)
            main.settings.update { it.copy(activePlaylistId = saved, lastChannelKey = "original") }
            val before = main.db.playlists().all()
            val prefs = main.settings.settings.first()
            val now = 1800001000000L
            repeat(2) {
                val preview = AppGraph(ctx, demo = true)
                try {
                    assertTrue(preview.db.playlists().all().isEmpty())
                    assertNull(preview.settings.settings.first().activePlaylistId)
                    preview.populateDemo(now)
                    val id = preview.db.playlists().all().single().id
                    assertEquals(id, preview.settings.settings.first().activePlaylistId)
                    val channels = preview.db.channels().allInPlaylist(id)
                    assertEquals(5, channels.size)
                    channels.forEach { ch ->
                        val ref = requireNotNull(ch.epgRef)
                        val blocks = preview.db.epg().programmesFor(listOf(ref), now, now + 7_200_000L)
                        assertEquals(ch.name, blocks.single { it.startMs <= now && now < it.stopMs }.title)
                        assertTrue(blocks.any { it.startMs > now })
                    }
                    assertEquals(before, main.db.playlists().all())
                    assertEquals(prefs, main.settings.settings.first())
                } finally {
                    preview.appScope.cancel()
                    preview.db.close()
                }
            }
            assertEquals(before, main.db.playlists().all())
            assertEquals(prefs, main.settings.settings.first())
        } finally {
            main.appScope.cancel()
            main.db.close()
        }
    }
}
