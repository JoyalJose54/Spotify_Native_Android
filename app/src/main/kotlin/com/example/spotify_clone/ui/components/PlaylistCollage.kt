package com.example.spotify_clone.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.ArrowCircleDown
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.isSpecified
import androidx.compose.ui.platform.LocalContext
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import coil3.request.crossfade
import com.example.spotify_clone.data.models.Playlist
import com.example.spotify_clone.data.models.Song
import com.example.spotify_clone.ui.theme.SpotifyColors

@Composable
private fun BuiltInCover(playlist: Playlist, size: Dp, cornerRadius: Dp, modifier: Modifier) {
    val isLiked = playlist.id == Playlist.LIKED_SONGS_ID
    val colors = if (isLiked) listOf(Color(0xFF4A1FB8), Color(0xFF8E8EE5), Color(0xFFC4EAD9))
    else listOf(Color(0xFF0B5D2A), Color(0xFF1ED760))
    Box(
        modifier = (if (size.isSpecified) modifier.size(size) else modifier.fillMaxWidth().aspectRatio(1f))
            .clip(RoundedCornerShape(cornerRadius))
            .background(Brush.linearGradient(colors)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = if (isLiked) Icons.Default.Favorite else Icons.Default.ArrowCircleDown,
            contentDescription = playlist.name,
            tint = Color.White,
            modifier = Modifier.fillMaxSize(0.45f)
        )
    }
}

@Composable
fun PlaylistCollage(
    playlist: Playlist,
    currentTracks: List<Song> = emptyList(),
    size: Dp = 140.dp,
    modifier: Modifier = Modifier,
    cornerRadius: Dp = 4.dp
) {
    if (playlist.id == Playlist.LIKED_SONGS_ID || playlist.id == Playlist.DOWNLOADS_ID) {
        BuiltInCover(playlist, size, cornerRadius, modifier)
        return
    }
    val context = LocalContext.current
    val tracks = if (currentTracks.isNotEmpty()) currentTracks else playlist.tracks
    val selectedUrls = androidx.compose.runtime.remember(playlist.imageUrl, tracks) {
        if (playlist.imageUrl.isNotEmpty()) emptyList()
        else {
            val list = ArrayList<String>(4)
            for (track in tracks) {
                if (track.imageUrl.isNotEmpty()) {
                    list.add(track.imageUrl)
                    if (list.size == 4) break
                }
            }
            list
        }
    }

    val finalGridUrls = androidx.compose.runtime.remember(selectedUrls) {
        if (selectedUrls.isNotEmpty()) {
            List(4) { i -> selectedUrls[i % selectedUrls.size] }
        } else {
            emptyList()
        }
    }

    val singleImageRequest = androidx.compose.runtime.remember(playlist.imageUrl, selectedUrls) {
        val targetUrl = playlist.imageUrl.ifEmpty { selectedUrls.firstOrNull() ?: "" }
        if (targetUrl.isNotEmpty()) {
            ImageRequest.Builder(context)
                .data(targetUrl)
                .size(240, 240)
                .crossfade(150)
                .build()
        } else null
    }

    val gridImageRequests = androidx.compose.runtime.remember(finalGridUrls) {
        if (finalGridUrls.size == 4) {
            finalGridUrls.map { url ->
                ImageRequest.Builder(context)
                    .data(url)
                    .size(140, 140)
                    .crossfade(150)
                    .build()
            }
        } else emptyList()
    }

    val boxModifier = if (size.isSpecified) {
        modifier.size(size)
    } else {
        modifier.fillMaxWidth().aspectRatio(1f)
    }

    Box(
        modifier = boxModifier
            .clip(RoundedCornerShape(cornerRadius))
            .background(SpotifyColors.surface),
        contentAlignment = Alignment.Center
    ) {
        if (singleImageRequest != null && (playlist.imageUrl.isNotEmpty() || selectedUrls.size == 1)) {
            AsyncImage(
                model = singleImageRequest,
                contentDescription = playlist.name,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize()
            )
        } else if (gridImageRequests.size == 4) {
            Column(modifier = Modifier.fillMaxSize()) {
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AsyncImage(
                        model = gridImageRequests[0],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    AsyncImage(
                        model = gridImageRequests[1],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
                Row(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    AsyncImage(
                        model = gridImageRequests[2],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                    AsyncImage(
                        model = gridImageRequests[3],
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.weight(1f).fillMaxHeight()
                    )
                }
            }
        } else {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.QueueMusic,
                contentDescription = null,
                tint = SpotifyColors.lightGrey,
                modifier = Modifier.size(size * 0.4f)
            )
        }
    }
}
