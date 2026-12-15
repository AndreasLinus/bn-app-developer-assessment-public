package se.bonniernews.news.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import java.time.Clock
import se.bonniernews.news.R
import se.bonniernews.news.data.Teaser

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
                    TeaserList(teasers = current.teasers, onOpenArticle = onOpenArticle)
                }
            }
        }
    }
}

@Composable
private fun TeaserList(teasers: List<Teaser>, onOpenArticle: (Teaser) -> Unit) {
    val formatter = remember { PublishedTimeFormatter(Clock.systemDefaultZone()) }

    if (teasers.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(stringResource(R.string.empty_message))
        }
        return
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        items(teasers, key = { it.id }) { teaser ->
            TeaserCard(
                teaser = teaser,
                publishedLabel = formatter.format(teaser.publishedAt),
                onClick = { onOpenArticle(teaser) },
            )
        }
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
