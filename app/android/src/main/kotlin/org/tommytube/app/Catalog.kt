// The catalogue: home, the genres and every checked playlist with its songs, gathered by the server (catalog.js
// in the repository) and kept here in a database of the phone's own, so browsing needs no server and no network.
package org.tommytube.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject
import org.tommytube.core.Card
import org.tommytube.core.Collection
import org.tommytube.core.Family
import org.tommytube.core.Page
import org.tommytube.core.Song
import org.tommytube.core.arr
import org.tommytube.core.get
import org.tommytube.core.num
import org.tommytube.core.str
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.zip.GZIPInputStream

class Catalog(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
    private val helper = object : SQLiteOpenHelper(context, "catalog.db", null, 3) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE page (key TEXT PRIMARY KEY, json TEXT NOT NULL)")
            db.execSQL("CREATE TABLE list (id TEXT PRIMARY KEY, title TEXT, sub TEXT, info TEXT, arts TEXT, songs TEXT, missing TEXT)")
            db.execSQL("CREATE TABLE song (n INTEGER PRIMARY KEY, id TEXT, title TEXT, artist TEXT, artistId TEXT, album TEXT, albumId TEXT, len INTEGER, art TEXT)")
            db.execSQL("CREATE INDEX song_artist ON song (artistId)")
            // which playlists a song is in: what the suggestions are made from
            db.execSQL("CREATE TABLE member (n INTEGER, list TEXT)")
            db.execSQL("CREATE INDEX member_n ON member (n)")
        }
        // the catalogue is a copy: a new layout starts empty and the file is read in again
        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
            for (t in listOf("page", "list", "song", "member")) db.execSQL("DROP TABLE IF EXISTS $t")
            onCreate(db)
            prefs.edit().clear().apply()
        }
    }

    /** when the catalogue here was made (0: there is none); the screens read again when it changes */
    var at by mutableLongStateOf(prefs.getLong("at", 0))
        private set

    /** the catalogue that came with the app (assets/catalog.ndjson.gz), read in when it is newer than the one here */
    fun importAsset(context: Context) {
        // The build tools unpack a .gz asset and drop the ending: the file in the APK is catalog.ndjson. (Found
        // 2026-12-13: the catalogue in the app had never been read, the phone had only the fetched one.)
        val name = "catalog.ndjson"
        if (context.assets.list("")?.contains(name) != true) return
        val made = context.assets.open(name).use { it.bufferedReader(Charsets.UTF_8).readLine() }
            ?.let { json.parseToJsonElement(it)["at"].num()?.toLong() } ?: return
        if (made <= prefs.getLong("at", 0)) return
        val t0 = System.currentTimeMillis()
        val n = context.assets.open(name).use { import(it, packed = false) }
        android.util.Log.i("tt", "catalog: the app's own, $n lines in ${System.currentTimeMillis() - t0} ms")
    }

    /**
     * A newer catalogue from where it is published (`base`/catalog.json says when it was made, how big it is and
     * its SHA-256; `base`/catalog.ndjson.gz is fetched only when that is newer than the one here). Asked for at
     * most every six hours. The file is checked against the sum before anything here is replaced.
     */
    fun refresh(client: OkHttpClient, base: String, tmp: File) {
        if (System.currentTimeMillis() - prefs.getLong("asked", 0) < 6 * 3600_000L) return
        val info = client.newCall(Request.Builder().url("$base/catalog.json").build()).execute().use {
            if (it.code != 200) throw java.io.IOException("catalog.json: ${it.code}")
            json.parseToJsonElement(it.body.string())
        }
        prefs.edit().putLong("asked", System.currentTimeMillis()).apply()
        if ((info["at"].num()?.toLong() ?: 0) <= prefs.getLong("at", 0)) return
        val t0 = System.currentTimeMillis()
        try {
            val sum = MessageDigest.getInstance("SHA-256")
            client.newCall(Request.Builder().url("$base/catalog.ndjson.gz").build()).execute().use { r ->
                if (r.code != 200) throw java.io.IOException("catalog.ndjson.gz: ${r.code}")
                tmp.outputStream().use { out ->
                    val buf = ByteArray(1 shl 16)
                    val body = r.body.byteStream()
                    while (true) { val n = body.read(buf); if (n < 0) break; sum.update(buf, 0, n); out.write(buf, 0, n) }
                }
            }
            val hex = sum.digest().joinToString("") { "%02x".format(it) }
            if (hex != info["sha256"].str() || tmp.length() != info["bytes"].num()?.toLong()) throw java.io.IOException("the fetched catalogue isn't the one announced")
            val n = tmp.inputStream().use(::import)
            android.util.Log.i("tt", "catalog: fetched, $n lines, ${tmp.length() / 1024} KB in ${System.currentTimeMillis() - t0} ms")
        } finally {
            tmp.delete()
        }
    }

    /** read a catalogue file in, if it isn't the one already here */
    fun importIfNew(file: File) {
        if (!file.exists()) return
        val mark = "${file.length()}:${file.lastModified()}"
        if (prefs.getString("file", "") == mark) return
        val t0 = System.currentTimeMillis()
        val n = file.inputStream().use(::import)
        prefs.edit().putString("file", mark).apply()
        android.util.Log.i("tt", "catalog: $n lines in ${System.currentTimeMillis() - t0} ms")
    }

    /** replace the catalogue with the one in `gz` (catalog.ndjson.gz): all of it, or nothing */
    fun import(gz: InputStream, packed: Boolean = true): Int {
        val db = helper.writableDatabase
        var lines = 0
        var made = 0L
        db.beginTransaction()
        try {
            for (t in listOf("page", "list", "song", "member")) db.delete(t, null, null)
            var n = 0L
            val v = ContentValues()
            (if (packed) GZIPInputStream(gz, 1 shl 16) else gz).bufferedReader(Charsets.UTF_8).forEachLine { line ->
                if (line.isEmpty()) return@forEachLine
                val e = json.parseToJsonElement(line)
                v.clear()
                when {
                    lines == 0 -> {
                        made = e["at"].num()?.toLong() ?: 0
                        val put = { key: String, text: String -> v.clear(); v.put("key", key); v.put("json", text); db.insert("page", null, v) }
                        put("home", e["home"].toString())
                        put("families", e["families"].toString())
                        for ((id, page) in e["genres"] as? JsonObject ?: JsonObject(emptyMap())) put("genre:$id", page.toString())
                    }
                    e is JsonObject -> {
                        for (k in listOf("id", "title", "sub", "info")) v.put(k, e[k].str() ?: "")
                        v.put("arts", e["arts"].toString()); v.put("songs", e["songs"].toString())
                        v.put("missing", (e["missing"] ?: JsonArray(emptyList())).toString())
                        db.insert("list", null, v)
                        val id = e["id"].str() ?: ""
                        for (s in e["songs"].arr().mapNotNull { it.num()?.toLong() }.distinct()) { v.clear(); v.put("n", s); v.put("list", id); db.insert("member", null, v) }
                    }
                    e is JsonArray -> {
                        v.put("n", n++)
                        listOf("id", "title", "artist", "artistId", "album", "albumId").forEachIndexed { i, k -> v.put(k, e[i].str() ?: "") }
                        v.put("len", e[6].num()?.toInt() ?: 0); v.put("art", e[7].str() ?: "")
                        db.insert("song", null, v)
                    }
                }
                lines++
            }
            db.setTransactionSuccessful()
        } finally {
            db.endTransaction()
        }
        prefs.edit().putLong("at", made).apply()
        at = made
        return lines
    }

    private fun text(sql: String, vararg args: String): String? =
        helper.readableDatabase.rawQuery(sql, args).use { if (it.moveToFirst()) it.getString(0) else null }

    fun home(): Page? = text("SELECT json FROM page WHERE key = 'home'")?.let { json.decodeFromString(Page.serializer(), it) }
    fun genre(id: String): Page? = text("SELECT json FROM page WHERE key = ?", "genre:$id")?.let { json.decodeFromString(Page.serializer(), it) }
    fun families(): List<Family> = text("SELECT json FROM page WHERE key = 'families'")?.let { json.decodeFromString(ListSerializer(Family.serializer()), it) } ?: emptyList()

    /** the playlists with most songs by these artists (artist id -> weight), best first, as cards */
    fun listsWith(artists: Map<String, Int>, limit: Int = 12): List<Card> {
        if (artists.isEmpty()) return emptyList()
        val top = artists.entries.sortedByDescending { it.value }.take(30)
        val score = "SUM(CASE s.artistId ${top.joinToString(" ") { "WHEN ? THEN ${it.value}" }} END)"
        val ids = top.map { it.key }
        val sql = "SELECT l.id, l.title, l.sub, l.arts FROM member m JOIN song s ON s.n = m.n JOIN list l ON l.id = m.list " +
            "WHERE s.artistId IN (${ids.joinToString(",") { "?" }}) GROUP BY m.list HAVING COUNT(DISTINCT s.artistId) >= ? ORDER BY $score DESC LIMIT $limit"
        // a playlist must hold at least two of the artists, when there are that many to go by
        return helper.readableDatabase.rawQuery(sql, (ids + (if (ids.size >= 2) "2" else "1") + ids).toTypedArray()).use { c ->
            buildList { while (c.moveToNext()) add(Card(c.getString(0), "playlist", c.getString(1), c.getString(2), arts = json.decodeFromString(ListSerializer(String.serializer()), c.getString(3)))) }
        }
    }

    private fun songsOf(sql: String, args: List<String>): List<Song> = helper.readableDatabase.rawQuery(sql, args.toTypedArray()).use { s ->
        buildList { while (s.moveToNext()) add(Song(s.getString(0), s.getString(1), s.getString(2), s.getString(3), s.getString(4), s.getString(5), s.getInt(6), s.getString(7))) }
    }

    /** songs by this artist, at random */
    fun songsBy(artistId: String, limit: Int): List<Song> =
        songsOf("SELECT id, title, artist, artistId, album, albumId, len, art FROM song WHERE artistId = ? ORDER BY RANDOM() LIMIT $limit", listOf(artistId))

    /** songs by other artists, at random, from the playlists that hold most of these (artist id -> weight) */
    fun songsNear(artists: Map<String, Int>, limit: Int): List<Song> {
        val lists = listsWith(artists, 8).map { it.id }
        if (lists.isEmpty()) return emptyList()
        val own = artists.keys.take(200)
        return songsOf("SELECT s.id, s.title, s.artist, s.artistId, s.album, s.albumId, s.len, s.art FROM member m JOIN song s ON s.n = m.n " +
            "WHERE m.list IN (${lists.joinToString(",") { "?" }}) AND s.artistId NOT IN (${own.joinToString(",") { "?" }}) GROUP BY s.id ORDER BY RANDOM() LIMIT $limit", lists + own)
    }

    // playlist id -> the genres whose page shows it, as (name, rank); read once per catalogue.
    // rank: 0 a kind of music, 1 a mood or "Hits" or film music (where a song is used), 2 a decade or season
    private var genresAt = -1L
    private var genresOf = emptyMap<String, List<Pair<String, Int>>>()
    private fun listGenres(): Map<String, List<Pair<String, Int>>> {
        if (genresAt == at) return genresOf
        val map = HashMap<String, MutableList<Pair<String, Int>>>()
        helper.readableDatabase.rawQuery("SELECT json FROM page WHERE key LIKE 'genre:%'", null).use { c ->
            while (c.moveToNext()) {
                val p = json.parseToJsonElement(c.getString(0))
                val family = p["family"].str()
                val rank = if (family == "time") 2 else if (family == "moods" || family == "sing" || p["id"].str() in setOf("hits", "soundtracks")) 1 else 0
                val g = (p["name"].str() ?: continue) to rank
                for (shelf in p["shelves"].arr()) for (card in shelf["items"].arr()) card["id"].str()?.let { map.getOrPut(it) { mutableListOf() }.add(g) }
            }
        }
        genresOf = map; genresAt = at
        return map
    }

    /**
     * The genre a song is most at home in ("Classic Rock" for Bohemian Rhapsody), or "": the genre whose playlists
     * hold the song most often, else the one holding its artist most often. A kind of music before a mood
     * ("Commute"), a mood before a decade.
     */
    fun genreOf(s: Song): String {
        val genres = listGenres()
        fun vote(where: String, arg: String): String {
            val votes = HashMap<Pair<String, Int>, Int>()
            helper.readableDatabase.rawQuery("SELECT DISTINCT m.list FROM member m JOIN song s ON s.n = m.n WHERE $where", arrayOf(arg)).use { c ->
                while (c.moveToNext()) for (g in genres[c.getString(0)] ?: emptyList()) votes[g] = (votes[g] ?: 0) + 1
            }
            return votes.entries.sortedWith(compareBy({ it.key.second }, { -it.value })).firstOrNull()?.key?.first ?: ""
        }
        return vote("s.id = ?", s.id).ifEmpty { if (s.artistId.isEmpty()) "" else vote("s.artistId = ?", s.artistId) }
    }

    /** every playlist as a card, with its description (for the search index) */
    fun allLists(): List<Pair<Card, String>> =
        helper.readableDatabase.rawQuery("SELECT id, title, sub, arts, info FROM list", null).use { c ->
            buildList { while (c.moveToNext()) add(Card(c.getString(0), "playlist", c.getString(1), c.getString(2), arts = json.decodeFromString(ListSerializer(String.serializer()), c.getString(3))) to c.getString(4)) }
        }

    /** every song with the titles of the playlists it is on (for the search index), in the order of `n` */
    fun eachSong(f: (n: Int, title: String, artist: String, artistId: String, album: String, lists: String) -> Unit) {
        val db = helper.readableDatabase
        db.rawQuery("SELECT m.n, l.title FROM member m JOIN list l ON l.id = m.list ORDER BY m.n", null).use { on ->
            var more = on.moveToFirst()
            db.rawQuery("SELECT n, title, artist, artistId, album FROM song ORDER BY n", null).use { s ->
                val lists = StringBuilder()
                while (s.moveToNext()) {
                    val n = s.getInt(0)
                    lists.setLength(0)
                    while (more && on.getInt(0) <= n) { if (on.getInt(0) == n) lists.append(on.getString(1)).append(' '); more = on.moveToNext() }
                    f(n, s.getString(1), s.getString(2), s.getString(3), s.getString(4), lists.toString())
                }
            }
        }
    }

    /** these songs, in the order asked for */
    fun songs(ns: List<Int>): List<Song> {
        if (ns.isEmpty()) return emptyList()
        val by = HashMap<Int, Song>()
        helper.readableDatabase.rawQuery("SELECT n, id, title, artist, artistId, album, albumId, len, art FROM song WHERE n IN (${ns.joinToString(",")})", null).use { s ->
            while (s.moveToNext()) by[s.getInt(0)] = Song(s.getString(1), s.getString(2), s.getString(3), s.getString(4), s.getString(5), s.getString(6), s.getInt(7), s.getString(8))
        }
        return ns.mapNotNull(by::get)
    }

    /** a playlist with its songs, and its four covers */
    /** …and the songs it leaves out (artist, title): not found on YouTube Music as the same recording */
    fun list(id: String): Triple<Collection, List<String>, List<List<String>>>? {
        val db = helper.readableDatabase
        return db.rawQuery("SELECT title, sub, info, arts, songs, missing FROM list WHERE id = ?", arrayOf(id)).use { c ->
            if (!c.moveToFirst()) return null
            val arts = json.decodeFromString(ListSerializer(String.serializer()), c.getString(3))
            val ns = json.decodeFromString(ListSerializer(Long.serializer()), c.getString(4))
            val by = HashMap<Long, Song>()
            for (part in ns.distinct().chunked(500)) {
                db.rawQuery("SELECT n, id, title, artist, artistId, album, albumId, len, art FROM song WHERE n IN (${part.joinToString(",")})", null).use { s ->
                    while (s.moveToNext()) by[s.getLong(0)] = Song(s.getString(1), s.getString(2), s.getString(3), s.getString(4), s.getString(5), s.getString(6), s.getInt(7), s.getString(8))
                }
            }
            Collection(id, c.getString(0), "playlist", c.getString(1), c.getString(2), "", "", arts.firstOrNull() ?: "", ns.mapNotNull(by::get)).let {
                Triple(it, arts, runCatching { json.decodeFromString(ListSerializer(ListSerializer(String.serializer())), c.getString(5) ?: "[]") }.getOrDefault(emptyList()))
            }
        }
    }
}
