package com.example.spotify_clone.playback

import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Saves recently played songs and play counts. It listens to the player itself, so every song is
 * included however it started: tapped, next button, widget or the previous song ending.
 *
 * A play counts after 30 seconds of listening, or half of a shorter song, so skipped songs don't.
 */
class PlayHistoryRecorder(private val player: Player, private val scope: CoroutineScope) : Player.Listener {
    private var listenedMs = 0L
    private var isRecent = false
    private var isCounted = false
    private var timer: Job? = null

    override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
        startNewPlay()
        onIsPlayingChanged(player.isPlaying)
    }

    override fun onPlaybackStateChanged(playbackState: Int) {
        // Playing the last song again after it ended is a new play
        if (playbackState == Player.STATE_ENDED) startNewPlay()
    }

    override fun onIsPlayingChanged(isPlaying: Boolean) {
        timer?.cancel()
        val songId = player.currentMediaItem?.mediaId
        if (!isPlaying || songId.isNullOrEmpty()) return

        if (!isRecent) {
            isRecent = true
            saveRecentlyPlayed(songId)
        }
        if (isCounted) return
        timer = scope.launch {
            var last = SystemClock.elapsedRealtime()
            while (!isCounted) {
                delay(1_000)
                val now = SystemClock.elapsedRealtime()
                listenedMs += now - last
                last = now
                if (listenedMs >= neededMs()) {
                    isCounted = true
                    savePlay(songId)
                }
            }
        }
    }

    private fun startNewPlay() {
        timer?.cancel()
        listenedMs = 0L
        isRecent = false
        isCounted = false
    }

    private fun neededMs(): Long {
        val duration = player.duration
        return if (duration == C.TIME_UNSET || duration <= 0) 30_000L else minOf(30_000L, duration / 2)
    }

    // These are not awaited: without internet, Firestore keeps them and sends them later

    private fun saveRecentlyPlayed(songId: String) {
        userDocument()?.collection("recentlyPlayed")?.document(songId)
            ?.set(mapOf("trackId" to songId, "playedAt" to FieldValue.serverTimestamp()))
    }

    private fun savePlay(songId: String) {
        userDocument()?.collection("playCounts")?.document(songId)
            ?.set(mapOf("count" to FieldValue.increment(1)), SetOptions.merge())
        FirebaseFirestore.getInstance().collection("tracks").document(songId)
            .update("playCount", FieldValue.increment(1))
    }

    private fun userDocument() = FirebaseAuth.getInstance().currentUser?.uid
        ?.let { FirebaseFirestore.getInstance().collection("users").document(it) }
}
