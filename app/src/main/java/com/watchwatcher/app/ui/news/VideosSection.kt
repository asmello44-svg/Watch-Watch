package com.watchwatcher.app.ui.news

import com.watchwatcher.app.ui.common.SearchField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.OpenInNew
import androidx.compose.material.icons.outlined.PersonSearch
import androidx.compose.material.icons.outlined.PlayCircle
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.SmartDisplay
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.video.Creators
import com.watchwatcher.app.data.video.CreatorVideo
import com.watchwatcher.app.data.video.VideoShelf
import com.watchwatcher.app.data.video.VideoTopic
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.EmptyState
import com.watchwatcher.app.ui.common.Fmt
import com.watchwatcher.app.ui.common.LoadingBlock
import com.watchwatcher.app.ui.common.LongPressMenuBox
import com.watchwatcher.app.ui.common.MenuAction
import com.watchwatcher.app.ui.common.MessageCard
import java.util.Locale
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

enum class VideoSort(val label: String) { POPULAR("Popular now"), NEWEST("Newest"), ALL_TIME("All-time hits") }

data class VideoChoices(
    val sort: VideoSort = VideoSort.POPULAR,
    val topic: VideoTopic? = null,
    val creator: String? = null,
    val query: String = "",
)

data class VideosUiState(
    val loading: Boolean = true,
    val refreshing: Boolean = false,
    val choices: VideoChoices = VideoChoices(),
    val videos: List<CreatorVideo> = emptyList(),
    val creators: Int = 0,
    val problem: String? = null,
    /** All-time hits come from YouTube's own service, which needs the user's key. */
    val hasKey: Boolean = false,
)

class VideosViewModel(private val c: AppContainer) : ViewModel() {
    private data class Loaded(val latest: VideoShelf? = null, val allTime: VideoShelf? = null, val problem: String? = null, val busy: Boolean = false)

    private val loaded = MutableStateFlow(Loaded())
    private val choices = MutableStateFlow(VideoChoices())

    val state: StateFlow<VideosUiState> = combine(loaded, choices, c.settings.settings) { l, ch, s ->
        val shelf = if (ch.sort == VideoSort.ALL_TIME) l.allTime else l.latest
        VideosUiState(
            loading = shelf == null && l.problem == null,
            refreshing = l.busy && shelf != null,
            choices = ch,
            videos = choose(shelf?.videos.orEmpty(), ch),
            creators = Creators.ALL.size,
            problem = l.problem,
            hasKey = s.hasYoutube,
        )
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VideosUiState())

    /** Called when the videos come into view: shows what's saved at once, then fetches if that's old. */
    fun show() = viewModelScope.launch {
        if (loaded.value.latest == null) {
            val saved = c.videoFeeds.saved()
            if (saved.videos.isNotEmpty()) loaded.update { it.copy(latest = saved) }
        }
        load(force = false)
    }

    fun refresh() = viewModelScope.launch { load(force = true) }

