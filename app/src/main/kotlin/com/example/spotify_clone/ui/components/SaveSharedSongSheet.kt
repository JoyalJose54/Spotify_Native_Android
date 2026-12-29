package com.example.spotify_clone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.QueueMusic
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.example.spotify_clone.data.models.Song
import com.example.spotify_clone.data.remote.WaitingList
import com.example.spotify_clone.data.remote.WaitingSong
import com.example.spotify_clone.ui.theme.SpotifyColors
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily
import com.example.spotify_clone.utils.MatchResult
import com.example.spotify_clone.utils.SongDuplicateMatcher
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Shown over YouTube: pick a playlist for the shared video and save it for the laptop server. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SaveSharedSongSheet(
    videoId: String,
    waitingList: WaitingList,
    lastPlaylistId: String?,
    onPlaylistUsed: (String) -> Unit,
    onDone: (message: String?) -> Unit
) {
    val scope = rememberCoroutineScope()
    val playlists by remember { waitingList.playlists() }.collectAsState(initial = emptyList())
    val library by remember { waitingList.librarySongs() }.collectAsState(initial = emptyList())
    var details by remember { mutableStateOf<Pair<String, String>?>(null) }
    var isLoading by remember { mutableStateOf(true) }
    var isSaving by remember { mutableStateOf(false) }
    var problem by remember { mutableStateOf<String?>(null) }
    var playlistId by remember { mutableStateOf(lastPlaylistId) }
    val playlist = playlists.firstOrNull { it.id == playlistId }

    LaunchedEffect(videoId) {
        details = WaitingList.videoDetails(videoId)
        isLoading = false
    }
    val match by produceState<Pair<Song, MatchResult>?>(null, details, library) {
        value = details?.let { (title, artist) ->
            withContext(Dispatchers.Default) {
                SongDuplicateMatcher.findMatchesInLibrary(title, library, artist, videoId = videoId).firstOrNull()
            }
        }
    }

    fun run(action: suspend () -> String) {
        val target = playlistId ?: return
        isSaving = true
        problem = null
        scope.launch {
            try {
                val message = action()
                onPlaylistUsed(target)
                onDone(message)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                problem = "Couldn't save it: ${e.message}"
                isSaving = false
            }
        }
    }

    ModalBottomSheet(
        onDismissRequest = { onDone(null) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF1E1E1E)
    ) {
        Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp).padding(bottom = 24.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(
                    model = WaitingList.thumbnail(videoId),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.size(56.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF333333))
                )
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = details?.first ?: if (isLoading) "Loading…" else "YouTube video",
                        fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, color = Color.White,
                        fontSize = 15.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = details?.second ?: if (isLoading) "" else "The title is filled in when it's added",
                        fontFamily = SpotifyMixFontFamily, color = SpotifyColors.lightGrey, fontSize = 13.sp,
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }

            match?.let { (song, result) ->
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = if (result.isSure) "✓ Already in your library: ${song.title}" else "Might be in your library: ${song.title}",
                    fontFamily = SpotifyMixFontFamily, fontSize = 13.sp,
                    color = if (result.isSure) SpotifyColors.green else Color(0xFFFFB300)
                )
            }

            Spacer(modifier = Modifier.height(16.dp))
            Text("Add to playlist", fontFamily = SpotifyMixFontFamily, color = SpotifyColors.lightGrey, fontSize = 13.sp)
            Spacer(modifier = Modifier.height(4.dp))
            LazyColumn(modifier = Modifier.fillMaxWidth().heightIn(max = 280.dp)) {
                items(playlists, key = { it.id }) { item ->
                    val isSelected = item.id == playlistId
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(8.dp))
                            .clickable { playlistId = item.id }
                            .padding(vertical = 12.dp, horizontal = 8.dp)
                    ) {
                        Icon(
                            Icons.Default.QueueMusic, contentDescription = null,
                            tint = if (isSelected) SpotifyColors.green else SpotifyColors.lightGrey, modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(12.dp))
                        Text(
                            text = item.name, fontFamily = SpotifyMixFontFamily, fontSize = 15.sp,
                            color = if (isSelected) SpotifyColors.green else Color.White,
                            maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                        )
                        if (isSelected) Icon(Icons.Default.Check, contentDescription = "Selected", tint = SpotifyColors.green, modifier = Modifier.size(20.dp))
                    }
                }
            }

            problem?.let {
                Spacer(modifier = Modifier.height(8.dp))
                Text(it, fontFamily = SpotifyMixFontFamily, color = Color(0xFFFF5252), fontSize = 13.sp)
            }
            Spacer(modifier = Modifier.height(12.dp))

            val canSave = playlist != null && !isSaving && !isLoading
            val saveForLater: () -> Unit = {
                run {
                    val sent = waitingList.save(
                        WaitingSong(
                            title = details?.first.orEmpty(),
                            artist = details?.second.orEmpty(),
                            videoId = videoId,
                            thumbnailUrl = WaitingList.thumbnail(videoId),
                            playlistId = playlist?.id.orEmpty(),
                            playlistName = playlist?.name.orEmpty()
                        )
                    )
                    if (sent) "Saved. It's added when the laptop server is on."
                    else "Saved on this phone. It's sent when you have internet."
                }
            }
            val existing = match
            if (existing != null) {
                val useExisting: () -> Unit = {
                    run {
                        waitingList.addToPlaylist(playlist?.id.orEmpty(), existing.first.id)
                        "Added the one you have to ${playlist?.name}"
                    }
                }
                SheetButton("Use the one I have", canSave, isMain = existing.second.isSure, onClick = useExisting)
                // The server refuses sure copies, so saving one would do nothing
                if (!existing.second.isSure) SheetButton("Save for later anyway", canSave, isMain = true, onClick = saveForLater)
            } else {
                SheetButton(if (playlist == null) "Pick a playlist" else "Save for later", canSave, isMain = true, onClick = saveForLater)
            }
        }
    }
}

@Composable
private fun SheetButton(text: String, enabled: Boolean, isMain: Boolean, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isMain) SpotifyColors.green else Color(0xFF333333),
            contentColor = if (isMain) Color.Black else Color.White,
            disabledContainerColor = Color(0xFF333333),
            disabledContentColor = SpotifyColors.lightGrey
        ),
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)
    ) {
        Text(text, fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold, fontSize = 15.sp)
    }
}
