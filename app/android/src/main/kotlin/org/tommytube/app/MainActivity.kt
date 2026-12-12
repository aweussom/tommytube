package org.tommytube.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.tommytube.core.Song

val Green = Color(0xFF2FB966)
private val Colors = darkColorScheme(
    primary = Green, onPrimary = Color.Black, background = Color(0xFF121212), surface = Color(0xFF121212),
    surfaceVariant = Color(0xFF242424), onBackground = Color.White, onSurface = Color.White, onSurfaceVariant = Color(0xFFB3B3B3),
)

class MainActivity : ComponentActivity() {
    private val player = PlayerUi()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // the song in the notification shade and on the lock screen
        if (Build.VERSION.SDK_INT >= 33) registerForActivityResult(ActivityResultContracts.RequestPermission()) {}.launch(Manifest.permission.POST_NOTIFICATIONS)
        setContent {
            MaterialTheme(colorScheme = Colors) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) { Root(player) }
            }
        }
    }

    override fun onStart() { super.onStart(); player.connect(this) }
    override fun onStop() { player.disconnect(); super.onStop() }
}

@Composable
fun Root(player: PlayerUi) {
    Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
        Box(Modifier.weight(1f)) { Search(player) }
        if (player.id.isNotEmpty()) NowBar(player)
    }
}

@Composable
fun Search(player: PlayerUi) {
    val yt = (LocalContext.current.applicationContext as App).yt
    val scope = rememberCoroutineScope()
    val keyboard = LocalSoftwareKeyboardController.current
    var query by rememberSaveable { mutableStateOf("") }
    var songs by remember { mutableStateOf(emptyList<Song>()) }
    var busy by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf("") }
    fun search() {
        val q = query.trim()
        if (q.isEmpty() || busy) return
        keyboard?.hide()
        busy = true; failed = ""
        scope.launch {
            try { songs = yt.searchSongs(q) } catch (e: Exception) { failed = e.message ?: "Search failed" }
            busy = false
        }
    }
    Column {
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth().padding(12.dp), singleLine = true,
            placeholder = { Text("Songs, artists, albums") },
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = { if (busy) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp) },
        )
        if (failed.isNotEmpty()) Text(failed, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.error)
        LazyColumn {
            itemsIndexed(songs, key = { _, s -> s.id }) { i, s -> SongRow(s, s.id == player.id) { player.play(songs, i) } }
        }
    }
}

@Composable
fun SongRow(s: Song, current: Boolean, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
        Cover(s.art, 48)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(s.title, maxLines = 1, overflow = TextOverflow.Ellipsis, color = if (current) Green else MaterialTheme.colorScheme.onSurface)
            Text(listOf(s.artist, s.album).filter { it.isNotEmpty() }.joinToString(" • "), maxLines = 1, overflow = TextOverflow.Ellipsis,
                fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (s.len > 0) Text("%d:%02d".format(s.len / 60, s.len % 60), fontSize = 13.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
fun Cover(url: String, dp: Int) {
    AsyncImage(url.ifEmpty { null }, null, Modifier.size(dp.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceVariant))
}

@Composable
fun NowBar(player: PlayerUi) {
    // the position only moves when someone asks for it
    LaunchedEffect(player.playing) { while (player.playing) { player.controller?.let(player::sync); delay(500) } }
    Column(Modifier.background(MaterialTheme.colorScheme.surfaceVariant)) {
        LinearProgressIndicator(
            { if (player.duration > 0) (player.position.toFloat() / player.duration).coerceIn(0f, 1f) else 0f },
            Modifier.fillMaxWidth(), color = Green, trackColor = Color.Transparent, drawStopIndicator = {},
        )
        Row(Modifier.fillMaxWidth().clickable { player.toggle() }.padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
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
