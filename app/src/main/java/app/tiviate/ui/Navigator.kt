// Modified for Colossus TV on 2026-12-26. See NOTICE and LICENSE.
package app.tiviate.ui

import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.staticCompositionLocalOf
import app.tiviate.AppGraph
import app.tiviate.data.db.PlaylistType

sealed interface Screen {
    data object Loading : Screen
    data object Welcome : Screen
    data object Home : Screen
    data object OnlineSources : Screen
    data object NetworkDiagnostics : Screen
    /** Adds a playlist, or edits the one with [editId]. */
    data class AddPlaylist(val type: PlaylistType, val editId: Long? = null) : Screen {
        // Owned by this back-stack entry. Never serialise credentials or include them in toString().
        internal val draft = app.tiviate.ui.welcome.PlaylistDraft()
    }
    /** [isEdit]: reloading a playlist the viewer edited (it must never be deleted from here). */
    data class Syncing(val playlistId: Long, val isEdit: Boolean = false) : Screen
    data object Player : Screen
    data object Guide : Screen
    data object Search : Screen
    /** Sport on now and later today in the guide (Search's sports mode). */
    data object Sports : Screen
    /** GitHub #77: what just started and what starts soon. */
    data object Radar : Screen
    /** Sports → Standings, opened on [league] (null: the first league with a table). */
    data class Standings(val league: String?) : Screen
    /** Sports → My teams page: each followed team's record, table and games. */
    data object MyTeams : Screen
    data object Settings : Screen
    data class ManageChannels(val playlistId: Long, val category: app.tiviate.data.Category, val reorder: Boolean) : Screen
    data class ManageGroups(val playlistId: Long) : Screen
    /** Show or hide the groups of Movies ([series] false) or Series. */
    data class ManageLibraryGroups(val playlistId: Long, val series: Boolean) : Screen
    data object OptionCards : Screen
    data object SideMenu : Screen
    data object LeagueOrder : Screen
    /** Settings → Remote buttons. */
    data object RemoteButtonSettings : Screen
    /** Movies & Series (Xtream accounts). */
    data class Library(val series: Boolean) : Screen
    /** A Movies & Series row in full: a group ([category]), every title ([all]) or the newest films first ([newest]). */
    /** Someone from a title's cast (TMDB). */
    data class Person(val playlistId: Long, val personId: Long) : Screen
    data class LibraryAll(val series: Boolean, val category: String?, val all: Boolean, val newest: Boolean = false) : Screen
    data class MovieDetails(val playlistId: Long, val streamId: Long) : Screen
    data class SeriesDetails(val playlistId: Long, val seriesId: Long) : Screen
    data class VodPlayer(val item: app.tiviate.data.VodPlay) : Screen
    data object Recordings : Screen
    /** Up to four channels at once. */
    data object MultiView : Screen
    /** "Ask Tiviate": the AI assistant. */
    data object Assistant : Screen
}

/** A tiny back stack; screens are cheap to recreate and state that must survive lives in view models/DB. */
class Navigator(initial: Screen) {
    internal var onlineTarget: app.tiviate.ui.demand.Title? = null
    private val stack = mutableStateListOf(initial)

    val current: Screen get() = stack.last()
    /** Every open screen, oldest first. */
    val entries: List<Screen> get() = stack
    val canGoBack: Boolean get() = stack.size > 1
    /** The screen under the current one, if any. */
    val previous: Screen? get() = stack.getOrNull(stack.lastIndex - 1)

    internal var homeGroup: app.tiviate.data.Category? = null

    /** Movies and TV Series are siblings. Switching sections must not stack up Back presses. */
    fun library(series: Boolean) {
        val target = Screen.Library(series)
        openSection(target)
    }

    fun streaming() = openSection(Screen.OnlineSources)

    private fun openSection(target: Screen) {
        if (current is Screen.Library || current == Screen.OnlineSources) stack[stack.lastIndex] = target
        else push(target)
    }

    /** Keep Home → Guide → Player reversible without stacking duplicate guide/player pairs. */
    internal fun openGuidePlayer() {
        when (previous) {
            Screen.Player -> back()
            Screen.Home -> push(Screen.Player)
            else -> { back(); push(Screen.Player) }
        }
    }

    internal fun showLiveGuide() {
        if (previous == Screen.Guide) back() else push(Screen.Guide)
    }

    fun push(screen: Screen) {
        if (stack.last() != screen) stack.add(screen)
    }

    fun replaceAll(screen: Screen) {
        // One change: read from another thread in between (a restore), the stack was empty and `current` closed Tiviate.
        androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
            stack.clear()
            stack.add(screen)
        }
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack.removeAt(stack.lastIndex)
        return true
    }
}

val LocalGraph = staticCompositionLocalOf<AppGraph> { error("AppGraph not provided") }
val LocalNavigator = staticCompositionLocalOf<Navigator> { error("Navigator not provided") }

/** False for a screen drawn underneath another (Settings over the guide): it must not take Back or focus. */
val LocalScreenActive = androidx.compose.runtime.compositionLocalOf { true }

/** Settings and the screens it opens (Remote buttons, Option cards, the group and channel managers). */
fun Screen.isPartOfSettings(): Boolean = this == Screen.Settings || this == Screen.RemoteButtonSettings || this == Screen.OptionCards || this == Screen.SideMenu || this == Screen.LeagueOrder ||
    this is Screen.ManageGroups || this is Screen.ManageChannels || this is Screen.ManageLibraryGroups
