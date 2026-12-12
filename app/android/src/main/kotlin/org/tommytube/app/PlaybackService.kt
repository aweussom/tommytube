// The player. It lives in a service of its own, so the music goes on with the screen locked or the app swiped
// away, and everything that has to happen then happens here: the queue is the player's own playlist, and a song
// in it is "tt://song/<video id>", which is turned into a file (fetched if need be) when the player gets to it.
// The player reads ahead into the next song, so that one is fetched while this one plays.
package org.tommytube.app

import android.app.PendingIntent
import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import java.io.IOException

@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null
    private var skipped = 0 // songs skipped in a row because they wouldn't play
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var radioFor = "" // the song the queue was last extended from
    // Radio doesn't go on for ever by itself: when the listener hasn't touched the player for this long, the queue
    // is no longer extended, and when it ends they are asked whether they're still there (Ask).
    private val UNTOUCHED = 3 * 3600_000L
    private var touched = SystemClock.elapsedRealtime()
    private var held = false // the queue wasn't extended, for that reason

    override fun onCreate() {
        super.onCreate()
        val songs = (application as App).songs
        // runs on the player's loading thread, which may wait
        val files = ResolvingDataSource.Factory(DefaultDataSource.Factory(this)) { spec ->
            if (spec.uri.scheme != "tt") return@Factory spec
            try {
                spec.withUri(Uri.fromFile(runBlocking { songs.file(spec.uri.lastPathSegment!!) }))
            } catch (e: IOException) {
                throw e
            } catch (e: Exception) {
                throw IOException(e.message, e)
            }
        }
        val player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(DefaultMediaSourceFactory(files))
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true) // headphones pulled out: pause
            .setWakeMode(C.WAKE_MODE_NETWORK)
            .build()
        player.addListener(object : Player.Listener {
            // a song that won't play (gone from YouTube, no network) must not stop the queue: on to the next, a few times
            override fun onPlayerError(error: PlaybackException) {
                if (skipped++ < 3 && player.hasNextMediaItem()) {
                    player.seekToNextMediaItem()
                    player.prepare()
                    player.play()
                }
            }
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) skipped = 0 }
            // a song left after half a minute or more was listened to: into the history
            override fun onPositionDiscontinuity(old: Player.PositionInfo, new: Player.PositionInfo, reason: Int) {
                val item = old.mediaItem ?: return
                if (old.mediaItemIndex != new.mediaItemIndex && old.positionMs >= 30_000) (application as App).history.add(item.toSong())
            }
            override fun onPlaybackStateChanged(state: Int) {
                if (state != Player.STATE_ENDED) return
                val last = player.currentMediaItem ?: return
                (application as App).history.add(last.toSong())
                // the end of the queue: a list has played its round, or radio was left to run out
                val list = last.mediaMetadata.extras?.getBoolean("list") == true
                if (!list && !held) return
                fun radio() {
                    touched = SystemClock.elapsedRealtime(); held = false
                    scope.launch {
                        val more = try { (application as App).yt.radio(last.mediaId) } catch (e: Exception) { return@launch }
                        val have = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
                        val n = player.mediaItemCount
                        player.addMediaItems(more.filter { it.id !in have }.map { it.toItem() })
                        if (player.mediaItemCount > n) { player.seekTo(n, 0); player.prepare(); player.play() }
                    }
                }
                if (list) Ask.put("The list has played through.", "Start radio", ::radio) else Ask.put("Still listening?", "Keep playing", ::radio)
                val asked = Ask.until
                scope.launch { delay(Ask.SECONDS * 1000L); if (Ask.until == asked) Ask.clear() }
            }
            // the listener did something: pressed play or pause, skipped, started something else
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) touched = SystemClock.elapsedRealtime()
            }
            // the last song of the queue has started: its radio is added behind it, so the music doesn't stop
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                val id = item?.mediaId ?: return
                Ask.clear()
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) {
                    touched = SystemClock.elapsedRealtime(); held = false
                }
                // the last of a list played round: it stops there (PlayerUi.play)
                if (player.hasNextMediaItem() || id == radioFor || item.mediaMetadata.extras?.getBoolean("list") == true) return
                if (SystemClock.elapsedRealtime() - touched > UNTOUCHED) { held = true; return }
                radioFor = id
                scope.launch {
                    val more = try { (application as App).yt.radio(id) } catch (e: Exception) { radioFor = ""; return@launch }
                    val have = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }.toSet()
                    if (player.currentMediaItem?.mediaId == id) player.addMediaItems(more.filter { it.id !in have }.map { it.toItem() })
                }
            }
        })
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player).setSessionActivity(open).setCallback(object : MediaSession.Callback {
            // a controller's items arrive without their URI: every song's is made from its id
            override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                Futures.immediateFuture(items.map { it.buildUpon().setUri("tt://song/${it.mediaId}").build() }.toMutableList())
        }).build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

    // swiped away: go on if it is playing, else stop
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
    }

    override fun onDestroy() {
        scope.cancel()
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
