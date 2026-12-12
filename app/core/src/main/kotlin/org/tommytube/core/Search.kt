// The app's own search over its catalogue. The rules are the server's search.js (which has them from tabtabtab):
// Norwegian folding, the word aliases (jul = christmas), and when a word is matched exactly, as a prefix, or
// corrected. search.js leaves indexing and ranking to MiniSearch; there is no MiniSearch for Kotlin, so the index
// is here too: a word -> the docs it is in, each with a weight from the fields it stood in.
package org.tommytube.core

import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.min

object Fold {
    private val DIGIT = Regex("\\d")
    private fun apostrophe(c: Char) = c == '\'' || c == '’' || c == '`' || c == '´'
    private fun mark(c: Char) = Character.getType(c).let { it == Character.NON_SPACING_MARK.toInt() || it == Character.COMBINING_SPACING_MARK.toInt() || it == Character.ENCLOSING_MARK.toInt() }

    /**
     * lowercase, Norwegian letters folded (ø/oe→o, æ/ae→a, å/aa→a), accents gone, only letters, digits, spaces.
     * Apostrophes vanish ("Today’s" is one word) and so does a hyphen between letters ("a-ha", "Jay-Z").
     * One pass over the characters, no regular expressions: the index folds a million words at start.
     */
    fun fold(s: String?): String {
        if (s.isNullOrEmpty()) return ""
        var t = s.lowercase().replace('ø', 'o').replace('æ', 'a').replace('å', 'a')
        if (t.contains("oe")) t = t.replace("oe", "o")
        if (t.contains("ae")) t = t.replace("ae", "a")
        if (t.contains("aa")) t = t.replace("aa", "a")
        if (t.any { it.code > 0x7f }) t = Normalizer.normalize(t, Normalizer.Form.NFD)
        val out = StringBuilder(t.length)
        var space = false // a gap is owed before the next letter
        var i = 0
        while (i < t.length) {
            val c = t[i++]
            if (apostrophe(c) || mark(c)) continue
            if (c.isLetterOrDigit()) {
                if (space && out.isNotEmpty()) out.append(' ')
                space = false
                out.append(c)
                continue
            }
            if (c == '-' && !space && out.isNotEmpty() && out.last().isLetter()) {
                var k = i
                while (k < t.length && (apostrophe(t[k]) || mark(t[k]))) k++
                if (k < t.length && t[k].isLetter()) continue // a hyphen inside a word
            }
            space = true
        }
        return out.toString()
    }

    fun tokens(s: String?): List<String> = fold(s).split(" ").filter { it.length >= 2 || DIGIT.containsMatchIn(it) }

    /** Damerau-Levenshtein (adjacent swaps count as one), stopping early past max */
    fun distance(a: String, b: String, max: Int = 2): Int {
        if (abs(a.length - b.length) > max) return max + 1
        val d = Array(a.length + 1) { i -> IntArray(b.length + 1).also { it[0] = i } }
        for (j in 1..b.length) d[0][j] = j
        for (i in 1..a.length) {
            var best = max + 1
            for (j in 1..b.length) {
                val c = if (a[i - 1] == b[j - 1]) 0 else 1
                d[i][j] = min(min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) d[i][j] = min(d[i][j], d[i - 2][j - 2] + 1)
                best = min(best, d[i][j])
            }
            if (best > max) return max + 1
        }
        return d[a.length][b.length]
    }

    // Finding one member finds all (folded forms). Append as gaps show up. The same groups as search.js.
    private val ALIASES = listOf(
        listOf("jul", "julesang", "julesanger", "christmas", "xmas", "holiday", "julemusikk"),
        listOf("chill", "avslappende", "rolig", "relax", "relaxing", "calm"),
        listOf("trening", "workout", "fitness", "gym"),
        listOf("fest", "party", "vorspiel"),
        listOf("kjarleik", "kjarlighet", "love", "romance", "romantic"),
        listOf("sovn", "sleep", "sove"),
        listOf("norsk", "norwegian", "norway", "norge"),
        listOf("folk", "folkemusikk", "folkevise", "folkeviser"),
        listOf("hiphop", "hip", "rap"),
        listOf("80s", "80", "80tallet"),
        listOf("90s", "90", "90tallet"),
        listOf("karaoke", "sing", "allsang", "singalong"),
    )
    val aliasOf: Map<String, List<String>> = buildMap<String, MutableList<String>> {
        for (g in ALIASES) for (t in g) getOrPut(t) { mutableListOf() }.addAll(g.filter { it != t })
    }
}

/** kind and item: what was put; cover: the share of the query's words the doc has (1 = all) */
class Hit<T>(val kind: String, val item: T, val score: Float, val cover: Float)
class Found<T>(val hits: List<Hit<T>>, val corrected: String)

