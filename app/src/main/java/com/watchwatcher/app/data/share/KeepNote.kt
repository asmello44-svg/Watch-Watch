package com.watchwatcher.app.data.share

import android.content.ClipData
import android.content.Intent
import android.net.Uri

/**
 * A note for Google Keep. Keep has no way for apps to write notes directly, so the note is handed to its
 * own "new note" screen, where the user sees it before it's saved. Like everything shared, a note never
 * holds serial numbers, prices paid, notes or papers.
 */
data class KeepNote(val title: String, val text: String, val picture: Uri? = null) {

    fun intent(): Intent = Intent(Intent.ACTION_SEND).apply {
        setPackage(PACKAGE)
        type = if (picture == null) "text/plain" else "image/png"
        putExtra(Intent.EXTRA_SUBJECT, title)
        putExtra(Intent.EXTRA_TITLE, title)
        putExtra(Intent.EXTRA_TEXT, text)
        if (picture != null) {
            putExtra(Intent.EXTRA_STREAM, picture)
            clipData = ClipData.newRawUri(null, picture)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    }

    companion object {
        const val PACKAGE = "com.google.android.keep"
        const val STORE_PAGE = "https://play.google.com/store/apps/details?id=$PACKAGE"

        fun watch(w: SharedWatch, words: String, picture: Uri?) = KeepNote(
            w.name,
            listOfNotNull(words, w.reference.takeIf { it.isNotBlank() }?.let { "Reference $it" }, w.facts.takeIf { it.isNotBlank() }, WatchLinks.page(w)).joinToString("\n"),
            picture,
        )

        fun versus(a: SharedWatch, b: SharedWatch, picture: Uri?) = KeepNote(
            "Which one: ${a.name} or ${b.name}?",
            listOf("A" to a, "B" to b).joinToString("\n\n") { (letter, w) -> listOfNotNull("$letter) ${w.name}", w.facts.takeIf { it.isNotBlank() }, WatchLinks.page(w)).joinToString("\n") },
            picture,
        )

        /** One watch to a line, so Keep's "Show checkboxes" turns the note into a checklist. */
        fun list(list: FriendList): KeepNote {
            fun lines(l: List<ListedWatch>) = l.joinToString("\n") { w ->
                w.name + if (w.reference.isBlank() || w.model.contains(w.reference, ignoreCase = true)) "" else " (${w.reference})"
            }
            val both = list.owned.isNotEmpty() && list.wanted.isNotEmpty()
            return KeepNote(
                title = when {
                    both -> "My watches"
                    list.wanted.isNotEmpty() -> "Watches I want"
                    else -> "My watch collection"
                },
                text = if (both) "Owned\n${lines(list.owned)}\n\nWanted\n${lines(list.wanted)}" else lines(list.owned.ifEmpty { list.wanted }),
            )
        }
    }
}
