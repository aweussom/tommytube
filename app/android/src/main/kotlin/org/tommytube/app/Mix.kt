// The radio that follows a playlist, made from what the list holds: more by its artists, most by those it has
// several songs by, and between them songs by other artists from the catalogue's playlists that hold most of the
// same ones. All from the phone's own catalogue; the service falls back to YouTube Music's radio when that gives
// too little (a list the catalogue doesn't know the artists of).
package org.tommytube.app

import org.tommytube.core.Song

object Mix {
    const val SONGS = 40
    private const val OWN = 24 // of them by the list's own artists
    const val ENOUGH = 10

    /** artist id -> how many of the songs are theirs */
    fun weights(list: List<Song>): Map<String, Int> = list.filter { it.artistId.isNotEmpty() }.groupingBy { it.artistId }.eachCount()

    fun from(list: List<Song>, catalog: Catalog): List<Song> {
        val w = weights(list)
        if (w.isEmpty()) return emptyList()
        val have = list.mapTo(HashSet()) { it.id }
        val out = ArrayList<Song>()
        fun take(songs: List<Song>, most: Int) { for (s in org.tommytube.core.Music.unasked(songs)) if (most > out.count { it.artistId == s.artistId } && have.add(s.id)) out += s }
        // the artists heard most first (at random among equals); each gets its share of the places, one at least
        val top = w.entries.shuffled().sortedByDescending { it.value }.take(OWN)
        val total = top.sumOf { it.value }
        for ((artist, n) in top) {
            if (out.size >= OWN) break
            val share = minOf((n * OWN + total - 1) / total, OWN - out.size)
            take(catalog.songsBy(artist, share + 5).take(share), share)
        }
        take(catalog.songsNear(w, (SONGS - out.size) * 3), 2)
        return out.take(SONGS).shuffled()
    }
}
