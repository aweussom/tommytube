// The bar with the playing song, the tabs, the full player with its queue, a song's menu, and the library's pages.
package org.tommytube.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.media3.common.Player
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import org.tommytube.core.Song

/** a cover asked for in the size of the full player (the lists use small ones) */
private fun big(url: String) = url.replace(Regex("=w\\d+-h\\d+"), "=w544-h544")

private fun clock(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

/** the position only moves when someone asks for it */
@Composable
private fun Ticking(player: PlayerUi) {
    LaunchedEffect(player.playing) { while (player.playing) { player.controller?.let(player::sync); delay(500) } }
}

/** the player's question (Ask), with its seconds counting down; gone when answered or when they run out */
@Composable
fun AskBar() {
    if (!Ask.on) return
    Row(Modifier.fillMaxWidth().background(Green).padding(start = 16.dp, end = 8.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(Ask.text, Modifier.weight(1f), color = Color.Black, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        TextButton({ Ask.answer() }) { Text(Ask.button, color = Color.Black, fontWeight = FontWeight.Bold) }
        TextButton({ Ask.clear() }) { Text("✕", color = Color.Black) }
    }
}

@Composable
fun NowBar(ui: Ui) {
    val player = ui.player
    Ticking(player)
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        LinearProgressIndicator(
            { if (player.duration > 0) (player.position.toFloat() / player.duration).coerceIn(0f, 1f) else 0f },
            Modifier.fillMaxWidth(), color = Green, trackColor = Color.Transparent, drawStopIndicator = {},
        )
        Row(Modifier.fillMaxWidth().clickable { ui.nav.navigate("player") { launchSingleTop = true } }.padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Cover(player.art, 44)
            Column(Modifier.weight(1f)) {
                Text(player.title, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(player.error.ifEmpty { player.artist }, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp,
                    color = if (player.error.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
            }
            if (player.waiting) CircularProgressIndicator(Modifier.size(22.dp), strokeWidth = 2.dp)
            TextButton({ player.toggle() }) { Text(if (player.playing) "❚❚" else "▶", fontSize = 20.sp, color = Color.White) }
            TextButton({ player.next() }) { Text("▶❙", fontSize = 18.sp, color = Color.White) }
        }
    }
}

@Composable
fun Tabs(ui: Ui, route: String) {
    Row(Modifier.fillMaxWidth().background(Color.Black)) {
        for ((to, label) in listOf("home" to "Home", "search" to "Search", "browse" to "Browse", "library" to "Library")) {
            val on = when (to) {
                "library" -> route == "library" || route == "liked" || route == "disliked" || route.startsWith("mine/") || route.startsWith("kept/")
                "browse" -> route == "browse" || route.startsWith("genre/")
                else -> route == to
            }
            TextButton({ ui.nav.navigate(to) { popUpTo("home"); launchSingleTop = true } }, Modifier.weight(1f)) {
                Text(label, color = if (on) Green else MaterialTheme.colorScheme.onSurfaceVariant, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
            }
        }
    }
}

@Composable
fun PlayerPage(ui: Ui) {
    val player = ui.player
    val song = player.song
    Ticking(player)
    var drag by remember { mutableStateOf<Float?>(null) } // where the finger holds the slider
    LazyColumn {
        item {
            Column(Modifier.fillMaxWidth().padding(horizontal = 24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Row(Modifier.fillMaxWidth()) { Back(ui.nav) }
                // the small cover under the big one: the lists have fetched it already, so it is there at once, and
                // with no network it is the only one the phone has
                Box(Modifier.size(300.dp).clip(RoundedCornerShape(10.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
                    AsyncImage(player.art.ifEmpty { null }, null, Modifier.fillMaxSize())
                    AsyncImage(big(player.art).ifEmpty { null }, null, Modifier.fillMaxSize())
                }
                Text(player.title, Modifier.padding(top = 18.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(player.error.ifEmpty { player.artist }, color = if (player.error.isEmpty()) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error)
                Slider(
                    drag ?: if (player.duration > 0) (player.position.toFloat() / player.duration).coerceIn(0f, 1f) else 0f,
                    { drag = it }, Modifier.padding(top = 8.dp),
                    onValueChangeFinished = { drag?.let { player.seekTo((it * player.duration).toLong()) }; drag = null },
                    colors = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = Green),
                )
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(clock(drag?.let { (it * player.duration).toLong() } ?: player.position), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Text(clock(player.duration), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    TextButton({ player.previous() }) { Text("❙◀", fontSize = 24.sp, color = Color.White) }
                    if (player.waiting) CircularProgressIndicator(Modifier.size(56.dp).padding(8.dp))
                    else Button({ player.toggle() }, Modifier.size(72.dp)) { Text(if (player.playing) "❚❚" else "▶", fontSize = 22.sp) }
                    TextButton({ player.next() }) { Text("▶❙", fontSize = 24.sp, color = Color.White) }
                }
                if (song != null) Row(Modifier.padding(top = 6.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val liked = ui.lib.liked(song.id)
                    OutlinedButton({ ui.lib.toggleLike(song) }) { Text(if (liked) "♥  Liked" else "♡  Like", color = if (liked) Green else Color.White) }
                    OutlinedButton({ ui.radio(song) }) { Text("Start radio", color = Color.White) }
                }
                if (song != null) Row(Modifier.padding(top = 2.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val rep = player.repeat
                    OutlinedButton({ player.cycleRepeat() }) {
                        Text(when (rep) { Player.REPEAT_MODE_ALL -> "↻  Repeat all"; Player.REPEAT_MODE_ONE -> "↻  Repeat song"; else -> "↻  Repeat" }, color = if (rep == Player.REPEAT_MODE_OFF) Color.White else Green)
                    }
                    OutlinedButton({ ui.dislike(song) }) { Text("👎  Dislike", color = Color.White) }
                }
            }
        }
        item { Section("Queue") }
        itemsIndexed(player.queue) { i, s -> SongRow(s, i == player.index) { player.jump(i) } }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongMenu(ui: Ui, m: Menu) {
    val s = m.song
    var picking by remember { mutableStateOf(false) } // choosing a playlist
    var naming by remember { mutableStateOf(false) }
    val close = { ui.menu = null }
    val genre by produceState("", s.id) { value = withContext(Dispatchers.IO) { runCatching { ui.catalog.genreOf(s) }.getOrDefault("") } }
    ModalBottomSheet(close, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = MaterialTheme.colorScheme.surfaceVariant) {
        Row(Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(s.art, 48)
            Column(Modifier.padding(start = 12.dp)) {
                Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Bold)
                Text(s.artist, maxLines = 1, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        @Composable fun Item(label: String, color: Color = Color.White, act: () -> Unit) {
            Text(label, Modifier.fillMaxWidth().clickable(onClick = act).padding(horizontal = 20.dp, vertical = 14.dp), color = color, fontSize = 16.sp)
        }
        if (picking) {
            // the song's genre as a playlist of its own: the listener's playlist of that name if there is one
            // (it comes first), else a row that makes it
            val mine = ui.lib.playlists.firstOrNull { genre.isNotEmpty() && it.name.equals(genre, ignoreCase = true) }
            Item("＋  New playlist") { naming = true }
            if (genre.isNotEmpty() && mine == null) Item("＋  $genre", Green) { ui.lib.add(ui.lib.create(genre).id, s); close() }
            for (p in listOfNotNull(mine) + ui.lib.playlists.filter { it != mine }) Item(p.name, if (p == mine) Green else Color.White) { ui.lib.add(p.id, s); close() }
        } else {
            Item("Play next") { ui.player.playNext(s); close() }
            Item("Add to queue") { ui.player.enqueue(s); close() }
            Item("Start radio") { ui.radio(s); close() }
            Item(if (ui.lib.liked(s.id)) "♥  Remove like" else "♡  Like") { ui.lib.toggleLike(s); close() }
            Item(if (ui.lib.disliked(s.id)) "Remove dislike" else "👎  Dislike") { ui.dislike(s); close() }
            Item("Add to playlist") { picking = true }
            if (m.from != null) Item("Remove from this playlist", MaterialTheme.colorScheme.error) { ui.lib.remove(m.from, s.id); close() }
            if (s.artistId.isNotEmpty()) Item("Go to artist") { close(); ui.nav.navigate("artist/${s.artistId}") }
            if (s.albumId.isNotEmpty()) Item("Go to album") { close(); ui.nav.navigate("album/${s.albumId}") }
        }
    }
    if (naming) NameDialog({ naming = false }) { ui.lib.add(ui.lib.create(it).id, s); close() }
}

@Composable
fun NameDialog(dismiss: () -> Unit, done: (String) -> Unit) {
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = dismiss, title = { Text("New playlist") },
        text = { OutlinedTextField(name, { name = it }, singleLine = true, placeholder = { Text("Name") }) },
        confirmButton = { TextButton({ if (name.isNotBlank()) { done(name); dismiss() } }) { Text("Create") } },
        dismissButton = { TextButton(dismiss) { Text("Cancel") } },
    )
}

@Composable
fun LibraryPage(ui: Ui) {
    var naming by remember { mutableStateOf(false) }
    // keep: what the line is called in Downloads; it has a pill when it is downloaded
    @Composable fun Line(title: String, sub: String, keep: String = "", act: () -> Unit) {
        Row(Modifier.fillMaxWidth().clickable(onClick = act).padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, fontSize = 17.sp)
                Text(sub, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            OfflinePill(ui, keep)
        }
    }
    val count = { n: Int -> if (n == 1) "1 song" else "$n songs" }
    val others = ui.down.lists.filter { it.id != "liked" && !it.id.startsWith("mine/") }
    LazyColumn {
        item { Section("Library") }
        item { Line("♥  Liked songs", count(ui.lib.likes.size), "liked") { ui.nav.navigate("liked") } }
        if (ui.lib.dislikes.isNotEmpty()) item { Line("👎  Disliked songs", count(ui.lib.dislikes.size) + ", never played from a queue or a radio") { ui.nav.navigate("disliked") } }
        item {
            Row(verticalAlignment = Alignment.Bottom) {
                Section("Playlists")
                TextButton({ naming = true }) { Text("＋ New") }
            }
        }
        items(ui.lib.playlists) { p -> Line(p.name, count(p.songs.size), "mine/${p.id}") { ui.nav.navigate("mine/${p.id}") } }
        // the catalogue's playlists and the albums downloaded: here too, or an album couldn't be found with no network
        items(others, key = { "kept " + it.id }) { k ->
            Line(k.title, count(k.songs.size), k.id) { ui.nav.navigate(if (k.id.startsWith("pl.") || k.id.startsWith("cd.")) "list/${k.id}" else "kept/${k.id}") }
        }
        if (ui.lib.playlists.isEmpty() && others.isEmpty()) item {
            Text("Hold a finger on a song to add it to a playlist.", Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (ui.down.lists.isNotEmpty()) {
            item {
                Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp)) {
                    Text(listOf("Downloads: %.0f MB on the phone".format(ui.down.bytes / 1e6), ui.down.status).filter { it.isNotEmpty() }.joinToString(" • "),
                        fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TextButton({ ui.down.mobile = !ui.down.mobile }, contentPadding = androidx.compose.foundation.layout.PaddingValues(0.dp)) {
                        Text(if (ui.down.mobile) "Downloading on mobile data too: on" else "Downloading on Wi-Fi only", color = Green)
                    }
                }
            }
        }
        item {
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val build = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
            Text("Build $build", Modifier.padding(16.dp), fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (naming) NameDialog({ naming = false }) { ui.lib.create(it) }
}

/** liked songs, an own playlist (`mine`: its id) or a downloaded album; `keep`: what it is called in Downloads */
@Composable
fun SongsPage(ui: Ui, title: String, songs: List<Song>, mine: String?, keep: String? = null) {
    var deleting by remember { mutableStateOf(false) }
    LazyColumn {
        item {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Back(ui.nav)
                if (mine != null) TextButton({ deleting = true }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            }
        }
        item {
            Column(Modifier.padding(horizontal = 16.dp)) {
                Text(title, fontSize = 26.sp, fontWeight = FontWeight.Bold)
                Text(if (songs.size == 1) "1 song" else "${songs.size} songs", fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (songs.isNotEmpty()) Row(Modifier.padding(vertical = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ ui.player.play(songs, 0) }) { Text("▶  Play") }
                    OutlinedButton({ ui.player.play(songs.shuffled(), 0) }) { Text("Shuffle") }
                }
                if (keep != null && (songs.isNotEmpty() || ui.down.kept(keep))) DownloadButton(ui, keep, title, songs)
            }
        }
        itemsIndexed(songs) { i, s -> SongRow(s, s.id == ui.player.id, mine) { ui.player.play(songs, i) } }
    }
    if (deleting && mine != null) AlertDialog(
        onDismissRequest = { deleting = false }, title = { Text("Delete “$title”?") },
        confirmButton = { TextButton({ deleting = false; ui.nav.popBackStack(); ui.lib.delete(mine) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ deleting = false }) { Text("Cancel") } },
    )
}

/** Download, how far it has come, and (a tap when it is kept) Remove download */
@Composable
fun DownloadButton(ui: Ui, id: String, title: String, songs: List<Song>) {
    var removing by remember { mutableStateOf(false) }
    if (!ui.down.kept(id)) OutlinedButton({ ui.down.keep(id, title, songs) }) { Text("↓  Download", color = Color.White) }
    else {
        // what the download holds; liked songs liked since are outside it until asked for
        val held = ui.down.lists.first { it.id == id }.let(ui.down::songsOf)
        val later = songs.size - songs.count { s -> held.any { it.id == s.id } }
        val n = held.count { it.id in ui.down.have }
        OutlinedButton({ removing = true }) { Text(if (n == held.size) "✓  Downloaded" else "↓  $n of ${held.size}", color = Green) }
        if (id == "liked" && later > 0) OutlinedButton({ ui.down.more(id, songs) }) { Text("↓  Download $later more", color = Color.White) }
        if (n < held.size && ui.down.status.isNotEmpty()) Text(ui.down.status, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    if (removing) AlertDialog(
        onDismissRequest = { removing = false }, title = { Text("Remove the download of “$title”?") },
        confirmButton = { TextButton({ removing = false; ui.down.remove(id) }) { Text("Remove", color = MaterialTheme.colorScheme.error) } },
        dismissButton = { TextButton({ removing = false }) { Text("Cancel") } },
    )
}

/** the mark on a list that is downloaded: "Offline", or how far it has come */
@Composable
fun OfflinePill(ui: Ui, id: String, modifier: Modifier = Modifier) {
    val k = ui.down.lists.firstOrNull { it.id == id } ?: return
    val all = ui.down.songsOf(k)
    val n = all.count { it.id in ui.down.have }
    Text(if (n == all.size) "↓ Offline" else "↓ $n of ${all.size}", modifier.clip(RoundedCornerShape(10.dp)).background(Green).padding(horizontal = 7.dp, vertical = 2.dp),
        color = Color.Black, fontSize = 11.sp, fontWeight = FontWeight.Bold, maxLines = 1)
}
