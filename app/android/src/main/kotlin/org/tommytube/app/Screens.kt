// The screens: search, an album or playlist, an artist. Laid out as the web page has them.
package org.tommytube.app

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import coil3.compose.AsyncImage
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.compose.currentBackStackEntryAsState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.tommytube.core.Card
import org.tommytube.core.Collection
import org.tommytube.core.SearchCards
import org.tommytube.core.Shelf
import org.tommytube.core.Song
import org.tommytube.core.Yt

@Composable
private fun yt(): Yt = (LocalContext.current.applicationContext as App).yt

/** what the search screen shows; kept above the screens, so it is still there on the way back */
class SearchState {
    var query by mutableStateOf("")
    var songs by mutableStateOf(emptyList<Song>())
    var cards by mutableStateOf(SearchCards(emptyList(), emptyList(), emptyList()))
    var busy by mutableStateOf(false)
    var failed by mutableStateOf("")
}

/** a song's long-press menu; `from`: the own playlist it was opened in */
class Menu(val song: Song, val from: String?)

/** what every screen needs */
class Ui(val player: PlayerUi, val lib: Library, val catalog: Catalog, val yt: Yt, val nav: NavController, val scope: CoroutineScope) {
    var menu by mutableStateOf<Menu?>(null)
    fun radio(s: Song) { scope.launch { runCatching { yt.radio(s.id) }.onSuccess { player.radio(s, it) } } }
}
val LocalUi = staticCompositionLocalOf<Ui> { error("no Ui") }

@Composable
fun Root(player: PlayerUi, app: App) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val ui = remember { Ui(player, app.library, app.catalog, app.yt, nav, scope) }
    val search = remember { SearchState() }
    val route = nav.currentBackStackEntryAsState().value?.destination?.route ?: "home"
    CompositionLocalProvider(LocalUi provides ui) {
        Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
            NavHost(nav, "home", Modifier.weight(1f)) {
                composable("home") { HomePage(ui, app.catalog) }
                composable("browse") { BrowsePage(ui, app.catalog) }
                composable("genre/{id}") { GenrePage(ui, app.catalog, it.arguments?.getString("id") ?: "") }
                composable("list/{id}") { ListPage(ui, app.catalog, it.arguments?.getString("id") ?: "") }
                composable("search") { Search(search, player, nav) }
                composable("album/{id}") { CollectionPage(it.arguments?.getString("id") ?: "", player, nav) }
                composable("artist/{id}") { ArtistPage(it.arguments?.getString("id") ?: "", player, nav) }
                composable("player") { PlayerPage(ui) }
                composable("library") { LibraryPage(ui) }
                composable("liked") { SongsPage(ui, "Liked songs", ui.lib.likes, null) }
                composable("mine/{id}") { e -> ui.lib.playlists.firstOrNull { it.id == e.arguments?.getString("id") }?.let { SongsPage(ui, it.name, it.songs, it.id) } }
            }
            if (player.id.isNotEmpty() && route != "player") NowBar(ui)
            if (route != "player") Tabs(ui, route)
        }
        ui.menu?.let { SongMenu(ui, it) }
    }
}

private fun open(nav: NavController, c: Card, player: PlayerUi) = when (c.kind) {
    "artist" -> nav.navigate("artist/${c.id}")
    "playlist" if c.id.startsWith("pl.") -> nav.navigate("list/${c.id}") // one of the catalogue's
    "video" -> player.play(listOf(Song(c.id, c.title, c.sub, art = c.art)), 0)
    else -> nav.navigate("album/${c.id}")
}

