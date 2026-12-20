package com.example.spotify_clone.data.downloads

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import coil3.SingletonImageLoader
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import com.example.spotify_clone.data.lyrics.LyricsRepository
import com.example.spotify_clone.data.models.Song
import com.example.spotify_clone.utils.thumbnailUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/**
 * Songs saved on the phone for listening without internet.
 *
 * Each song is one file named "<song id>.<hash of its link>.m4a", so both the song and the link the
 * player asks for can be found from the file name, and a song whose link changed is not mixed up.
 */
object Downloads {
    internal const val TAG = "song_download"
    private const val SONG_TAG = "song:"

    private lateinit var appContext: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    // Not backed up: the songs would fill the user's backup space
    internal val folder: File by lazy { File(appContext.noBackupFilesDir, "downloads").apply { mkdirs() } }

    private val _files = MutableStateFlow<Map<String, File>>(emptyMap())

    private val _downloadedIds = MutableStateFlow<Set<String>>(emptySet())
    val downloadedIds: StateFlow<Set<String>> = _downloadedIds.asStateFlow()

    private val _activeIds = MutableStateFlow<Set<String>>(emptySet())
    /** Songs waiting or being downloaded right now. */
    val activeIds: StateFlow<Set<String>> = _activeIds.asStateFlow()

    fun init(context: Context) {
        appContext = context.applicationContext
        scope.launch {
            refresh()
            WorkManager.getInstance(appContext).getWorkInfosByTagFlow(TAG).collect { works ->
                _activeIds.value = works.filter { !it.state.isFinished }
                    .mapNotNullTo(HashSet()) { work ->
                        work.tags.firstOrNull { it.startsWith(SONG_TAG) }?.removePrefix(SONG_TAG)
                    }
            }
        }
    }

    @Synchronized
    internal fun refresh() {
        val files = folder.listFiles { file -> file.extension == "m4a" }.orEmpty()
        _files.value = files.associateBy { it.name.substringAfter('.') }
        _downloadedIds.value = files.mapTo(HashSet()) { it.name.substringBefore('.') }
    }

    internal fun fileName(songId: String, url: String) = "$songId.${linkHash(url)}.m4a"

    private fun linkHash(url: String): String =
        MessageDigest.getInstance("SHA-256").digest(url.toByteArray())
            .take(12).joinToString("") { "%02x".format(it) }

    /** The saved file for a stream link, or null if that song isn't downloaded. */
    fun fileForLink(uri: Uri): File? {
        if (_files.value.isEmpty()) return null
        return _files.value["${linkHash(uri.toString())}.m4a"]?.takeIf { it.exists() }
    }

    fun download(songs: List<Song>) {
        val work = WorkManager.getInstance(appContext)
        val skip = downloadedIds.value + activeIds.value
        for (song in songs) {
            if (song.id in skip || !song.streamUrl.startsWith("https://")) continue
            val request = OneTimeWorkRequestBuilder<DownloadWorker>()
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .setInputData(
                    workDataOf(
                        "id" to song.id, "url" to song.streamUrl, "image" to song.imageUrl,
                        "title" to song.title, "artist" to song.artist, "duration" to song.durationMs
                    )
                )
                .addTag(TAG)
                .addTag(SONG_TAG + song.id)
                .build()
            work.enqueueUniqueWork(workName(song.id), ExistingWorkPolicy.KEEP, request)
        }
    }

    /** Stops downloads that haven't finished. Finished songs are kept. */
    fun cancel(songIds: Collection<String>) {
        val work = WorkManager.getInstance(appContext)
        songIds.filter { it in activeIds.value }.forEach { work.cancelUniqueWork(workName(it)) }
    }

    fun remove(songIds: Collection<String>) {
        cancel(songIds)
        val ids = songIds.toSet()
        scope.launch {
            folder.listFiles { file -> file.name.substringBefore('.') in ids }?.forEach { it.delete() }
            refresh()
        }
    }

    private fun workName(songId: String) = "download_$songId"
}

class DownloadWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val id = inputData.getString("id") ?: return@withContext Result.failure()
        val url = inputData.getString("url") ?: return@withContext Result.failure()
        val target = File(Downloads.folder, Downloads.fileName(id, url))
        val partial = File(Downloads.folder, "${target.name}.part")

        try {
            if (!target.exists()) {
                client.newCall(Request.Builder().url(url).build()).execute().use { response ->
                    // Trying again won't help if the file is gone from the server
                    if (response.code in 400..499) return@withContext Result.failure()
                    val body = response.body
                    if (!response.isSuccessful || body == null) throw IOException("HTTP ${response.code}")

                    val expected = body.contentLength()
                    if (Downloads.folder.usableSpace < expected + MIN_FREE_BYTES) return@withContext Result.failure()
                    partial.outputStream().use { output ->
                        body.byteStream().use { input ->
                            val buffer = ByteArray(64 * 1024)
                            while (true) {
                                ensureActive()
                                val read = input.read(buffer)
                                if (read < 0) break
                                output.write(buffer, 0, read)
                            }
                        }
                    }
                    if (expected >= 0 && partial.length() != expected) throw IOException("Incomplete download")
                }
                if (!partial.renameTo(target)) throw IOException("Could not save the file")
                Downloads.refresh()
            }
            saveExtras(id, target)
            Result.success()
        } catch (e: IOException) {
            Log.w("DownloadWorker", "Download failed: ${e.message}")
            if (runAttemptCount < MAX_ATTEMPTS) Result.retry() else Result.failure()
        } finally {
            partial.delete()
        }
    }

    /** The cover and lyrics, so they also show without internet. The song still works without them. */
    private suspend fun saveExtras(id: String, file: File) {
        val image = inputData.getString("image").orEmpty()
        if (image.isNotEmpty()) {
            for (url in setOf(image, thumbnailUrl(image))) {
                SingletonImageLoader.get(applicationContext).execute(
                    ImageRequest.Builder(applicationContext).data(url).memoryCachePolicy(CachePolicy.DISABLED).build()
                )
            }
        }
        LyricsRepository.load(
            applicationContext,
            Song(id = id, title = inputData.getString("title").orEmpty(), artist = inputData.getString("artist").orEmpty()),
            inputData.getLong("duration", 0L).takeIf { it > 0 } ?: readDuration(file)
        )
    }

    /** Some songs in the library have no length saved, and the lyrics need it to match. */
    private fun readDuration(file: File): Long {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.path)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
        } catch (e: RuntimeException) {
            Log.w("DownloadWorker", "Could not read the song's length: ${e.message}")
            0L
        } finally {
            retriever.release()
        }
    }

    private companion object {
        const val MAX_ATTEMPTS = 5
        const val MIN_FREE_BYTES = 100L * 1024 * 1024
        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(20, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}
