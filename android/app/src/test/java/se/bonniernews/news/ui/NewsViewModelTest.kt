package se.bonniernews.news.ui

import java.io.IOException
import java.time.Instant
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
        val api = fakeApi({ NewsPage(items = teasers, page = 1, hasMore = false) })

        val viewModel = NewsViewModel(api)
        assertEquals(NewsUiState.Loading, viewModel.state.value)

        advanceUntilIdle()

        assertEquals(
            NewsUiState.Content(teasers = teasers, isRefreshing = false, refreshError = false),
            viewModel.state.value,
        )
    }

    @Test
    fun `initial load failure emits error and retry recovers`() = runTest {
        val teasers = listOf(sampleTeaser("1"))
        val api = fakeApi(
            { throw IOException("Network error") },
            { NewsPage(items = teasers, page = 1, hasMore = false) },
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
            { NewsPage(items = initialTeasers, page = 1, hasMore = false) },
            { throw IOException("Timeout") },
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
            { NewsPage(items = initialTeasers, page = 1, hasMore = false) },
            { throw IOException("Timeout") },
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
        val errorApi = fakeApi({ throw IOException("Network error") })
        val errorViewModel = NewsViewModel(errorApi)

        errorViewModel.dismissRefreshError()
        assertEquals(NewsUiState.Loading, errorViewModel.state.value)

        advanceUntilIdle()
        errorViewModel.dismissRefreshError()
        assertEquals(NewsUiState.Error, errorViewModel.state.value)

        val contentApi = fakeApi({ NewsPage(items = teasers, page = 1, hasMore = false) })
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
            { NewsPage(items = initialTeasers, page = 1, hasMore = false) },
            { throw IOException("Timeout") },
            { NewsPage(items = updatedTeasers, page = 1, hasMore = false) },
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
        val api = fakeApi({ throw IOException("Network error") })
        val viewModel = NewsViewModel(api)

        viewModel.refresh()
        assertEquals(NewsUiState.Loading, viewModel.state.value)

        advanceUntilIdle()
        assertEquals(NewsUiState.Error, viewModel.state.value)

        viewModel.refresh()
        advanceUntilIdle()
        assertEquals(1, api.callCount)
        assertEquals(NewsUiState.Error, viewModel.state.value)
    }

    private fun fakeApi(vararg handlers: suspend () -> NewsPage) =
        FakeNewsApi(ArrayDeque(handlers.toList()))

    private class FakeNewsApi(
        private val queue: ArrayDeque<suspend () -> NewsPage>,
    ) : NewsApi {
        var callCount: Int = 0
            private set

        override suspend fun fetchNews(page: Int, pageSize: Int): NewsPage {
            callCount++
            return queue.removeFirst().invoke()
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
