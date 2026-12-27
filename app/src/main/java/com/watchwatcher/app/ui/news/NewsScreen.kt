package com.watchwatcher.app.ui.news

import com.watchwatcher.app.data.net.PictureUrls
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.Dispatchers
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.outlined.BookmarkBorder
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconToggleButton
import androidx.compose.material3.LargeFlexibleTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.carousel.HorizontalMultiBrowseCarousel
import androidx.compose.material3.carousel.rememberCarouselState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import coil3.compose.AsyncImage
import com.watchwatcher.app.ui.common.colorfulTopBarColors
import com.watchwatcher.app.ui.common.headerBrush
import com.watchwatcher.app.data.db.NewsArticleEntity
import com.watchwatcher.app.data.db.NewsCategory
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.ConnectedChoice
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.appContainer
import com.watchwatcher.app.ui.common.openUrl
import com.watchwatcher.app.ui.common.shareText
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

enum class NewsFilter(val label: String, val category: NewsCategory?) {
    ALL("All", null),
    LAUNCHES("Launches", NewsCategory.LAUNCH),
    REVIEWS("Reviews", NewsCategory.REVIEW),
    INDUSTRY("Industry", NewsCategory.INDUSTRY),
    AUCTIONS("Auctions", NewsCategory.AUCTION),
    EVENTS("Events", NewsCategory.EVENT),
    SAVED("Saved", null),
}

data class NewsUiState(
    val loading: Boolean = true,
    val filter: NewsFilter = NewsFilter.ALL,
    val articles: List<NewsArticleEntity> = emptyList(),
    val featured: List<NewsArticleEntity> = emptyList(),
    val refreshing: Boolean = false,
    val feedCount: Int = 0,
    val lastFetched: Long? = null,
)

/** The three parts of the News tab. */
enum class NewsSection(val label: String, val icon: ImageVector) {
    NEWS("News", Icons.Outlined.Newspaper),
    VIDEOS("Videos", Icons.Outlined.SmartDisplay),
    GUIDES("Guides", Icons.AutoMirrored.Outlined.MenuBook),
}

class NewsViewModel(private val c: AppContainer) : ViewModel() {
    private val filter = MutableStateFlow(NewsFilter.ALL)
    private val refreshing = MutableStateFlow(false)
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 2)
    val messages: SharedFlow<String> = _messages

    val state: StateFlow<NewsUiState> = combine(c.news.articles, c.news.bookmarked, filter, refreshing, c.settings.settings) { all, saved, f, r, settings ->
        val filtered = when (f) {
            NewsFilter.ALL -> all
            NewsFilter.SAVED -> saved
            else -> all.filter { it.category == f.category }
        }
        NewsUiState(
            loading = false,
            filter = f,
            articles = filtered,
            featured = if (f == NewsFilter.ALL) all.filter { it.category == NewsCategory.LAUNCH && it.imageUrl != null }.take(8) else emptyList(),
            refreshing = r,
            feedCount = c.news.feeds(settings).count { it.second },
            lastFetched = all.maxOfOrNull { it.fetchedAt },
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), NewsUiState())

    init {
        viewModelScope.launch {
            val articles = c.news.articles.first()
            val stale = articles.maxOfOrNull { it.fetchedAt }?.let { System.currentTimeMillis() - it > 30 * 60 * 1000 } ?: true
            if (stale) refresh()
        }
    }

    fun setFilter(f: NewsFilter) { filter.value = f }

    fun refresh() = viewModelScope.launch {
        if (refreshing.value) return@launch
        refreshing.value = true
        val result = runCatching { c.news.sync() }
        refreshing.value = false
        result.onSuccess { r ->
            if (r.failedFeeds.isNotEmpty() && r.newArticles.isEmpty()) _messages.emit("Some sources didn't respond: ${r.failedFeeds.joinToString()}")
        }.onFailure { _messages.emit("Couldn't refresh news") }
    }

    fun open(article: NewsArticleEntity) = viewModelScope.launch { c.news.markRead(article.id) }
    fun toggleBookmark(article: NewsArticleEntity) = viewModelScope.launch { c.news.setBookmarked(article.id, !article.isBookmarked) }
}

