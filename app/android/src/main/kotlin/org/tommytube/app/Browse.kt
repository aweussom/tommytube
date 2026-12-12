// Home, the genres and the catalogue's playlists: read from the phone's own copy of the catalogue.
package org.tommytube.app

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.text.style.TextOverflow
import org.tommytube.core.Family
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

// The families' colours (dark end, bright end, text), as the web page's genre tiles have them.
private val FAMILY = listOf(
    Triple(0xFF7A1B4F, 0xFFFF3F9E, 0xFFFF9FD0), Triple(0xFF8A4B00, 0xFFFFB648, 0xFFFFCF7A), Triple(0xFF1F5C3A, 0xFF59D39A, 0xFF8FE7BB),
    Triple(0xFF1B2A7A, 0xFF6CF6FF, 0xFF9FEAFF), Triple(0xFF5A1F8A, 0xFFC07CFF, 0xFFD9B4FF), Triple(0xFF7A2A12, 0xFFFF7A45, 0xFFFFB08F),
    Triple(0xFF0F4F5C, 0xFF3AD1C8, 0xFF8FF0EA), Triple(0xFF5C4A0F, 0xFFE3D04A, 0xFFF2E58F), Triple(0xFF3A3A52, 0xFF9AA3C7, 0xFFC9CFE8),
).map { Triple(Color(it.first), Color(it.second), Color(it.third)) }
private fun colours(i: Int) = FAMILY[i.mod(FAMILY.size)]

/** a family's tile: a gradient button that opens its first genre */
@Composable
private fun Tile(ui: Ui, f: Family, i: Int, modifier: Modifier, wide: Boolean) {
    val (dark, bright) = colours(i)
    Column(
        modifier.height(if (wide) 88.dp else 96.dp).clip(RoundedCornerShape(10.dp)).background(Brush.linearGradient(listOf(dark, bright)))
            .clickable { ui.nav.navigate("genre/${f.genres[0][0]}") }.padding(12.dp),
        verticalArrangement = Arrangement.Bottom,
    ) {
        Text(f.name, fontSize = if (wide) 24.sp else 18.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, lineHeight = 21.sp)
        Text(if (f.id == "sing") "Sing-along playlists" else f.genres.joinToString(", ") { g -> g.getOrElse(1) { g[0] } },
            fontSize = 12.sp, color = Color.White.copy(alpha = 0.9f), maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** a genre's chip, in its family's colour; filled when it is the one shown */
@Composable
private fun Chip(ui: Ui, g: List<String>, i: Int, on: Boolean = false) {
    val (_, bright, text) = colours(i)
    Text(g.getOrElse(1) { g[0] }, Modifier.clip(RoundedCornerShape(16.dp))
        .then(if (on) Modifier.background(bright) else Modifier.border(1.dp, bright.copy(alpha = 0.6f), RoundedCornerShape(16.dp)))
        .clickable { ui.nav.navigate("genre/${g[0]}") { if (on) launchSingleTop = true } }.padding(horizontal = 11.dp, vertical = 6.dp),
        color = if (on) Color.Black else text, fontSize = 13.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Normal)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowsePage(ui: Ui, catalog: Catalog) {
    if (catalog.at == 0L) return NoCatalog()
    Loaded("families${catalog.at}", { withContext(Dispatchers.IO) { catalog.families().filter { it.genres.isNotEmpty() } } }) { families ->
        val numbered = families.withIndex().toList()
        // "Sing" across the whole width, the rest two and two
        val wide = numbered.filter { it.value.id == "sing" }
        LazyColumn(Modifier.padding(horizontal = 12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            item { Text("Browse all", Modifier.padding(top = 8.dp), fontSize = 20.sp, fontWeight = FontWeight.Bold) }
            items(wide) { (i, f) -> Tile(ui, f, i, Modifier.fillMaxWidth(), true) }
            items(numbered.filter { it.value.id != "sing" }.chunked(2)) { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    for ((i, f) in pair) Tile(ui, f, i, Modifier.weight(1f), false)
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
            item {
                FlowRow(Modifier.padding(top = 4.dp, bottom = 12.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for ((i, f) in numbered) if (f.genres.size > 1) for (g in f.genres) Chip(ui, g, i)
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GenrePage(ui: Ui, catalog: Catalog, id: String) {
    Column {
        Back(ui.nav)
        Loaded("genre$id${catalog.at}", {
            withContext(Dispatchers.IO) {
                val families = catalog.families().filter { it.genres.isNotEmpty() }
                Triple(catalog.genre(id) ?: Page(), families.indexOfFirst { f -> f.genres.any { it[0] == id } }, families)
            }
        }) { (page, i, families) ->
            val f = families.getOrNull(i)
            LazyColumn {
                item {
                    Column(Modifier.padding(horizontal = 12.dp)) {
                        Text(if (f != null && f.genres.size == 1) f.name else page.name, fontSize = 28.sp, fontWeight = FontWeight.Bold, color = if (f != null) colours(i).third else Color.White)
                        // the family's other genres, one tap away
                        if (f != null && f.genres.size > 1) FlowRow(Modifier.padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (g in f.genres) Chip(ui, g, i, g[0] == id)
                        }
                    }
                }
                if (page.songs.isNotEmpty()) item { Section("Songs") }
                itemsIndexed(page.songs) { n, s -> SongRow(s, s.id == ui.player.id) { ui.player.play(page.songs, n) } }
                items(page.shelves) { ShelfRow(it, ui.player, ui.nav) }
            }
        }
    }
}

@Composable
fun ListPage(ui: Ui, catalog: Catalog, id: String) {
    Column {
        Back(ui.nav)
        Loaded("list$id${catalog.at}", { withContext(Dispatchers.IO) { catalog.list(id) ?: error("This playlist isn't in the catalogue") } }) { (a, arts, missing) ->
            CollectionView(a, arts, ui.player, ui.nav, missing) { q -> ui.search.query = q; ui.nav.navigate("search") }
        }
    }
}
