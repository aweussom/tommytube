package org.tommytube.app

import android.content.ComponentName
import android.net.Uri
import android.os.Handler
import android.os.Looper
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.facebook.react.ReactPackage
import com.facebook.react.bridge.Arguments
import com.facebook.react.bridge.NativeModule
import com.facebook.react.bridge.Promise
import com.facebook.react.bridge.ReactApplicationContext
import com.facebook.react.bridge.ReactContextBaseJavaModule
import com.facebook.react.bridge.ReactMethod
import com.facebook.react.bridge.ReadableArray
import com.facebook.react.bridge.ReadableMap
import com.facebook.react.bridge.WritableMap
import com.facebook.react.uimanager.ViewManager
import com.google.common.util.concurrent.ListenableFuture

/**
 * The player as JavaScript sees it (NativeModules.Player, app/player.ts): a queue of songs { id, url, title,
 * artist, album, artwork }, play/pause/seek/next/previous, and a "player" event whenever something changes.
 * Everything runs on the main thread, where the MediaController lives.
 */
class PlayerModule(private val ctx: ReactApplicationContext) : ReactContextBaseJavaModule(ctx) {
  override fun getName() = "Player"

  private val main = Handler(Looper.getMainLooper())
  private var controller: MediaController? = null
  private var connecting: ListenableFuture<MediaController>? = null

  private val listener = object : Player.Listener {
    override fun onEvents(player: Player, events: Player.Events) = ctx.emitDeviceEvent("player", state(player))
    override fun onPlayerError(error: PlaybackException) {
      ctx.emitDeviceEvent("playerError", Arguments.createMap().apply {
        putString("message", error.message ?: error.errorCodeName)
        putString("id", controller?.currentMediaItem?.mediaId)
      })
    }
  }

  private fun state(p: Player): WritableMap = Arguments.createMap().apply {
    putBoolean("playing", p.isPlaying)
    putBoolean("wanted", p.playWhenReady)
    putString("state", when (p.playbackState) {
      Player.STATE_BUFFERING -> "loading"; Player.STATE_READY -> "ready"; Player.STATE_ENDED -> "ended"; else -> "idle"
    })
    putInt("index", p.currentMediaItemIndex)
    putInt("count", p.mediaItemCount)
    putString("id", p.currentMediaItem?.mediaId)
    putDouble("position", p.currentPosition / 1000.0)
    putDouble("duration", if (p.duration == C.TIME_UNSET) 0.0 else p.duration / 1000.0)
  }

  /** run f with the controller, connecting to the service the first time (that also starts it) */
  private fun with(promise: Promise, f: (MediaController) -> Any?) {
    main.post {
      val run = { c: MediaController ->
        try { val r = f(c); promise.resolve(if (r is Unit) null else r) } catch (e: Exception) { promise.reject("player", e.message, e) }
      }
      controller?.let { run(it); return@post }
      val fut = connecting ?: MediaController.Builder(ctx, SessionToken(ctx, ComponentName(ctx, PlaybackService::class.java))).buildAsync().also { connecting = it }
      fut.addListener({
        try {
          val c = fut.get()
          if (controller == null) { controller = c; c.addListener(listener) }
          run(c)
        } catch (e: Exception) {
          connecting = null
          promise.reject("player", e.message, e)
        }
      }, ContextCompat.getMainExecutor(ctx))
    }
  }

  private fun item(m: ReadableMap): MediaItem {
    val uri = Uri.parse(m.getString("url"))
    val meta = MediaMetadata.Builder()
      .setTitle(m.getString("title")).setArtist(m.getString("artist")).setAlbumTitle(m.getString("album"))
      .apply { m.getString("artwork")?.takeIf { it.isNotEmpty() }?.let { setArtworkUri(Uri.parse(it)) } }
      .build()
    return MediaItem.Builder().setMediaId(m.getString("id") ?: "").setUri(uri).setMediaMetadata(meta)
      .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(uri).build()).build()
  }
  private fun items(a: ReadableArray) = (0 until a.size()).mapNotNull { a.getMap(it) }.map(::item)

  /** replace the queue and play from `index` */
  @ReactMethod fun setQueue(tracks: ReadableArray, index: Int, promise: Promise) {
    with(promise) { c -> c.setMediaItems(items(tracks), index, 0L); c.prepare(); c.play() }
  }
  @ReactMethod fun add(tracks: ReadableArray, promise: Promise) { with(promise) { c -> c.addMediaItems(items(tracks)) } }
  @ReactMethod fun play(promise: Promise) { with(promise) { c -> if (c.playbackState == Player.STATE_IDLE) c.prepare(); c.play() } }
  @ReactMethod fun pause(promise: Promise) { with(promise) { c -> c.pause() } }
  @ReactMethod fun seekTo(seconds: Double, promise: Promise) { with(promise) { c -> c.seekTo((seconds * 1000).toLong()) } }
  @ReactMethod fun next(promise: Promise) { with(promise) { c -> c.seekToNextMediaItem() } }
  @ReactMethod fun previous(promise: Promise) { with(promise) { c -> c.seekToPreviousMediaItem() } }
  @ReactMethod fun jump(index: Int, promise: Promise) { with(promise) { c -> c.seekTo(index, 0L); c.play() } }
  @ReactMethod fun getState(promise: Promise) { with(promise) { c -> state(c) } }

  override fun invalidate() {
    main.post {
      controller?.run { removeListener(listener); release() }
      controller = null
      connecting = null
    }
    super.invalidate()
  }
}

class PlayerPackage : ReactPackage {
  override fun createNativeModules(reactContext: ReactApplicationContext): List<NativeModule> = listOf(PlayerModule(reactContext))
  override fun createViewManagers(reactContext: ReactApplicationContext): List<ViewManager<*, *>> = emptyList()
}
