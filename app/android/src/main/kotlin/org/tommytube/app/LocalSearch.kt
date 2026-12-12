// Search as you type, on the phone: an index (core Search.kt, the server's rules) built at start from the catalogue.
// What goes in is what the server's index holds (explore.js): genres, checked playlists, songs with the names of
// the playlists they are on (so "jul" finds songs whose titles don't say so), and the songs' first artists.
package org.tommytube.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import org.tommytube.core.Card
import org.tommytube.core.Fold
import org.tommytube.core.SearchIndex
import org.tommytube.core.Song
import kotlin.math.log10

class LocalHits(
    val genres: List<Card> = emptyList(), val artists: List<Card> = emptyList(), val playlists: List<Card> = emptyList(),
    val songs: List<Song> = emptyList(), val corrected: String = "",
)

/** text order with the numbers in it as numbers: "Music 2" before "Music 10" */
private val PARTS = Regex("\\d+|\\D+")
fun natural(a: String, b: String): Int {
    val x = PARTS.findAll(a.lowercase()).map { it.value }.toList(); val y = PARTS.findAll(b.lowercase()).map { it.value }.toList()
    for (i in 0 until minOf(x.size, y.size)) {
        val p = x[i]; val q = y[i]
        val c = if (p[0].isDigit() && q[0].isDigit()) (p.toBigInteger()).compareTo(q.toBigInteger()) else p.compareTo(q)
        if (c != 0) return c
    }
    return x.size - y.size
}

class LocalSearch(private val catalog: Catalog) {
    // one index and what its numbers point at, replaced together
    private class Built(val ix: SearchIndex<Int>, val lists: List<Card>, val artists: List<Card>, val counts: IntArray, val genres: List<Card>)
    @Volatile private var built: Built? = null
    /** the catalogue the index was built from (0: none yet); the search screen searches again when it changes */
    var of by mutableLongStateOf(0)
        private set

    fun build() {
        val at = catalog.at
        if (at == 0L || at == of) return
        val t0 = System.currentTimeMillis()
        val ix = SearchIndex<Int>()
        val genres = ArrayList<Card>()
        for (f in catalog.families()) for (g in f.genres) {
            ix.put("genre", genres.size, listOf((g.getOrNull(1) ?: g[0]) to 4.0, f.name to 1.5))
            genres.add(Card(g[0], "genre", g.getOrNull(1) ?: g[0], f.name))
        }
        val lists = ArrayList<Card>()
        for ((card, info) in catalog.allLists()) {
            ix.put("playlist", lists.size, listOf(card.title to 3.0, card.sub to 1.5, info.take(300) to 0.5))
            lists.add(card)
        }
        val artistAt = HashMap<String, Int>()
        val artists = ArrayList<Card>()
        val counts = ArrayList<Int>()
        catalog.eachSong { n, title, artist, artistId, album, on ->
            ix.put("song", n, listOf(title to 3.0, artist to 2.0, album to 1.0, on to 0.4))
            if (artistId.isNotEmpty()) {
                val i = artistAt.getOrPut(artistId) { artists.add(Card(artistId, "artist", artist.substringBefore(", "), "Artist")); counts.add(0); artists.size - 1 }
                counts[i]++
            }
        }
        artists.forEachIndexed { i, a -> ix.put("artist", i, listOf(a.title to 4.0)) }
        built = Built(ix, lists, artists, counts.toIntArray(), genres)
        of = at
        android.util.Log.i("tt", "search index: ${ix.size} entries, ${ix.words} words, ${System.currentTimeMillis() - t0} ms")
    }

    /**
     * What the catalogue has for a query, by kind, best first. Only what has every word, when anything has.
     * typing: the last word is still being typed. A title that starts with what's typed comes before one that only
     * contains it; an artist with more songs here before a namesake with one.
     */
    fun search(query: String, typing: Boolean): LocalHits {
        val b = built ?: return LocalHits()
        val found = b.ix.find(query, limit = 400, typing = typing)
        val full = found.hits.filter { it.cover == 1f }.ifEmpty { found.hits }
        val typed = Fold.fold(query)
        fun boost(title: String) = if (typed.isNotEmpty() && Fold.fold(title).startsWith(typed)) 2.5f else 1f
        fun <T> ranked(kind: String, n: Int, card: (Int) -> T, title: (T) -> String, extra: (Int) -> Float = { 1f }) =
            full.filter { it.kind == kind }.map { h -> card(h.item).let { it to h.score * boost(title(it)) * extra(h.item) } }.sortedByDescending { it.second }.take(n).map { it.first }
        val songNs = full.filter { it.kind == "song" }.take(60)
        val score = songNs.associate { it.item to it.score }
        val songs = catalog.songs(songNs.map { it.item }).let { list ->
            val n = songNs.map { it.item }
            list.mapIndexed { i, s -> s to (score[n.getOrNull(i)] ?: 0f) * boost(s.title) }.sortedByDescending { it.second }.take(25).map { it.first }
        }
        // a numbered series ("Absolute Music 1" … 60) scores alike: comes whole and in its own order (1 2 3 … 10 11), where its best hit stands
        val scored = full.filter { it.kind == "playlist" }.map { h -> b.lists[h.item].let { it to h.score * boost(it.title) } }.sortedByDescending { it.second }.take(80)
        val stem = { c: Card -> c.title.replace(Regex("\\d+"), "#") }
        val at = HashMap<String, Int>()
        scored.forEachIndexed { i, (c, _) -> at.putIfAbsent(stem(c), i) }
        val playlists = scored.map { it.first }.sortedWith(compareBy<Card> { at[stem(it)] }.thenComparator { x, y -> natural(x.title, y.title) })
        return LocalHits(
            ranked("genre", 6, { b.genres[it] }, { it.title }),
            ranked("artist", 10, { b.artists[it] }, { it.title }) { 1 + log10(b.counts[it].coerceAtLeast(1).toFloat()) },
            playlists,
            songs, found.corrected,
        )
    }
}
