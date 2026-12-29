package com.example.spotify_clone

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import com.example.spotify_clone.data.remote.WaitingList
import com.example.spotify_clone.ui.components.SaveSharedSongSheet
import com.example.spotify_clone.ui.theme.SpotifyTheme

/** Opens over YouTube when a video is shared to this app, and saves it to the waiting list. */
class ShareActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val waitingList = WaitingList(this)
        val videoId = WaitingList.videoIdIn(
            intent.takeIf { it.action == Intent.ACTION_SEND }?.getStringExtra(Intent.EXTRA_TEXT).orEmpty()
        )
        val problem = when {
            videoId == null -> "Share a single YouTube video to add it"
            !waitingList.isLoggedIn -> "Open the app and log in first"
            else -> null
        }
        if (videoId == null || problem != null) {
            Toast.makeText(this, problem, Toast.LENGTH_LONG).show()
            finish()
            return
        }

        val prefs = getSharedPreferences("ingestion_prefs", Context.MODE_PRIVATE)
        setContent {
            SpotifyTheme {
                SaveSharedSongSheet(
                    videoId = videoId,
                    waitingList = waitingList,
                    lastPlaylistId = prefs.getString("share_playlist", null),
                    onPlaylistUsed = { prefs.edit().putString("share_playlist", it).apply() },
                    onDone = { message ->
                        if (message != null) Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
                        finish()
                    }
                )
            }
        }
    }
}
