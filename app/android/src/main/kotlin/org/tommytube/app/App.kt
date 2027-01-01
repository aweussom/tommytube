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
import org.tommytube.core.Players
import org.tommytube.core.Yt
import java.io.File
import java.util.concurrent.TimeUnit

/** where the catalogue is published (catalog.js on the server); to move to a static host */
const val CATALOG = "https://tommytube.duckdns.org:8443/catalog"

/** the values that follow YouTube's changes (core's Players.kt), as they are in the repository now */
const val PLAYERS = "https://raw.githubusercontent.com/aweussom/tommytube/main/players.json"

class App : Application() {
    lateinit var yt: Yt
    lateinit var songs: Songs
    lateinit var library: Library
    lateinit var catalog: Catalog
    lateinit var history: History
    lateinit var searches: Searches
    lateinit var search: LocalSearch
    lateinit var downloads: Downloads

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences("yt", MODE_PRIVATE)
        val client = OkHttpClient()
        // players.json as last fetched; not after the app was updated: the one it came with may be newer
        val kept = File(filesDir, "players.json")
        val installed = packageManager.getPackageInfo(packageName, 0).lastUpdateTime
        val players = if (prefs.getLong("playersFor", 0) != installed) null
            else runCatching { Players.parse(kept.readText()) }.onFailure { Log.w("tt", "players.json kept: $it") }.getOrNull()
        yt = Yt(
            OkHttp(client),
            // the visitor identity is kept, as the server keeps its own: a new one for every start looks like a bot
            visitor = prefs.getString("visitor", null),
            onVisitor = { prefs.edit().putString("visitor", it).apply() },
            log = { Log.i("tt", it) },
            onWall = { Log.w("tt", "wall: $it") },
            players = players ?: Players.bundled,
            fetchPlayers = { fetchPlayers(client) },
            onPlayers = { kept.writeText(it); prefs.edit().putLong("playersFor", installed).apply() },
        )
        kotlin.concurrent.thread { kotlinx.coroutines.runBlocking { yt.renew(yt.players) } }
        catalog = Catalog(this)
        history = History(this)
        searches = Searches(java.io.File(filesDir, "searches.txt"))
        search = LocalSearch(catalog)
        // the catalogue that came with the app, then a newer file laid in the app's folder on the phone, if any
        kotlin.concurrent.thread {
            runCatching {
                catalog.importAsset(this)
                getExternalFilesDir(null)?.let { catalog.importIfNew(File(it, "catalog.ndjson.gz")) }
                // the search index from what is here now; again if a newer catalogue is fetched
                search.build()
                catalog.refresh(client, CATALOG, File(cacheDir, "catalog.tmp"))
                search.build()
            }.onFailure { Log.w("tt", "catalog: $it") }
        }
        library = Library(File(filesDir, "library.json"))
        songs = Songs(File(cacheDir, "songs"), File(filesDir, "kept"), yt, client) { Log.i("tt", it) }
        downloads = Downloads(this, File(filesDir, "downloads.json"), songs, Covers(File(filesDir, "kept-art"), client), library, catalog) { Log.i("tt", it) }
        library.onChange = downloads::run
        downloads.run()
    }
}

private suspend fun fetchPlayers(client: OkHttpClient): String = withContext(Dispatchers.IO) {
    client.newBuilder().callTimeout(10, TimeUnit.SECONDS).build().newCall(Request.Builder().url(PLAYERS).build()).execute().use {
        if (it.code != 200) throw java.io.IOException("GitHub answered ${it.code}")
        it.body.string()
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
