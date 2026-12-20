package com.example.spotify_clone.ui.components

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import com.example.spotify_clone.data.downloads.Downloads
import com.example.spotify_clone.data.models.Song
import com.example.spotify_clone.ui.theme.SpotifyColors
import com.example.spotify_clone.utils.songCount
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily

/** Songs in the library take about this much space for each second. */
private const val BYTES_PER_SECOND = 16_000L
private const val TYPICAL_SONG_MS = 240_000L

/** Asks before downloading, stopping or removing a whole playlist. */
@Composable
fun DownloadDialog(
    songs: List<Song>,
    downloadedIds: Set<String>,
    downloadingIds: Set<String>,
    onDismiss: () -> Unit
) {
    val waiting = songs.filter { it.id in downloadingIds }
    val missing = songs.filter { it.id !in downloadedIds }
    val title: String
    val text: String
    val confirm: String
    val action: () -> Unit
    when {
        waiting.isNotEmpty() -> {
            title = "Stop downloading?"
            text = "${songCount(waiting.size)} still waiting. Songs already downloaded are kept."
            confirm = "Stop"
            action = { Downloads.cancel(waiting.map { it.id }) }
        }
        missing.isNotEmpty() -> {
            val seconds = missing.sumOf { if (it.durationMs > 0) it.durationMs else TYPICAL_SONG_MS } / 1000
            val megabytes = (seconds * BYTES_PER_SECOND / 1_000_000).coerceAtLeast(1)
            title = "Download ${songCount(missing.size)}?"
            text = "This needs about $megabytes MB on your phone. It also uses mobile data if you're not on Wi-Fi."
            confirm = "Download"
            action = { Downloads.download(missing) }
        }
        else -> {
            title = "Remove downloads?"
            text = "${songCount(songs.size)} will be removed from your phone's storage, but stay in your library."
            confirm = "Remove"
            action = { Downloads.remove(songs.map { it.id }) }
        }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = SpotifyColors.surface,
        title = { Text(title, fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = Color.White) },
        text = { Text(text, fontFamily = SpotifyMixFontFamily, color = SpotifyColors.lightGrey) },
        confirmButton = {
            TextButton(onClick = {
                action()
                onDismiss()
            }) {
                Text(confirm, fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = SpotifyColors.green)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel", fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = SpotifyColors.lightGrey)
            }
        }
    )
}
