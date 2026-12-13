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
import androidx.compose.ui.platform.LocalFocusManager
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import org.tommytube.core.Card
import org.tommytube.core.Collection
import org.tommytube.core.SearchCards
import org.tommytube.core.Shelf
import org.tommytube.core.Music
import org.tommytube.core.Song
import org.tommytube.core.Yt

@Composable
private fun yt(): Yt = (LocalContext.current.applicationContext as App).yt

/** what the search screen shows; kept above the screens, so it is still there on the way back */
class SearchState {
    var query by mutableStateOf("")
    /** from the phone's own index, as the query is typed */
    var local by mutableStateOf(LocalHits())
    /** from YouTube, for `searched` (asked for with the keyboard's search key) */
    var searched by mutableStateOf("")
    var songs by mutableStateOf(emptyList<Song>())
    var cards by mutableStateOf(SearchCards(emptyList(), emptyList(), emptyList()))
    var busy by mutableStateOf(false)
    var failed by mutableStateOf("")
}

/** a song's long-press menu; `from`: the own playlist it was opened in */
class Menu(val song: Song, val from: String?)

/** what every screen needs */
class Ui(val player: PlayerUi, val lib: Library, val catalog: Catalog, val down: Downloads, val yt: Yt, val nav: NavController, val scope: CoroutineScope) {
    var menu by mutableStateOf<Menu?>(null)
    val search = SearchState()
    fun radio(s: Song) { scope.launch { runCatching { Music.unasked(yt.radio(s.id)) }.onSuccess { player.radio(s, it.filter { x -> !lib.disliked(x.id) }) } } }
    /** 👎: never again from a queue or a radio; the song playing now gives way to the next */
    fun dislike(s: Song) {
        lib.toggleDislike(s)
        if (lib.disliked(s.id) && player.id == s.id) player.next()
    }
}
val LocalUi = staticCompositionLocalOf<Ui> { error("no Ui") }

@Composable
fun Root(player: PlayerUi, app: App) {
    val nav = rememberNavController()
    val scope = rememberCoroutineScope()
    val ui = remember { Ui(player, app.library, app.catalog, app.downloads, app.yt, nav, scope) }
    val search = ui.search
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
                composable("liked") { SongsPage(ui, "Liked songs", ui.lib.likes, null, "liked") }
                composable("disliked") { SongsPage(ui, "Disliked songs", ui.lib.dislikes, null) }
                composable("mine/{id}") { e -> ui.lib.playlists.firstOrNull { it.id == e.arguments?.getString("id") }?.let { SongsPage(ui, it.name, it.songs, it.id, "mine/${it.id}") } }
                // a downloaded album, from what the phone kept of it (its own page asks YouTube)
                composable("kept/{id}") { e -> ui.down.lists.firstOrNull { it.id == e.arguments?.getString("id") }?.let { SongsPage(ui, it.title, it.songs, null, it.id) } }
            }
            AskBar()
            if (player.id.isNotEmpty() && route != "player") NowBar(ui)
            if (route != "player") Tabs(ui, route)
        }
        ui.menu?.let { SongMenu(ui, it) }
    }
}

private fun open(nav: NavController, c: Card, player: PlayerUi) = when (c.kind) {
    "artist" -> nav.navigate("artist/${c.id}")
    "playlist" if c.id.startsWith("pl.") || c.id.startsWith("cd.") -> nav.navigate("list/${c.id}") // one of the catalogue's
    "video" -> player.play(listOf(Song(c.id, c.title, c.sub, art = c.art)), 0, round = false)
    else -> nav.navigate("album/${c.id}")
}

