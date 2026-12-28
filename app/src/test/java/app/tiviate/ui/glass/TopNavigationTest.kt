package app.tiviate.ui.glass

import org.junit.Assert.*
import org.junit.Test

class TopNavigationTest {
    @Test fun fittingEverythingRequiresNoOverflowSpace() {
        assertEquals(listOf(0,1,2), visibleTabs(listOf(100,120,150),370,48,2))
    }

    @Test fun keepTheCurrentSectionAndTheMoreButtonVisible() {
        assertEquals(listOf(0,3), visibleTabs(listOf(90,100,120,150),300,48,3))
        assertEquals(emptyList<Int>(), visibleTabs(listOf(110,120,150),125,48,-1))
    }

    @Test fun noPartialTabsAtDifferentTextWidths() {
        val widths = listOf(83,95,98,92,137)
        for (w in 48..690 step 4) for (selected in -1..4) {
            val result = visibleTabs(widths,w,48,selected)
            val used = result.sumOf { widths[it] } + (if (result.size < widths.size) 48 else 0)
            assertTrue(used <= w)
            assertEquals(result, result.distinct().sorted())
            if (selected >= 0 && widths[selected] + 48 <= w) assertTrue(selected in result)
        }
    }
}
