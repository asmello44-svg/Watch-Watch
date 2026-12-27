package com.watchwatcher.app.data.share

import com.watchwatcher.app.data.catalog.CatalogIds
import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.db.CollectionItemEntity
import com.watchwatcher.app.data.db.OwnershipStatus
import java.io.ByteArrayOutputStream
import java.util.Base64
import java.util.zip.Deflater
import java.util.zip.Inflater
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** One watch on a shared list: only its name. */
@Serializable
data class ListedWatch(
    @SerialName("b") val brand: String,
    @SerialName("m") val model: String,
    @SerialName("r") val reference: String = "",
    /** Its id in the watch database, when that isn't simply made from the name. */
    @SerialName("i") val id: String? = null,
) {
    val name: String get() = "$brand $model".trim()
    val catalogId: String get() = id ?: CatalogIds.idFor(brand, model, reference)

    /** The same watch on two lists: the same reference of a brand, or the same name when there's none. */
    val matchKey: String
        get() = SearchNormalizer.compact(brand) + "|" + SearchNormalizer.compact(reference).ifEmpty { SearchNormalizer.compact(model) }
}

/** The watches someone chose to share. */
@Serializable
data class FriendList(
    @SerialName("i") val shareId: String,
    @SerialName("n") val name: String,
    @SerialName("t") val sharedAt: Long,
    @SerialName("o") val owned: List<ListedWatch> = emptyList(),
    @SerialName("w") val wanted: List<ListedWatch> = emptyList(),
) {
    val isEmpty: Boolean get() = owned.isEmpty() && wanted.isEmpty()

    fun describe(): String = listOfNotNull(
        owned.size.takeIf { it > 0 }?.let { "$it owned" },
        wanted.size.takeIf { it > 0 }?.let { "$it wanted" },
    ).joinToString(" · ").ifEmpty { "No watches" }

    companion object {
        fun of(items: List<CollectionItemEntity>, shareId: String, name: String, owned: Boolean, wanted: Boolean, now: Long): FriendList {
            fun list(status: OwnershipStatus) = items.filter { it.status == status }.map { i ->
                val made = CatalogIds.idFor(i.brand, i.model, i.reference)
                ListedWatch(i.brand, i.model, i.reference, i.catalogId?.takeIf { it != made })
            }.distinctBy { it.matchKey }
            return FriendList(
                shareId, name, now,
                if (owned) list(OwnershipStatus.OWNED) else emptyList(),
                if (wanted) list(OwnershipStatus.WISHLIST) else emptyList(),
            )
        }
    }
}

/**
 * Packs a [FriendList] into a short code that travels in any message or QR code ("WW1:…"), so sharing
 * needs no account and no server. A code comes from someone else's phone, so reading one checks everything.
 */
object FriendCode {
    private const val PREFIX = "WW1:"
    private const val MAX_CODE = 60_000
    private const val MAX_JSON = 400_000
    private const val MAX_WATCHES = 400
    private const val MAX_TEXT = 160
    private val pattern = Regex("WW1:([A-Za-z0-9_-]{8,})")
    private val json = Json { ignoreUnknownKeys = true }

    fun encode(list: FriendList): String {
        val bytes = json.encodeToString(FriendList.serializer(), list).toByteArray()
        val deflater = Deflater(Deflater.BEST_COMPRESSION, true)
        val out = ByteArrayOutputStream()
        try {
            deflater.setInput(bytes)
            deflater.finish()
            val buffer = ByteArray(4096)
            while (!deflater.finished()) out.write(buffer, 0, deflater.deflate(buffer))
        } finally {
            deflater.end()
        }
        return PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(out.toByteArray())
    }

    fun isIn(text: String): Boolean = pattern.containsMatchIn(text)

    /** The list in a message containing a code, or null when there's none or it can't be read. */
    fun decode(text: String, now: Long = System.currentTimeMillis()): FriendList? {
        val code = pattern.find(text)?.groupValues?.get(1)?.takeIf { it.length <= MAX_CODE } ?: return null
        return runCatching {
            val list = json.decodeFromString(FriendList.serializer(), inflate(Base64.getUrlDecoder().decode(code)))
            val clean = list.copy(
                shareId = list.shareId.filter(Char::isLetterOrDigit).take(40),
                name = tidy(list.name).take(40).ifBlank { "A friend" },
                // A phone set to the wrong date would otherwise have shared its list "in 3 years".
                sharedAt = list.sharedAt.coerceIn(0, now),
                owned = list.owned.take(MAX_WATCHES).mapNotNull(::tidy),
                wanted = list.wanted.take(MAX_WATCHES).mapNotNull(::tidy),
            )
            clean.takeIf { it.shareId.isNotEmpty() && !it.isEmpty }
        }.getOrNull()
    }

    private fun tidy(w: ListedWatch): ListedWatch? = ListedWatch(
        tidy(w.brand).take(MAX_TEXT), tidy(w.model).take(MAX_TEXT), tidy(w.reference).take(MAX_TEXT),
        w.id?.take(MAX_TEXT)?.takeIf { id -> id.all { it in 'a'..'z' || it in '0'..'9' || it == '-' } },
    ).takeIf { it.brand.isNotBlank() && it.model.isNotBlank() }

    private fun tidy(text: String): String = text.filterNot { it.isISOControl() || it.category == CharCategory.FORMAT }.trim()

    private fun inflate(bytes: ByteArray): String {
        val inflater = Inflater(true)
        try {
            inflater.setInput(bytes)
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(4096)
            while (!inflater.finished()) {
                val n = inflater.inflate(buffer)
                require(n > 0) { "The code is cut off" }
                out.write(buffer, 0, n)
                require(out.size() <= MAX_JSON) { "The code is too long" }
            }
            return out.toByteArray().decodeToString()
        } finally {
            inflater.end()
        }
    }
}

/** The words that go with a shared list, readable without the app too. */
object ShareText {
    private const val NAMED = 12

    fun list(list: FriendList): String = buildString {
        append(if (list.name.isBlank()) "My watches" else "${list.name}’s watches").append(" (").append(list.describe()).append(")\n")
        section("Owned", list.owned)
        section("Wanted", list.wanted)
        append("\nHave Watch-Watcher? Copy this whole message, then open Profile › Friends › Paste a list.\n")
        append(FriendCode.encode(list))
    }

    private fun StringBuilder.section(title: String, watches: List<ListedWatch>) {
        if (watches.isEmpty()) return
        append("\n$title\n")
        watches.take(NAMED).forEach { append("• ").append(it.name).append('\n') }
        if (watches.size > NAMED) append("• and ${watches.size - NAMED} more\n")
    }
}

/** How a friend's watches and yours meet. */
data class InCommon(val bothOwn: Set<String>, val bothWant: Set<String>, val theyWantYouOwn: Set<String>, val youWantTheyOwn: Set<String>) {
    val total: Int get() = bothOwn.size + bothWant.size + theyWantYouOwn.size + youWantTheyOwn.size

    companion object {
        fun of(mine: FriendList, theirs: FriendList): InCommon {
            fun keys(l: List<ListedWatch>) = l.mapTo(LinkedHashSet()) { it.matchKey }
            val (myOwn, myWant) = keys(mine.owned) to keys(mine.wanted)
            val (own, want) = keys(theirs.owned) to keys(theirs.wanted)
            return InCommon(own intersect myOwn, want intersect myWant, want intersect myOwn, own intersect myWant)
        }
    }
}
