package com.watchwatcher.app.data.snap

import com.watchwatcher.app.data.catalog.SearchNormalizer
import com.watchwatcher.app.data.price.ShopType
import com.watchwatcher.app.data.price.Shops
import com.watchwatcher.app.data.specs.Manufacturers
import java.time.DateTimeException
import java.time.LocalDate

/** A watch in the database, with just enough to recognise it on a card. */
data class KnownReference(val id: String, val brand: String, val model: String, val reference: String)

/** What a photo of a warranty card, receipt, tag or caseback says about a watch. */
data class CardDetails(
    val brand: String = "",
    val reference: String = "",
    val serial: String = "",
    val date: LocalDate? = null,
    val dealer: String = "",
    /** The watches in the database with that reference; several when the card leaves out the dial, for example. */
    val matches: List<KnownReference> = emptyList(),
    /** It's the watch's papers rather than a receipt or the watch itself. */
    val isPapers: Boolean = false,
    val isReceipt: Boolean = false,
) {
    val isEmpty: Boolean get() = brand.isEmpty() && reference.isEmpty() && serial.isEmpty() && date == null && dealer.isEmpty()
}

/**
 * Finds a watch's details in the text of a photo. The text is only ever compared and copied into a form the
 * user checks before saving. Anything unclear is left out: an empty field is easier to notice than a wrong one.
 */
class WatchCardReader(known: List<KnownReference>, private val monthFirst: Boolean, private val today: () -> LocalDate = LocalDate::now) {
    private val byReference = HashMap<String, MutableList<KnownReference>>()
    /** The same, with letters and digits a camera mixes up made equal. */
    private val byLookalike = HashMap<String, MutableList<KnownReference>>()

    init {
        for (k in known) for (key in keys(k.reference)) {
            byReference.getOrPut(key) { mutableListOf() } += k
            if (key.length >= LOOKALIKE_MIN) byLookalike.getOrPut(lookalike(key)) { mutableListOf() } += k
        }
    }

    fun read(rows: List<String>): CardDetails {
        val text = rows.map { it.replace('\u00a0', ' ').trim() }.filter { it.isNotEmpty() }
        if (text.isEmpty()) return CardDetails()
        val named = text.firstNotNullOfOrNull(::brandIn)
        val hit = find(text, named, byReference) { it } ?: find(text, named, byLookalike, ::lookalike)
        val brand = hit?.watches?.first()?.brand ?: named.orEmpty()
        val exact = hit?.watches?.filter { it.reference.key() == hit.printed.key() }.orEmpty()
        val matches = exact.ifEmpty { hit?.watches.orEmpty() }.distinctBy { it.id }
        val reference = when {
            hit == null -> labelled(text, REFERENCE_LABEL, null)?.takeIf { it.key().length in 3..24 }.orEmpty()
            // The database's spelling, unless the card names a family of watches.
            matches.size == 1 -> matches.single().reference
            else -> hit.printed
        }
        val all = text.joinToString("\n")
        return CardDetails(
            brand = brand,
            reference = reference,
            serial = serial(text, brand, setOfNotNull(reference.key(), hit?.printed?.key())),
            date = date(text),
            dealer = dealer(text),
            matches = matches,
            isPapers = PAPERS.containsMatchIn(all),
            isReceipt = !PAPERS.containsMatchIn(all) && RECEIPT.containsMatchIn(all),
        )
    }

    private class Hit(val watches: List<KnownReference>, val printed: String, val score: Int)

    private fun find(rows: List<String>, brand: String?, index: Map<String, List<KnownReference>>, change: (String) -> String): Hit? {
        var best: Hit? = null
        for ((r, row) in rows.withIndex()) {
            val words = row.split(BETWEEN_WORDS).map { it.trim('.', '-', '/', '*', '"', '\'') }.filter { it.isNotEmpty() }
            val named = REFERENCE_LABEL.containsMatchIn(row) || (r > 0 && REFERENCE_LABEL.containsMatchIn(rows[r - 1]))
            for (from in words.indices) {
                // A reference can come apart: "310.30. 42.50.01.001".
                for (to in from until minOf(from + MAX_PIECES, words.size)) {
                    val printed = words.subList(from, to + 1).joinToString("")
                    val key = printed.key()
                    if (key.length !in 4..MAX_LENGTH || key.none(Char::isDigit)) continue
                    // Rolex and Tudor cards print "M126610LN-0001" for a 126610LN.
                    val found = index[change(key)] ?: ON_CARDS.matchEntire(printed)?.let { index[change(it.groupValues[1].key())] } ?: continue
                    val sameBrand = brand?.let { b -> found.filter { it.brand == b } }.orEmpty()
                    val distinctive = key.length >= 9 || (key.length >= 6 && key.any(Char::isLetter))
                    // A bare "5035" is as likely a street number: it needs the brand's name on the card too.
                    if (sameBrand.isEmpty() && !(distinctive && brand == null) && !(distinctive && named)) continue
                    val score = key.length + (if (sameBrand.isNotEmpty()) 20 else 0) + (if (named) 10 else 0)
                    if (score > (best?.score ?: 0)) best = Hit(sameBrand.ifEmpty { found }, if (to == from) words[from] else words.subList(from, to + 1).joinToString(""), score)
                }
            }
        }
        return best
    }

