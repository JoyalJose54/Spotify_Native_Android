package com.example.spotify_clone.utils

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.spotify_clone.data.models.Song

private const val MAX_SHARED_SONGS = 100

/** Shares the song's name with a YouTube link, as friends can't open songs from this app. */
fun shareSong(context: Context, song: Song) {
    val link = if (song.videoId.isNotEmpty()) {
        "https://youtu.be/${song.videoId}"
    } else {
        "https://www.youtube.com/results?search_query=" + Uri.encode("${song.title} ${song.artist}")
    }
    shareText(context, "${song.title} – ${song.artist}\n$link")
}

fun sharePlaylist(context: Context, name: String, songs: List<Song>) {
    val text = buildString {
        append("$name (${songCount(songs.size)})\n")
        songs.take(MAX_SHARED_SONGS).forEachIndexed { i, song -> append("\n${i + 1}. ${song.title} – ${song.artist}") }
        if (songs.size > MAX_SHARED_SONGS) append("\n…and ${songs.size - MAX_SHARED_SONGS} more")
    }
    shareText(context, text)
}

fun songCount(count: Int) = if (count == 1) "1 song" else "$count songs"

private fun shareText(context: Context, text: String) {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, text)
    context.startActivity(Intent.createChooser(send, null))
}
