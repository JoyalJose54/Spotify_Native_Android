package com.example.spotify_clone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircleOutline
import androidx.compose.material.icons.filled.MusicNote
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.RadioButtonUnchecked
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.spotify_clone.data.models.Song
import com.example.spotify_clone.data.remote.FirebaseRepository
import com.example.spotify_clone.ui.theme.SpotifyColors
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily
import com.example.spotify_clone.utils.DuplicateGroup
import com.example.spotify_clone.utils.SongDuplicateMatcher
import com.example.spotify_clone.utils.thumbnailUrl
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private val Amber = Color(0xFFFFB300)
private val Danger = Color(0xFFFF5252)

/** A removal waiting for the user's yes: each copy with the song it is merged into. */
private class PendingRemoval(val title: String, val copies: List<Pair<Song, Song>>)

/** Lists copies of the same song, and deletes the extra copies from the database and storage. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DuplicateResolverSheet(
    repository: FirebaseRepository,
    onDismiss: () -> Unit
) {
    val allSongs by remember(repository) { repository.streamAllSongs() }.collectAsState<List<Song>, List<Song>?>(initial = null)
    val groups by produceState<List<DuplicateGroup>?>(null, allSongs) {
        val songs = allSongs ?: return@produceState
        value = withContext(Dispatchers.Default) { SongDuplicateMatcher.findDuplicatesInLibrary(songs) }
    }
    // The copy to keep in each group, by the group's suggested song; the user can pick another
    val keepChoice = remember { mutableStateMapOf<String, String>() }
    var pending by remember { mutableStateOf<PendingRemoval?>(null) }
    var progress by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun keptSong(group: DuplicateGroup) = group.songs.firstOrNull { it.id == keepChoice[group.keep.id] } ?: group.keep
    fun copiesToRemove(group: DuplicateGroup): List<Pair<Song, Song>> {
        val keep = keptSong(group)
        return group.songs.filter { it.id != keep.id }.map { it to keep }
    }

    ModalBottomSheet(
        onDismissRequest = { if (progress == null) onDismiss() },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF141414)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.92f)
                .padding(horizontal = 20.dp)
        ) {
            val current = groups
            when {
                current == null -> CenterMessage {
                    CircularProgressIndicator(color = SpotifyColors.green)
                    Spacer(Modifier.height(16.dp))
                    BodyText("Comparing every song in your library…")
                }
                current.isEmpty() -> CenterMessage {
                    Icon(Icons.Default.CheckCircleOutline, null, tint = SpotifyColors.green, modifier = Modifier.size(64.dp))
                    Spacer(Modifier.height(16.dp))
                    Text("No duplicates", fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, fontSize = 20.sp, color = Color.White)
                    Spacer(Modifier.height(8.dp))
                    BodyText("Every song in your library is a different recording.")
                    message?.let { Spacer(Modifier.height(8.dp)); BodyText(it, SpotifyColors.green) }
                }
                else -> {
                    val sure = current.filter { it.isSure }
                    Text("Duplicate songs", fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = Color.White)
                    Spacer(Modifier.height(4.dp))
                    BodyText(
                        "${current.size} ${if (current.size == 1) "song has" else "songs have"} copies • " +
                            "${current.sumOf { it.songs.size - 1 }} extra ${if (current.sumOf { it.songs.size - 1 } == 1) "copy" else "copies"}",
                        textAlign = TextAlign.Start
                    )
                    BodyText(
                        "Tap a song to keep that copy. Removing a copy moves its playlists and like to the one you keep.",
                        textAlign = TextAlign.Start
                    )
                    message?.let { BodyText(it, SpotifyColors.green, TextAlign.Start) }
                    if (sure.size > 1) {
                        Spacer(Modifier.height(10.dp))
                        Button(
                            onClick = {
                                pending = PendingRemoval("all sure duplicates", sure.flatMap { copiesToRemove(it) })
                            },
                            enabled = progress == null,
                            colors = ButtonDefaults.buttonColors(containerColor = SpotifyColors.green),
                            shape = RoundedCornerShape(20.dp)
                        ) {
                            Text(
                                "Remove all sure copies (${sure.sumOf { it.songs.size - 1 }})",
                                fontFamily = SpotifyMixFontFamily,
                                fontWeight = FontWeight.Bold,
                                color = Color.Black
                            )
                        }
                    }
                    progress?.let {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = SpotifyColors.green, strokeWidth = 2.dp, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(8.dp))
                            BodyText(it, textAlign = TextAlign.Start)
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(current, key = { it.keep.id }) { group ->
                            GroupCard(
                                group = group,
                                keep = keptSong(group),
                                enabled = progress == null,
                                onKeep = { keepChoice[group.keep.id] = it.id },
                                onRemove = { pending = PendingRemoval("\"${group.keep.title}\"", copiesToRemove(group)) }
                            )
                        }
                        item { Spacer(Modifier.height(40.dp)) }
                    }
                }
            }
        }
    }

    pending?.let { removal ->
        val count = removal.copies.size
        AlertDialog(
            onDismissRequest = { pending = null },
            containerColor = SpotifyColors.surface,
            title = {
                Text(
                    "Delete ${if (count == 1) "1 copy" else "$count copies"}?",
                    fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = Color.White
                )
            },
            text = {
                Column {
                    BodyText(
                        "Of ${removal.title}. These are deleted for good from your database and storage:",
                        textAlign = TextAlign.Start
                    )
                    Spacer(Modifier.height(8.dp))
                    removal.copies.take(6).forEach { (copy, _) ->
                        Text("• ${copy.title} – ${copy.artist}", fontFamily = SpotifyMixFontFamily, fontSize = 13.sp, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    if (count > 6) BodyText("…and ${count - 6} more", textAlign = TextAlign.Start)
                    Spacer(Modifier.height(8.dp))
                    BodyText("Playlists and likes move to the copy you keep. This can't be undone.", textAlign = TextAlign.Start)
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        pending = null
                        scope.launch {
                            var done = 0
                            var failed = 0
                            for ((copy, keep) in removal.copies) {
                                progress = "Deleting ${done + failed + 1} of $count…"
                                try {
                                    repository.removeDuplicate(copy.id, keep.id)
                                    done++
                                } catch (e: Exception) {
                                    failed++
                                }
                            }
                            progress = null
                            message = "Deleted ${if (done == 1) "1 copy" else "$done copies"}" +
                                if (failed > 0) ". $failed couldn't be deleted: check your connection and try again." else "."
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Danger)
                ) {
                    Text("Delete", fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = Color.White)
                }
            },
            dismissButton = {
                TextButton(onClick = { pending = null }) {
                    Text("Cancel", fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = SpotifyColors.lightGrey)
                }
            }
        )
    }
}

@Composable
private fun GroupCard(
    group: DuplicateGroup,
    keep: Song,
    enabled: Boolean,
    onKeep: (Song) -> Unit,
    onRemove: () -> Unit
) {
    val accent = if (group.isSure) SpotifyColors.green else Amber
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(Color(0xFF1E1E1E))
            .border(1.dp, accent.copy(alpha = 0.35f), RoundedCornerShape(12.dp))
            .padding(12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                if (group.isSure) "SAME SONG" else "PROBABLY THE SAME",
                fontFamily = SpotifyMixFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = 10.sp,
                color = Color.Black,
                modifier = Modifier
                    .clip(RoundedCornerShape(4.dp))
                    .background(accent)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(group.reason, fontFamily = SpotifyMixFontFamily, fontSize = 12.sp, color = SpotifyColors.lightGrey, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        Spacer(Modifier.height(8.dp))
        group.songs.forEach { song ->
            CopyRow(song, isKept = song.id == keep.id, enabled = enabled) { onKeep(song) }
        }
        Spacer(Modifier.height(6.dp))
        OutlinedButton(
            onClick = onRemove,
            enabled = enabled,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.align(Alignment.End)
        ) {
            val extra = group.songs.size - 1
            Text(
                "Delete ${if (extra == 1) "the other copy" else "$extra other copies"}",
                fontFamily = SpotifyMixFontFamily,
                fontWeight = FontWeight.Bold,
                color = Danger
            )
        }
    }
}

@Composable
private fun CopyRow(song: Song, isKept: Boolean, enabled: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            if (isKept) Icons.Default.RadioButtonChecked else Icons.Default.RadioButtonUnchecked,
            contentDescription = if (isKept) "Keeping this copy" else "Keep this copy instead",
            tint = if (isKept) SpotifyColors.green else SpotifyColors.lightGrey,
            modifier = Modifier.size(22.dp)
        )
        Spacer(Modifier.width(10.dp))
        Box(
            modifier = Modifier.size(46.dp).clip(RoundedCornerShape(4.dp)).background(SpotifyColors.surface),
            contentAlignment = Alignment.Center
        ) {
            if (song.imageUrl.isNotEmpty()) {
                AsyncImage(model = thumbnailUrl(song.imageUrl), contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            } else {
                Icon(Icons.Default.MusicNote, null, tint = SpotifyColors.lightGrey)
            }
        }
        Spacer(Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(song.title, fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = Color.White, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(
                listOf(song.artist, formatLength(song.durationMs)).filter { it.isNotEmpty() }.joinToString(" • "),
                fontFamily = SpotifyMixFontFamily, fontSize = 12.sp, color = SpotifyColors.lightGrey, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        Spacer(Modifier.width(8.dp))
        Text(
            if (isKept) "KEEP" else "DELETE",
            fontFamily = SpotifyMixFontFamily,
            fontWeight = FontWeight.Bold,
            fontSize = 10.sp,
            color = if (isKept) SpotifyColors.green else Danger
        )
    }
}

@Composable
private fun CenterMessage(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) { content() }
}

@Composable
private fun BodyText(text: String, color: Color = SpotifyColors.lightGrey, textAlign: TextAlign = TextAlign.Center) {
    Text(text, fontFamily = SpotifyMixFontFamily, fontSize = 13.sp, color = color, textAlign = textAlign, modifier = Modifier.padding(vertical = 2.dp))
}

private fun formatLength(ms: Long): String =
    if (ms <= 0) "" else "%d:%02d".format(ms / 60_000, (ms / 1000) % 60)
