package com.watchwatcher.app.data.catalog

import com.watchwatcher.app.data.db.CatalogWatchEntity
import com.watchwatcher.app.data.net.Urls
import com.watchwatcher.app.data.price.Money

data class DatabaseLink(val name: String, val description: String, val url: String)

/** A readable summary of a watch, written from its record in the watch database, and links to other databases. */
object WatchSummary {

    /** "At a glance" paragraph, or null when the record has too little to say. */
    fun atAGlance(w: CatalogWatchEntity): String? {
        val sentences = buildList {
            val size = w.caseDiameterMm?.let { "${trim(it)} mm" }
            val material = w.caseMaterial?.let(::lowerFirst)
            val what = listOfNotNull(size, material).joinToString(" ")
            val year = w.year?.let { " from $it" }.orEmpty()
            // Some models already carry the brand ("Seiko 5 Sports") or are named by their reference ("SKX007").
            val base = if (Regex("\\b${Regex.escape(w.brand)}\\b", RegexOption.IGNORE_CASE).containsMatchIn(w.model)) w.model else w.displayName
            val ref = SearchNormalizer.compact(w.reference)
            val name = if (ref.isEmpty() || SearchNormalizer.compact(w.model).contains(ref)) base else "$base (${w.reference})"
            if (what.isNotEmpty() || year.isNotEmpty()) {
                add(if (what.isEmpty()) "The $name is a wristwatch$year." else "The $name is ${article(what)} $what watch$year.")
            }

            val movement = movementPhrase(w)
            val power = w.powerReserveHours?.let { "${article(it.toString())} $it-hour power reserve" }
            val beat = w.frequencyVph?.let { "beats at ${"%,d".format(it)} vibrations per hour" }
            if (movement != null) {
                add(
                    buildString {
                        append("It runs on $movement")
                        if (power != null) append(" with $power")
                        if (beat != null) append(" and $beat")
                        append('.')
                    },
                )
            }

            if (w.complications.isNotEmpty()) add("Functions: ${joinAnd(w.complications.map(::lowerFirst))}.")

            val withs = listOfNotNull(
                w.crystal?.let { lowerFirst(it) }?.let { "${article(it)} $it crystal" },
                w.dialColor?.takeUnless { it.equals("Digital", true) }?.let { lowerFirst(it) }?.let { "${article(it)} $it dial" },
            )
            val strap = w.bracelet?.let { b ->
                val name = lowerFirst(b)
                val noun = if (b.contains("bracelet", true) || b.contains("strap", true)) "" else " bracelet"
                "${article(name)} $name$noun"
            }
            val withPart = if (withs.isEmpty()) "" else joinAnd(withs)
            val build = when {
                w.waterResistanceM != null -> "Water resistant to ${"%,d".format(w.waterResistanceM)} m" +
                    (if (withPart.isEmpty()) "" else ", with $withPart") + (strap?.let { ", on $it" } ?: "") + "."
                withPart.isNotEmpty() -> "It has $withPart" + (strap?.let { ", on $it" } ?: "") + "."
                strap != null -> "It comes on $strap."
                else -> null
            }
            if (build != null) add(build)

            w.msrp?.let { add("Retail price: ${Money.format(it, w.msrpCurrency ?: "USD")}.") }
        }
        return if (sentences.size < 2) null else sentences.joinToString(" ")
    }

    /** Where to read more about the watch. Marketplaces are left out, like everywhere else in the app. */
    fun databaseLinks(brand: String, model: String, reference: String): List<DatabaseLink> {
        val ref = reference.ifBlank { model }
        fun google(site: String) = "https://www.google.com/search?q=" + Urls.encode("site:$site $brand $ref")
        return listOf(
            DatabaseLink("WatchBase", "Reference database: calibres, dimensions, variants", google("watchbase.com")),
            DatabaseLink("WatchCharts", "Market price history and index data", google("watchcharts.com")),
        )
    }

    private fun movementPhrase(w: CatalogWatchEntity): String? {
        val raw = w.movementType?.takeIf { it.isNotBlank() }
        val type = when {
            raw == null -> null
            raw.equals("Manual", true) -> "hand-wound"
            raw.equals("Spring Drive", true) -> "Spring Drive"
            else -> raw.lowercase()
        }
        val movement = w.movement?.trim()?.takeIf { it.isNotBlank() && !it.equals(raw, ignoreCase = true) }
            ?: return type?.let { "${article(it)} $it movement" }
        // The database writes movements several ways: "Calibre 3285", "MT5450-U", "El Primero 3600".
        val named = when {
            CALIBRE_PREFIX.containsMatchIn(movement) -> "calibre " + movement.replace(CALIBRE_PREFIX, "")
            movement.contains("calib", ignoreCase = true) -> movement
            movement.startsWith("Module ", ignoreCase = true) -> "module " + movement.substring(7)
            movement.substringBefore(' ').any { it.isDigit() } -> "calibre $movement"
            else -> "$movement movement"
        }
        val shownType = type?.takeUnless { movement.contains(it, ignoreCase = true) }
        return listOfNotNull("the", shownType, named).joinToString(" ")
    }

    private fun trim(d: Double) = if (d % 1.0 == 0.0) d.toInt().toString() else d.toString()

    private fun joinAnd(items: List<String>) = when (items.size) {
        0 -> ""
        1 -> items[0]
        else -> items.dropLast(1).joinToString(", ") + " and " + items.last()
    }

    /** Lower-cases the first letter of ordinary words, but keeps names and acronyms ("GMT", "Oystersteel" stays as written after the first word). */
    private fun lowerFirst(s: String): String {
        val first = s.substringBefore(' ')
        val keep = first.length > 1 && first.drop(1).any { it.isUpperCase() } || first in NAMES
        return if (keep) s else s.replaceFirstChar { it.lowercase() }
    }

    /** "a" or "an" as it is spoken: "an Oyster", "an 18 ct", "a 39 mm". */
    private fun article(word: String): String {
        val number = word.takeWhile { it.isDigit() }
        val an = if (number.isNotEmpty()) {
            number.startsWith("8") || (number.length == 2 || number.length == 5) && (number.startsWith("11") || number.startsWith("18"))
        } else {
            word.firstOrNull()?.lowercaseChar() in setOf('a', 'e', 'i', 'o', 'u')
        }
        return if (an) "an" else "a"
    }

    private val CALIBRE_PREFIX = Regex("^(calibre|caliber|cal\\.)\\s+", RegexOption.IGNORE_CASE)

    /** Material, bracelet and movement names that are proper nouns. */
    private val NAMES = setOf("Oystersteel", "Oyster", "Jubilee", "President", "Oysterflex", "Rolesium", "Hesalite", "Hardlex", "Bioceramic", "Spring", "Moonshine", "Sedna", "Everose")
}
