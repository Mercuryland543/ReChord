package com.music.bitchord.ui.screens

import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import com.music.bitchord.data.settings.DetailScrollMemory
import com.music.bitchord.data.settings.ScrollSpot
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeoutOrNull

/** How long a page waits for the row it was left at. Past this, a jump would only surprise. */
private const val RESTORE_WAIT_MS = 6_000L
private const val SAVE_DELAY_MS = 400L

/**
 * Opens an album or playlist page where it was left, and keeps
 * [DetailScrollMemory] up to date as it scrolls. The Library's own categories
 * do this per tab in [rememberLocalDetailScrollHandlers] instead.
 *
 * [ready] is false while the rows on screen are not the page's own list: still
 * loading, or narrowed by a search. Nothing is restored or saved then.
 */
@Composable
internal fun KeepDetailScroll(
    browseId: String,
    enabled: Boolean,
    ready: Boolean,
    listState: LazyListState,
) {
    if (!enabled) return
    val context = LocalContext.current
    val readyNow by rememberUpdatedState(ready)
    var settled by remember(browseId, listState) { mutableStateOf(false) }
    // The row never came: the top showing is not the listener's choice, so it
    // does not replace the place kept.
    var gaveUp by remember(browseId, listState) { mutableStateOf(false) }

    fun save(spot: ScrollSpot) {
        if (!settled || !readyNow || (gaveUp && spot == DetailScrollMemory.TOP)) return
        gaveUp = false
        DetailScrollMemory.set(context, browseId, spot)
    }

    LaunchedEffect(browseId, listState) {
        val kept = DetailScrollMemory.get(context, browseId)
        if (!settled && kept != null) {
            val found = withTimeoutOrNull(RESTORE_WAIT_MS) {
                snapshotFlow {
                    when {
                        listState.isScrollInProgress || listState.spot() != DetailScrollMemory.TOP -> false
                        readyNow && listState.layoutInfo.totalItemsCount > kept.index -> true
                        else -> null
                    }
                }.filterNotNull().first()
            }
            if (found == true) listState.scrollToItem(kept.index, kept.offset)
            gaveUp = found == null
        }
        settled = true
        snapshotFlow { listState.spot() to readyNow }.collectLatest { (spot, _) ->
            delay(SAVE_DELAY_MS)
            save(spot)
        }
    }
    // Leaving right after a scroll beats the delay above.
    DisposableEffect(browseId, listState) {
        onDispose { save(listState.spot()) }
    }
}

private fun LazyListState.spot() = ScrollSpot(firstVisibleItemIndex, firstVisibleItemScrollOffset)
