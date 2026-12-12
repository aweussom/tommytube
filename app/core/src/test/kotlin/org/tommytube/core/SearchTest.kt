// The same cases as the server's test/search_test.js.
package org.tommytube.core

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class SearchTest {
    private fun index(vararg docs: Triple<String, String, List<Pair<String, Double>>>) =
        SearchIndex<String>().also { ix -> for ((kind, id, fields) in docs) ix.put(kind, id, fields) }
    private fun song(id: String, title: String, artist: String, lists: String = "") =
        Triple("song", id, listOf(title to 3.0, artist to 2.0, lists to 0.4))
    private val ix = index(
        song("a", "Vise til far", "Sigrid Moldestad", "Norsk folk"),
        song("b", "Last Christmas", "Wham!", "Essential Christmas"),
        song("c", "Silver Bells", "Bing Crosby", "Essential Christmas"),
        song("d", "Take on Me", "a-ha"),
        song("e", "Påtå", "Kjartan Lauritzen"),
        Triple("genre", "christmas", listOf("Christmas" to 4.0)),
    )
    private fun ids(q: String, of: SearchIndex<String> = ix, typing: Boolean = false) = of.find(q, typing = typing).hits.map { it.item }

    @Test fun `fold - Norwegian letters and accents, hyphens inside words`() {
        assertEquals("aha", Fold.fold("a-ha"))
        assertEquals("jayz hiphop", Fold.fold("Jay-Z - Hip-Hop"))
        assertEquals("blabar ol", Fold.fold("Blåbær Øl"))
        assertEquals("bratenberg beyonce", Fold.fold("Bråten-Berg, Beyoncé!"))
        assertEquals("todays hits", Fold.fold("Today’s Hits"))
    }

    @Test fun `words - every word matched comes first, artist and title both count`() {
        assertEquals("a", ids("sigrid moldestad")[0])
        assertEquals("b", ids("wham christmas")[0])
        assertEquals("d", ids("a-ha")[0])
    }

    @Test fun `a known word matches only itself, not longer words`() {
        val ix2 = index(song("x", "Substitution", "Kungs feat. Julian Perretta"), song("y", "Redder julen", "McMartii", "Christmas Hits"))
        assertEquals(listOf("y"), ids("jul", ix2))
    }

    @Test fun `typing - the last word is a prefix even when it's a whole word, and isn't corrected`() {
        val ix2 = index(song("x", "Substitution", "Julian Perretta"), song("y", "Redder julen", "McMartii"))
        assertEquals(listOf("x", "y"), ids("jul", ix2, typing = true).sorted())
        assertEquals("", ix.find("moldest", typing = true).corrected)
        assertEquals("a", ids("sigrid molde", typing = true)[0])
    }

    @Test fun `prefix of an unknown word`() {
        assertEquals("a", ids("molde")[0])
        assertEquals("c", ids("silv")[0])
    }

    @Test fun `aliases - jul finds Christmas songs and the genre, through the playlist they're on`() {
        val r = ids("jul")
        assertTrue("b" in r && "c" in r && "christmas" in r)
    }

    @Test fun `a misspelt word is corrected to the nearest known one`() {
        val r = ix.find("moldested")
        assertEquals("moldestad", r.corrected)
        assertEquals("a", r.hits[0].item)
    }

    @Test fun `folded both ways - pata finds Påtå`() = assertEquals("e", ids("pata")[0])

    @Test fun distance() {
        assertEquals(1, Fold.distance("moldestad", "moldested"))
        assertEquals(1, Fold.distance("ab", "ba"))
        assertEquals(3, Fold.distance("abc", "xyz", 2))
    }

    @Test fun `nothing for nothing`() {
        assertEquals(emptyList(), ids(""))
        assertEquals(emptyList(), ids("zzzzqqq"))
    }

    @Test fun `cover - 1 when a doc has every word, less when only some`() {
        val r = ix.find("sigrid moldestad")
        assertEquals("a", r.hits[0].item)
        assertEquals(1f, r.hits[0].cover)
        val some = ix.find("sigrid bells").hits
        assertTrue(some.size >= 2 && some.all { it.cover == 0.5f })
        assertEquals(1f, ix.find("sigrid molde", typing = true).hits[0].cover)
    }
}
