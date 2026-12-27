package com.watchwatcher.app.data.guides

import android.content.Context
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.net.Http
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
enum class GuideKind(val label: String) {
    @SerialName("brand") BRAND("Brand guides"),
    @SerialName("buying") BUYING("Buying guides"),
    @SerialName("review") REVIEW("Reviews"),
    @SerialName("learn") LEARN("Learn"),
    @SerialName("story") STORY("Stories"),
}

/** A link to an article on the publisher's site. The app keeps the title and the link, never the text. */
@Serializable
data class Guide(
    val title: String,
    val url: String,
    val kind: GuideKind,
    val imageUrl: String? = null,
    val brands: List<String> = emptyList(),
    /** About the brand as a whole, so it belongs on every one of the brand's watches. */
    val general: Boolean = false,
)

@Serializable
data class GuideFile(val source: String, val guides: List<Guide>)

/** Watch guides, reviews and explainers from Teddy Baldassarre, bundled with the app as links. */
class GuideRepository(private val context: Context) {
    private val lock = Mutex()
    @Volatile private var cached: GuideFile? = null

    suspend fun file(): GuideFile = cached ?: lock.withLock {
        cached ?: withContext(Dispatchers.IO) {
            val text = context.assets.open(ASSET).bufferedReader().use { it.readText() }
            Http.json.decodeFromString(GuideFile.serializer(), text)
        }.also { cached = it }
    }

    /** The guides that help with this watch: ones about its model first, then ones about its brand. */
    suspend fun forWatch(brand: String, model: String, limit: Int = 5): List<Guide> =
        withContext(Dispatchers.Default) { GuideMatcher.forWatch(file().guides, brand, model, limit) }

    companion object {
        const val ASSET = "guides/guides.json"
    }
}

object GuideMatcher {
    /** Words that say how a watch looks or is built, not which model it is. */
    private val COMMON = setOf(
        "watch", "watches", "dial", "steel", "stainless", "bracelet", "strap", "leather", "rubber", "fabric", "textile", "nylon", "milanese",
        "blue", "black", "green", "white", "silver", "grey", "gray", "brown", "red", "orange", "yellow", "pink", "purple", "ivory", "beige", "gold", "rose",
        "automatic", "quartz", "mechanical", "limited", "edition", "special", "titanium", "ceramic", "bronze", "platinum", "date", "chronograph", "gmt",
        "mm", "the", "and", "with", "for", "on", "in", "of", "a", "new", "collection", "guide", "review", "small", "medium", "large", "classic",
        "calendar", "perpetual", "annual", "moon", "phase", "moonphase", "diver", "dive", "professional", "limited", "anniversary", "set", "diamonds", "diamond",
    )
    private val WORD_NUMBERS = mapOf("fifty-eight" to "58", "fifty-four" to "54", "sixty-eight" to "68")

    fun forWatch(guides: List<Guide>, brand: String, model: String, limit: Int): List<Guide> {
        val brandWords = words(brand)
        val modelWords = words(model) - brandWords
        val names = modelWords.filterTo(HashSet()) { it.length >= 3 && it !in COMMON && it.any(Char::isLetter) }
        val scored = guides.mapNotNull { g ->
            if (g.brands.none { it.equals(brand, ignoreCase = true) }) return@mapNotNull null
            val title = words(g.title)
            val hits = names.count { it in title }
            when {
                // Shared words such as "chronograph" or "58" only break ties between guides about this model.
                hits > 0 -> g to hits * 10 + modelWords.count { it in title && it !in names } + if (g.kind == GuideKind.BUYING) 0 else 2
                g.general -> g to 1
                else -> null
            }
        }
        return scored.sortedByDescending { it.second }.map { it.first }.distinctBy { it.url }.take(limit)
    }

    fun search(guides: List<Guide>, query: String): List<Guide> {
        val q = SearchNormalizer.normalize(query).split(' ').filter { it.isNotEmpty() }
        if (q.isEmpty()) return guides
        return guides.filter { g ->
            val text = SearchNormalizer.normalize(g.title + " " + g.brands.joinToString(" "))
            q.all { it in text }
        }
    }

    private fun words(text: String): Set<String> {
        var t = SearchNormalizer.normalize(text)
        WORD_NUMBERS.forEach { (word, number) -> t = t.replace(word, number).replace(word.replace('-', ' '), number) }
        return t.split(' ', '-', '/').map { it.trim('.') }.filterTo(HashSet()) { it.isNotEmpty() }
    }
}