/** Built once (put, put, …), then only read: find may be called from any thread after the last put. */
class SearchIndex<T> {
    private class Posts {
        var docs = IntArray(2); var w = FloatArray(2); var n = 0
        fun add(d: Int, x: Float) {
            if (n == docs.size) { docs = docs.copyOf(n * 2); w = w.copyOf(n * 2) }
            docs[n] = d; w[n] = x; n++
        }
    }
    private val terms = HashMap<String, Posts>()
    private val kinds = ArrayList<String>()
    private val items = ArrayList<T>()
    private var sorted: Array<String>? = null

    val size get() = items.size
    val words get() = terms.size

    /** add a doc: `fields` are its texts with their weights (a title at 3, an artist at 2, the lists a song is on at 0.4) */
    fun put(kind: String, item: T, fields: List<Pair<String, Double>>) {
        val d = items.size
        items.add(item); kinds.add(kind); sorted = null
        val acc = HashMap<String, Float>()
        for ((text, weight) in fields) {
            val t = Fold.tokens(text)
            if (t.isEmpty()) continue
            // a word counts for more in a short field than in a long one, and little more the second time (BM25)
            val len = 0.25f + 0.75f * t.size / 6f
            for ((term, c) in t.groupingBy { it }.eachCount()) acc[term] = (acc[term] ?: 0f) + (weight * c * 2.2 / (c + 1.2 * len)).toFloat()
        }
        for ((term, x) in acc) terms.getOrPut(term) { Posts() }.add(d, x)
    }

    private fun sortedTerms(): Array<String> = sorted ?: terms.keys.sorted().toTypedArray().also { sorted = it }
    /** where the words starting with `w` begin among the sorted words */
    private fun firstFrom(w: String): Int {
        val s = sortedTerms()
        var lo = 0; var hi = s.size
        while (lo < hi) { val mid = (lo + hi) ushr 1; if (s[mid] < w) lo = mid + 1 else hi = mid }
        return lo
    }
    private fun startsAny(w: String): Boolean = sortedTerms().getOrNull(firstFrom(w))?.startsWith(w) == true

    /** the known word nearest a misspelt one: the closest, then the commonest */
    private fun nearest(w: String): String {
        if (w.length < 4 || w.any { it.isDigit() }) return ""
        val max = if (w.length < 7) 1 else 2
        var best = ""; var bestD = max + 1; var bestN = 0
        for ((t, p) in terms) {
            if (abs(t.length - w.length) > max) continue
            val d = Fold.distance(w, t, max)
            if (d < bestD || (d == bestD && d <= max && p.n > bestN)) { best = t; bestD = d; bestN = p.n }
        }
        return if (bestD <= max) best else ""
    }

    /**
     * Ranked docs for a query. Per word: a known word (or an alias) matches itself exactly; an unknown one as the
     * start of longer words; with neither, the nearest known word, and the query as corrected comes back in
     * `corrected`. While typing, the last word is always a prefix and never corrected. Docs with every word come
     * first, then the rest.
     */
    fun find(query: String, limit: Int = 60, typing: Boolean = false): Found<T> {
        val words = Fold.tokens(query).take(30)
        if (words.isEmpty() || items.isEmpty()) return Found(emptyList(), "")
        var fixed = false
        val parts = words.mapIndexed { i, w ->
            when {
                typing && i == words.size - 1 -> w to true
                w in terms || w in Fold.aliasOf -> w to false
                startsAny(w) -> w to true
                else -> nearest(w).let { n -> if (n.isEmpty()) w to false else { fixed = true; n to false } }
            }
        }
        val score = FloatArray(items.size)
        val mask = IntArray(items.size)
        val touched = ArrayList<Int>()
        val all = items.size.toDouble()
        fun add(p: Posts, bit: Int, weight: Float) {
            val idf = ln(1 + (all - p.n + 0.5) / (p.n + 0.5)).toFloat() * weight // a rare word says more than a common one
            for (k in 0 until p.n) {
                val d = p.docs[k]
                if (mask[d] == 0) touched.add(d)
                mask[d] = mask[d] or bit
                score[d] += idf * p.w[k]
            }
        }
        val s = sortedTerms()
        parts.forEachIndexed { i, (w, prefix) ->
            val bit = 1 shl i
            for (x in listOf(w) + (Fold.aliasOf[w] ?: emptyList())) {
                terms[x]?.let { add(it, bit, 1f) }
                if (!prefix) continue
                // longer words that start with it count for less the longer they are (MiniSearch's prefix weight)
                var k = firstFrom(x); var n = 0
                while (k < s.size && s[k].startsWith(x) && n++ < 3000) {
                    if (s[k].length > x.length) add(terms[s[k]]!!, bit, 0.375f * x.length / (x.length + 0.3f * (s[k].length - x.length)))
                    k++
                }
            }
        }
        val full = (1 shl parts.size) - 1
        val order = touched.sortedWith(compareBy<Int> { if (mask[it] == full) 0 else 1 }.thenByDescending { score[it] }).take(limit)
        return Found(
            order.map { Hit(kinds[it], items[it], score[it], Integer.bitCount(mask[it]).toFloat() / parts.size) },
            if (fixed) parts.joinToString(" ") { it.first } else "",
        )
    }
}
