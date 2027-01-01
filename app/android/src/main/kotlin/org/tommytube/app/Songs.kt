// A song's audio as a file on the phone. The whole file is fetched in one go and played from disk: with a Range
// header googlevideo sends a 4 MB song in under two seconds (without one it is throttled to ~33 KB/s), and a
// file on disk can't stall when the phone moves between Wi-Fi and 4G mid-song.
package org.tommytube.app

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.tommytube.core.Stream
import org.tommytube.core.Yt
import java.io.File
import java.io.IOException
import java.util.concurrent.ConcurrentHashMap

/** YouTube wouldn't give the file (403, 410) */
private class Refused(message: String) : IOException(message)

class Songs(private val dir: File, private val keptDir: File, private val yt: Yt, private val client: OkHttpClient, private val log: (String) -> Unit) {
    private val locks = ConcurrentHashMap<String, Mutex>()
    /** how much the phone keeps of what it has played; the oldest go first */
    private val keep = 400L * 1024 * 1024

    private fun have(id: String): File? = sequenceOf(keptDir, dir).firstNotNullOfOrNull { d ->
        d.listFiles { f -> f.name.startsWith("$id.") && !f.name.endsWith(".part") }?.firstOrNull()
    }

    // The songs the listener downloaded (Downloads) are in a folder of their own, outside the cache: neither trim
    // nor Android clears it. A file is moved between the two, never copied; the player finds it wherever it is.
    /** the ids of the songs kept */
    fun kept(): Set<String> = keptDir.list()?.mapTo(HashSet()) { it.substringBeforeLast('.') } ?: emptySet()
    fun keptBytes(): Long = keptDir.listFiles()?.sumOf { it.length() } ?: 0

    /** fetch the song if need be, and keep it */
    suspend fun keep(id: String) {
        file(id)
        locks.getOrPut(id) { Mutex() }.withLock {
            val f = have(id) ?: throw IOException("the file went away")
            if (f.parentFile == keptDir) return
            keptDir.mkdirs()
            if (!f.renameTo(File(keptDir, f.name))) throw IOException("couldn't keep the file")
        }
    }

    /** keep only these: the others go back among the played songs, and leave when their turn comes */
    fun keepOnly(ids: Set<String>) {
        for (f in keptDir.listFiles() ?: return) if (f.name.substringBeforeLast('.') !in ids) {
            dir.mkdirs()
            if (!f.renameTo(File(dir, f.name))) f.delete()
        }
    }

    /** the song's file, fetched if the phone doesn't have it; two asks for the same song wait for one fetch */
    suspend fun file(id: String): File = locks.getOrPut(id) { Mutex() }.withLock {
        have(id)?.let { it.setLastModified(System.currentTimeMillis()); return it }
        // a refused URL (403: it was made for another address, or has expired) is asked for again, once; refused
        // again, the identity it was asked for with may be one that never gets a file, and is replaced (Yt.refused)
        var fresh = false
        var renewed = false
        while (true) {
            val used = yt.players
            val s = yt.stream(id, fresh)
            try {
                return fetch(id, s).also { yt.delivered(s) }
            } catch (e: IOException) {
                log("fetch $id: ${e.message}")
                if (fresh && !(e is Refused && yt.refused(id, s))) {
                    // a client whose files no longer come whole: once more if the repository names others (Yt.renew)
                    if (renewed || !yt.renew(used)) throw e
                    renewed = true
                }
                fresh = true
            }
        }
        @Suppress("UNREACHABLE_CODE") error("")
    }

    private suspend fun fetch(id: String, s: Stream): File = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val t0 = System.currentTimeMillis()
        val part = File(dir, "$id.part")
        val req = Request.Builder().url(s.url).header("Range", "bytes=0-${s.size - 1}").header("User-Agent", s.ua).build()
        try {
            client.newCall(req).execute().use { r ->
                if (r.code == 403 || r.code == 410) throw Refused("YouTube answered ${r.code} for the file")
                if (r.code != 200 && r.code != 206) throw IOException("YouTube answered ${r.code} for the file")
                part.outputStream().use { r.body.byteStream().copyTo(it, 64 * 1024) }
            }
            if (part.length() != s.size) throw IOException("got ${part.length()} of ${s.size} bytes")
            val file = File(dir, "$id.${if (s.mime == "audio/webm") "webm" else "m4a"}")
            if (!part.renameTo(file)) throw IOException("couldn't keep the file")
            log("fetched $id: ${s.size / 1024} KB in ${System.currentTimeMillis() - t0} ms")
            trim(file)
            file
        } finally {
            part.delete()
        }
    }

    private fun trim(except: File) {
        val files = dir.listFiles()?.sortedBy { it.lastModified() } ?: return
        var total = files.sumOf { it.length() }
        for (f in files) {
            if (total <= keep) break
            if (f == except) continue
            total -= f.length()
            f.delete()
        }
    }
}
