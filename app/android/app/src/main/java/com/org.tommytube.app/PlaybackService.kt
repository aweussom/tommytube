package org.tommytube.app

import android.app.PendingIntent
import android.content.Intent
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * The music itself: Android's own player (Media3 ExoPlayer) in a service with a media session, so it goes on
 * with the screen locked or the app's screen gone, and the notification, the lock screen and a headset's buttons
 * work by themselves. The app talks to it through a MediaController (PlayerModule).
 */
class PlaybackService : MediaSessionService() {
  private var session: MediaSession? = null

  override fun onCreate() {
    super.onCreate()
    val player = ExoPlayer.Builder(this)
      // music: other sound pauses us, and pulling out the headphones does too
      .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
      .setHandleAudioBecomingNoisy(true)
      .setWakeMode(C.WAKE_MODE_LOCAL) // the songs are files on the phone: the processor stays awake, the network needn't
      .build()
    val open = packageManager.getLaunchIntentForPackage(packageName)?.let {
      PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
    }
    session = MediaSession.Builder(this, player)
      .setCallback(object : MediaSession.Callback {
        // a song's address travels as requestMetadata.mediaUri, which reaches the service whoever asks
        override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
          Futures.immediateFuture(items.map { i ->
            if (i.localConfiguration != null) i else i.buildUpon().setUri(i.requestMetadata.mediaUri).build()
          }.toMutableList())
      })
      .apply { if (open != null) setSessionActivity(open) }
      .build()
  }

  override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

  /** the app swiped away: the music goes on if it's playing, else the service ends */
  override fun onTaskRemoved(rootIntent: Intent?) {
    val p = session?.player
    if (p == null || !p.playWhenReady || p.mediaItemCount == 0) stopSelf()
  }

  override fun onDestroy() {
    session?.run { player.release(); release() }
    session = null
    super.onDestroy()
  }
}
