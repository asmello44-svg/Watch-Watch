package com.watchwatcher.app.ui.news

import com.watchwatcher.app.ui.common.SearchField
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridScope
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.watchwatcher.app.data.guides.Guide
import com.watchwatcher.app.data.guides.GuideKind
import com.watchwatcher.app.data.guides.GuideMatcher
import com.watchwatcher.app.di.AppContainer
import com.watchwatcher.app.ui.common.GuideCard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class GuidesUiState(
    val loading: Boolean = true,
    val kind: GuideKind? = null,
    val guides: List<Guide> = emptyList(),
)

/** Evergreen articles whose links come with the app, unlike the news feeds. */
class GuidesViewModel(private val c: AppContainer) : ViewModel() {
    private val kind = MutableStateFlow<GuideKind?>(null)
    private val query = MutableStateFlow("")

    val state: StateFlow<GuidesUiState> = combine(kind, query) { k, q ->
        val all = runCatching { c.guides.file().guides }.getOrDefault(emptyList())
        GuidesUiState(loading = false, kind = k, guides = GuideMatcher.search(all.filter { k == null || it.kind == k }, q))
    }.flowOn(Dispatchers.Default).stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), GuidesUiState())

    fun setKind(k: GuideKind?) { kind.value = k }
    fun setQuery(q: String) { query.value = q }
}

internal fun LazyGridScope.guidesSection(
    state: GuidesUiState,
    query: String,
    onQuery: (String) -> Unit,
    onKind: (GuideKind?) -> Unit,
    onOpen: (String) -> Unit,
) {
    item(span = { GridItemSpan(maxLineSpan) }, key = "guide-search") {
        SearchField(query, onQuery, "Search guides: a brand, model or topic")
    }
    item(span = { GridItemSpan(maxLineSpan) }, key = "guide-kinds") {
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            item { FilterChip(selected = state.kind == null, onClick = { onKind(null) }, label = { Text("All guides") }) }
            items(GuideKind.entries) { k -> FilterChip(selected = state.kind == k, onClick = { onKind(k) }, label = { Text(k.label) }) }
        }
    }
    item(span = { GridItemSpan(maxLineSpan) }, key = "guide-source") {
        Text(
            if (state.loading) "Loading guides…" else "${state.guides.size} from Teddy Baldassarre. They open on teddybaldassarre.com.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
    items(state.guides, key = { "guide:" + it.url }) { g -> GuideCard(g) { onOpen(g.url) } }
}

