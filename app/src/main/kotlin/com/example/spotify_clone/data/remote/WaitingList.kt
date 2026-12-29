package com.example.spotify_clone.data.remote

import android.content.Context
import android.util.Log
import com.example.spotify_clone.data.local.AppDatabase
import com.example.spotify_clone.data.models.Playlist
import com.example.spotify_clone.data.models.Song
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

/** A song saved to be added when the laptop server is next on. */
data class WaitingSong(
    val id: String = "",
    val title: String = "",
    val artist: String = "",
    /** Empty for a song saved by name: the server then uses the first YouTube result. */
    val videoId: String = "",
    val thumbnailUrl: String = "",
    val playlistId: String = "",
    val playlistName: String = "",
    val status: String = WAITING,
    val message: String = ""
) {
    val isFinished: Boolean get() = status == ADDED || status == DUPLICATE

    // The same words are used by cloud_functions/waiting_list.py
    companion object {
        const val WAITING = "waiting"
        const val ADDING = "adding"
        const val ADDED = "added"
        const val DUPLICATE = "duplicate"
        const val FAILED = "failed"
    }
}

/** [isBlocked] when the database rules don't let this account use the list. */
data class WaitingSongs(val songs: List<WaitingSong> = emptyList(), val isBlocked: Boolean = false)

/**
 * The songs waiting for the laptop server, kept in Firestore under the user's account.
 * Light enough for the share window, which shouldn't load the whole library.
 */
class WaitingList(context: Context) {
    private val firestore = FirebaseFirestore.getInstance()
    private val auth = FirebaseAuth.getInstance()
    private val songDao = AppDatabase.getDatabase(context.applicationContext).songDao()

    val isLoggedIn: Boolean get() = auth.currentUser != null

    private fun requests(): CollectionReference? = auth.currentUser?.uid?.let {
        firestore.collection("users").document(it).collection("songRequests")
    }

    /** The user's list, newest first. */
    fun stream(): Flow<WaitingSongs> {
        val requests = requests() ?: return flowOf(WaitingSongs())
        return callbackFlow {
            val listener = requests.addSnapshotListener { snapshot, error ->
                if (error != null) {
                    Log.w("WaitingList", "Could not read the waiting list: ${error.message}")
                    trySend(WaitingSongs(isBlocked = error.code == FirebaseFirestoreException.Code.PERMISSION_DENIED))
                    return@addSnapshotListener
                }
                val songs = snapshot?.documents.orEmpty()
                    .sortedByDescending { (it.get("createdAt") as? Number)?.toLong() ?: 0L }
                    .map { doc ->
                        fun text(field: String) = doc.get(field) as? String ?: ""
                        WaitingSong(
                            id = doc.id,
                            title = text("title"),
                            artist = text("artist"),
                            videoId = text("videoId"),
                            thumbnailUrl = text("thumbnailUrl"),
                            playlistId = text("playlistId"),
                            playlistName = text("playlistName"),
                            status = text("status"),
                            message = text("message")
                        )
                    }
                trySend(WaitingSongs(songs))
            }
            awaitClose { listener.remove() }
        }.flowOn(Dispatchers.IO)
    }

    /**
     * Returns false when the phone is offline: the song is then kept on the phone and sent later.
     * Throws when the database refuses it.
     */
    suspend fun save(song: WaitingSong): Boolean {
        val requests = requests() ?: error("Log in first")
        // One video is only listed once per playlist
        val doc = if (song.videoId.isEmpty()) requests.document() else requests.document("${song.videoId}_${song.playlistId}")
        val task = doc.set(
            mapOf(
                "title" to song.title,
                "artist" to song.artist,
                "videoId" to song.videoId,
                "thumbnailUrl" to song.thumbnailUrl,
                "playlistId" to song.playlistId,
                "playlistName" to song.playlistName,
                "status" to WaitingSong.WAITING,
                "message" to "",
                "attempts" to 0,
                "createdAt" to System.currentTimeMillis()
            )
        )
        // Offline, Firestore only answers once the internet is back
        return withTimeoutOrNull(4000) { task.await(); true } ?: false
    }

    fun retry(song: WaitingSong) {
        requests()?.document(song.id)?.update(mapOf("status" to WaitingSong.WAITING, "message" to "", "attempts" to 0))
    }

    fun remove(songs: List<WaitingSong>) {
        val requests = requests() ?: return
        songs.forEach { requests.document(it.id).delete() }
    }

    /** The library as saved on the phone. */
    fun librarySongs(): Flow<List<Song>> =
        songDao.getAllSongs().map { songs -> songs.map { it.toSong() } }.flowOn(Dispatchers.IO)

    fun playlists(): Flow<List<Playlist>> = callbackFlow {
        val listener = firestore.collection("playlists").orderBy("name").addSnapshotListener { snapshot, _ ->
            if (snapshot != null) trySend(snapshot.documents.mapNotNull { runCatching { Playlist.fromFirestore(it) }.getOrNull() })
        }
        awaitClose { listener.remove() }
    }.flowOn(Dispatchers.IO)

    /** Same offline behaviour as [save]. */
    suspend fun addToPlaylist(playlistId: String, songId: String): Boolean {
        val task = firestore.collection("playlists").document(playlistId).update("trackIds", FieldValue.arrayUnion(songId))
        return withTimeoutOrNull(4000) { task.await(); true } ?: false
    }

    companion object {
        private val YOUTUBE_LINK = Regex(
            "https?://(?:[\\w-]+\\.)?(?:youtube\\.com|youtu\\.be)/\\S*",
            RegexOption.IGNORE_CASE
        )
        private val VIDEO_ID = Regex("(?:youtu\\.be/|[?&]v=|/shorts/|/live/|/embed/)([A-Za-z0-9_-]{11})(?![A-Za-z0-9_-])")

        // Goes to YouTube, so it must not carry the server key
        private val client = OkHttpClient.Builder().callTimeout(10, TimeUnit.SECONDS).build()

        fun videoIdIn(text: String): String? =
            YOUTUBE_LINK.find(text)?.value?.let { VIDEO_ID.find(it)?.groupValues?.get(1) }

        fun thumbnail(videoId: String) = "https://i.ytimg.com/vi/$videoId/mqdefault.jpg"

        /** Title and channel of a video, from YouTube itself. Null when offline or not shown to others. */
        suspend fun videoDetails(videoId: String): Pair<String, String>? = withContext(Dispatchers.IO) {
            try {
                val url = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
                    .addQueryParameter("url", "https://www.youtube.com/watch?v=$videoId")
                    .addQueryParameter("format", "json")
                    .build()
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    if (!response.isSuccessful) return@withContext null
                    val json = JSONObject(response.body?.string().orEmpty())
                    json.getString("title") to json.optString("author_name").removeSuffix(" - Topic")
                }
            } catch (e: Exception) {
                Log.w("WaitingList", "No video details: ${e.message}")
                null
            }
        }
    }
}