@Composable
fun Search(st: SearchState, player: PlayerUi, nav: NavController) {
    val yt = yt()
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    fun search() {
        val q = st.query.trim()
        if (q.isEmpty() || st.busy) return
        keyboard?.hide()
        st.busy = true; st.failed = ""
        scope.launch {
            try {
                coroutineScope {
                    // the songs from the songs-filtered search (the unfiltered one's often lack the artist), the rest from the unfiltered
                    val songs = async { yt.searchSongs(q) }
                    val cards = async { runCatching { yt.searchCards(q) }.getOrNull() }
                    st.songs = songs.await()
                    st.cards = cards.await() ?: SearchCards(emptyList(), emptyList(), emptyList())
                }
            } catch (e: Exception) {
                st.failed = e.message ?: "Search failed"
            }
            st.busy = false
        }
    }
    Column {
        OutlinedTextField(
            st.query, { st.query = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
            placeholder = { Text("Songs, artists, albums") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = { if (st.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
        )
        if (st.failed.isNotEmpty()) Text(st.failed, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        LazyColumn {
            if (st.cards.artists.isNotEmpty()) item { ShelfRow(Shelf("Artists", st.cards.artists.take(10)), player, nav) }
            if (st.cards.albums.isNotEmpty()) item { ShelfRow(Shelf("Albums", st.cards.albums.take(10)), player, nav) }
            if (st.songs.isNotEmpty()) item { Section("Songs") }
            itemsIndexed(st.songs) { i, s -> SongRow(s, s.id == player.id) { player.play(st.songs, i) } }
            if (st.cards.playlists.isNotEmpty()) item { ShelfRow(Shelf("Playlists", st.cards.playlists.take(10)), player, nav) }
        }
    }
}

@Composable
fun Section(title: String) {
    Text(title, Modifier.padding(start = 12.dp, top = 18.dp, bottom = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun ShelfRow(shelf: Shelf, player: PlayerUi, nav: NavController) {
    Column {
        Section(shelf.title)
        LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shelf.items) { c ->
                Column(Modifier.width(132.dp).clickable { open(nav, c, player) }) {
                    if (c.arts.size >= 4) Mosaic(c.arts, 132)
                    else AsyncImage(c.art.ifEmpty { null }, null, Modifier.size(132.dp)
                        .clip(if (c.kind == "artist") CircleShape else RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
                        contentScale = ContentScale.Crop)
                    Text(c.title, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, lineHeight = 18.sp)
                    if (c.sub.isNotEmpty()) Text(c.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** fetch something for a page: a spinner while waiting, the reason if it fails */
@Composable
fun <T> Loaded(key: String, load: suspend () -> T, content: @Composable (T) -> Unit) {
    val state by produceState<Result<T>?>(null, key) { value = runCatching { load() } }
    val r = state
    when {
        r == null -> Box(Modifier.fillMaxSize(), Alignment.Center) { CircularProgressIndicator() }
        r.isFailure -> Text(r.exceptionOrNull()?.message ?: "Couldn't fetch this", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.error)
        else -> content(r.getOrThrow())
    }
}

@Composable
fun Back(nav: NavController) {
    TextButton({ nav.popBackStack() }) { Text("‹ Back", color = Color.White, fontSize = 16.sp) }
}

@Composable
fun CollectionPage(id: String, player: PlayerUi, nav: NavController) {
    val yt = yt()
    Column {
        Back(nav)
        Loaded(id, { yt.collection(id) }) { CollectionView(it, emptyList(), player, nav) }
    }
}

/** four covers as one square */
@Composable
fun Mosaic(arts: List<String>, dp: Int) {
    Column(Modifier.size(dp.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant)) {
        for (r in 0..1) Row { for (c in 0..1) AsyncImage(arts[r * 2 + c], null, Modifier.size((dp / 2).dp), contentScale = ContentScale.Crop) }
    }
}

/** an album or a playlist; `arts`: a catalogue playlist's four covers */
@Composable
fun CollectionView(a: Collection, arts: List<String>, player: PlayerUi, nav: NavController) {
    LazyColumn {
        item {
            Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                if (arts.size >= 4) Mosaic(arts, 220)
                else AsyncImage(a.art.ifEmpty { null }, null, Modifier.size(220.dp).clip(RoundedCornerShape(8.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
                Text(a.title, Modifier.padding(top = 14.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold)
                if (a.artist.isNotEmpty()) Text(a.artist, Modifier.clickable(enabled = a.artistId.isNotEmpty()) { nav.navigate("artist/${a.artistId}") }.padding(4.dp),
                    color = if (a.artistId.isNotEmpty()) Green else MaterialTheme.colorScheme.onSurfaceVariant)
                Text(listOf(a.sub, a.info).filter { it.isNotEmpty() }.joinToString(" • "), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (a.songs.isNotEmpty()) Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Button({ player.play(a.songs, 0) }) { Text("▶  Play") }
                    OutlinedButton({ player.play(a.songs.shuffled(), 0) }) { Text("Shuffle") }
                }
            }
        }
        itemsIndexed(a.songs) { i, s -> SongRow(s, s.id == player.id) { player.play(a.songs, i) } }
    }
}

@Composable
fun ArtistPage(id: String, player: PlayerUi, nav: NavController) {
    val yt = yt()
    val scope = rememberCoroutineScope()
    fun playList(list: String) { scope.launch { runCatching { yt.radio(list = list) }.onSuccess { if (it.isNotEmpty()) player.play(it, 0) } } }
    Column {
        Back(nav)
        Loaded(id, { yt.artist(id) }) { a ->
            LazyColumn {
                item {
                    Column(Modifier.fillMaxWidth().padding(16.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        AsyncImage(a.art.ifEmpty { null }, null, Modifier.size(200.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), contentScale = ContentScale.Crop)
                        Text(a.name, Modifier.padding(top = 14.dp), fontSize = 26.sp, fontWeight = FontWeight.Bold)
                        if (a.audience.isNotEmpty()) Text(a.audience, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            if (a.shuffleId.isNotEmpty()) Button({ playList(a.shuffleId) }) { Text("▶  Shuffle") }
                            if (a.radioId.isNotEmpty()) OutlinedButton({ playList(a.radioId) }) { Text("Radio") }
                        }
                    }
                }
                if (a.songs.isNotEmpty()) item {
                    Row(verticalAlignment = Alignment.Bottom) {
                        Section("Popular")
                        if (a.allSongsId.isNotEmpty()) TextButton({ nav.navigate("album/${a.allSongsId}") }) { Text("All songs") }
                    }
                }
                itemsIndexed(a.songs) { i, s -> SongRow(s, s.id == player.id) { player.play(a.songs, i) } }
                items(a.shelves) { ShelfRow(it, player, nav) }
                if (a.about.isNotEmpty()) item { Text(a.about, Modifier.padding(16.dp), fontSize = 14.sp, color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
        }
    }
}
