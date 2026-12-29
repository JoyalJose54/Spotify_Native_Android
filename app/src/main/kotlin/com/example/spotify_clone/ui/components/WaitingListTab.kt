package com.example.spotify_clone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.spotify_clone.data.remote.WaitingSong
import com.example.spotify_clone.data.remote.WaitingSongs
import com.example.spotify_clone.ui.theme.SpotifyColors
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily

private val Amber = Color(0xFFFFB300)
private val Red = Color(0xFFFF5252)

/** Shown under the search box while the laptop server is off. */
@Composable
fun SaveForLaterCard(query: String, onSave: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp)
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(Color(0xFF1E1E1E))
            .padding(14.dp)
    ) {
        Text(
            "The laptop server is off",
            fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = Color.White, fontSize = 14.sp
        )
        Text(
            if (query.isEmpty()) "Type a song and its artist to save it for later. To pick the exact video, share it to this app from YouTube."
            else "Save it now, and the first YouTube result is added when the server is on.",
            fontFamily = SpotifyMixFontFamily, color = SpotifyColors.lightGrey, fontSize = 12.sp
        )
        if (query.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Button(
                onClick = onSave,
                colors = ButtonDefaults.buttonColors(containerColor = SpotifyColors.green, contentColor = Color.Black),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(
                    "Save \"$query\" for later", fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold,
                    fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
fun WaitingListTab(
    list: WaitingSongs,
    onRetry: (WaitingSong) -> Unit,
    onRemove: (List<WaitingSong>) -> Unit
) {
    if (list.songs.isEmpty()) {
        Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
            Text(
                text = if (list.isBlocked) "Your Firebase rules don't allow the waiting list yet."
                else "No songs waiting.\n\nIn YouTube, tap Share and choose this app. The song is added when the laptop server is on.",
                fontFamily = SpotifyMixFontFamily, fontSize = 14.sp, textAlign = TextAlign.Center,
                color = if (list.isBlocked) Red else SpotifyColors.lightGrey
            )
        }
        return
    }
    val finished = list.songs.filter { it.isFinished }
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 100.dp)
    ) {
        if (finished.isNotEmpty()) item(key = "clear") {
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                TextButton(onClick = { onRemove(finished) }) {
                    Text("Clear finished", fontFamily = SpotifyMixFontFamily, color = SpotifyColors.lightGrey, fontSize = 13.sp)
                }
            }
        }
        items(list.songs, key = { it.id }) { song ->
            WaitingSongRow(song, onRetry = { onRetry(song) }, onRemove = { onRemove(listOf(song)) })
        }
    }
}

@Composable
private fun WaitingSongRow(song: WaitingSong, onRetry: () -> Unit, onRemove: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Box(
            modifier = Modifier.size(52.dp).clip(RoundedCornerShape(4.dp)).background(SpotifyColors.surface),
            contentAlignment = Alignment.Center
        ) {
            if (song.thumbnailUrl.isEmpty()) Icon(Icons.Default.MusicNote, contentDescription = null, tint = SpotifyColors.lightGrey)
            else AsyncImage(
                model = song.thumbnailUrl, contentDescription = null,
                contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize()
            )
        }
        Spacer(modifier = Modifier.width(12.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                song.title.ifEmpty { "YouTube video" }, fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold,
                color = Color.White, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            Text(
                listOf(song.artist, song.playlistName).filter { it.isNotEmpty() }.joinToString(" • "),
                fontFamily = SpotifyMixFontFamily, color = SpotifyColors.lightGrey, fontSize = 12.sp,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            val (label, color) = when (song.status) {
                WaitingSong.ADDING -> "Adding…" to Amber
                WaitingSong.ADDED -> "✓ Added" to SpotifyColors.green
                WaitingSong.DUPLICATE -> "✓ Already in your library" to SpotifyColors.green
                WaitingSong.FAILED -> "Failed" to Red
                else -> "Waiting for the laptop server" to SpotifyColors.lightGrey
            }
            Text(
                if (song.message.isEmpty()) label else "$label: ${song.message}",
                fontFamily = SpotifyMixFontFamily, color = color, fontSize = 12.sp, maxLines = 3, overflow = TextOverflow.Ellipsis
            )
        }
        if (song.status == WaitingSong.FAILED) TextButton(onClick = onRetry) {
            Text("Try again", fontFamily = SpotifyMixFontFamily, color = SpotifyColors.green, fontWeight = FontWeight.Bold, fontSize = 12.sp)
        }
        // Removing it now would not stop the server
        if (song.status != WaitingSong.ADDING) IconButton(onClick = onRemove) {
            Icon(Icons.Default.Close, contentDescription = "Remove", tint = SpotifyColors.lightGrey, modifier = Modifier.size(20.dp))
        }
    }
}
