package com.music.bitchord.ui.viewmodel

import com.music.bitchord.data.YtMusicRepository
import com.music.bitchord.data.model.HomeFeed
import com.music.bitchord.data.model.HomeFilter
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.UiState
import java.util.Locale
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * YouTube Music's Home filters (Relax, Sleep, …) and the page the chosen one opens. Kept apart from the
 * feed itself, which other pages read and which is there again the moment the filter is taken off.
 *
 * Called from the main thread only, like the delegate that owns it.
 */
class HomeFilterFeed(
    private val scope: CoroutineScope,
    private val nothingFound: () -> String,
    private val friendlyError: (Throwable) -> String,
    private val load: suspend (HomeFilter) -> Result<HomeFeed> = YtMusicRepository::filteredHome,
    private val more: suspend (String) -> Result<HomeFeed> = YtMusicRepository::moreHome,
) {
    private val _filters = MutableStateFlow<List<HomeFilter>>(emptyList())
    val filters: StateFlow<List<HomeFilter>> = _filters.asStateFlow()

    private val _selected = MutableStateFlow<HomeFilter?>(null)
    val selected: StateFlow<HomeFilter?> = _selected.asStateFlow()

    private val _shelves = MutableStateFlow<UiState<List<HomeShelf>>>(UiState.Loading)
    val shelves: StateFlow<UiState<List<HomeShelf>>> = _shelves.asStateFlow()

    private val _loadingMore = MutableStateFlow(false)
    val loadingMore: StateFlow<Boolean> = _loadingMore.asStateFlow()

    private var continuation: String? = null
    private var job: Job? = null

    /**
     * Takes the filters a fresh feed came with. One that came without any keeps the ones already shown,
     * and the applied one always stays, since its pill is what takes it off.
     */
    fun offer(filters: List<HomeFilter>) {
        if (filters.isEmpty()) return
        val applied = _selected.value?.takeIf { applied -> filters.none { it.title == applied.title } }
        _filters.value = listOfNotNull(applied) + filters
    }

    /** Applies [filter], or takes it off where it is the one already applied. */
    fun toggle(filter: HomeFilter) {
        if (_selected.value?.title == filter.title) {
            clear()
        } else {
            _selected.value = filter
            retry()
        }
    }

    fun retry() {
        val filter = _selected.value ?: return
        stop()
        _shelves.value = UiState.Loading
        job = scope.launch { show(filter, load(filter)) }
    }

    /** Fetches the applied filter's page again, leaving the one on screen up until the new one is in. */
    suspend fun refresh() {
        val filter = _selected.value ?: return
        val result = load(filter)
        if (_selected.value != filter) return
        if (result.isFailure && _shelves.value is UiState.Success) return
        stop()
        show(filter, result)
    }

    fun loadMore() {
        val token = continuation ?: return
        if (_loadingMore.value) return
        _loadingMore.value = true
        job = scope.launch {
            // Spent either way: the page asks again for as long as its end is in view.
            continuation = null
            more(token).onSuccess { feed ->
                val existing = (_shelves.value as? UiState.Success)?.data.orEmpty()
                val added = (existing + feed.shelves).withoutRepeatedTitles().drop(existing.size)
                continuation = feed.continuation.takeIf { added.isNotEmpty() }
                if (added.isNotEmpty()) _shelves.value = UiState.Success(existing + added)
            }
            _loadingMore.value = false
        }
    }

    fun clear() {
        stop()
        _selected.value = null
        _shelves.value = UiState.Loading
    }

    /** For a new listener: the filters are part of the account's page too. */
    fun reset() {
        clear()
        _filters.value = emptyList()
    }

    private fun show(filter: HomeFilter, result: Result<HomeFeed>) {
        if (_selected.value != filter) return
        _shelves.value = result.fold(
            onSuccess = { feed ->
                continuation = feed.continuation
                val shelves = feed.shelves.withoutRepeatedTitles()
                if (shelves.isEmpty()) UiState.Error(nothingFound()) else UiState.Success(shelves)
            },
            onFailure = { UiState.Error(friendlyError(it)) },
        )
    }

    private fun stop() {
        job?.cancel()
        job = null
        continuation = null
        _loadingMore.value = false
    }

    /** The page keys its shelves by title, so a second one of the same name can't be drawn. */
    private fun List<HomeShelf>.withoutRepeatedTitles() = distinctBy { it.title.lowercase(Locale.ROOT) }
}
