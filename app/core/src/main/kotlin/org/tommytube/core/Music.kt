// YouTube Music's answers (WEB_REMIX client) turned into small plain objects. Pure functions: no network, no
// Android. The same parsers as the server's music.js, tested against the same saved answers (test/fixtures).
package org.tommytube.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonElement

@Serializable
data class Song(
    val id: String, val title: String, val artist: String = "", val artistId: String = "",
    val album: String = "", val albumId: String = "", val len: Int = 0, val art: String = "", val video: Boolean = false,
)

/** kind: "album" | "single" | "artist" | "playlist" | "video" (a video's id is a video id, any other a browse id) */
@Serializable
data class Card(
    val id: String, val kind: String, val title: String, val sub: String = "", val art: String = "",
    /** a catalogue playlist's cover: four of its songs' covers */
    val arts: List<String> = emptyList(),
)

@Serializable
data class Shelf(val title: String, val items: List<Card>)

/** a page of the catalogue: home, or a genre (which has a name and maybe songs) */
@Serializable
data class Page(val name: String = "", val songs: List<Song> = emptyList(), val shelves: List<Shelf> = emptyList())

/** a family of genres; a genre is [id, label] */
@Serializable
data class Family(val id: String, val name: String, val genres: List<List<String>> = emptyList())

data class SearchCards(val artists: List<Card>, val albums: List<Card>, val playlists: List<Card>)

@Serializable
data class Collection(
    val id: String, val title: String, val kind: String, val sub: String, val info: String,
    val artist: String, val artistId: String, val art: String, val songs: List<Song>,
)

@Serializable
data class Artist(
    val id: String, val name: String, val art: String, val about: String, val audience: String,
    val radioId: String, val shuffleId: String, val allSongsId: String, val songs: List<Song>, val shelves: List<Shelf>,
)

object Music {
    val VID_RE = Regex("^[\\w-]{11}$")

    /** YouTube's text in any of its forms: a string, simpleText, or runs */
    fun txt(o: JsonElement?): String =
        o.str() ?: o["simpleText"].str() ?: o["runs"]?.let { r -> r.arr().joinToString("") { it["text"].str() ?: "" } } ?: ""

    private val SECS = Regex("^\\d+(:\\d{1,2}){1,2}$")
    /** "1:02:03" -> 3723, "3:46" -> 226, anything else -> 0 */
    fun secs(t: String?): Int {
        val s = t?.trim() ?: return 0
        if (!SECS.matches(s)) return 0
        return s.split(":").fold(0) { n, p -> n * 60 + p.toInt() }
    }

    private val GOOGLE_PIC = Regex("googleusercontent\\.com|ggpht\\.com")
    private val PIC_SIZE = Regex("=w\\d+-h\\d+[^/]*$")
    /** the largest picture in a thumbnail object; Google's resizable ones asked for at `size` px square */
    fun art(o: JsonElement?, size: Int = 544): String {
        val list = o.first("thumbnails").arr()
        if (list.isEmpty()) return ""
        val best = list.reduce { a, b -> if ((b["width"].num() ?: 0.0) > (a["width"].num() ?: 0.0)) b else a }
        var u = best["url"].str() ?: ""
        if (u.startsWith("//")) u = "https:$u"
        // lh3/yt3.googleusercontent.com take their size in the URL: "=w60-h60-l90-rj"
        if (GOOGLE_PIC.containsMatchIn(u)) u = PIC_SIZE.replace(u, "=w$size-h$size-l90-rj")
        return u
    }

    private fun pageType(nav: JsonElement?) = nav.first("pageType").str() ?: ""
    private val KIND = mapOf(
        "MUSIC_PAGE_TYPE_ALBUM" to "album", "MUSIC_PAGE_TYPE_AUDIOBOOK" to "album", "MUSIC_PAGE_TYPE_ARTIST" to "artist",
        "MUSIC_PAGE_TYPE_USER_CHANNEL" to "artist", "MUSIC_PAGE_TYPE_PLAYLIST" to "playlist",
    )

    /** the runs of a row's flex columns after the title, flattened, with their link (if any) */
    private fun byline(cols: List<JsonElement>): List<JsonElement> =
        cols.flatMap { it["musicResponsiveListItemFlexColumnRenderer"]["text"]["runs"].arr() }

    private data class Credits(val artist: String, val artistId: String, val album: String, val albumId: String, val len: Int)