@Composable
fun NewsScreen(onOpenSettings: () -> Unit) {
    val container = appContainer()
    val vm: NewsViewModel = viewModel { NewsViewModel(container) }
    val state by vm.state.collectAsStateWithLifecycle()
    val videosVm: VideosViewModel = viewModel { VideosViewModel(container) }
    val videos by videosVm.state.collectAsStateWithLifecycle()
    val guidesVm: GuidesViewModel = viewModel { GuidesViewModel(container) }
    val guides by guidesVm.state.collectAsStateWithLifecycle()
    var section by rememberSaveable { mutableStateOf(NewsSection.NEWS) }
    var guideQuery by rememberSaveable { mutableStateOf("") }
    var videoQuery by rememberSaveable { mutableStateOf("") }
    val context = LocalContext.current
    val snackbar = remember { SnackbarHostState() }
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()
    val pullState = rememberPullToRefreshState()
    LaunchedEffect(Unit) {
        guidesVm.setQuery(guideQuery)
        videosVm.setQuery(videoQuery)
    }
    LaunchedEffect(section) { if (section == NewsSection.VIDEOS) videosVm.show() }
    val refreshing = if (section == NewsSection.VIDEOS) videos.refreshing else state.refreshing
    val refresh: () -> Unit = { if (section == NewsSection.VIDEOS) videosVm.refresh() else vm.refresh() }
    LaunchedEffect(Unit) { vm.messages.collect { snackbar.showSnackbar(it) } }

    fun open(a: NewsArticleEntity) {
        vm.open(a)
        context.openUrl(a.url)
    }

    Scaffold(
        modifier = Modifier.nestedScroll(scrollBehavior.nestedScrollConnection),
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            LargeFlexibleTopAppBar(
                colors = colorfulTopBarColors(),
                modifier = Modifier.background(headerBrush()),
                title = { Text("Watch news") },
                subtitle = {
                    Text(
                        when (section) {
                            NewsSection.NEWS -> "${state.feedCount} sources · updated ${Fmt.relative(state.lastFetched)}"
                            NewsSection.VIDEOS -> "Reviews, know-how and stories on YouTube"
                            NewsSection.GUIDES -> "Buying guides, brands and watch know-how"
                        },
                    )
                },
                actions = {
                    if (section != NewsSection.GUIDES) {
                        IconButton(onClick = refresh, enabled = !refreshing) { Icon(Icons.Outlined.Refresh, if (section == NewsSection.VIDEOS) "Refresh videos" else "Refresh news") }
                    }
                    IconButton(onClick = onOpenSettings) { Icon(Icons.Outlined.Settings, "Settings") }
                },
                scrollBehavior = scrollBehavior,
            )
        },
    ) { padding ->
        PullToRefreshBox(
            isRefreshing = refreshing,
            onRefresh = refresh,
            state = pullState,
            modifier = Modifier.padding(top = padding.calculateTopPadding()).fillMaxSize(),
            indicator = { PullToRefreshDefaults.LoadingIndicator(state = pullState, isRefreshing = refreshing, modifier = Modifier.align(Alignment.TopCenter)) },
        ) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 340.dp),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = padding.calculateBottomPadding() + 24.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
                modifier = Modifier.fillMaxSize(),
            ) {
                item(span = { GridItemSpan(maxLineSpan) }, key = "sections") {
                    ConnectedChoice(NewsSection.entries, section, { it.label }, { section = it }, Modifier.fillMaxWidth(), icon = { it.icon })
                }
                when (section) {
                    NewsSection.VIDEOS -> {
                        videosSection(
                            videos, videoQuery, { videoQuery = it; videosVm.setQuery(it) }, videosVm,
                            onOpen = { context.openUrl(it) },
                            onShare = { context.shareText("${it.title} (${it.creator})\n${it.watchUrl}") },
                            onOpenSettings = onOpenSettings,
                        )
                        return@LazyVerticalGrid
                    }
                    NewsSection.GUIDES -> {
                        guidesSection(guides, guideQuery, { guideQuery = it; guidesVm.setQuery(it) }, guidesVm::setKind) { context.openUrl(it) }
                        return@LazyVerticalGrid
                    }
                    NewsSection.NEWS -> Unit
                }
                item(span = { GridItemSpan(maxLineSpan) }, key = "filters") {
                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(NewsFilter.entries) { f ->
                            FilterChip(selected = state.filter == f, onClick = { vm.setFilter(f) }, label = { Text(f.label) })
                        }
                    }
                }
                if (state.featured.size >= 3) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "featured") {
                        val carousel = rememberCarouselState { state.featured.size }
                        HorizontalMultiBrowseCarousel(
                            state = carousel,
                            preferredItemWidth = 300.dp,
                            itemSpacing = 8.dp,
                            modifier = Modifier.fillMaxWidth().height(220.dp),
                        ) { i ->
                            val a = state.featured[i]
                            Box(Modifier.fillMaxSize().maskClip(MaterialTheme.shapes.extraLarge)) {
                                Surface(onClick = { open(a) }, modifier = Modifier.fillMaxSize()) {
                                    AsyncImage(PictureUrls.sized(a.imageUrl, PictureUrls.THUMBNAIL_PX), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
                                    Box(Modifier.fillMaxSize().background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.78f)))))
                                    Column(Modifier.fillMaxSize().padding(14.dp), verticalArrangement = Arrangement.Bottom) {
                                        Text("NEW RELEASE · ${a.sourceName.uppercase()}", style = MaterialTheme.typography.labelSmall, color = Color.White.copy(alpha = 0.85f))
                                        Text(a.title, style = MaterialTheme.typography.titleMediumEmphasized, color = Color.White, maxLines = 3, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                        }
                    }
                }
                if (state.articles.isEmpty()) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "empty") {
                        if (state.refreshing || state.loading) LoadingBlock(label = "Fetching the latest from the watch press…")
                        else EmptyState(
                            Icons.Outlined.Newspaper,
                            if (state.filter == NewsFilter.SAVED) "No saved stories" else "No stories yet",
                            if (state.filter == NewsFilter.SAVED) "Bookmark articles to read them later." else "Pull to refresh, or check your news sources in Settings.",
                        )
                    }
                }
                items(state.articles, key = { it.id }) { a ->
                    ArticleCard(a, onOpen = { open(a) }, onBookmark = { vm.toggleBookmark(a) })
                }
            }
        }
    }
}

