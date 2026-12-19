package com.example.spotify_clone.ui.screens

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import coil3.compose.AsyncImage
import com.example.spotify_clone.data.remote.FirebaseRepository
import com.example.spotify_clone.data.remote.WrappedStats
import com.example.spotify_clone.ui.theme.SpotifyColors
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.NumberFormat

private const val SLIDE_MS = 6000f
private const val SLIDE_COUNT = 5

private val slideColors = listOf(
    listOf(Color(0xFFE91E63), Color(0xFF7C4DFF)),
    listOf(Color(0xFF1DB954), Color(0xFF00695C)),
    listOf(Color(0xFFFF7043), Color(0xFFAD1457)),
    listOf(Color(0xFF5E35B1), Color(0xFF0277BD)),
    listOf(Color(0xFF212121), Color(0xFF121212))
)

private sealed interface WrappedState {
    data object Loading : WrappedState
    data object Failed : WrappedState
    data class Ready(val stats: WrappedStats) : WrappedState
}

/** Story-style summary of the user's plays. Tap the sides to move, hold to pause. */
@Composable
fun WrappedScreen(
    repository: FirebaseRepository,
    userName: String,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)

    var attempt by remember { mutableIntStateOf(0) }
    var state by remember { mutableStateOf<WrappedState>(WrappedState.Loading) }
    LaunchedEffect(attempt) {
        state = WrappedState.Loading
        state = repository.fetchWrappedStats()
            .fold({ WrappedState.Ready(it) }, { WrappedState.Failed })
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpotifyColors.black)
            // Keeps touches from reaching the screen underneath
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        when (val current = state) {
            WrappedState.Loading -> CircularProgressIndicator(
                color = SpotifyColors.green,
                modifier = Modifier.align(Alignment.Center)
            )
            WrappedState.Failed -> Message(
                title = "Couldn't load your Wrapped",
                body = "Check your internet connection and try again.",
                button = "Try again",
                onClick = { attempt++ }
            )
            is WrappedState.Ready ->
                if (current.stats.topSongs.isEmpty()) {
                    Message(
                        title = "Your story starts here",
                        body = "Play some songs, then come back to see your Wrapped.",
                        button = "Got it",
                        onClick = onClose
                    )
                } else {
                    Story(stats = current.stats, userName = userName)
                }
        }

        IconButton(
            onClick = onClose,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .systemBarsPadding()
                .padding(top = 12.dp, end = 4.dp)
        ) {
            Icon(Icons.Default.Close, contentDescription = "Close", tint = Color.White)
        }
    }
}

@Composable
private fun Story(stats: WrappedStats, userName: String) {
    var slide by remember { mutableIntStateOf(0) }
    var paused by remember { mutableStateOf(false) }
    val progress = remember(slide) { Animatable(0f) }

    // The last slide stays open so there is time to share it
    LaunchedEffect(slide, paused) {
        if (paused) return@LaunchedEffect
        val remaining = ((1f - progress.value) * SLIDE_MS).toInt()
        progress.animateTo(1f, tween(remaining, easing = LinearEasing))
        if (slide < SLIDE_COUNT - 1) slide++
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = {
                        paused = true
                        tryAwaitRelease()
                        paused = false
                    },
                    onLongPress = { /* Holding only pauses */ },
                    onTap = { offset ->
                        when {
                            offset.x < size.width / 3f -> if (slide > 0) slide--
                            slide < SLIDE_COUNT - 1 -> slide++
                        }
                    }
                )
            }
    ) {
        AnimatedContent(
            targetState = slide,
            transitionSpec = {
                (fadeIn(tween(350)) + slideInVertically(tween(350)) { it / 12 }) togetherWith fadeOut(tween(200))
            },
            label = "wrapped_slide"
        ) { index ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Brush.linearGradient(slideColors[index]))
                    .systemBarsPadding()
                    .padding(horizontal = 28.dp)
                    .padding(top = 64.dp, bottom = 24.dp)
            ) {
                when (index) {
                    0 -> IntroSlide(userName)
                    1 -> PlaysSlide(stats)
                    2 -> ArtistSlide(stats)
                    3 -> SongsSlide(stats)
                    else -> SummarySlide(stats, userName)
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .systemBarsPadding()
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            repeat(SLIDE_COUNT) { index ->
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(3.dp)
                        .clip(CircleShape)
                        .background(Color.White.copy(alpha = 0.3f))
                        // Read while drawing, so the slide isn't rebuilt on every frame
                        .drawBehind {
                            val filled = when {
                                index < slide -> 1f
                                index == slide -> progress.value
                                else -> 0f
                            }
                            drawRect(Color.White, size = size.copy(width = size.width * filled))
                        }
                )
            }
        }
    }
}