@Composable
fun Search(st: SearchState, player: PlayerUi, nav: NavController) {
    val app = LocalContext.current.applicationContext as App
    val yt = app.yt
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    val focus = remember { FocusRequester() }
    // a search is remembered when it led somewhere: the search key, a song played, or a card opened (the screen left)
    DisposableEffect(Unit) { onDispose { if (st.local.songs.isNotEmpty() || st.local.playlists.isNotEmpty() || st.local.artists.isNotEmpty() || st.local.genres.isNotEmpty()) app.searches.add(st.query) } }
    // as it is typed: the phone's own index, after a short breath so a fast typist isn't searched letter by letter
    LaunchedEffect(st.query, app.search.of) {
        val q = st.query
        if (q.isBlank()) { st.local = LocalHits(); return@LaunchedEffect }
        delay(60)
        st.local = withContext(Dispatchers.Default) { app.search.search(q, typing = !q.endsWith(" ")) }
    }
    // the search key: YouTube too, for what the catalogue doesn't have
    fun search() {
        val q = st.query.trim()
        if (q.isEmpty() || st.busy) return
        keyboard?.hide()
        app.searches.add(q)
        st.busy = true; st.failed = ""
        scope.launch {
            try {
                coroutineScope {
                    // the songs from the songs-filtered search (the unfiltered one's often lack the artist), the rest from the unfiltered
                    val songs = async { yt.searchSongs(q) }
                    val cards = async { runCatching { yt.searchCards(q) }.getOrNull() }
                    st.songs = songs.await()
                    st.cards = cards.await() ?: SearchCards(emptyList(), emptyList(), emptyList())
                    st.searched = q
                }
            } catch (e: Exception) {
                st.failed = e.message ?: "Search failed"
            }
            st.busy = false
        }
    }
    // An earlier search tapped: it goes into the box, and the phone's own hits show. The box lets go of the keyboard
    // first: with the keyboard attached, the text put in from outside didn't stay (the owner's Samsung, 2026-12-12:
    // "a tap does nothing"; not reproduced, the keyboard writing its own empty text back is the guess).
    val focusManager = LocalFocusManager.current
    fun pick(q: String) { focusManager.clearFocus(); keyboard?.hide(); st.query = q }
    val more = st.searched.isNotEmpty() && st.searched == st.query.trim() // YouTube's answer is for what is in the box
    val local = st.local
    // artists with their pictures when YouTube has answered; the catalogue's (names only) until then
    val artists = if (more && st.cards.artists.isNotEmpty()) st.cards.artists else local.artists
    val songs = if (more) (local.songs + st.songs).distinctBy { it.id } else local.songs
    Column {
        OutlinedTextField(
            st.query, { st.query = it }, Modifier.fillMaxWidth().padding(12.dp).focusRequester(focus), singleLine = true,
            placeholder = { Text("Songs, artists, albums") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = {
                if (st.busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                else if (st.query.isNotEmpty()) TextButton({ st.query = ""; st.searched = ""; st.failed = ""; focus.requestFocus(); keyboard?.show() }) { Text("✕", color = Color.White, fontSize = 18.sp) }
            },
        )
        if (st.failed.isNotEmpty()) Text(st.failed, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        if (local.corrected.isNotEmpty()) Text("Showing results for “${local.corrected}”", Modifier.padding(horizontal = 16.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        LazyColumn {
            // an empty box: the earlier searches, a tap searches again, ✕ forgets one
            if (st.query.isBlank() && app.searches.list.isNotEmpty()) {
                item { Section("Recent searches") }
                items(app.searches.list, key = { it }) { q ->
                    Row(Modifier.fillMaxWidth().clickable { pick(q) }.padding(start = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(q, Modifier.weight(1f), fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        TextButton({ app.searches.remove(q) }) { Text("✕", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 16.sp) }
                    }
                }
            }
            if (local.genres.isNotEmpty()) item {
                LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(local.genres) { g -> OutlinedButton({ nav.navigate("genre/${g.id}") }) { Text(g.title, color = Color.White) } }
                }
            }
            if (artists.isNotEmpty()) item { ShelfRow(Shelf("Artists", artists.take(10)), player, nav) }
            if (local.playlists.isNotEmpty()) item { ShelfRow(Shelf("Playlists", local.playlists), player, nav) }
            if (more && st.cards.albums.isNotEmpty()) item { ShelfRow(Shelf("Albums", st.cards.albums.take(10)), player, nav) }
            if (songs.isNotEmpty()) item { Section("Songs") }
            itemsIndexed(songs) { i, s -> SongRow(s, s.id == player.id) { app.searches.add(st.query); player.play(songs, i, round = false) } }
            if (more && st.cards.playlists.isNotEmpty()) item { ShelfRow(Shelf("More playlists", st.cards.playlists.take(10)), player, nav) }
            if (!more && st.query.isNotBlank() && !st.busy) item {
                TextButton({ search() }, Modifier.padding(8.dp)) { Text("Search everything for “${st.query.trim()}”") }
            }
        }
    }
}

@Composable
fun Section(title: String) {
    Text(title, Modifier.padding(start = 12.dp, top = 18.dp, bottom = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold)
}

@Composable
fun ShelfRow(shelf: Shelf, player: PlayerUi, nav: NavController) {
    // "Show all": the row as a list, every card a line
    var all by rememberSaveable(shelf.title) { mutableStateOf(false) }
    Column {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
            Box(Modifier.weight(1f)) { Section(shelf.title) }
            if (shelf.items.size > 4) TextButton({ all = !all }) { Text(if (all) "Show fewer" else "Show all", color = MaterialTheme.colorScheme.onSurfaceVariant, fontSize = 13.sp) }
        }
        if (all) for (c in shelf.items) {
            Row(Modifier.fillMaxWidth().clickable { open(nav, c, player) }.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                CardCover(c, 56)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(c.title, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 16.sp)
                    if (c.sub.isNotEmpty()) Text(c.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                OfflinePill(LocalUi.current, c.id)
            }
        }
        else LazyRow(contentPadding = PaddingValues(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            items(shelf.items) { c ->
                Column(Modifier.width(132.dp).clickable { open(nav, c, player) }) {
                    Box {
                        CardCover(c, 132)
                        OfflinePill(LocalUi.current, c.id, Modifier.align(Alignment.TopEnd).padding(6.dp))
                    }
                    Text(c.title, Modifier.padding(top = 6.dp), maxLines = 2, overflow = TextOverflow.Ellipsis, fontSize = 14.sp, lineHeight = 18.sp)
                    if (c.sub.isNotEmpty()) Text(c.sub, maxLines = 1, overflow = TextOverflow.Ellipsis, fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
}

/** a card's picture: the four covers of a checked playlist, an artist's initial when there is no picture, else its own */
@Composable
fun CardCover(c: Card, size: Int) {
    if (c.arts.size >= 4) Mosaic(c.arts, size)
    else if (c.kind == "artist" && c.art.isEmpty()) Box(Modifier.size(size.dp).clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant), Alignment.Center) {
        Text(c.title.take(1).uppercase(), fontSize = (size / 2.75f).sp, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    else AsyncImage(c.art.ifEmpty { null }, null, Modifier.size(size.dp)
        .clip(if (c.kind == "artist") CircleShape else RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentScale = ContentScale.Crop)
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
fun CollectionView(a: Collection, arts: List<String>, player: PlayerUi, nav: NavController, missing: List<List<String>> = emptyList(), search: (String) -> Unit = {}) {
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
                if (a.songs.isNotEmpty()) DownloadButton(LocalUi.current, a.id, a.title, a.songs)
            }
        }
        itemsIndexed(a.songs) { i, s -> SongRow(s, s.id == player.id) { player.play(a.songs, i) } }
        // the songs left out, by name: a tap searches for one, and the listener picks a version
        if (missing.isNotEmpty()) {
            item {
                Text("${if (missing.size == 1) "1 song isn't" else "${missing.size} songs aren't"} on YouTube Music as the same recording. Search for one to pick a version yourself:",
                    Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp, bottom = 4.dp), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            items(missing) { m ->
                val artist = m.getOrElse(0) { "" }; val title = m.getOrElse(1) { "" }
                Text("$artist – $title", Modifier.fillMaxWidth().clickable { search("$artist $title") }.padding(horizontal = 16.dp, vertical = 10.dp), color = Green, fontSize = 15.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}

@Composable
fun ArtistPage(id: String, player: PlayerUi, nav: NavController) {
    val yt = yt()
    val scope = rememberCoroutineScope()
    fun playList(list: String) { scope.launch { runCatching { Music.unasked(yt.radio(list = list)) }.onSuccess { if (it.isNotEmpty()) player.play(it, 0, round = false) } } }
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
