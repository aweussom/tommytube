// The screens' view of the player: a MediaController to the service, mirrored into Compose state.
package org.tommytube.app

import android.content.ComponentName
import android.content.Context
import android.net.Uri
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
    var title by mutableStateOf("")
    var artist by mutableStateOf("")
    var art by mutableStateOf("")
    var playing by mutableStateOf(false)
    /** asked to play, and not yet (fetching the file) */
    var waiting by mutableStateOf(false)
    var error by mutableStateOf("")
    var position by mutableLongStateOf(0)
    var duration by mutableLongStateOf(0)

    fun connect(ctx: Context) {
        val f = MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync()
        future = f
        f.addListener({
            if (f.isCancelled) return@addListener
            controller = f.get().also { it.addListener(this); sync(it) }
        }, ContextCompat.getMainExecutor(ctx))
    }

    fun disconnect() {
        controller?.removeListener(this)
        controller = null
        future?.let(MediaController::releaseFuture)
        future = null
    }

    override fun onEvents(player: Player, events: Player.Events) = sync(player)

    fun sync(p: Player) {
        val m = p.mediaMetadata
        id = p.currentMediaItem?.mediaId ?: ""
        title = m.title?.toString() ?: ""
        artist = m.artist?.toString() ?: ""
        art = m.artworkUri?.toString() ?: ""
        playing = p.isPlaying
        waiting = p.playWhenReady && !p.isPlaying && p.playbackState != Player.STATE_ENDED && p.playerError == null && p.mediaItemCount > 0
        error = p.playerError?.cause?.message ?: p.playerError?.message ?: ""
        position = p.currentPosition
        duration = p.duration.coerceAtLeast(0)
    }

    /** play `songs` from the one at `index`; the rest are the queue */
    fun play(songs: List<Song>, index: Int) {
        val c = controller ?: return
        c.setMediaItems(songs.map { it.toItem() }, index, 0)
        c.prepare()
        c.play()
    }

    fun toggle() {
        val c = controller ?: return
        if (c.playerError != null) c.prepare()
        if (c.isPlaying) c.pause() else c.play()
    }

    fun next() { controller?.seekToNextMediaItem() }

}

/** a song as the player's item; the service gives it its URI */
fun Song.toItem(): MediaItem = MediaItem.Builder().setMediaId(id).setUri("tt://song/$id").setMediaMetadata(
    MediaMetadata.Builder().setTitle(title).setArtist(artist).setAlbumTitle(album)
        .setArtworkUri(if (art.isEmpty()) null else Uri.parse(art)).build(),
).build()
