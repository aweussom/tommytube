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
import androidx.media3.common.ForwardingPlayer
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
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.tommytube.core.Music
import org.tommytube.core.Song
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
    // What would follow the last song is fetched while it plays. After a list played round, and when the player has
    // been left untouched, it isn't added to the queue but kept here: the music stops, and Play (on the lock screen,
    // a headset, the app) starts it. Kept ready so that Play needs nothing but the player.
    private var spare: List<Song>? = null
    private var holding = false // the last song's radio is kept back
    private var offer = false // the queue has ended, and Play starts the radio
    private lateinit var player: ExoPlayer

    /** what follows these songs: a list's mix (Mix), or YouTube Music's radio from the last song */
    private suspend fun following(songs: List<Song>, list: Boolean): List<Song>? {
        val app = application as App
        val mix = if (list) withContext(Dispatchers.IO) { runCatching { Mix.from(songs, app.catalog) }.getOrDefault(emptyList()) } else emptyList()
        if (mix.size >= Mix.ENOUGH) return mix
        // too little in the catalogue: YouTube Music's radio, for a list from a song by the artist it has most of
        val top = Mix.weights(songs).maxByOrNull { it.value }?.key
        val seed = (if (list) songs.filter { it.artistId == top }.randomOrNull() else null) ?: songs.last()
        return try { mix + Music.unasked(app.yt.radio(seed.id)) } catch (e: Exception) { mix.ifEmpty { null } }
    }

    private fun queue() = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).toSong() }

    private fun add(more: List<Song>, start: Boolean) {
        val have = queue().mapTo(HashSet()) { it.id }
        val n = player.mediaItemCount
        val lib = (application as App).library
        player.addMediaItems(more.filter { have.add(it.id) && !lib.disliked(it.id) }.map { it.toItem() })
        if (start && player.mediaItemCount > n) { player.seekTo(n, 0); player.prepare(); player.play() }
    }

    /** Play after the queue ended by itself: the radio that was kept back */
    private fun go() {
        val list = player.currentMediaItem?.mediaMetadata?.extras?.getBoolean("list") == true
        val ready = spare
        offer = false; holding = false; spare = null
        Ask.clear()
        touched = SystemClock.elapsedRealtime()
        val songs = queue()
        scope.launch { (ready ?: following(songs, list))?.let { add(it, true) } }
    }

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
        player = ExoPlayer.Builder(this)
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
            override fun onIsPlayingChanged(isPlaying: Boolean) { if (isPlaying) { skipped = 0; Ask.clear() } }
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
                if (!holding) return
                val list = last.mediaMetadata.extras?.getBoolean("list") == true
                // the radio kept back is ready: the player moves to its first song and waits there, so the lock screen
                // shows what Play will start
                val ready = spare
                if (ready != null) {
                    val n = player.mediaItemCount
                    player.pause()
                    add(ready, false)
                    spare = null; holding = false
                    if (player.mediaItemCount > n) {
                        player.seekTo(n, 0)
                        // after the move's own events (the new song's arrival clears any question)
                        scope.launch { if (!player.isPlaying) Ask.put(if (list) "The list has played through. Play starts its radio." else "Still listening? Play goes on.", if (list) "Start radio" else "Keep playing") { player.play() } }
                        return
                    }
                }
                // it isn't: Play fetches it (go)
                offer = true
                if (list) Ask.put("The list has played through. Play starts its radio.", "Start radio", ::go)
                else Ask.put("Still listening? Play goes on.", "Keep playing", ::go)
            }
            // the listener did something: pressed play or pause, skipped, started something else
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_USER_REQUEST) touched = SystemClock.elapsedRealtime()
            }
            // the last song of the queue has started: what follows is fetched, and added behind it so the music
            // doesn't stop, or kept back (spare)
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                val id = item?.mediaId ?: return
                Ask.clear(); offer = false
                // a disliked song is passed by when the queue comes to it (not when it was picked itself)
                if (reason != Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED && player.hasNextMediaItem() && (application as App).library.disliked(id)) {
                    player.seekToNextMediaItem()
                    return
                }
                if (reason == Player.MEDIA_ITEM_TRANSITION_REASON_SEEK || reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED) touched = SystemClock.elapsedRealtime()
                if (player.hasNextMediaItem()) { radioFor = ""; spare = null; holding = false; return }
                if (id == radioFor) return
                radioFor = id; spare = null
                // the last of a list played round: it stops there (PlayerUi.play)
                val list = item.mediaMetadata.extras?.getBoolean("list") == true
                holding = list || SystemClock.elapsedRealtime() - touched > UNTOUCHED
                val songs = queue()
                scope.launch {
                    val more = following(songs, list)
                    if (player.currentMediaItem?.mediaId != id || player.hasNextMediaItem()) return@launch
                    if (more == null) radioFor = "" else if (!holding) add(more, false) else {
                        spare = more
                        // the first of them is fetched now, so Play has it at once
                        val first = more.firstOrNull { s -> songs.none { it.id == s.id } } ?: return@launch
                        withContext(Dispatchers.IO) { runCatching { (application as App).songs.file(first.id) } }
                    }
                }
            }
        })
        // Play when the queue has ended by itself starts the radio; a seek then means this song again, not that
        val front = object : ForwardingPlayer(player) {
            override fun play() { if (offer) go() else super.play() }
            override fun setPlayWhenReady(playWhenReady: Boolean) { if (playWhenReady && offer) go() else super.setPlayWhenReady(playWhenReady) }
            override fun seekTo(positionMs: Long) { offer = false; Ask.clear(); super.seekTo(positionMs) }
            override fun seekTo(mediaItemIndex: Int, positionMs: Long) { offer = false; Ask.clear(); super.seekTo(mediaItemIndex, positionMs) }
        }
        val open = PendingIntent.getActivity(this, 0, packageManager.getLaunchIntentForPackage(packageName), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, front).setSessionActivity(open).setCallback(object : MediaSession.Callback {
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
