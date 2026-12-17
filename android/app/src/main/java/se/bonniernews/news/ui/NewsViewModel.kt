package se.bonniernews.news.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import se.bonniernews.news.BuildConfig
import se.bonniernews.news.data.HttpNewsApi
import se.bonniernews.news.data.NewsApi
import se.bonniernews.news.data.Teaser

sealed interface NewsUiState {
    data object Loading : NewsUiState
    data object Error : NewsUiState
    data class Content(
        val teasers: List<Teaser>,
        val isRefreshing: Boolean = false,
        val refreshError: Boolean = false,
        val hasMore: Boolean = false,
        val isLoadingMore: Boolean = false,
        val loadMoreError: Boolean = false,
    ) : NewsUiState
}

class NewsViewModel(private val api: NewsApi) : ViewModel() {

    private val _state = MutableStateFlow<NewsUiState>(NewsUiState.Loading)
    val state: StateFlow<NewsUiState> = _state.asStateFlow()

    private var currentPage = 1
    private var loadJob: Job? = null
    private var loadMoreJob: Job? = null

    init {
        load()
    }

    fun retry() {
        _state.value = NewsUiState.Loading
        load()
    }

    fun refresh() {
        val content = _state.value as? NewsUiState.Content ?: return
        loadMoreJob?.cancel()
        _state.value = content.copy(
            isRefreshing = true,
            refreshError = false,
            isLoadingMore = false,
            loadMoreError = false,
        )
        load()
    }

    fun loadMore() {
        val content = _state.value as? NewsUiState.Content ?: return
        if (!content.hasMore || content.isLoadingMore || content.isRefreshing || content.loadMoreError) {
            return
        }
        fetchNextPage()
    }

    fun retryLoadMore() {
        val content = _state.value as? NewsUiState.Content ?: return
        if (!content.hasMore || content.isLoadingMore || content.isRefreshing) {
            return
        }
        fetchNextPage()
    }

    fun dismissRefreshError() {
        _state.update { current ->
            if (current is NewsUiState.Content && current.refreshError) {
                current.copy(refreshError = false)
            } else {
                current
            }
        }
    }

    private fun load() {
        loadJob?.cancel()
        loadMoreJob?.cancel()
        loadJob = viewModelScope.launch {
            try {
                val page = api.fetchNews(page = 1, pageSize = PAGE_SIZE)
                currentPage = page.page
                _state.value = NewsUiState.Content(
                    teasers = page.items,
                    hasMore = page.hasMore,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { current ->
                    if (current is NewsUiState.Content) {
                        current.copy(isRefreshing = false, refreshError = true)
                    } else {
                        NewsUiState.Error
                    }
                }
            }
        }
    }

    private fun fetchNextPage() {
        val nextPage = currentPage + 1
        _state.update { current ->
            if (current is NewsUiState.Content) {
                current.copy(isLoadingMore = true, loadMoreError = false)
            } else {
                current
            }
        }
        loadMoreJob?.cancel()
        loadMoreJob = viewModelScope.launch {
            try {
                val page = api.fetchNews(page = nextPage, pageSize = PAGE_SIZE)
                currentPage = page.page
                _state.update { current ->
                    if (current is NewsUiState.Content) {
                        val existingIds = current.teasers.mapTo(HashSet(current.teasers.size)) { it.id }
                        val merged = current.teasers + page.items.filterNot { it.id in existingIds }
                        current.copy(
                            teasers = merged,
                            hasMore = page.hasMore,
                            isLoadingMore = false,
                            loadMoreError = false,
                        )
                    } else {
                        current
                    }
                }
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                _state.update { current ->
                    if (current is NewsUiState.Content) {
                        current.copy(isLoadingMore = false, loadMoreError = true)
                    } else {
                        current
                    }
                }
            }
        }
    }

    companion object {
        const val PAGE_SIZE = 20

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer { NewsViewModel(HttpNewsApi(BuildConfig.API_BASE_URL)) }
        }
    }
}
