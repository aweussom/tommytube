// What the listener asked to have on the phone: liked songs, a playlist of their own, one of the catalogue's, an
// album. The list of them is one JSON file; the songs' files are Songs' kept ones. One worker fetches what is
// missing, a song at a time, while the app's process lives: at start, after every change, and when the network
// comes back. On mobile data it waits, unless the listener said otherwise (a hundred songs are about 400 MB).
package org.tommytube.app

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import org.tommytube.core.Kept
import org.tommytube.core.Song
import org.tommytube.core.YtError
import java.io.File

class Downloads(context: Context, private val file: File, private val songs: Songs, val covers: Covers, private val lib: Library, private val catalog: Catalog, private val log: (String) -> Unit) {
    private val json = Json { ignoreUnknownKeys = true }
    private val prefs = context.getSharedPreferences("downloads", Context.MODE_PRIVATE)
    private val net = context.getSystemService(ConnectivityManager::class.java)
    private val scope = CoroutineScope(Dispatchers.Main + SupervisorJob())
    private var job: Job? = null
    private var again = false
    /** a song YouTube doesn't have isn't asked for again for an hour */
    private val failed = HashMap<String, Long>()
    /** YouTube refused the phone (a wall): nothing is fetched before this time */
    private var pause = 0L

    var lists by mutableStateOf(emptyList<Kept>())
        private set
    /** the songs kept on the phone, by id */
    var have by mutableStateOf(emptySet<String>())
        private set
    var bytes by mutableLongStateOf(0)
        private set
    /** what the worker is doing or waiting for, for the listener; empty when all is here */
    var status by mutableStateOf("")
        private set
    private var mobileState by mutableStateOf(prefs.getBoolean("mobile", false))
    /** fetch on mobile data too */
    var mobile: Boolean
        get() = mobileState
        set(v) { mobileState = v; prefs.edit().putBoolean("mobile", v).apply(); run() }

    init {
        runCatching { json.decodeFromString(ListSerializer(Kept.serializer()), file.readText(Charsets.UTF_8)) }.onSuccess { lists = it }
        have = songs.kept()
        // the network came, or became Wi-Fi: on with what is missing
        runCatching {
            net.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) { scope.launch { if (status.isNotEmpty()) run() } }
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    scope.launch { if (status.isNotEmpty() && job?.isActive != true) run() }
                }
            })
        }
    }

    private fun save() {
        val text = json.encodeToString(ListSerializer(Kept.serializer()), lists)
        val tmp = File(file.path + ".tmp")
        tmp.writeText(text, Charsets.UTF_8)
        tmp.renameTo(file)
    }

    fun kept(id: String) = lists.any { it.id == id }

    /**
     * The songs of a kept list now. A playlist of the listener's own as it is; the others as last seen. Liked songs
     * are the ones liked when Download was pressed (the owner, 2026-12-13: a like is only a like, it fetches
     * nothing); `more` takes the later ones in.
     */
    fun songsOf(k: Kept): List<Song> = when {
        k.id == "liked" -> k.songs.filter { lib.liked(it.id) }
        k.id.startsWith("mine/") -> lib.playlists.firstOrNull { "mine/${it.id}" == k.id }?.songs ?: emptyList()
        else -> k.songs
    }

    fun keep(id: String, title: String, songs: List<Song>) {
        if (kept(id)) return
        lists = lists + Kept(id, title, songs)
        save()
        run()
    }

    /** a kept list's songs are these from now on (the likes since it was downloaded) */
    fun more(id: String, songs: List<Song>) {
        lists = lists.map { if (it.id == id) it.copy(songs = songs) else it }
        save()
        run()
    }

    /** the songs no other download holds leave the kept ones (they stay among the played songs for a while) */
    fun remove(id: String) {
        lists = lists.filter { it.id != id }
        save()
        run()
    }

    /** bring the phone in step with the lists: once now, and once more if something changes meanwhile */
    fun run() {
        if (job?.isActive == true) { again = true; return }
        job = scope.launch {
            do {
                again = false
                // a playlist deleted goes; a catalogue playlist follows the catalogue
                val now = withContext(Dispatchers.IO) {
                    lists.filter { !it.id.startsWith("mine/") || lib.playlists.any { p -> "mine/${p.id}" == it.id } }.map { k ->
                        val fresh = if (k.id.startsWith("pl.") || k.id.startsWith("cd.")) runCatching { catalog.list(k.id)?.first?.songs }.getOrNull() else null
                        if (fresh != null && fresh.isNotEmpty() && fresh != k.songs) k.copy(songs = fresh) else k
                    }
                }
                if (now != lists) { lists = now; save() }
                val want = LinkedHashSet<String>()
                val arts = LinkedHashSet<String>() // their covers are kept with them
                for (k in lists) for (s in songsOf(k)) { want.add(s.id); arts.add(s.art) }
                have = withContext(Dispatchers.IO) { songs.keepOnly(want); covers.keepOnly(arts); songs.kept() }
                var misses = 0
                val missing = want.filter { it !in have && System.currentTimeMillis() - (failed[it] ?: 0) > 3600_000L }
                status = ""
                for ((i, id) in missing.withIndex()) {
                    if (again) break
                    if (System.currentTimeMillis() < pause) { status = "YouTube said no. Trying again in an hour."; break }
                    if (!mobile && net.isActiveNetworkMetered) { status = "Waiting for Wi-Fi"; break }
                    status = "Fetching ${missing.size - i} more"
                    try {
                        withContext(Dispatchers.IO) { songs.keep(id) }
                        have = have + id
                        misses = 0
                        status = ""
                    } catch (e: Exception) {
                        log("download $id: ${e.message}")
                        status = e.message ?: "Couldn't fetch a song"
                        val code = (e as? YtError)?.status
                        if (code == 404) { failed[id] = System.currentTimeMillis(); continue }
                        // a wall is never pushed against
                        if (code == 503) { pause = System.currentTimeMillis() + 3600_000L; break }
                        // three in a row: no network. Left until it changes, or the next start
                        if (++misses >= 3) break
                    }
                }
                // the covers still missing (the ones of songs downloaded before covers were kept, too); the first
                // that won't come ends it for this time
                if (!again && (mobile || !net.isActiveNetworkMetered)) withContext(Dispatchers.IO) {
                    runCatching { for (u in arts) { if (again) break; covers.keep(u) } }.onFailure { log("download: ${it.message}") }
                    log("downloads: ${have.size} songs, ${covers.count} covers")
                }
                bytes = withContext(Dispatchers.IO) { songs.keptBytes() }
            } while (again)
        }
    }
}
