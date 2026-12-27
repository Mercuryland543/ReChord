package com.music.bitchord

import com.music.bitchord.data.model.HomeFeed
import com.music.bitchord.data.model.HomeFilter
import com.music.bitchord.data.model.HomeShelf
import com.music.bitchord.data.model.ShelfItem
import com.music.bitchord.data.model.UiState
import com.music.bitchord.ui.viewmodel.HomeFilterFeed
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class HomeFilterFeedTest {
    private val relax = HomeFilter("Relax", "r")
    private val sleep = HomeFilter("Sleep", "s")

    private fun shelf(title: String) = HomeShelf(title, listOf(ShelfItem(title, "", null, title, null)))

    private fun TestScope.feed(
        load: suspend (HomeFilter) -> Result<HomeFeed>,
        more: suspend (String) -> Result<HomeFeed> = { Result.failure(IllegalStateException()) },
    ) = HomeFilterFeed(backgroundScope, { "nothing" }, { "failed" }, load, more).apply { offer(listOf(relax, sleep)) }

    private fun HomeFilterFeed.titles() = (shelves.value as UiState.Success).data.map { it.title }

    @Test
    fun `a late answer for the previous filter is ignored`() = runTest(UnconfinedTestDispatcher()) {
        val slow = CompletableDeferred<Result<HomeFeed>>()
        val feed = feed({ if (it == relax) slow.await() else Result.success(HomeFeed(listOf(shelf("Night")), null)) })
        feed.toggle(relax)
        feed.toggle(sleep)
        slow.complete(Result.success(HomeFeed(listOf(shelf("Calm")), null)))
        assertEquals(sleep, feed.selected.value)
        assertEquals(listOf("Night"), feed.titles())
    }

    @Test
    fun `a second tap takes the filter off and a new listener loses them all`() = runTest(UnconfinedTestDispatcher()) {
        val feed = feed({ Result.success(HomeFeed(listOf(shelf("Calm")), null)) })
        feed.toggle(relax)
        feed.toggle(relax)
        assertNull(feed.selected.value)
        assertEquals(2, feed.filters.value.size)
        feed.reset()
        assertTrue(feed.filters.value.isEmpty())
    }

    @Test
    fun `pages are added until one brings nothing new`() = runTest(UnconfinedTestDispatcher()) {
        var asked = 0
        val feed = feed(
            load = { Result.success(HomeFeed(listOf(shelf("One")), "t1")) },
            more = { asked++; Result.success(HomeFeed(listOf(shelf("One"), shelf("Two")), "t2")) },
        )
        feed.toggle(relax)
        feed.loadMore()
        assertEquals(listOf("One", "Two"), feed.titles())
        feed.loadMore()
        feed.loadMore()
        assertEquals(2, asked)
    }

    @Test
    fun `a failed page is not asked for again and the applied filter keeps its pill`() = runTest(UnconfinedTestDispatcher()) {
        var asked = 0
        val feed = feed(
            load = { Result.success(HomeFeed(listOf(shelf("One")), "t1")) },
            more = { asked++; Result.failure(IllegalStateException()) },
        )
        feed.toggle(relax)
        feed.loadMore()
        feed.loadMore()
        assertEquals(1, asked)
        feed.offer(listOf(sleep))
        assertEquals(listOf(relax, sleep), feed.filters.value)
    }

    @Test
    fun `a failed refresh leaves the page on screen`() = runTest(UnconfinedTestDispatcher()) {
        var fails = false
        val feed = feed({
            if (fails) Result.failure(IllegalStateException()) else Result.success(HomeFeed(listOf(shelf("Calm")), null))
        })
        feed.toggle(relax)
        fails = true
        feed.refresh()
        assertEquals(listOf("Calm"), feed.titles())
        feed.retry()
        assertEquals(UiState.Error("failed"), feed.shelves.value)
    }
}
