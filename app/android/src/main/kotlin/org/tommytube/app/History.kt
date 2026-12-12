// What has been played on this phone, kept on this phone: for "Recently played" and for what Home suggests.
package org.tommytube.app

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import org.tommytube.core.Song

class History(context: Context) {
    private val helper = object : SQLiteOpenHelper(context, "history.db", null, 1) {
        override fun onCreate(db: SQLiteDatabase) {
            db.execSQL("CREATE TABLE play (at INTEGER, id TEXT, title TEXT, artist TEXT, artistId TEXT, album TEXT, albumId TEXT, len INTEGER, art TEXT)")
            db.execSQL("CREATE INDEX play_at ON play (at)")
        }
        override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {}
    }

    /** goes up with every play, so a screen showing the history reads it again */
    var plays by mutableIntStateOf(0)
        private set

    fun add(s: Song) {
        val v = ContentValues()
        v.put("at", System.currentTimeMillis()); v.put("id", s.id); v.put("title", s.title); v.put("artist", s.artist); v.put("artistId", s.artistId)
        v.put("album", s.album); v.put("albumId", s.albumId); v.put("len", s.len); v.put("art", s.art)
        helper.writableDatabase.insert("play", null, v)
        plays++
    }

    /** the last songs played, newest first, each once */
    fun recent(limit: Int = 20): List<Song> =
        helper.readableDatabase.rawQuery("SELECT id, title, artist, artistId, album, albumId, len, art, MAX(at) AS last FROM play GROUP BY id ORDER BY last DESC LIMIT $limit", null).use { c ->
            buildList { while (c.moveToNext()) add(Song(c.getString(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getString(5), c.getInt(6), c.getString(7))) }
        }

    /** artist id -> plays in the last 90 days */
    fun artists(): Map<String, Int> =
        helper.readableDatabase.rawQuery("SELECT artistId, COUNT(*) FROM play WHERE artistId != '' AND at > ? GROUP BY artistId", arrayOf((System.currentTimeMillis() - 90L * 86400_000).toString())).use { c ->
            buildMap { while (c.moveToNext()) put(c.getString(0), c.getInt(1)) }
        }
}
