package io.github.yuroyami.kiteimage.compose

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.staggeredgrid.LazyStaggeredGridState
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.unit.IntSize
import io.github.yuroyami.kiteimage.CacheLevel
import io.github.yuroyami.kiteimage.ImageLoader
import io.github.yuroyami.kiteimage.ImageRequest
import io.github.yuroyami.kiteimage.LoadHandle

/**
 * Loads the next items of a list before they come onto the screen, in the direction of the scroll.
 *
 * With [size], the size of the pictures in pixels, they are ready in memory. Without it, only the files are downloaded,
 * because pixels in the wrong size would not help.
 */
@Composable
public fun <T> PreloadImages(state: LazyListState, items: List<T>, ahead: Int = 8, size: IntSize? = null, model: (T) -> Any?): Unit =
    Preload(items, ahead, size, model) { state.layoutInfo.visibleItemsInfo.let { (it.firstOrNull()?.index ?: 0) to (it.lastOrNull()?.index ?: -1) } }

@Composable
public fun <T> PreloadImages(state: LazyGridState, items: List<T>, ahead: Int = 8, size: IntSize? = null, model: (T) -> Any?): Unit =
    Preload(items, ahead, size, model) { state.layoutInfo.visibleItemsInfo.let { (it.firstOrNull()?.index ?: 0) to (it.lastOrNull()?.index ?: -1) } }

@Composable
public fun <T> PreloadImages(state: LazyStaggeredGridState, items: List<T>, ahead: Int = 8, size: IntSize? = null, model: (T) -> Any?): Unit =
    Preload(items, ahead, size, model) { state.layoutInfo.visibleItemsInfo.let { (it.firstOrNull()?.index ?: 0) to (it.lastOrNull()?.index ?: -1) } }

@Composable
public fun <T> PreloadImages(state: PagerState, items: List<T>, ahead: Int = 2, size: IntSize? = null, model: (T) -> Any?): Unit =
    Preload(items, ahead, size, model) { state.layoutInfo.visiblePagesInfo.let { (it.firstOrNull()?.index ?: 0) to (it.lastOrNull()?.index ?: -1) } }

@Composable
private fun <T> Preload(items: List<T>, ahead: Int, size: IntSize?, model: (T) -> Any?, visible: () -> Pair<Int, Int>) {
    val loader: ImageLoader = LocalImageLoader.current
    val currentItems by rememberUpdatedState(items)
    val currentModel by rememberUpdatedState(model)
    LaunchedEffect(loader, ahead, size) {
        val running = HashMap<Any, LoadHandle>()
        var before = -1
        var isForward = true
        try {
            snapshotFlow { visible() to currentItems }.collect { (range, items) ->
                val (first, last) = range
                if (last < 0) return@collect
                if (before >= 0 && first != before) isForward = first > before
                before = first
                val next = if (isForward) last + 1..last + ahead else first - 1 downTo first - ahead
                val wanted = next.mapNotNull { index -> items.getOrNull(index)?.let(currentModel) }
                // Items that are no longer next are given up. Those that are visible now have a request of their own.
                running.keys.filter { it !in wanted }.forEach { running.remove(it)?.cancel() }
                for (item in wanted) running.getOrPut(item) {
                    if (size == null) loader.prefetch(item, CacheLevel.Disk)
                    else loader.prefetch(ImageRequest(item) { size(size.width, size.height) }, CacheLevel.Memory)
                }
            }
        } finally {
            running.values.forEach { it.cancel() }
        }
    }
}