@Composable
private fun ArticleCard(a: NewsArticleEntity, onOpen: () -> Unit, onBookmark: () -> Unit) {
    Card(
        onClick = onOpen,
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
    ) {
        Row(Modifier.padding(12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            if (a.imageUrl != null) {
                AsyncImage(PictureUrls.sized(a.imageUrl, PictureUrls.SMALL_PX), null, Modifier.size(96.dp).clip(MaterialTheme.shapes.medium), contentScale = ContentScale.Crop)
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "${a.sourceName.uppercase()} · ${Fmt.relative(a.publishedAt)}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f),
                    )
                    CategoryTag(a.category)
                }
                Text(
                    a.title,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = if (a.isRead) FontWeight.Normal else FontWeight.Bold,
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                a.summary?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis) }
            }
            IconToggleButton(checked = a.isBookmarked, onCheckedChange = { onBookmark() }) {
                Icon(if (a.isBookmarked) Icons.Filled.Bookmark else Icons.Outlined.BookmarkBorder, if (a.isBookmarked) "Remove bookmark" else "Save for later")
            }
        }
    }
}

@Composable
private fun CategoryTag(category: NewsCategory) {
    if (category == NewsCategory.OTHER) return
    val (label, color) = when (category) {
        NewsCategory.LAUNCH -> "Launch" to MaterialTheme.colorScheme.primaryContainer
        NewsCategory.REVIEW -> "Review" to MaterialTheme.colorScheme.tertiaryContainer
        NewsCategory.INDUSTRY -> "Industry" to MaterialTheme.colorScheme.secondaryContainer
        NewsCategory.AUCTION -> "Auction" to MaterialTheme.colorScheme.errorContainer
        NewsCategory.EVENT -> "Event" to MaterialTheme.colorScheme.surfaceContainerHighest
        NewsCategory.OTHER -> "" to Color.Transparent
    }
    Surface(shape = MaterialTheme.shapes.small, color = color) {
        Text(label, Modifier.padding(horizontal = 8.dp, vertical = 2.dp), style = MaterialTheme.typography.labelSmall)
    }
}
