// The screens' view of the player: a MediaController to the service, mirrored into Compose state.
package org.tommytube.app

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import org.tommytube.core.Song

class PlayerUi : Player.Listener {
    private var future: ListenableFuture<MediaController>? = null
    var controller: MediaController? by mutableStateOf(null)
        private set
    var id by mutableStateOf("")
    /** the queue as songs, and where in it the player is */
    var queue by mutableStateOf(emptyList<Song>())
    var index by mutableStateOf(0)
    var title by mutableStateOf("")
    var artist by mutableStateOf("")
    var art by mutableStateOf("")
    var playing by mutableStateOf(false)
    /** asked to play, and not yet (fetching the file) */
    var waiting by mutableStateOf(false)
    var error by mutableStateOf("")
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)
    /** Player.REPEAT_MODE_OFF, _ALL (the queue round and round) or _ONE (this song) */
    var repeat by mutableStateOf(Player.REPEAT_MODE_OFF)

    fun connect(ctx: Context) {
        val f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({
            if (f.isCancelled) return@addListener
            controller = f.get().also { it.addListener(this); queue = songsOf(it); sync(it) }
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun disconnect() {
        controller?.removeListener(this)
        controller = null
        future?.let(MediaController::releaseFuture)
        future = null
    }

    override fun onEvents(player: Player, events: Player.Events) {
        if (events.contains(Player.EVENT_TIMELINE_CHANGED)) queue = songsOf(player)
        sync(player)
    }

    private fun songsOf(p: Player) = (0 until p.mediaItemCount).map { p.getMediaItemAt(it).toSong() }
    val song: Song? get() = queue.getOrNull(index)

    fun sync(p: Player) {
        val m = p.mediaMetadata
        id = p.currentMediaItem?.mediaId ?: ""
        index = p.currentMediaItemIndex
        title = m.title?.toString() ?: ""
        artist = m.artist?.toString() ?: ""
        art = m.artworkUri?.toString() ?: ""
        playing = p.isPlaying
        waiting = p.playWhenReady && !p.isPlaying && p.playbackState != Player.STATE_ENDED && p.playerError == null && p.mediaItemCount > 0
        error = p.playerError?.cause?.message ?: p.playerError?.message ?: ""
        position = p.currentPosition
        duration = p.duration.coerceAtLeast(0)
        repeat = p.repeatMode
    }

    /** play `songs` from the one at `index`; the rest are the queue */
    /**
     * Play these from the one at `index`. round (a playlist, an album): on to the bottom, then from the top down
     * to the song before the one started on, and stop there; else (search hits) radio goes on after the last.
     */
    fun play(songs: List<Song>, index: Int, round: Boolean = true) {
        val c = controller ?: return
        if (round) c.setMediaItems((songs.drop(index) + songs.take(index)).map { it.toItem(true) }, 0, 0)
        else c.setMediaItems(songs.map { it.toItem() }, index, 0)
        c.prepare()
        c.play()
    }

    fun toggle() {
        val c = controller ?: return
        if (c.playerError != null) c.prepare()
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }
    /** off, the whole queue, this song, off… */
    fun cycleRepeat() { controller?.run { repeatMode = when (repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF } } }
    /** the start of this song, or the song before when it has only just begun */
    fun previous() { controller?.seekToPrevious() }
    fun seekTo(ms: Long) { controller?.seekTo(ms); position = ms }
    fun jump(i: Int) { controller?.run { seekTo(i, 0); prepare(); play() } }
    fun playNext(s: Song) { controller?.run { if (mediaItemCount == 0) play(listOf(s), 0) else addMediaItem(currentMediaItemIndex + 1, s.toItem()) } }
    fun enqueue(s: Song) { controller?.run { if (mediaItemCount == 0) play(listOf(s), 0) else addMediaItem(s.toItem()) } }

    /** a song's radio as the queue. If the song is the one playing it plays on, and only what follows changes. */
    fun radio(s: Song, songs: List<Song>) {
        val c = controller ?: return
        val rest = songs.filter { it.id != s.id }
        if (c.currentMediaItem?.mediaId == s.id && c.playerError == null) {
            if (c.currentMediaItemIndex + 1 < c.mediaItemCount) c.removeMediaItems(c.currentMediaItemIndex + 1, c.mediaItemCount)
            if (c.currentMediaItemIndex > 0) c.removeMediaItems(0, c.currentMediaItemIndex)
            c.addMediaItems(rest.map { it.toItem() })
        } else play(listOf(s) + rest, 0, round = false)
    }

}

fun MediaItem.toSong(): Song {
    val m = mediaMetadata
    val x = m.extras
    return Song(mediaId, m.title?.toString() ?: "", m.artist?.toString() ?: "", x?.getString("artistId") ?: "",
        m.albumTitle?.toString() ?: "", x?.getString("albumId") ?: "", x?.getInt("len") ?: 0, m.artworkUri?.toString() ?: "")
}

/** a song as the player's item; the service gives it its URI. list: one of a list played round, no radio after it */
fun Song.toItem(list: Boolean = false): MediaItem = MediaItem.Builder().setMediaId(id).setUri("tt://song/$id").setMediaMetadata(
    MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
        .setArtworkUri(if (art.isEmpty()) null else Uri.parse(art))
        .setExtras(Bundle().apply { putString("artistId", artistId); putString("albumId", albumId); putInt("len", len); putBoolean("list", list) }).build(),
).build()