    private suspend fun load(force: Boolean) {
        if (loaded.value.busy) return
        loaded.update { it.copy(busy = true, problem = null) }
        val allTime = choices.value.sort == VideoSort.ALL_TIME
        try {
            if (allTime) {
                val key = c.settings.current().youtubeApiKey
                if (key.isNotBlank()) c.videoFeeds.allTime(key, force).let { shelf -> loaded.update { it.copy(allTime = shelf) } }
            } else {
                c.videoFeeds.latest(force).let { shelf -> loaded.update { it.copy(latest = shelf) } }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            loaded.update {
                it.copy(problem = if (allTime) "YouTube didn't accept the request. Check your YouTube key in Settings." else "Couldn't reach YouTube. Check your connection and try again.")
            }
        } finally {
            loaded.update { it.copy(busy = false) }
        }
    }

    fun setSort(sort: VideoSort) {
        choices.update { it.copy(sort = sort) }
        if (sort == VideoSort.ALL_TIME && loaded.value.allTime == null) viewModelScope.launch { load(force = false) }
        else if (loaded.value.problem != null) viewModelScope.launch { load(force = false) }
    }

    fun setTopic(topic: VideoTopic?) = choices.update { it.copy(topic = topic) }
    fun setCreator(creator: String?) = choices.update { it.copy(creator = creator) }
    fun setQuery(query: String) = choices.update { it.copy(query = query) }

    companion object {
        /** How many of one creator's videos the mixed list shows before the others get their turn. */
        private const val PER_CREATOR = 4

        internal fun choose(all: List<CreatorVideo>, ch: VideoChoices): List<CreatorVideo> {
            val words = SearchNormalizer.normalize(ch.query).split(' ').filter { it.isNotEmpty() }
            val matching = all.filter { v ->
                (ch.creator == null || v.creator == ch.creator) && (ch.topic == null || v.topic == ch.topic) &&
                    (words.isEmpty() || SearchNormalizer.normalize(v.title + " " + v.creator).let { t -> words.all { it in t } })
            }
            if (ch.sort == VideoSort.NEWEST) return matching.sortedByDescending { it.publishedAt }
            val popular = matching.sortedByDescending { it.views }
            // One very large channel would fill the whole list: show its top few, and the rest after everyone else's.
            if (ch.creator != null || words.isNotEmpty()) return popular
            val seen = HashMap<String, Int>()
            val (first, rest) = popular.partition { v -> (seen.merge(v.creator, 1, Int::plus) ?: 1) <= PER_CREATOR }
            return first + rest
        }

        fun views(n: Long): String? = when {
            n <= 0 -> null
            n >= 1_000_000 -> String.format(Locale.US, "%.1fM views", n / 1_000_000.0).replace(".0M", "M")
            n >= 1_000 -> "${n / 1_000}K views"
            else -> "$n views"
        }
    }
}

internal fun LazyGridScope.videosSection(
    state: VideosUiState,
    query: String,
    onQuery: (String) -> Unit,
    vm: VideosViewModel,
    onOpen: (String) -> Unit,
    onShare: (CreatorVideo) -> Unit,
    onOpenSettings: () -> Unit,
) {
    val ch = state.choices
    item(span = { GridItemSpan(maxLineSpan) }, key = "video-search") {
        SearchField(query, onQuery, "Search videos: a brand, model or creator")
    }
    item(span = { GridItemSpan(maxLineSpan) }, key = "video-filters") {
        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(VideoSort.entries) { s -> FilterChip(ch.sort == s, { vm.setSort(s) }, { Text(s.label) }) }
                items(VideoTopic.entries) { t -> FilterChip(ch.topic == t, { vm.setTopic(if (ch.topic == t) null else t) }, { Text(t.label) }) }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { FilterChip(ch.creator == null, { vm.setCreator(null) }, { Text("All creators") }) }
                items(Creators.ALL, key = { it.channelId }) { c ->
                    FilterChip(ch.creator == c.name, { vm.setCreator(if (ch.creator == c.name) null else c.name) }, { Text(c.name) })
                }
            }
        }
    }
    val needsKey = ch.sort == VideoSort.ALL_TIME && !state.hasKey
    if (needsKey) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "video-key") {
            MessageCard(
                "All-time hits need a free YouTube key, which you add in Settings. Popular now and Newest work without one.",
                icon = Icons.Outlined.SmartDisplay,
                actionLabel = "Settings",
                onAction = onOpenSettings,
            )
        }
        return
    }
    if (state.problem != null) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "video-problem") {
            MessageCard(state.problem, actionLabel = "Retry", onAction = { vm.refresh() })
        }
    }
    if (state.videos.isEmpty() && state.problem == null) {
        item(span = { GridItemSpan(maxLineSpan) }, key = "video-empty") {
            if (state.loading) LoadingBlock(label = "Getting videos from ${state.creators} creators…")
            else EmptyState(Icons.Outlined.SmartDisplay, "No videos match", "Try another creator, topic or search.")
        }
    }
    items(state.videos, key = { "video:" + it.id }) { v ->
        VideoCard(
            v,
            onOpen = { onOpen(v.watchUrl) },
            actions = listOf(
                MenuAction("Watch on YouTube", Icons.Outlined.PlayCircle) { onOpen(v.watchUrl) },
                MenuAction("Share this video", Icons.Outlined.Share) { onShare(v) },
                MenuAction("More from ${v.creator}", Icons.Outlined.PersonSearch) { vm.setCreator(v.creator) },
                MenuAction("Open the channel", Icons.AutoMirrored.Outlined.OpenInNew) { Creators.ALL.firstOrNull { it.name == v.creator }?.let { onOpen(it.pageUrl) } },
            ),
        )
    }
}

@Composable
private fun VideoCard(v: CreatorVideo, onOpen: () -> Unit, actions: List<MenuAction>) {
    LongPressMenuBox(title = v.title, actions = actions, onClick = onOpen, shape = MaterialTheme.shapes.large) {
        Surface(color = MaterialTheme.colorScheme.surfaceContainerLow, shape = MaterialTheme.shapes.large, modifier = Modifier.fillMaxWidth()) {
            Column {
                Box(Modifier.fillMaxWidth().aspectRatio(16f / 9f), contentAlignment = Alignment.Center) {
                    AsyncImage(v.thumbnailUrl, null, Modifier.fillMaxSize().clip(MaterialTheme.shapes.large), contentScale = ContentScale.Crop)
                    Surface(shape = MaterialTheme.shapes.extraLarge, color = Color.Black.copy(alpha = 0.45f)) {
                        Icon(Icons.Outlined.PlayCircle, null, Modifier.size(48.dp), tint = Color.White)
                    }
                }
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(v.title, style = MaterialTheme.typography.titleSmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(
                        listOfNotNull(v.creator, VideosViewModel.views(v.views), v.publishedAt.takeIf { it > 0 }?.let { Fmt.relative(it) }).joinToString(" · "),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