    /** artist(s), album and length out of runs like "Song • a-ha • Hunting High and Low • 3:46" */
    private fun credits(runs: List<JsonElement>): Credits {
        val artists = mutableListOf<String>()
        val ids = mutableListOf<String>()
        var album = ""; var albumId = ""; var len = 0
        for (r in runs) {
            val id = r["navigationEndpoint"]["browseEndpoint"]["browseId"].str() ?: ""
            val text = r["text"].str()
            if (id.startsWith("UC")) { artists.add(text ?: ""); ids.add(id) }
            else if (id.startsWith("MPRE")) { album = text ?: ""; albumId = id }
            else if (len == 0 && secs(text) != 0) len = secs(text)
        }
        return Credits(artists.joinToString(", "), ids.firstOrNull() ?: "", album, albumId, len)
    }

    private val VIDEO_ROW = Regex("OMV|UGC|PODCAST")
    /** a list row that plays (a song or a video), or null */
    fun songRow(r: JsonElement?): Song? {
        val vid = r["playlistItemData"]["videoId"].str()?.takeIf { it.isNotEmpty() }
            ?: r["flexColumns"][0].first("watchEndpoint")["videoId"].str()?.takeIf { it.isNotEmpty() }
            ?: (r["overlay"] ?: r["thumbnail"]).first("watchEndpoint")["videoId"].str()
        if (vid == null || !VID_RE.matches(vid)) return null
        val cols = r["flexColumns"].arr()
        val title = txt(cols.getOrNull(0)["musicResponsiveListItemFlexColumnRenderer"]["text"])
        if (title.isEmpty()) return null
        val c = credits(byline(cols.drop(1)))
        var len = c.len
        if (len == 0) for (f in r["fixedColumns"].arr()) if (len == 0) len = secs(txt(f["musicResponsiveListItemFixedColumnRenderer"]["text"]))
        val video = VIDEO_ROW.containsMatchIn(r.first("musicVideoType").str() ?: "")
        return Song(vid, title, c.artist, c.artistId, c.album, c.albumId, len, art(r["thumbnail"], 226), video)
    }

    /** a list row that opens a page (album, artist, playlist), or null */
    fun cardRow(r: JsonElement?): Card? {
        val b = r["navigationEndpoint"]["browseEndpoint"]
        val id = b["browseId"].str()?.takeIf { it.isNotEmpty() } ?: return null
        val kind = KIND[pageType(b)] ?: return null
        val cols = r["flexColumns"].arr().map { txt(it["musicResponsiveListItemFlexColumnRenderer"]["text"]) }
        return Card(id, kind, cols.getOrNull(0) ?: "", cols.drop(1).joinToString(" • "), art(r["thumbnail"], 226))
    }

    private val SINGLE = Regex("^(Single|EP)\\b")
    /** a tile in a carousel (artist page shelves) */
    fun tile(t: JsonElement?): Card? {
        if (t == null) return null
        val nav = t["navigationEndpoint"]
        val title = txt(t["title"]); val sub = txt(t["subtitle"]); val pic = art(t["thumbnailRenderer"], 300)
        val vid = nav["watchEndpoint"]["videoId"].str() ?: ""
        if (VID_RE.matches(vid)) return Card(vid, "video", title, sub, pic)
        val b = nav["browseEndpoint"]
        val id = b["browseId"].str()?.takeIf { it.isNotEmpty() } ?: return null
        var kind = KIND[pageType(b)] ?: return null
        if (kind == "album" && SINGLE.containsMatchIn(sub)) kind = "single"
        return Card(id, kind, title, sub, pic)
    }

    // ---------------------------------------------------------------- pages

    /** unfiltered search: the artists, albums and playlists among its rows (its songs often lack the artist) */
    fun searchCards(d: JsonElement?): SearchCards {
        val artists = mutableListOf<Card>(); val albums = mutableListOf<Card>(); val playlists = mutableListOf<Card>()
        val seen = HashSet<String>()
        fun add(c: Card?) {
            if (c == null || !seen.add(c.id)) return
            when (c.kind) { "artist" -> artists.add(c); "album" -> albums.add(c); "playlist" -> playlists.add(c) }
        }
        d.first("musicCardShelfRenderer")?.let { top ->
            val b = top["title"].first("browseEndpoint")
            val id = b["browseId"].str()
            val kind = KIND[pageType(b)]
            if (!id.isNullOrEmpty() && kind != null) add(Card(id, kind, txt(top["title"]), txt(top["subtitle"]), art(top["thumbnail"], 226)))
        }
        for (r in d.all("musicResponsiveListItemRenderer")) add(cardRow(r))
        return SearchCards(artists, albums, playlists)
    }

    /** songs-filtered search: every row is a song with its artist, album and length */
    fun searchSongs(d: JsonElement?): List<Song> = d.all("musicResponsiveListItemRenderer").mapNotNull(::songRow)

