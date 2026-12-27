package com.watchwatcher.app.data.share

import com.watchwatcher.app.data.db.CatalogDao
import com.watchwatcher.app.data.db.CollectionDao
import com.watchwatcher.app.data.db.FriendDao
import com.watchwatcher.app.data.db.FriendEntity
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.settings.SettingsRepository
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json

data class Friend(val id: Long, val list: FriendList)

/** What a scanned code or a message shared to the app turned out to be. */
sealed interface SharedThing {
    data class Watch(val catalogId: String) : SharedThing
    /** A friend's list, now waiting in [FriendRepository.offered] for the user's yes. */
    data object List : SharedThing
    /** A web page about a watch, to read its details from. */
    data class Page(val url: String) : SharedThing
    /** A page with nothing to import, such as a web search. */
    data class Web(val url: String) : SharedThing
    data object Unknown : SharedThing
}

/** Friends' lists. They live on this phone only: each arrives as a code the friend sent. */
class FriendRepository(
    private val dao: FriendDao,
    private val collection: CollectionDao,
    private val catalog: CatalogDao,
    private val settings: SettingsRepository,
) {
    val friends: Flow<List<Friend>> = dao.observeAll().map { all -> all.mapNotNull(::read) }

    fun observe(id: Long): Flow<Friend?> = dao.observe(id).map { it?.let(::read) }

    private val _offered = MutableStateFlow<FriendList?>(null)
    /** A list that was just received; the user decides whether to add it. */
    val offered: StateFlow<FriendList?> = _offered

    fun dismissOffer() { _offered.value = null }

    suspend fun myList(owned: Boolean = true, wanted: Boolean = true, now: Long = System.currentTimeMillis()): FriendList =
        FriendList.of(collection.getAll(), settings.shareId(), settings.current().shareName, owned, wanted, now)

    /** Reads a friend's code or a watch's QR code. [url] finds the first link in a message. */
    suspend fun recognize(text: String, url: (String) -> String?): SharedThing {
        FriendCode.decode(text)?.let { list ->
            _offered.value = list
            return SharedThing.List
        }
        if (FriendCode.isIn(text)) return SharedThing.Unknown
        WatchLinks.catalogIdIn(text)?.let { id -> if (catalog.get(id) != null) return SharedThing.Watch(id) }
        val link = (url(text) ?: return SharedThing.Unknown).let { if (WatchLinks.catalogIdIn(it) != null) it.substringBefore('#') else it }
        for (page in listOf(link.substringBefore('#'), link.substringBefore('#').substringBefore('?')).distinct()) {
            catalog.byManufacturerUrl(page).singleOrNull()?.let { return SharedThing.Watch(it.id) }
        }
        return if (Urls.isOnSite(Urls.host(link).orEmpty(), "google.com")) SharedThing.Web(link) else SharedThing.Page(link)
    }

    /** Adds the friend, or replaces their older list. Returns their id here, or null for the user's own list. */
    suspend fun add(list: FriendList): Long? {
        if (list.shareId == settings.shareId()) return null
        val old = dao.byShareId(list.shareId)
        val text = json.encodeToString(FriendList.serializer(), list)
        return if (old == null) {
            dao.insert(FriendEntity(shareId = list.shareId, name = list.name, watches = text, sharedAt = list.sharedAt))
        } else {
            dao.update(old.copy(name = list.name, watches = text, sharedAt = list.sharedAt))
            old.id
        }
    }

    suspend fun remove(id: Long) = dao.delete(id)

    private fun read(e: FriendEntity): Friend? =
        runCatching { Friend(e.id, json.decodeFromString(FriendList.serializer(), e.watches)) }.getOrNull()

    private companion object {
        val json = Json { ignoreUnknownKeys = true }
    }
}
