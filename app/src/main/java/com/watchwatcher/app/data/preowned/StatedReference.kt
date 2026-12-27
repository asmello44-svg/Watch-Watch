package com.watchwatcher.app.data.preowned

import com.watchwatcher.app.data.catalog.SearchNormalizer
import org.jsoup.Jsoup

/**
 * The reference a pre-owned dealer gives in a watch's description. Those descriptions tell the model's
 * history too ("released to pay tribute to the Reference CK2998"), so a reference only counts when the
 * text says it is this watch's own. When that isn't clear, there is no answer: a wrong one would put
 * another watch's price on the user's tracker.
 */
object StatedReference {
    private val mention = Regex(
        "\\b(?:reference|ref\\.?)\\s*(?:no\\.?|number|#)?[\\s:]*((?=[A-Z0-9./-]*\\d)[A-Z0-9]+(?:[./-][A-Z0-9]+)*)",
        RegexOption.IGNORE_CASE,
    )

    /** Where a description turns from the model's history to the watch for sale. */
    private val thisWatch = Regex("\\b(?:this|the|our)\\s+(?:particular|specific|present|example|handsome|very)\\b|\\bthis\\s+(?:one|example)\\b|\\b(?:here|example)\\s+(?:we|you)?\\s*(?:have|is)\\b", RegexOption.IGNORE_CASE)

    /** Words before a reference that make it another watch, or an earlier version of this one. */
    private val otherWatch = Regex(
        "tribute|inspired|homage|predecessor|successor|replac|launched|introduced|alongside|similar|unlike|\\bnod\\b|based on|earlier|original|compar|followed|\\bfrom the 19|\\bfrom 19|\\bin 19\\d\\d",
        RegexOption.IGNORE_CASE,
    )

    private const val NEAR = 220

    fun find(html: String?): String? {
        if (html.isNullOrBlank()) return null
        val text = Jsoup.parse(html).text().replace('\u00a0', ' ')
        val mentions = mention.findAll(text).map { it.range.first to it.groupValues[1].trimEnd('.', '-', '/') }.toList()
        if (mentions.isEmpty()) return null
        fun fullest(ref: String) = mentions.map { it.second }.filter { key(it).startsWith(key(ref)) }.maxBy { it.length }

        // "This particular example, a Reference 3940J-010, …"
        for (m in thisWatch.findAll(text)) {
            mentions.firstOrNull { it.first in m.range.first..(m.range.last + NEAR) }?.let { return fullest(it.second) }
        }
        // "… is a brilliant Reference 33053 …"
        mentions.firstOrNull { (at, _) -> Regex("\\b(?:this|a|an)\\s+(?:\\w+\\s+){0,2}$", RegexOption.IGNORE_CASE).containsMatchIn(text.substring((at - 40).coerceAtLeast(0), at)) }
            ?.let { return fullest(it.second) }
        // Only one watch is ever mentioned, and not as history.
        val distinct = mentions.distinctBy { key(it.second) }
        val (at, only) = distinct.singleOrNull() ?: return null
        return only.takeUnless { otherWatch.containsMatchIn(text.substring((at - 60).coerceAtLeast(0), at)) }
    }

    private fun key(ref: String) = SearchNormalizer.compact(ref)
}