    /** an album or playlist page: its header and tracks */
    fun collection(d: JsonElement?, id: String): Collection {
        val h = d.first("musicResponsiveHeaderRenderer") ?: d.first("musicDetailHeaderRenderer")
            ?: d.first("musicEditablePlaylistDetailHeaderRenderer")
        val strap = h["straplineTextOne"]["runs"].arr()
        val by = credits(strap)
        val pic = art(h["thumbnail"], 544)
        val title = txt(h["title"])
        val shelf = d.first("musicShelfRenderer") ?: d.first("musicPlaylistShelfRenderer") ?: d
        val album = id.startsWith("MPRE")
        val songs = shelf.all("musicResponsiveListItemRenderer").mapNotNull(::songRow).map { s ->
            if (album) s.copy(artist = s.artist.ifEmpty { by.artist }, artistId = s.artistId.ifEmpty { by.artistId }, album = title, albumId = id, art = pic)
            else s
        }
        return Collection(
            id, title, if (album) "album" else "playlist", txt(h["subtitle"]), txt(h["secondSubtitle"]),
            by.artist, by.artistId, pic, songs,
        )
    }

    /** an artist page: name, picture, top songs, shelves, radio */
    fun artist(d: JsonElement?, id: String): Artist {
        val head = d["header"]
        val h = head.first("musicImmersiveHeaderRenderer") ?: head.first("musicVisualHeaderRenderer")
        val name = txt(h["title"])
        val songShelf = d.first("musicShelfRenderer")
        val songs = songShelf.all("musicResponsiveListItemRenderer").mapNotNull(::songRow)
            .map { it.copy(artist = it.artist.ifEmpty { name }, artistId = it.artistId.ifEmpty { id }) }
        val allSongs = (songShelf["bottomEndpoint"] ?: songShelf["title"]).first("browseId").str() ?: ""
        val shelves = mutableListOf<Shelf>()
        for (s in d.all("musicCarouselShelfRenderer")) {
            val title = txt(s["header"]["musicCarouselShelfBasicHeaderRenderer"]["title"])
            val items = s["contents"].arr().mapNotNull { tile(it["musicTwoRowItemRenderer"]) }
            if (title.isNotEmpty() && items.isNotEmpty()) shelves.add(Shelf(title, items))
        }
        return Artist(
            id, name, art(h["thumbnail"], 1080),
            txt(d.first("musicDescriptionShelfRenderer")["description"]).ifEmpty { txt(h["description"]) },
            txt(h["monthlyListenerCount"]).ifEmpty { txt(h["subscriptionButton"].first("subscriberCountText")) },
            h["startRadioButton"].first("playlistId").str() ?: "", h["playButton"].first("playlistId").str() ?: "",
            allSongs, songs, shelves,
        )
    }

    // "(Live)", "[Live at Wembley]", " - Live" in the title, or an album that is a concert; not "Live and Let Die"
    private val LIVE_TITLE = Regex("""[(\[][^)\]]*\blive\b|\s[-–—]\s[^-–—]*\blive\b""", RegexOption.IGNORE_CASE)
    private val LIVE_ALBUM = Regex("""[(\[][^)\]]*\blive\b|\blive\s+(at|in|from|on)\b|\blive$|\bunplugged\b|\bin concert\b""", RegexOption.IGNORE_CASE)
    /** a concert recording, by its title or its album's */
    fun isLive(s: Song) = LIVE_TITLE.containsMatchIn(s.title) || LIVE_ALBUM.containsMatchIn(s.album)
    /**
     * What may come unasked (radio, a mix): no videos and no concert recordings (the owner, 2026-12-12: never live,
     * unless the song isn't there otherwise; what comes unasked is other songs, so there they are just left out).
     */
    fun unasked(songs: List<Song>) = songs.filter { !it.video && !isLive(it) }

    private val VIDEO_QUEUE = Regex("OMV|UGC")
    /** a watch queue (a song's radio, an artist's radio or shuffle) as songs; live streams (no length) left out */
    fun queue(d: JsonElement?): List<Song> {
        val out = mutableListOf<Song>()
        for (p in d.all("playlistPanelVideoRenderer")) {
            val id = p["videoId"].str() ?: ""
            if (!VID_RE.matches(id) || p["lengthText"] == null) continue
            val c = credits(p["longBylineText"]["runs"].arr())
            out.add(Song(
                id, txt(p["title"]), c.artist.ifEmpty { txt(p["shortBylineText"]) }, c.artistId, c.album, c.albumId,
                secs(txt(p["lengthText"])), art(p["thumbnail"], 544), VIDEO_QUEUE.containsMatchIn(p.first("musicVideoType").str() ?: ""),
            ))
        }
        return out
    }

    /** search-box suggestions: plain text only */
    fun suggestions(d: JsonElement?): List<String> =
        d.all("searchSuggestionRenderer").map { txt(it["suggestion"]) }.filter { it.isNotEmpty() }
}
