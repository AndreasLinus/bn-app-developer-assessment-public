package se.bonniernews.news.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Clock
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import se.bonniernews.news.R
import se.bonniernews.news.data.Teaser

private const val LOAD_MORE_THRESHOLD = 3

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun NewsScreen(viewModel: NewsViewModel, onOpenArticle: (Teaser) -> Unit) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    val showRefreshError = (state as? NewsUiState.Content)?.refreshError == true
    val refreshErrorMessage = stringResource(R.string.refresh_error_message)
    val retryLabel = stringResource(R.string.retry)

    LaunchedEffect(showRefreshError) {
        if (showRefreshError) {
            try {
                val result = snackbarHostState.showSnackbar(
                    message = refreshErrorMessage,
                    actionLabel = retryLabel,
                )
                if (result == SnackbarResult.ActionPerformed) {
                    viewModel.refresh()
                }
            } finally {
                viewModel.dismissRefreshError()
            }
        }
    }

    Scaffold(
        topBar = { TopAppBar(title = { Text(stringResource(R.string.news_title)) }) },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
    ) { padding ->
        Box(modifier = Modifier.fillMaxSize().padding(padding)) {
            when (val current = state) {
                NewsUiState.Loading -> CircularProgressIndicator(modifier = Modifier.align(Alignment.Center))
                NewsUiState.Error -> ErrorView(onRetry = viewModel::retry, modifier = Modifier.align(Alignment.Center))
                is NewsUiState.Content -> PullToRefreshBox(
                    isRefreshing = current.isRefreshing,
                    onRefresh = viewModel::refresh,
                ) {
                    TeaserList(
                        content = current,
                        onOpenArticle = onOpenArticle,
                        onLoadMore = viewModel::loadMore,
                        onRetryLoadMore = viewModel::retryLoadMore,
                    )
                }
            }
        }
    }
}

@Composable
private fun TeaserList(
    content: NewsUiState.Content,
    onOpenArticle: (Teaser) -> Unit,
    onLoadMore: () -> Unit,
    onRetryLoadMore: () -> Unit,
) {
    val formatter = remember { PublishedTimeFormatter(Clock.systemDefaultZone()) }
    val listState = rememberLazyListState()
    val canLoadMore by rememberUpdatedState(
        content.hasMore && !content.isLoadingMore && !content.loadMoreError && !content.isRefreshing && content.teasers.isNotEmpty()
    )
    val teaserCount by rememberUpdatedState(content.teasers.size)
    val currentOnLoadMore by rememberUpdatedState(onLoadMore)

    LaunchedEffect(listState) {
        snapshotFlow {
            val lastVisibleIndex = listState.layoutInfo.visibleItemsInfo.lastOrNull()?.index ?: -1
            canLoadMore && lastVisibleIndex >= teaserCount - LOAD_MORE_THRESHOLD
        }
            .distinctUntilChanged()
            .filter { it }
            .collect { currentOnLoadMore() }
    }

    if (content.teasers.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.empty_message))
        }
        return
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(content.teasers, key = { it.id }) { teaser ->
            TeaserCard(
                teaser = teaser,
                publishedLabel = formatter.format(teaser.publishedAt),
                onClick = { onOpenArticle(teaser) },
            )
        }

        if (content.isLoadingMore) {
            item(key = "load_more_loading") {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(modifier = Modifier.size(28.dp))
                }
            }
        } else if (content.loadMoreError) {
            item(key = "load_more_error") {
                LoadMoreErrorFooter(onRetry = onRetryLoadMore)
            }
        }
    }
}

@Composable
private fun LoadMoreErrorFooter(onRetry: () -> Unit) {
    Column(
        modifier = Modifier.fillMaxWidth().padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(stringResource(R.string.load_more_error_message))
        OutlinedButton(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}

@Composable
private fun ErrorView(onRetry: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.error_message))
        Button(onClick = onRetry) { Text(stringResource(R.string.retry)) }
    }
}
