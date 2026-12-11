package com.watchwatcher.app.data.catalog

/** Collector nicknames, so a search for "Pepsi" or "BB58" finds the exact references. */
object WatchNicknames {
    /** Nickname → (brand, compact reference numbers). */
    private val map: Map<String, Pair<String, List<String>>> = mapOf(
        "pepsi" to ("Rolex" to listOf("126710BLRO")),
        "batman" to ("Rolex" to listOf("126710BLNR")),
        "batgirl" to ("Rolex" to listOf("126710BLNR")),
        "sprite" to ("Rolex" to listOf("126720VTNR")),
        "starbucks" to ("Rolex" to listOf("126610LV")),
        "kermit" to ("Rolex" to listOf("126610LV")),
        "bluesy" to ("Rolex" to listOf("126613LB")),
        "polar" to ("Rolex" to listOf("226570")),
        "moonwatch" to ("Omega" to listOf("310.30.42.50.01.001", "310.30.42.50.01.002")),
        "speedy" to ("Omega" to listOf("310.30.42.50.01.001", "310.30.42.50.01.002")),
        "moonswatch" to ("Swatch" to listOf("SO33M100")),
        "snowflake" to ("Grand Seiko" to listOf("SBGA211")),
        "white birch" to ("Grand Seiko" to listOf("SLGH005")),
        "bb58" to ("Tudor" to listOf("M79030N-0001", "M79030B-0001", "M7939G1A0NRU-0001", "M79010SG-0001")),
        "bb54" to ("Tudor" to listOf("M79000N-0001")),
        "fxd" to ("Tudor" to listOf("M25707B-0001")),
        "jumbo" to ("Audemars Piguet" to listOf("16202ST.OO.1240ST.01")),
        "casioak" to ("Casio" to listOf("GA-2100-1A1")),
        "glassbox" to ("TAG Heuer" to listOf("CBS2210.FC6534")),
        "steve mcqueen" to ("TAG Heuer" to listOf("CBL2111.FC6453")),
        "skx" to ("Seiko" to listOf("SKX007")),
    ).mapValues { (_, v) -> v.first to v.second.map(SearchNormalizer::compact) }

    val all: Set<String> get() = map.keys

    fun referencesFor(nickname: String): Set<String> = map[nickname]?.second?.toSet().orEmpty()

    data class Match(val nickname: String, val brand: String, val references: Set<String>, val rest: String)

    /** Finds a nickname in the query; [Match.rest] is the query without it. */
    fun find(query: String): Match? {
        val q = SearchNormalizer.normalize(query)
        val hit = map.keys.sortedByDescending { it.length }.firstOrNull { nick ->
            Regex("(^|\\s)${Regex.escape(nick)}(\\s|$)").containsMatchIn(q)
        } ?: return null
        val (brand, refs) = map.getValue(hit)
        return Match(hit, brand, refs.toSet(), q.replace(hit, " ").trim())
    }

    /** Nicknames starting with the typed text, for suggestions. */
    fun startingWith(prefix: String): List<Pair<String, String>> {
        val p = SearchNormalizer.normalize(prefix)
        if (p.length < 2) return emptyList()
        return map.filterKeys { it.startsWith(p) }.map { (nick, v) -> nick to v.first }
    }

    fun forReference(reference: String): List<String> {
        val r = SearchNormalizer.compact(reference)
        return map.filterValues { r in it.second }.keys.toList()
    }
}

enum class SuggestionKind { BRAND, COLLECTION, NICKNAME }

/** A search suggestion shown while typing. */
data class SearchSuggestion(val kind: SuggestionKind, val label: String, val brand: String?, val query: String)

/** Case-size buckets for the size filter. */
enum class SizeRange(val label: String, val min: Double?, val max: Double?) {
    SMALL("Up to 36 mm", null, 36.9),
    MEDIUM("37–40 mm", 37.0, 40.9),
    LARGE("41–43 mm", 41.0, 43.9),
    XL("44 mm +", 44.0, null),
}

object SearchOptions {
    val MOVEMENTS = listOf("Automatic", "Manual", "Quartz", "Spring Drive", "Solar quartz")
    val MATERIALS = listOf("Steel", "Gold", "Titanium", "Ceramic", "Platinum", "Silver", "Resin")
    /** "Diver" means at least 200 m of water resistance. */
    val FEATURES = listOf("Chronograph", "GMT", "Date", "Diver")
}