@Composable
private fun IntroSlide(userName: String) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Headline(if (userName.isNotBlank()) "Hey $userName," else "Hey there,", 34.sp)
        Headline("your Wrapped is here.", 34.sp)
        Spacer(modifier = Modifier.height(16.dp))
        Body("Let's look back at everything you've played so far.")
    }
}

@Composable
private fun PlaysSlide(stats: WrappedStats) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Body("You pressed play")
        Headline(formatNumber(stats.totalPlays), 84.sp)
        Headline(if (stats.totalPlays == 1L) "time" else "times", 34.sp)
        Spacer(modifier = Modifier.height(20.dp))
        val songs = if (stats.songCount == 1) "1 song" else "${formatNumber(stats.songCount.toLong())} different songs"
        Body("Across $songs. That's up to ${formatNumber(stats.minutes)} minutes of music.")
    }
}

@Composable
private fun ArtistSlide(stats: WrappedStats) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val top = stats.topArtists.firstOrNull()
        Body("Your top artist")
        Spacer(modifier = Modifier.height(24.dp))
        Cover(stats.topArtistImageUrl, 220.dp, CircleShape)
        Spacer(modifier = Modifier.height(28.dp))
        Headline(top?.first ?: "Still a mystery", 36.sp, TextAlign.Center)
        if (top != null) {
            Spacer(modifier = Modifier.height(8.dp))
            Body(playsLabel(top.second))
        }
    }
}

@Composable
private fun SongsSlide(stats: WrappedStats) {
    Column(modifier = Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        Headline("Your top songs", 34.sp)
        Spacer(modifier = Modifier.height(24.dp))
        stats.topSongs.forEachIndexed { index, (song, plays) ->
            Row(
                modifier = Modifier.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "${index + 1}",
                    fontFamily = SpotifyMixFontFamily,
                    fontWeight = FontWeight.ExtraBold,
                    fontSize = 22.sp,
                    color = Color.White,
                    modifier = Modifier.width(30.dp)
                )
                Cover(song.imageUrl, 56.dp, RoundedCornerShape(4.dp))
                Spacer(modifier = Modifier.width(14.dp))
                Column(modifier = Modifier.weight(1f)) {
                    OneLine(song.title, 16.sp, FontWeight.Bold, Color.White)
                    OneLine(
                        "${playsLabel(plays)} • ${song.artist}",
                        13.sp,
                        FontWeight.Normal,
                        Color.White.copy(alpha = 0.8f)
                    )
                }
            }
        }
    }
}

