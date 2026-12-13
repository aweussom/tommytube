// The covers of the downloaded songs, kept on the phone beside them: one file a picture, in the size of the full
// player, named after its address without the size (a small and a big cover of the same album are one file).
// The screens ask here first (pic); what isn't kept comes from the network as before.
package org.tommytube.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest

private val SIZE = Regex("=w\\d+-h\\d+")
/** a cover asked for in the size of the full player (the lists use small ones) */
fun big(url: String) = url.replace(SIZE, "=w544-h544")

class Covers(private val dir: File, private val client: OkHttpClient) {
    private var names by mutableStateOf(dir.list()?.toSet() ?: emptySet())

    private fun name(url: String) = MessageDigest.getInstance("SHA-1").digest(url.replace(SIZE, "").toByteArray())
        .joinToString("") { "%02x".format(it) } + ".jpg"

    /** the kept file for this cover, whatever size was asked for; null when it isn't kept */
    fun file(url: String): File? = if (url.isNotEmpty() && name(url) in names) File(dir, name(url)) else null

    private val gone = HashSet<String>() // asked for and not there: not again before the next start
    val count get() = names.size

    /** fetch and keep the cover, unless it is here; throws when the network fails */
    fun keep(url: String) {
        if (url.isEmpty() || name(url) in names || url in gone) return
        dir.mkdirs()
        val tmp = File(dir, name(url) + ".part")
        try {
            client.newCall(Request.Builder().url(big(url)).build()).execute().use { r ->
                if (r.code != 200) { gone.add(url); return }
                tmp.outputStream().use { r.body.byteStream().copyTo(it) }
            }
            if (!tmp.renameTo(File(dir, name(url)))) throw IOException("couldn't keep the cover")
            names = names + name(url)
        } finally {
            tmp.delete()
        }
    }

    /** keep only the covers at these addresses */
    fun keepOnly(urls: Collection<String>) {
        val want = urls.filter { it.isNotEmpty() }.mapTo(HashSet()) { name(it) }
        for (n in names - want) File(dir, n).delete()
        names = names intersect want
    }
}

/** what to show for a cover: the kept file if there is one, else its address (null: none) */
@Composable
fun pic(url: String): Any? = LocalUi.current.down.covers.file(url) ?: url.ifEmpty { null }
