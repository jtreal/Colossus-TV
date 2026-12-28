// Colossus TV. GPL-3.0.
package app.tiviate

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.*
import androidx.compose.material.icons.rounded.Close
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import app.tiviate.data.PlaylistRepository
import app.tiviate.data.db.EpgOrigin
import app.tiviate.data.db.EpgSourceEntity
import app.tiviate.data.db.ProgrammeEntity
import app.tiviate.ui.AppRoot
import app.tiviate.ui.LocalGraph
import app.tiviate.ui.glass.Copy
import app.tiviate.ui.theme.TiviateTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

/** Separate activity, ViewModels, player, in-memory Room and preferences. Nothing to uninstall
 * or clean up on next launch, even if the process is killed in the middle of a preview. */
class DemoActivity : ComponentActivity() {
    private val preview by lazy { AppGraph(applicationContext, demo = true) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            var loaded by remember { mutableStateOf(false) }
            var error by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                try {
                    val appearance = (application as TiviateApp).graph.settings.latest
                    preview.settings.update { it.copy(homeParticles = appearance.homeParticles, animations = appearance.animations) }
                    preview.populateDemo(System.currentTimeMillis())
                    loaded = true
                } catch (e: CancellationException) { throw e }
                catch (_: Exception) { error = true }
            }
            val settings by preview.settings.screenSettings.collectAsState(preview.settings.latest)
            TiviateTheme(settings) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    if (loaded) CompositionLocalProvider(LocalGraph provides preview) {
                        Box(Modifier.fillMaxSize().testTag("demo_guide")) { AppRoot() }
                    } else if (error) {
                        androidx.compose.foundation.layout.Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Copy("Couldn’t load the sample guide.", 18)
                            app.tiviate.ui.glass.Pill("Close demo", androidx.compose.material.icons.Icons.Rounded.Close) { finish() }
                        }
                    } else Copy("Opening demo guide…", 20)
                }
            }
        }
    }

    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_BACK) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) onBackPressedDispatcher.onBackPressed()
        return true
    }

    override fun onStart() {
        preview.player.foreground = true
        super.onStart()
    }

    override fun onStop() {
        super.onStop()
        preview.player.onAppHidden(resumeLater = false)
    }

    override fun onDestroy() {
        super.onDestroy()
        preview.player.release()
        preview.appScope.cancel()
        preview.db.close()
    }
}

/** Sample times are illustrative. Each channel plays its own film from the beginning. */
internal suspend fun AppGraph.populateDemo(now: Long) = withContext(Dispatchers.IO) {
    check(demo)
    val id = playlists.addM3uFile("Demo · Blender Studio", PlaylistRepository.DEMO_URI, null)
    playlists.syncChannels(id)
    val films = db.channels().allInPlaylist(id)
    check(films.isNotEmpty())
    val source = db.epg().insertSource(EpgSourceEntity(url = PlaylistRepository.DEMO_URI, name = "Demo guide",
        origin = EpgOrigin.AUTO, playlistId = id, lastSyncAt = now))
    for ((index, film) in films.withIndex()) {
        // Stagger boundaries so horizontal and vertical guide navigation have different durations to test.
        val slot = listOf(30, 45, 30, 60, 45)[index % 5] * 60_000L
        val anchor = now - now % slot
        val ref = "$source:${film.tvgId ?: film.stableKey}"
        db.channels().setEpgOverride(film.id, ref, null)
        db.epg().insertProgrammes((-4..48).map { offset ->
            val start = anchor + offset * slot
            ProgrammeEntity(sourceId = source, epgRef = ref, startMs = start, stopMs = start + slot,
                title = film.name, category = "Open film",
                description = "Demo channel ${index + 1} · Blender Studio · CC BY. Select to play the film from the start.",
                iconUrl = film.logoUrl, generation = 0)
        })
    }
    settings.update { it.copy(activePlaylistId = id, seenVersionCode = BuildConfig.VERSION_CODE, checkUpdates = false) }
    settings.settings.first()
    Unit
}