@Composable
private fun SummarySlide(stats: WrappedStats, userName: String) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val layer = rememberGraphicsLayer()

    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        // Recorded into a layer so exactly this card can be shared as a picture
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .drawWithContent {
                    layer.record { this@drawWithContent.drawContent() }
                    drawLayer(layer)
                }
                .background(Brush.linearGradient(slideColors[0]))
                .padding(24.dp)
        ) {
            Headline(if (userName.isNotBlank()) "$userName's Wrapped" else "My Wrapped", 24.sp)
            Spacer(modifier = Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Cover(stats.topSongs.first().first.imageUrl, 96.dp, RoundedCornerShape(6.dp))
                Spacer(modifier = Modifier.width(16.dp))
                Column {
                    Headline(formatNumber(stats.totalPlays), 34.sp)
                    Body(if (stats.totalPlays == 1L) "play" else "plays")
                }
            }
            Spacer(modifier = Modifier.height(20.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                SummaryList("Top artists", stats.topArtists.map { it.first }, Modifier.weight(1f))
                SummaryList("Top songs", stats.topSongs.map { it.first.title }, Modifier.weight(1f))
            }
        }

        Spacer(modifier = Modifier.height(28.dp))

        Button(
            onClick = {
                scope.launch {
                    runCatching {
                        shareImage(context, layer.toImageBitmap().asAndroidBitmap())
                    }.onFailure {
                        Toast.makeText(context, "Couldn't share the picture", Toast.LENGTH_SHORT).show()
                    }
                }
            },
            colors = ButtonDefaults.buttonColors(containerColor = SpotifyColors.green, contentColor = Color.Black)
        ) {
            Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Share", fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun SummaryList(title: String, items: List<String>, modifier: Modifier) {
    Column(modifier = modifier) {
        OneLine(title, 13.sp, FontWeight.Normal, Color.White.copy(alpha = 0.8f))
        Spacer(modifier = Modifier.height(6.dp))
        items.forEachIndexed { index, item ->
            OneLine("${index + 1}  $item", 14.sp, FontWeight.Bold, Color.White)
            Spacer(modifier = Modifier.height(4.dp))
        }
    }
}

@Composable
private fun Cover(url: String, size: Dp, shape: Shape) {
    AsyncImage(
        model = url,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .size(size)
            .clip(shape)
            .background(SpotifyColors.surface)
    )
}

@Composable
private fun Headline(text: String, size: TextUnit, align: TextAlign = TextAlign.Start) {
    Text(
        text = text,
        fontFamily = SpotifyMixFontFamily,
        fontWeight = FontWeight.ExtraBold,
        fontSize = size,
        lineHeight = size * 1.1f,
        color = Color.White,
        textAlign = align
    )
}

@Composable
private fun Body(text: String) {
    Text(
        text = text,
        fontFamily = SpotifyMixFontFamily,
        fontSize = 18.sp,
        lineHeight = 25.sp,
        color = Color.White.copy(alpha = 0.9f)
    )
}

@Composable
private fun OneLine(text: String, size: TextUnit, weight: FontWeight, color: Color) {
    Text(
        text = text,
        fontFamily = SpotifyMixFontFamily,
        fontWeight = weight,
        fontSize = size,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
    )
}

@Composable
private fun Message(title: String, body: String, button: String, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Headline(title, 24.sp, TextAlign.Center)
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = body,
            fontFamily = SpotifyMixFontFamily,
            fontSize = 15.sp,
            color = SpotifyColors.lightGrey,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onClick,
            colors = ButtonDefaults.buttonColors(containerColor = SpotifyColors.green, contentColor = Color.Black)
        ) {
            Text(button, fontFamily = SpotifyMixFontFamily, fontWeight = FontWeight.Bold)
        }
    }
}

private fun formatNumber(value: Long): String = NumberFormat.getIntegerInstance().format(value)

private fun playsLabel(plays: Int): String =
    if (plays == 1) "1 play" else "${formatNumber(plays.toLong())} plays"

private suspend fun shareImage(context: Context, image: Bitmap) {
    val file = withContext(Dispatchers.IO) {
        val folder = File(context.cacheDir, "shared").apply { mkdirs() }
        File(folder, "wrapped.png").also { target ->
            // The captured picture lives on the graphics chip, so copy it before saving
            val copy = image.copy(Bitmap.Config.ARGB_8888, false)
            target.outputStream().use { copy.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val send = Intent(Intent.ACTION_SEND).apply {
        type = "image/png"
        putExtra(Intent.EXTRA_STREAM, uri)
        clipData = ClipData.newRawUri(null, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, "Share your Wrapped"))
}
