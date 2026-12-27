package com.watchwatcher.app.ui

import androidx.core.content.FileProvider

/**
 * FileProvider remembers the app's folders for the whole process, but each Robolectric test gets new ones:
 * without this, sharing a picture works in the first test of a run and fails in every later one.
 */
object SharedFiles {
    fun forgetFolders() {
        val cache = FileProvider::class.java.declaredFields.first { Map::class.java.isAssignableFrom(it.type) }
        cache.isAccessible = true
        (cache.get(null) as MutableMap<*, *>).clear()
    }
}
