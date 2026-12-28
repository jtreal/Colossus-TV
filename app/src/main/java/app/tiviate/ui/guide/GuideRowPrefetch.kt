// Colossus TV. GPL-3.0.
package app.tiviate.ui.guide

import androidx.compose.foundation.ExperimentalFoundationApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import androidx.compose.foundation.lazy.LazyListLayoutInfo
import androidx.compose.foundation.lazy.LazyListPrefetchScope
import androidx.compose.foundation.lazy.LazyListPrefetchStrategy
import androidx.compose.foundation.lazy.layout.LazyLayoutPrefetchState
import androidx.compose.foundation.lazy.layout.NestedPrefetchScope

/** Remote row jumps don't produce the drag deltas used by the default prefetcher.
 * Schedule just the next row after placement, leaving frame scheduling to Compose. */
@OptIn(ExperimentalFoundationApi::class)
internal class GuideRowPrefetch(private val scope: CoroutineScope) : LazyListPrefetchStrategy {
    private var scheduled: Job? = null
    private var movedAt = 0L
    private var previousFirst = -1
    private var forward = true
    private var pending = -1
    private var handle: LazyLayoutPrefetchState.PrefetchHandle? = null

    override fun LazyListPrefetchScope.onVisibleItemsUpdated(layoutInfo: LazyListLayoutInfo) {
        val rows = layoutInfo.visibleItemsInfo
        val first = rows.firstOrNull()?.index ?: -1
        val last = rows.lastOrNull()?.index ?: -1
        if (first != previousFirst) forward = previousFirst < 0 || first > previousFirst
        previousFirst = first
        val next = nextGuideRow(first, last, layoutInfo.totalItemsCount, forward)
        if (next == pending) return
        scheduled?.cancel()
        if (pending !in first..last) handle?.cancel()
        pending = next
        handle = null
        if (next < 0) return
        // On a cold TV a single precomposition can take longer than the
        // synopsis delay. Let the highlighted channel finish drawing first.
        // A held key coalesces the synopsis, so keep preparing rows immediately.
        val at = android.os.SystemClock.uptimeMillis()
        val fast = at - movedAt < 180L
        movedAt = at
        if (fast) handle = schedulePrefetch(next) else scheduled = scope.launch {
            delay(190L)
            if (next == pending) handle = schedulePrefetch(next)
        }
    }

    override fun LazyListPrefetchScope.onScroll(delta: Float, layoutInfo: LazyListLayoutInfo) = Unit
    override fun NestedPrefetchScope.onNestedPrefetch(firstVisibleItemIndex: Int) = Unit
}

internal fun nextGuideRow(first: Int, last: Int, count: Int, forward: Boolean): Int {
    if (first < 0 || last < first || last >= count) return -1
    return when {
        forward && last + 1 < count -> last + 1
        first > 0 -> first - 1
        last + 1 < count -> last + 1
        else -> -1
    }
}
