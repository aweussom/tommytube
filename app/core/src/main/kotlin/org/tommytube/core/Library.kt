// What a listener keeps: liked songs and their own playlists.
package org.tommytube.core

import kotlinx.serialization.Serializable

@Serializable
data class Playlist(val id: String, val name: String, val songs: List<Song> = emptyList())

@Serializable
data class LibraryData(val likes: List<Song> = emptyList(), val playlists: List<Playlist> = emptyList())
