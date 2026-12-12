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
import java.util.zip.GZIPInputStream

class Catalog(context: Context) {
    private val json = Json { ignoreUnknownKeys = true }
    private val prefs = context.getSharedPreferences("catalog", Context.MODE_PRIVATE)
    private val helper = object : SQLiteOpenHelper(context, "catalog.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE page (key TEXT PRIMARY KEY, json TEXT NOT NULL)")
            db.execSQL("CREATE TABLE list (id TEXT PRIMARY KEY, title TEXT, sub TEXT, info TEXT, arts TEXT, songs TEXT)")
            db.execSQL("CREATE TABLE song (n INTEGER PRIMARY KEY, id TEXT, title TEXT, artist TEXT, artistId TEXT, album TEXT, albumId TEXT, len INTEGER, art TEXT)")
        }
        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}
    }

    /** when the catalogue here was made (0: there is none); the screens read again when it changes */
    var at by mutableLongStateOf(prefs.getLong("at", 0))
        private set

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
    fun import(gz: InputStream): Int {
        val db = helper.writableDatabase
        var lines = 0
        var made = 0L
        db.beginTransaction()
        try {
            for (t in listOf("page", "list", "song")) db.delete(t, null, null)
            var n = 0L
            val v = ContentValues()
            GZIPInputStream(gz, 1 shl 16).bufferedReader(Charsets.UTF_8).forEachLine { line ->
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
                        db.insert("list", null, v)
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

    /** a playlist with its songs, and its four covers */
    fun list(id: String): Pair<Collection, List<String>>? {
        val db = helper.readableDatabase
        return db.rawQuery("SELECT title, sub, info, arts, songs FROM list WHERE id = ?", arrayOf(id)).use { c ->
            if (!c.moveToFirst()) return null
            val arts = json.decodeFromString(ListSerializer(String.serializer()), c.getString(3))
            val ns = json.decodeFromString(ListSerializer(Long.serializer()), c.getString(4))
            val by = HashMap<Long, Song>()
            for (part in ns.distinct().chunked(500)) {
                db.rawQuery("SELECT n, id, title, artist, artistId, album, albumId, len, art FROM song WHERE n IN (${part.joinToString(",")})", null).use { s ->
                    while (s.moveToNext()) by[s.getLong(0)] = Song(s.getString(1), s.getString(2), s.getString(3), s.getString(4), s.getString(5), s.getString(6), s.getInt(7), s.getString(8))
                }
            }
            Collection(id, c.getString(0), "playlist", c.getString(1), c.getString(2), "", "", arts.firstOrNull() ?: "", ns.mapNotNull(by::get)) to arts
        }
    }
}
