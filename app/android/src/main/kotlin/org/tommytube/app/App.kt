// What lives as long as the process: the YouTube client and the song files, shared by the screens and the player.
package org.tommytube.app

import android.app.Application
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.tommytube.core.Http
import org.tommytube.core.Yt
import java.io.File
import java.util.concurrent.TimeUnit

class App : Application() {
    lateinit var yt: Yt
    lateinit var songs: Songs
    lateinit var library: Library
    lateinit var catalog: Catalog

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("yt", MODE_PRIVATE)
        val client = OkHttpClient()
        yt = Yt(
            OkHttp(client),
            // the visitor identity is kept, as the server keeps its own: a new one for every start looks like a bot
            visitor = prefs.getString("visitor", null),
            onVisitor = { prefs.edit().putString("visitor", it).apply() },
            log = { Log.i("tt", it) },
            onWall = { Log.w("tt", "wall: $it") },
        )
        catalog = Catalog(this)
        // a catalogue file laid in the app's folder on the phone is read in (until the app fetches its own)
        getExternalFilesDir(null)?.let { dir -> kotlin.concurrent.thread { runCatching { catalog.importIfNew(File(dir, "catalog.ndjson.gz")) }.onFailure { Log.w("tt", "catalog: $it") } } }
        library = Library(File(filesDir, "library.json"))
        songs = Songs(File(cacheDir, "songs"), yt, client) { Log.i("tt", it) }
    }
}

class OkHttp(private val client: OkHttpClient) : Http {
    override suspend fun post(url: String, headers: Map<String, String>, body: String, timeoutMs: Long): Http.Response =
        withContext(Dispatchers.IO) {
            val req = Request.Builder().url(url).post(body.toRequestBody("application/json".toMediaType()))
            for ((k, v) in headers) req.header(k, v)
            client.newBuilder().callTimeout(timeoutMs, TimeUnit.MILLISECONDS).build().newCall(req.build()).execute().use {
                Http.Response(it.code, it.body.string())
            }
        }
}