    private fun brandIn(row: String): String? {
        val found = Manufacturers.detect(row)?.brand ?: return null
        // "Vero", "Ball" and "Orion" are also words and names: as a brand they stand alone or in capitals.
        val alone = SearchNormalizer.compact(row) == SearchNormalizer.compact(found)
        return found.takeIf { alone || it.length > 5 || Regex("(?<![A-Za-z])" + Regex.escape(it.uppercase()) + "(?![A-Za-z])").containsMatchIn(row) }
    }

    /** The value after a label on its row, or under it. [not] are values that belong to something else. */
    private fun labelled(rows: List<String>, label: Regex, not: Set<String>?): String? {
        for ((i, row) in rows.withIndex()) {
            val at = label.find(row) ?: continue
            fun value(text: String) = text.split(SPACE).map { it.trim('.', ':', '#', ',', ';', '-') }
                .firstOrNull { v -> v.any(Char::isDigit) && v.key().length in 4..24 && !DATE_NUMBERS.matches(v) && (not == null || v.key() !in not) }
            value(row.substring(at.range.last + 1))?.let { return it }
            for (next in rows.drop(i + 1).take(2)) value(next)?.let { return it }
        }
        return null
    }

    private fun serial(rows: List<String>, brand: String, references: Set<String>): String {
        labelled(rows, SERIAL_LABEL, references)?.takeIf { v -> v.key().length in 4..14 && keys(v).none { it in references } }?.let { return it }
        // Rolex and Tudor cards print the number without saying what it is: eight (or seven) mixed characters.
        val length = when (brand) { "Rolex" -> 8; "Tudor" -> 7; else -> return "" }
        return rows.flatMap { it.split(BETWEEN_WORDS) }.firstOrNull { w ->
            w.length == length && w.all { it in 'A'..'Z' || it in '0'..'9' } && w.any(Char::isDigit) && w.any(Char::isLetter) && w.key() !in references && w.key() !in byReference
        }.orEmpty()
    }

    private fun date(rows: List<String>): LocalDate? {
        val dated = rows.mapIndexed { i, row -> (DATE_LABEL.containsMatchIn(row) || (i > 0 && DATE_LABEL.containsMatchIn(rows[i - 1]))) to datesIn(row) }
        return (dated.firstOrNull { it.first && it.second.isNotEmpty() } ?: dated.firstOrNull { it.second.isNotEmpty() })?.second?.first()
    }

    private fun datesIn(row: String): List<LocalDate> {
        fun day(y: Int, m: Int, d: Int): LocalDate? {
            val year = if (y < 100) 2000 + y else y
            return try { LocalDate.of(year, m, d) } catch (_: DateTimeException) { null }?.takeIf { it.year >= 1950 && !it.isAfter(today()) }
        }
        val found = mutableListOf<Pair<Int, LocalDate?>>()
        for (m in YEAR_FIRST.findAll(row)) found += m.range.first to day(m.groupValues[1].toInt(), m.groupValues[2].toInt(), m.groupValues[3].toInt())
        for (m in NUMBERS.findAll(row)) {
            val (a, separator, b, y) = m.destructured
            val (first, second) = a.toInt() to b.toInt()
            // 13.04.2024 can only be April. With dots the day always comes first; otherwise it's the country's habit.
            val monthLeads = if (first > 12) false else if (second > 12) true else separator != "." && monthFirst
            found += m.range.first to if (monthLeads) day(y.toInt(), first, second) else day(y.toInt(), second, first)
        }
        fun month(name: String) = MONTHS.indexOfFirst { name.lowercase().startsWith(it) } + 1
        for (m in DAY_MONTH.findAll(row)) found += m.range.first to month(m.groupValues[2]).takeIf { it > 0 }?.let { day(m.groupValues[3].toInt(), it, m.groupValues[1].toInt()) }
        for (m in MONTH_DAY.findAll(row)) found += m.range.first to month(m.groupValues[1]).takeIf { it > 0 }?.let { day(m.groupValues[3].toInt(), it, m.groupValues[2].toInt()) }
        return found.sortedBy { it.first }.mapNotNull { it.second }
    }

