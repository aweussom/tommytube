// The library on this phone: one JSON file, read at start, written on every change.
package org.tommytube.app

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.serialization.json.Json
import org.tommytube.core.LibraryData
import org.tommytube.core.Playlist
import org.tommytube.core.Song
import java.io.File
import java.util.concurrent.Executors

class Library(private val file: File) {
    private val json = Json { ignoreUnknownKeys = true }
    private val writer = Executors.newSingleThreadExecutor()
    /** newest first */
    var likes by mutableStateOf(emptyList<Song>())
        private set
    var playlists by mutableStateOf(emptyList<Playlist>())
        private set

    init {
        runCatching { json.decodeFromString(LibraryData.serializer(), file.readText(Charsets.UTF_8)) }
            .onSuccess { likes = it.likes; playlists = it.playlists }
    }

    // written beside the file and renamed, so a crash mid-write can't leave half a library
    private fun save() {
        val text = json.encodeToString(LibraryData.serializer(), LibraryData(likes, playlists))
        writer.execute {
            val tmp = File(file.path + ".tmp")
            tmp.writeText(text, Charsets.UTF_8)
            tmp.renameTo(file)
        }
    }

    fun liked(id: String) = likes.any { it.id == id }
    fun toggleLike(s: Song) { likes = if (liked(s.id)) likes.filter { it.id != s.id } else listOf(s) + likes; save() }

    fun create(name: String): Playlist {
        val p = Playlist("p" + System.currentTimeMillis().toString(36), name.trim())
        playlists = playlists + p
        save()
        return p
    }
    private fun change(id: String, f: (Playlist) -> Playlist) { playlists = playlists.map { if (it.id == id) f(it) else it }; save() }
    fun add(id: String, s: Song) = change(id) { p -> if (p.songs.any { it.id == s.id }) p else p.copy(songs = p.songs + s) }
    fun remove(id: String, songId: String) = change(id) { p -> p.copy(songs = p.songs.filter { it.id != songId }) }
    fun delete(id: String) { playlists = playlists.filter { it.id != id }; save() }
}
