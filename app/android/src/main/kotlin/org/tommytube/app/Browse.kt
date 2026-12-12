// Home, the genres and the catalogue's playlists: read from the phone's own copy of the catalogue.
package org.tommytube.app

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import androidx.compose.ui.platform.LocalContext
import org.tommytube.core.Card
import org.tommytube.core.Page
import org.tommytube.core.Shelf

@Composable
private fun NoCatalog() {
    Text("The catalogue isn't on this phone yet. Search works without it.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun PageView(ui: Ui, page: Page, title: String) {
    LazyColumn {
        if (title.isNotEmpty()) item { Text(title, Modifier.padding(start = 12.dp, top = 8.dp), fontSize = 28.sp, fontWeight = FontWeight.Bold) }
        if (page.songs.isNotEmpty()) item { Section("Songs") }
        itemsIndexed(page.songs) { i, s -> SongRow(s, s.id == ui.player.id) { ui.player.play(page.songs, i) } }
        items(page.shelves) { ShelfRow(it, ui.player, ui.nav) }
    }
}

@Composable
fun HomePage(ui: Ui, catalog: Catalog) {
    if (catalog.at == 0L) return NoCatalog()
    val app = LocalContext.current.applicationContext as App
    Loaded("home${catalog.at}:${app.history.plays}:${ui.lib.likes.size}", {
        withContext(Dispatchers.IO) {
            val page = catalog.home() ?: Page()
            // this listener's own shelves first: what was played, and playlists with most of the artists played and liked
            val recent = app.history.recent()
            val artists = app.history.artists().toMutableMap()
            for (s in ui.lib.likes) if (s.artistId.isNotEmpty()) artists[s.artistId] = (artists[s.artistId] ?: 0) + 3
            val own = listOf(
                Shelf("Recently played", recent.map { Card(it.id, "video", it.title, it.artist, it.art) }),
                Shelf("You might like", catalog.listsWith(artists)),
            ).filter { it.items.isNotEmpty() }
            page.copy(shelves = own + page.shelves)
        }
    }) { PageView(ui, it, "") }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowsePage(ui: Ui, catalog: Catalog) {
    if (catalog.at == 0L) return NoCatalog()
    Loaded("families${catalog.at}", { withContext(Dispatchers.IO) { catalog.families() } }) { families ->
        LazyColumn {
            items(families.filter { it.genres.isNotEmpty() }) { f ->
                Section(f.name)
                FlowRow(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    for (g in f.genres) OutlinedButton({ ui.nav.navigate("genre/${g[0]}") }) { Text(g.getOrElse(1) { g[0] }, color = Color.White) }
                }
            }
        }
    }
}

@Composable
fun GenrePage(ui: Ui, catalog: Catalog, id: String) {
    Column {
        Back(ui.nav)
        Loaded("genre$id${catalog.at}", { withContext(Dispatchers.IO) { catalog.genre(id) ?: Page() } }) { PageView(ui, it, it.name) }
    }
}

@Composable
fun ListPage(ui: Ui, catalog: Catalog, id: String) {
    Column {
        Back(ui.nav)
        Loaded("list$id${catalog.at}", { withContext(Dispatchers.IO) { catalog.list(id) ?: error("This playlist isn't in the catalogue") } }) { (a, arts) ->
            CollectionView(a, arts, ui.player, ui.nav)
        }
    }
}
