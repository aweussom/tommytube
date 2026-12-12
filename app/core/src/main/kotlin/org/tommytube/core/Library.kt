// What a listener keeps: liked songs, their own playlists, and the songs they never want to hear (dislikes).
package org.tommytube.core

import kotlinx.serialization.Serializable

@Serializable
data class Playlist(val id: String, val name: String, val songs: List<Song> = emptyList())

@Serializable
data class LibraryData(val likes: List<Song> = emptyList(), val playlists: List<Playlist> = emptyList(), val dislikes: List<Song> = emptyList())