    private fun dealer(rows: List<String>): String {
        for (row in rows) for (part in listOf(row) + row.split(WIDE_GAP)) {
            val name = part.replace(DEALER_LABEL, "").trim(' ', ':', '.', '-')
            // "Rolex" on a Rolex card is the maker, not a shop.
            Shops.match(name, null)?.takeIf { it.type != ShopType.BOUTIQUE || "boutique" in name.lowercase() }?.let { return it.name }
        }
        for ((i, row) in rows.withIndex()) {
            val at = DEALER_LABEL.find(row) ?: continue
            val here = row.substring(at.range.last + 1)
            for (text in listOf(here) + rows.drop(i + 1).take(1)) {
                val name = text.split(WIDE_GAP).first().trim(' ', ':', '.', '-', ',')
                if (name.length in 4..60 && name.count(Char::isLetter) >= name.length / 2 && datesIn(name).isEmpty()) return name
            }
        }
        return ""
    }

    companion object {
        private const val MAX_PIECES = 8
        private const val MAX_LENGTH = 40
        private const val LOOKALIKE_MIN = 7

        private val ON_CARDS = Regex("[Mm]([0-9A-Za-z]{5,})-[0-9OoQ]{4}")
        private val BETWEEN_WORDS = Regex("[\\s:;,|()\\[\\]#]+")
        private val WIDE_GAP = Regex("\\s{3,}|\\t")
        private val SPACE = Regex("\\s+")
        private val I = RegexOption.IGNORE_CASE

        private val REFERENCE_LABEL = Regex("\\b(?:ref(?:erence|\\.)?|model|modell?e?|style|article|item)\\b\\s*(?:no\\b|number|nr\\b|code|#)?\\.?\\s*[:#]?", I)
        private val SERIAL_LABEL = Regex("(?:\\bserial(?:\\s*(?:no|number|nr))?\\b|\\bs/n\\b|\\bsn\\b(?=\\s*[:#.])|\\bcase\\s*(?:no|number|nr)\\b|\\bindividual\\s*(?:no|number)?\\b|\\bn[°º]\\s*(?:de\\s*)?s[ée]rie\\b)\\.?\\s*[:#]?", I)
        private val DATE_LABEL = Regex("\\bdate|purchase|\\bsold\\b|datum", I)
        private val DEALER_LABEL = Regex("(?:\\b(?:official|authori[sz]ed)\\s+)?\\b(?:dealer|retailer|jewell?er|sold by|purchased (?:at|from)|stockist|concessionnaire)\\b(?:'s)?\\s*(?:name|stamp)?\\s*:?", I)
        private val PAPERS = Regex("warranty|guarantee|garantie|garant[iy]|certificat", I)
        private val RECEIPT = Regex("receipt|invoice|subtotal|\\btotal\\b|sales tax|amount paid|\\bvat\\b", I)

        private val YEAR_FIRST = Regex("(?<![\\d.])((?:19|20)\\d\\d)[-/.](\\d{1,2})[-/.](\\d{1,2})(?![\\d])")
        private val NUMBERS = Regex("(?<![\\d./-])(\\d{1,2})([-/.])(\\d{1,2})\\2((?:19|20)?\\d\\d)(?![\\d./-])")
        private val DATE_NUMBERS = Regex("\\d{1,4}[-/.]\\d{1,2}[-/.]\\d{2,4}")
        private const val MONTH = "([A-Za-z]{3,9})\\.?"
        private val DAY_MONTH = Regex("(?<!\\d)(\\d{1,2})(?:st|nd|rd|th)?[\\s-]*$MONTH[\\s,-]*((?:19|20)\\d\\d|\\d\\d(?!\\d))", I)
        private val MONTH_DAY = Regex("\\b$MONTH\\s*(\\d{1,2})(?:st|nd|rd|th)?\\s*,?\\s*((?:19|20)\\d\\d)", I)
        private val MONTHS = listOf("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec")

        private fun String.key() = SearchNormalizer.compact(this)

        /** How a reference may be printed: "M126610LN-0001" is also "126610LN"; "5167A-001" is also "5167A". */
        private fun keys(reference: String): Set<String> {
            if (reference.isBlank()) return emptySet()
            val full = reference.key()
            val base = reference.substringBeforeLast('-').key()
            return listOf(full, base, full.removePrefix("m"), base.removePrefix("m")).filterTo(LinkedHashSet()) { it.length >= 4 && it.any(Char::isDigit) }
        }

        private fun lookalike(key: String): String = buildString(key.length) {
            for (c in key) append(when (c) { 'o', 'q', 'd' -> '0'; 'i', 'l' -> '1'; 'z' -> '2'; 's' -> '5'; 'b' -> '8'; 'g' -> '6'; else -> c })
        }
    }
}
