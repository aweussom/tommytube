// What a listener keeps: liked songs, their own playlists, and the songs they never want to hear (dislikes).
package org.tommytube.core

import kotlinx.serialization.Serializable

@Serializable
data class Playlist(val id: String, val name: String, val songs: List<Song> = emptyList())

@Serializable
data class LibraryData(val likes: List<Song> = emptyList(), val playlists: List<Playlist> = emptyList(), val dislikes: List<Song> = emptyList())

/** a download (the app's Downloads). id: "liked", "mine/<playlist id>", a catalogue playlist's id, or an album's. songs: as they were when last seen */
@Serializable
data class Kept(val id: String, val title: String, val songs: List<Song> = emptyList())
