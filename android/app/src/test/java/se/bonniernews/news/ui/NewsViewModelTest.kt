package se.bonniernews.news.ui

import java.io.IOException
import java.time.Instant
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import se.bonniernews.news.data.Category
import se.bonniernews.news.data.NewsApi
import se.bonniernews.news.data.NewsPage
import se.bonniernews.news.data.Teaser

@OptIn(ExperimentalCoroutinesApi::class)
class NewsViewModelTest {

    @get:Rule
    val mainDispatcherRule = MainDispatcherRule()

    @Test
    fun `initial load success emits content without refresh error`() = runTest {
        val teasers = listOf(sampleTeaser("1"))
        val api = fakeApi({ _, _ -> NewsPage(items = teasers, page = 1, hasMore = true) })

        val viewModel = NewsViewModel(api)
        assertEquals(NewsUiState.Loading, viewModel.state.value)

        advanceUntilIdle()

        assertEquals(
            NewsUiState.Content(
                teasers = teasers,
                isRefreshing = false,
                refreshError = false,
                hasMore = true,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `initial load failure emits error and retry recovers`() = runTest {
        val teasers = listOf(sampleTeaser("1"))
        val api = fakeApi(
            { _, _ -> throw IOException("Network error") },
            { _, _ -> NewsPage(items = teasers, page = 1, hasMore = false) },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()
        assertEquals(NewsUiState.Error, viewModel.state.value)

        viewModel.retry()
        assertEquals(NewsUiState.Loading, viewModel.state.value)

        advanceUntilIdle()
        assertEquals(
            NewsUiState.Content(teasers = teasers, isRefreshing = false, refreshError = false),
            viewModel.state.value,
        )
    }

    @Test
    fun `refresh failure keeps existing teasers and sets refreshError`() = runTest {
        val initialTeasers = listOf(sampleTeaser("1"), sampleTeaser("2"))
        val api = fakeApi(
            { _, _ -> NewsPage(items = initialTeasers, page = 1, hasMore = false) },
            { _, _ -> throw IOException("Timeout") },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()

        viewModel.refresh()
        assertEquals(
            NewsUiState.Content(teasers = initialTeasers, isRefreshing = true, refreshError = false),
            viewModel.state.value,
        )

        advanceUntilIdle()
        assertEquals(
            NewsUiState.Content(teasers = initialTeasers, isRefreshing = false, refreshError = true),
            viewModel.state.value,
        )
    }

    @Test
    fun `dismissRefreshError clears refreshError while preserving teasers`() = runTest {
        val initialTeasers = listOf(sampleTeaser("1"))
        val api = fakeApi(
            { _, _ -> NewsPage(items = initialTeasers, page = 1, hasMore = false) },
            { _, _ -> throw IOException("Timeout") },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()

        viewModel.dismissRefreshError()

        assertEquals(
            NewsUiState.Content(teasers = initialTeasers, isRefreshing = false, refreshError = false),
            viewModel.state.value,
        )
    }

    @Test
    fun `dismissRefreshError is a no-op when not in content or no refresh error`() = runTest {
        val teasers = listOf(sampleTeaser("1"))
        val errorApi = fakeApi({ _, _ -> throw IOException("Network error") })
        val errorViewModel = NewsViewModel(errorApi)

        errorViewModel.dismissRefreshError()
        assertEquals(NewsUiState.Loading, errorViewModel.state.value)

        advanceUntilIdle()
        errorViewModel.dismissRefreshError()
        assertEquals(NewsUiState.Error, errorViewModel.state.value)

        val contentApi = fakeApi({ _, _ -> NewsPage(items = teasers, page = 1, hasMore = false) })
        val contentViewModel = NewsViewModel(contentApi)
        advanceUntilIdle()
        contentViewModel.dismissRefreshError()
        assertEquals(
            NewsUiState.Content(teasers = teasers, isRefreshing = false, refreshError = false),
            contentViewModel.state.value,
        )
    }

    @Test
    fun `refresh after failed refresh clears refreshError immediately and updates teasers on success`() = runTest {
        val initialTeasers = listOf(sampleTeaser("1"))
        val updatedTeasers = listOf(sampleTeaser("2"), sampleTeaser("1"))
        val api = fakeApi(
            { _, _ -> NewsPage(items = initialTeasers, page = 1, hasMore = false) },
            { _, _ -> throw IOException("Timeout") },
            { _, _ -> NewsPage(items = updatedTeasers, page = 1, hasMore = false) },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()
        viewModel.refresh()
        advanceUntilIdle()

        assertEquals(
            NewsUiState.Content(teasers = initialTeasers, isRefreshing = false, refreshError = true),
            viewModel.state.value,
        )

        viewModel.refresh()
        assertEquals(
            NewsUiState.Content(teasers = initialTeasers, isRefreshing = true, refreshError = false),
            viewModel.state.value,
        )

        advanceUntilIdle()
        assertEquals(
            NewsUiState.Content(teasers = updatedTeasers, isRefreshing = false, refreshError = false),
            viewModel.state.value,
        )
    }

    @Test
    fun `refresh while in loading or error does not fetch`() = runTest {
        val api = fakeApi({ _, _ -> throw IOException("Network error") })
        val viewModel = NewsViewModel(api)

        viewModel.refresh()
        assertEquals(NewsUiState.Loading, viewModel.state.value)

        advanceUntilIdle()
        assertEquals(NewsUiState.Error, viewModel.state.value)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(1, api.requestedPages.size)
        assertEquals(NewsUiState.Error, viewModel.state.value)
    }

    @Test
    fun `loadMore fetches next page appends deduplicated items and updates hasMore`() = runTest {
        val page1 = listOf(sampleTeaser("1"), sampleTeaser("2"))
        val page2 = listOf(sampleTeaser("2"), sampleTeaser("3"))
        val api = fakeApi(
            { _, _ -> NewsPage(items = page1, page = 1, hasMore = true) },
            { _, _ -> NewsPage(items = page2, page = 2, hasMore = false) },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()

        viewModel.loadMore()
        assertEquals(
            NewsUiState.Content(
                teasers = page1,
                hasMore = true,
                isLoadingMore = true,
            ),
            viewModel.state.value,
        )

        advanceUntilIdle()
        assertEquals(listOf(1, 2), api.requestedPages)
        assertEquals(
            NewsUiState.Content(
                teasers = listOf(sampleTeaser("1"), sampleTeaser("2"), sampleTeaser("3")),
                hasMore = false,
                isLoadingMore = false,
                loadMoreError = false,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `loadMore is ignored when hasMore is false or already loading`() = runTest {
        val page2Deferred = CompletableDeferred<NewsPage>()
        val api = fakeApi(
            { _, _ -> NewsPage(items = listOf(sampleTeaser("1")), page = 1, hasMore = true) },
            { _, _ -> page2Deferred.await() },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2), api.requestedPages)

        page2Deferred.complete(NewsPage(items = listOf(sampleTeaser("2")), page = 2, hasMore = false))
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2), api.requestedPages)
    }

    @Test
    fun `loadMore failure sets loadMoreError blocks automatic loadMore and retryLoadMore recovers`() = runTest {
        val page1 = listOf(sampleTeaser("1"))
        val page2 = listOf(sampleTeaser("2"))
        val api = fakeApi(
            { _, _ -> NewsPage(items = page1, page = 1, hasMore = true) },
            { _, _ -> throw IOException("Page 2 failed") },
            { _, _ -> NewsPage(items = page2, page = 2, hasMore = false) },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()

        assertEquals(
            NewsUiState.Content(
                teasers = page1,
                hasMore = true,
                isLoadingMore = false,
                loadMoreError = true,
            ),
            viewModel.state.value,
        )

        // Automatic scroll trigger should not retry while loadMoreError is true
        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2), api.requestedPages)

        // Explicit retry fetches page 2 again and appends on success
        viewModel.retryLoadMore()
        assertEquals(
            NewsUiState.Content(
                teasers = page1,
                hasMore = true,
                isLoadingMore = true,
                loadMoreError = false,
            ),
            viewModel.state.value,
        )

        advanceUntilIdle()
        assertEquals(listOf(1, 2, 2), api.requestedPages)
        assertEquals(
            NewsUiState.Content(
                teasers = listOf(sampleTeaser("1"), sampleTeaser("2")),
                hasMore = false,
                isLoadingMore = false,
                loadMoreError = false,
            ),
            viewModel.state.value,
        )
    }

    @Test
    fun `refresh cancels in-flight loadMore and resets pagination to page 1`() = runTest {
        val page2Deferred = CompletableDeferred<NewsPage>()
        val refreshedPage1 = listOf(sampleTeaser("10"))
        val refreshedPage2 = listOf(sampleTeaser("11"))
        val api = fakeApi(
            { _, _ -> NewsPage(items = listOf(sampleTeaser("1")), page = 1, hasMore = true) },
            { _, _ -> page2Deferred.await() },
            { _, _ -> NewsPage(items = refreshedPage1, page = 1, hasMore = true) },
            { _, _ -> NewsPage(items = refreshedPage2, page = 2, hasMore = false) },
        )

        val viewModel = NewsViewModel(api)
        advanceUntilIdle()

        viewModel.loadMore()
        advanceUntilIdle()

        viewModel.refresh()
        page2Deferred.complete(NewsPage(items = listOf(sampleTeaser("stale")), page = 2, hasMore = false))
        advanceUntilIdle()

        assertEquals(
            NewsUiState.Content(
                teasers = refreshedPage1,
                hasMore = true,
                isRefreshing = false,
                isLoadingMore = false,
            ),
            viewModel.state.value,
        )

        viewModel.loadMore()
        advanceUntilIdle()
        assertEquals(listOf(1, 2, 1, 2), api.requestedPages)
        assertEquals(
            NewsUiState.Content(
                teasers = listOf(sampleTeaser("10"), sampleTeaser("11")),
                hasMore = false,
            ),
            viewModel.state.value,
        )
    }

    private fun fakeApi(vararg handlers: suspend (page: Int, pageSize: Int) -> NewsPage) =
        FakeNewsApi(ArrayDeque(handlers.toList()))

    private class FakeNewsApi(
        private val queue: ArrayDeque<suspend (page: Int, pageSize: Int) -> NewsPage>,
    ) : NewsApi {
        val requestedPages = mutableListOf<Int>()

        override suspend fun fetchNews(page: Int, pageSize: Int): NewsPage {
            requestedPages.add(page)
            return queue.removeFirst().invoke(page, pageSize)
        }
    }

    private fun sampleTeaser(id: String) = Teaser(
        id = id,
        title = "Title $id",
        lead = "Lead $id",
        imageUrl = null,
        isPremium = false,
        url = "https://www.example.com/artikel/$id",
        category = Category(slug = "sverige", name = "Sverige"),
        publishedAt = Instant.parse("2026-12-15T10:00:00Z"),
    )
}
