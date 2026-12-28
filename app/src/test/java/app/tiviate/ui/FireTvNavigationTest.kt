package app.tiviate.ui

import android.view.KeyEvent
import app.tiviate.ui.demand.WebCommand
import app.tiviate.ui.demand.webCommand
import org.junit.Assert.*
import org.junit.Test

class FireTvNavigationTest {
    @Test fun guideLaunchesCanGoBackWithoutStackingPlayers() {
        val nav = Navigator(Screen.Home)
        nav.push(Screen.Guide)
        repeat(3) {
            nav.openGuidePlayer()
            assertEquals(listOf(Screen.Home, Screen.Guide, Screen.Player), nav.entries)
            nav.showLiveGuide()
            assertEquals(listOf(Screen.Home, Screen.Guide), nav.entries)
        }
        nav.openGuidePlayer()
        assertTrue(nav.back())
        assertEquals(Screen.Guide, nav.current)
        assertTrue(nav.back())
        assertEquals(Screen.Home, nav.current)
    }

    @Test fun startingFromVideoPreservesItsOriginalBackPath() {
        val nav = Navigator(Screen.Home)
        nav.push(Screen.Player)
        nav.showLiveGuide()
        nav.openGuidePlayer()
        assertEquals(listOf(Screen.Home, Screen.Player), nav.entries)
        assertTrue(nav.back())
        assertEquals(Screen.Home, nav.current)
    }

    @Test fun switchingSectionsKeepsOneBackStepToHome() {
        for (home in listOf(Screen.Home, Screen.Welcome)) {
            val nav = Navigator(home)
            repeat(3) {
                nav.library(false)
                nav.library(true)
                nav.streaming()
                assertEquals(listOf(home, Screen.OnlineSources), nav.entries)
            }
            assertTrue(nav.back())
            assertEquals(home, nav.current)
        }
    }

    @Test fun webPlayerKeysDoNotConsumeNavigation() {
        assertEquals(WebCommand.TOGGLE, webCommand(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE))
        assertEquals(WebCommand.PLAY, webCommand(KeyEvent.KEYCODE_MEDIA_PLAY))
        assertEquals(WebCommand.PAUSE, webCommand(KeyEvent.KEYCODE_MEDIA_PAUSE))
        assertNull(webCommand(KeyEvent.KEYCODE_BACK))
        assertNull(webCommand(KeyEvent.KEYCODE_DPAD_CENTER))
        assertNull(webCommand(KeyEvent.KEYCODE_DPAD_RIGHT))
    }
}
