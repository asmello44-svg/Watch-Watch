package com.watchwatcher.app.data

/**
 * Publications and shops the app leaves out everywhere: news, reviews, videos and prices. Their
 * stories and offers can still arrive through Google News, YouTube or Google Shopping searches,
 * so results are checked by name and address as well.
 */
object ExcludedSources {
    private val names = listOf("hodinkee")

    /** Whether any of [values] (a name, a channel, a web address) belongs to an excluded source. */
    fun matches(vararg values: String?): Boolean = values.any { v ->
        !v.isNullOrBlank() && names.any { v.contains(it, ignoreCase = true) }
    }

    /** For SQL LIKE: news rows from an excluded source. */
    val likePatterns: List<String> get() = names.map { "%$it%" }
}
