// The parsers against the same real (trimmed) WEB_REMIX answers as the server's test/music_test.js.
package org.tommytube.core

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonElement
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MusicTest {
    private fun fx(n: String): JsonElement =
        Json.parseToJsonElement(File(System.getProperty("fixtures"), "$n.json").readText(Charsets.UTF_8))

    @Test fun `live is told by brackets, a dash or the album, not by the word in a title`() {
        fun live(title: String, album: String = "") = Music.isLive(Song("x", title, album = album))
        assertTrue(live("Pride and Joy (Live at Montreux)"))
        assertTrue(live("Texas Flood - Live"))
        assertTrue(live("Lenny", "Live at Carnegie Hall"))
        assertTrue(live("Layla", "Unplugged"))
        assertFalse(live("Live and Let Die", "Band on the Run"))
        assertFalse(live("Live Forever", "Definitely Maybe"))
        assertFalse(live("Pride and Joy", "Texas Flood"))
    }

    @Test fun secs() {
        assertEquals(226, Music.secs("3:46"))
        assertEquals(3723, Music.secs("1:02:03"))
        assertEquals(0, Music.secs("3.2B plays"))
        assertEquals(0, Music.secs(null))
    }

    @Test fun `art resizes Google pictures and leaves others alone`() {
        val g = Json.parseToJsonElement("""{"thumbnails":[{"url":"https://lh3.googleusercontent.com/abc=w60-h60-l90-rj","width":60},{"url":"https://lh3.googleusercontent.com/abc=w120-h120-l90-rj","width":120}]}""")
        assertEquals("https://lh3.googleusercontent.com/abc=w300-h300-l90-rj", Music.art(g, 300))
        assertEquals("https://i.ytimg.com/vi/x/hq.jpg", Music.art(Json.parseToJsonElement("""{"thumbnails":[{"url":"https://i.ytimg.com/vi/x/hq.jpg","width":480}]}""")))
        assertEquals("", Music.art(Json.parseToJsonElement("{}")))
    }

    @Test fun `songs search - every row a song with artist, album and length`() {
        val s = Music.searchSongs(fx("search_songs"))
        assertTrue(s.size >= 15, "only ${s.size} songs")
        val take = s.first { it.id == "HzdD8kbDzZA" }
        assertTrue(take.art.isNotEmpty())
        assertEquals(Song("HzdD8kbDzZA", "Take on Me", "a-ha", "UCx00XxqRCfPS6zaTzRm3H2A", "Hunting High and Low", take.albumId, 226, take.art, false), take)
        assertTrue(take.albumId.startsWith("MPRE"))
        for (x in s) assertTrue(Music.VID_RE.matches(x.id))
    }

    @Test fun `unfiltered search - artists and albums by page type`() {
        val c = Music.searchCards(fx("search"))
        assertEquals("UCx00XxqRCfPS6zaTzRm3H2A", c.artists[0].id, "the top card (a-ha) first")
        assertEquals("a-ha", c.artists[0].title)
        assertTrue(c.artists.any { it.title == "Morten Harket" })
        assertTrue(c.albums.any { it.id == "MPREb_5xYAryDnQqC" && it.title == "Hunting High and Low" })
        assertEquals(c.artists.size, c.artists.map { it.id }.toSet().size, "no duplicates")
    }

    @Test fun `album - tracks carry the album's artist, title and cover`() {
        val a = Music.collection(fx("album"), "MPREb_5xYAryDnQqC")
        assertEquals("Hunting High and Low", a.title)
        assertEquals("a-ha", a.artist)
        assertEquals("UCx00XxqRCfPS6zaTzRm3H2A", a.artistId)
        assertEquals(10, a.songs.size)
        assertEquals("Take on Me", a.songs[0].title)
        assertEquals(226, a.songs[0].len)
        assertEquals("a-ha", a.songs[0].artist)
        assertEquals("MPREb_5xYAryDnQqC", a.songs[0].albumId)
        assertTrue("=w544-h544" in a.art)
    }

    @Test fun `artist - name, top songs, shelves, radio ids`() {
        val a = Music.artist(fx("artist"), "UCx00XxqRCfPS6zaTzRm3H2A")
        assertEquals("a-ha", a.name)
        assertEquals(5, a.songs.size)
        assertEquals("Take on Me", a.songs[0].title)
        assertEquals("Hunting High and Low", a.songs[0].album)
        assertTrue(a.radioId.startsWith("RDEM"))
        assertTrue(a.shuffleId.startsWith("RDAO"))
        assertTrue(a.allSongsId.startsWith("VL"))
        val shelf = { t: String -> a.shelves.first { it.title == t } }
        assertTrue(shelf("Albums").items.size >= 5)
        assertEquals("album", shelf("Albums").items[0].kind)
        assertEquals("single", shelf("Singles & EPs").items[0].kind)
        assertEquals("video", shelf("Videos").items[0].kind)
        assertEquals("artist", shelf("Fans might also like").items[0].kind)
    }

    @Test fun `radio queue - 50 songs, the seed first, with credits`() {
        val q = Music.queue(fx("next"))
        assertTrue(q.size >= 40, "only ${q.size}")
        assertEquals("HzdD8kbDzZA", q[0].id)
        assertEquals("a-ha", q[0].artist)
        assertEquals("Hunting High and Low", q[0].album)
        assertEquals(226, q[0].len)
        assertTrue(q.all { it.len > 0 && Music.VID_RE.matches(it.id) })
    }

    @Test fun suggestions() {
        assertEquals(listOf("a-ha", "a-ha take on me"), Music.suggestions(fx("suggest")).take(2))
    }
}
