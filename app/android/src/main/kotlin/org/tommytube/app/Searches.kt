// The listener's earlier searches, newest first: one text file, a search to a line.
package org.tommytube.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.io.File

class Searches(private val file: File) {
    var list by mutableStateOf(runCatching { file.readLines(Charsets.UTF_8).filter { it.isNotBlank() } }.getOrDefault(emptyList()))
        private set

    private fun set(l: List<String>) {
        list = l
        runCatching { file.writeText(l.joinToString("\n"), Charsets.UTF_8) }
    }
    /** a search that led somewhere; one already there moves to the top */
    fun add(q: String) {
        val t = q.trim()
        if (t.length >= 2 && list.firstOrNull() != t) set((listOf(t) + list.filter { !it.equals(t, ignoreCase = true) }).take(30))
    }
    fun remove(q: String) = set(list - q)
}
