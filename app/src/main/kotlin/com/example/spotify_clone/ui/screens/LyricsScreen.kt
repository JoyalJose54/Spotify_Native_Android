package com.example.spotify_clone.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.spotify_clone.data.lyrics.Lyrics
import com.example.spotify_clone.data.lyrics.LyricsRepository
import com.example.spotify_clone.data.lyrics.LyricsResult
import com.example.spotify_clone.data.models.Song
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest

/** Lyrics over the player. The line being sung is highlighted, and tapping a line jumps to it. */
@Composable
fun LyricsScreen(
    song: Song,
    durationMs: Long,
    positionMs: Long,
    isPlaying: Boolean,
    backgroundColor: Color,
    onPlayPauseClick: () -> Unit,
    onSeek: (Long) -> Unit,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    val view = LocalView.current
    DisposableEffect(view) {
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = false }
    }

    val context = LocalContext.current
    val length = if (song.durationMs > 0) song.durationMs else durationMs
    var attempt by remember { mutableIntStateOf(0) }
    var result by remember(song.id) { mutableStateOf<LyricsResult?>(null) }
    LaunchedEffect(song.id, length, attempt) {
        result = null
        result = LyricsRepository.load(context, song, length)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(backgroundColor)
            // Keeps taps from reaching the player underneath
            .clickable(remember { MutableInteractionSource() }, indication = null) {}
            .padding(top = 48.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.Default.KeyboardArrowDown, "Close lyrics", tint = Color.White, modifier = Modifier.size(32.dp))
            }
            Column(modifier = Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                HeaderText(song.title, 15, FontWeight.Bold, Color.White)
                HeaderText(song.artist, 13, FontWeight.Normal, Color.White.copy(alpha = 0.7f))
            }
            IconButton(onClick = onPlayPauseClick) {
                Icon(
                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    if (isPlaying) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(32.dp)
                )
            }
        }

        when (val current = result) {
            null -> Message { CircularProgressIndicator(color = Color.White) }
            is LyricsResult.Found -> LyricsList(current.lyrics, positionMs, onSeek)
            LyricsResult.NotFound -> Message { MessageText("No lyrics found for this song") }
            LyricsResult.Failed -> Message {
                MessageText("Couldn't load the lyrics. Check your internet connection.")
                TextButton(onClick = { attempt++ }) {
                    Text("Try again", color = Color.White, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun LyricsList(lyrics: Lyrics, positionMs: Long, onSeek: (Long) -> Unit) {
    val listState = rememberLazyListState()
    // Slightly early, so a line lights up as it starts rather than after
    val currentIndex = if (lyrics.isSynced) lyrics.lines.indexOfLast { it.timeMs <= positionMs + 250 } else -1

    // Stops following the song for a moment when the user scrolls
    var isFollowing by remember { mutableStateOf(true) }
    LaunchedEffect(listState) {
        listState.interactionSource.interactions.collectLatest { interaction ->
            when (interaction) {
                is DragInteraction.Start -> isFollowing = false
                is DragInteraction.Stop, is DragInteraction.Cancel -> {
                    delay(3_000)
                    isFollowing = true
                }
            }
        }
    }
    LaunchedEffect(currentIndex, isFollowing) {
        if (currentIndex >= 0 && isFollowing) {
            listState.animateScrollToItem(currentIndex, -listState.layoutInfo.viewportSize.height / 3)
        }
    }

    LazyColumn(
        state = listState,
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 24.dp, end = 24.dp, top = 24.dp, bottom = 160.dp)
    ) {
        itemsIndexed(lyrics.lines) { index, line ->
            val color by animateColorAsState(
                if (!lyrics.isSynced || index == currentIndex) Color.White else Color.White.copy(alpha = 0.45f),
                label = "lyricLine"
            )
            Text(
                text = line.text.ifEmpty { if (lyrics.isSynced) "♪" else "" },
                fontFamily = SpotifyMixFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = if (lyrics.isSynced) 24.sp else 18.sp,
                lineHeight = if (lyrics.isSynced) 32.sp else 26.sp,
                color = color,
                modifier = Modifier
                    .fillMaxWidth()
                    .then(if (lyrics.isSynced) Modifier.clickable { onSeek(line.timeMs) } else Modifier)
                    .padding(vertical = if (lyrics.isSynced) 10.dp else 2.dp)
            )
        }
        item {
            Text(
                text = if (lyrics.isSynced) "Lyrics from LRCLIB" else "These lyrics have no times, so they can't move with the song.\nLyrics from LRCLIB",
                fontFamily = SpotifyMixFontFamily,
                fontSize = 12.sp,
                color = Color.White.copy(alpha = 0.6f),
                modifier = Modifier.padding(top = 32.dp)
            )
        }
    }
}

@Composable
private fun HeaderText(text: String, size: Int, weight: FontWeight, color: Color) {
    Text(
        text = text,
        fontFamily = SpotifyMixFontFamily,
        fontWeight = weight,
        fontSize = size.sp,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Message(content: @Composable () -> Unit) {
    Box(modifier = Modifier.fillMaxSize().padding(32.dp), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { content() }
    }
}

@Composable
private fun MessageText(text: String) {
    Text(text, fontFamily = SpotifyMixFontFamily, fontSize = 16.sp, color = Color.White, textAlign = TextAlign.Center)
}
