// Colossus TV. GPL-3.0.
package app.tiviate.ui.demand

import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import app.tiviate.ui.LocalScreenActive
import app.tiviate.ui.player.tryFocus
import java.util.WeakHashMap

/** Remember only the main card, never a bookmark, download or Back button. */
internal class BrowseFocus {
    var source: String? = null
    var homeCard: Title? = null
    var galleryCard: String? = null
    val cards = WeakHashMap<LazyGridState, String>()
}

/** Wait for the lazy layout to attach the target. Do not steal focus when more results arrive. */
@Composable
internal fun focusWhenShown(requester: FocusRequester, before: suspend () -> Unit = {}) {
    val active = LocalScreenActive.current
    val input = LocalInputModeManager.current.inputMode
    LaunchedEffect(requester, active, input) {
        if (!active || input == InputMode.Touch) return@LaunchedEffect
        withFrameNanos { }
        before()
        repeat(12) {
            withFrameNanos { }
            if (requester.tryFocus()) return@LaunchedEffect
        }
    }
}

@Composable
internal fun gridEntry(
    positions: BrowseFocus, grid: LazyGridState, rows: List<Title>, page: Any
): (Int, Title) -> Modifier {
    if (rows.isEmpty()) return { _, _ -> Modifier }
    val index = remember(grid, page) {
        val last = positions.cards[grid]
        if (last == null) 0 else rows.indexOfFirst { it.key == last }.coerceAtLeast(0)
    }.coerceAtMost(rows.lastIndex)
    val target = remember(grid, page) { FocusRequester() }
    focusWhenShown(target) {
        if (grid.layoutInfo.visibleItemsInfo.none { it.index == index }) grid.scrollToItem(index)
    }
    return { i, item ->
        (if (i == index) Modifier.focusRequester(target) else Modifier)
            .onFocusChanged { if (it.isFocused) positions.cards[grid] = item.key }
    }
}
