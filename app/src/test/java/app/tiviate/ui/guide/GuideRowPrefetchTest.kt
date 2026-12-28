package app.tiviate.ui.guide

import org.junit.Assert.assertEquals
import org.junit.Test

class GuideRowPrefetchTest {
    @Test fun ordinaryClockPulseSpreadsWorkAndUpdatesEveryRow() = kotlinx.coroutines.test.runTest {
        val clock = GuideClock(10)
        var frames = 0
        clock.advance(20, stagger = true) {
            assertEquals(20L, clock.header.longValue)
            assertEquals(frames, (0..3).count { clock.rowTime(it) == 20L })
            frames++
        }
        assertEquals(4, frames)
        for (index in listOf(0, 1, 2, 3, 4, 21203)) assertEquals(20L, clock.rowTime(index))
    }

    @Test fun clockRolloverMovesAllRowsWithTheCursor() = kotlinx.coroutines.test.runTest {
        val clock = GuideClock(10)
        clock.advance(30, stagger = false) { error("Window changed, do not delay") }
        assertEquals(30L, clock.header.longValue)
        for (index in 0..6) assertEquals(30L, clock.rowTime(index))
    }

    @Test fun targetsOnlyOneNeighbourEvenAfterAPageJump() {
        assertEquals(5, nextGuideRow(0, 4, 21204, true))
        assertEquals(99, nextGuideRow(100, 104, 21204, false))
        assertEquals(105, nextGuideRow(100, 104, 21204, true))
    }

    @Test fun preparesTheReturnAtEitherEnd() {
        assertEquals(5, nextGuideRow(0, 4, 10, false))
        assertEquals(4, nextGuideRow(5, 9, 10, true))
    }

    @Test fun skipsEmptyShortOrStaleWindows() {
        assertEquals(-1, nextGuideRow(-1, -1, 0, true))
        assertEquals(-1, nextGuideRow(0, 4, 5, true))
        assertEquals(-1, nextGuideRow(3, 7, 4, false))
    }
}
