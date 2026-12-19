package com.example.spotify_clone.playback

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Log
import android.view.KeyEvent
import androidx.annotation.OptIn
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.IntentCompat
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.LeastRecentlyUsedCacheEvictor
import androidx.media3.datasource.cache.SimpleCache
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.session.DefaultMediaNotificationProvider
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.example.spotify_clone.MainActivity
import com.example.spotify_clone.data.local.AppDatabase
import com.example.spotify_clone.data.models.Song
import com.google.common.util.concurrent.ListenableFuture
import com.google.common.util.concurrent.SettableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import java.io.File
import java.util.concurrent.TimeUnit

@OptIn(UnstableApi::class)
object MediaCache {
    private var instance: SimpleCache? = null

    @Synchronized
    fun get(context: Context): SimpleCache {
        if (instance == null) {
            val cacheDir = File(context.cacheDir, "spotify_audio_cache")
            val evictor = LeastRecentlyUsedCacheEvictor(500L * 1024L * 1024L) // 500 MB LRU disk cache
            val databaseProvider = StandaloneDatabaseProvider(context.applicationContext)
            instance = SimpleCache(cacheDir, evictor, databaseProvider)
        }
        return instance!!
    }
}

@OptIn(UnstableApi::class)
class MediaPlaybackService : MediaSessionService() {
    private var mediaSession: MediaSession? = null
    private lateinit var player: ExoPlayer
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val okHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    override fun onCreate() {
        super.onCreate()

        val httpDataSourceFactory = OkHttpDataSource.Factory(okHttpClient)
        val upstreamFactory = DefaultDataSource.Factory(this, httpDataSourceFactory)

        // 1. Persistent Local Storage Disk Cache:
        // Caches downloaded song data so playback seamlessly survives network drops and connection loss
        val simpleCache = MediaCache.get(this)
        val cacheDataSourceFactory = CacheDataSource.Factory()
            .setCache(simpleCache)
            .setUpstreamDataSourceFactory(upstreamFactory)
            .setFlags(CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR)

        val mediaSourceFactory = DefaultMediaSourceFactory(cacheDataSourceFactory)

        // 2. Aggressive Pre-buffering:
        // Rapidly downloads ahead (up to 5 min / entire track) and retains 60s back-buffer for 0ms seeking
        val loadControl = DefaultLoadControl.Builder()
            .setBufferDurationsMs(
                /* minBufferMs = */ 60_000,          // Rapidly downloads at least 60s
                /* maxBufferMs = */ 300_000,         // Pre-buffers up to 5 minutes (entire track!)
                /* bufferForPlaybackMs = */ 1_000,    // Starts playback in just 1s
                /* bufferForPlaybackAfterRebufferMs = */ 2_000
            )
            .setBackBuffer(
                /* backBufferDurationMs = */ 60_000, // Retains 60s behind playback for 0ms instant back-seeking
                /* retainBackBufferFromKeyframe = */ true
            )
            .setPrioritizeTimeOverSizeThresholds(true)
            .build()

        player = ExoPlayer.Builder(this)
            .setMediaSourceFactory(mediaSourceFactory)
            .setLoadControl(loadControl)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .setUsage(C.USAGE_MEDIA)
                    .build(),
                true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()

        val activityIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this,
            0,
            activityIntent,
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        mediaSession = MediaSession.Builder(this, player)
            .setSessionActivity(pendingIntent)
            .setCallback(SessionCallback())
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? {
        return mediaSession
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val result = super.onStartCommand(intent, flags, startId)
        // Android crashes the app if a foreground start never shows a notification, which is what
        // happens when there is nothing to play. Play presses are handled by onPlaybackResumption.
        if (player.mediaItemCount == 0 && !isPlayPress(intent)) stopWithoutPlayback()
        return result
    }

    private fun isPlayPress(intent: Intent?): Boolean {
        if (intent?.action != Intent.ACTION_MEDIA_BUTTON) return false
        val key = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_KEY_EVENT, KeyEvent::class.java)
        return key?.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY ||
            key?.keyCode == KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE ||
            key?.keyCode == KeyEvent.KEYCODE_HEADSETHOOK
    }

    override fun onDestroy() {
        serviceScope.cancel()
        mediaSession?.run {
            player.release()
            release()
            mediaSession = null
        }
        super.onDestroy()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        // Swiping the app away stops the music and removes its notification
        player.pause()
        player.stop()
        player.clearMediaItems()
        stopForeground(STOP_FOREGROUND_REMOVE)
        NotificationManagerCompat.from(this).cancel(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID)
        stopSelf()
    }

    private inner class SessionCallback : MediaSession.Callback {
        /**
         * Called when Play is pressed with nothing loaded, e.g. on a notification left behind after
         * Android closed the app. Without a song the service can't go to the foreground, and crashes.
         */
        override fun onPlaybackResumption(
            mediaSession: MediaSession,
            controller: MediaSession.ControllerInfo
        ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
            val result = SettableFuture.create<MediaSession.MediaItemsWithStartPosition>()
            serviceScope.launch {
                val song = findResumableSong()
                if (song != null) {
                    result.set(
                        MediaSession.MediaItemsWithStartPosition(listOf(songToMediaItem(song)), 0, 0L)
                    )
                } else {
                    stopWithoutPlayback()
                    result.setException(IllegalStateException("No saved song to resume"))
                }
            }
            return result
        }
    }

    private suspend fun findResumableSong(): Song? {
        val saved = PlayerConnection.loadLastSong(this) ?: return null
        if (saved.streamUrl.isNotEmpty()) return saved
        // The saved copy can lack a stream URL, so look the song up in the local cache
        return runCatching {
            AppDatabase.getDatabase(this).songDao().getSongsByIds(listOf(saved.id)).firstOrNull()?.toSong()
        }.getOrNull()?.takeIf { it.streamUrl.isNotEmpty() }
    }

    /** Briefly enters the foreground, as Android requires after a foreground start, then stops. */
    private fun stopWithoutPlayback() {
        val channelId = DefaultMediaNotificationProvider.DEFAULT_CHANNEL_ID
        NotificationManagerCompat.from(this).createNotificationChannel(
            NotificationChannelCompat.Builder(channelId, NotificationManagerCompat.IMPORTANCE_LOW)
                .setName("Now playing")
                .build()
        )
        val notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("Nothing to resume")
            .build()
        try {
            startForeground(DefaultMediaNotificationProvider.DEFAULT_NOTIFICATION_ID, notification)
        } catch (e: IllegalStateException) {
            Log.w("MediaPlaybackService", "Could not enter foreground: ${e.message}")
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        fun songToMediaItem(song: Song): MediaItem {
            return MediaItem.Builder()
                .setMediaId(song.id)
                .setUri(Uri.parse(song.streamUrl))
                .setMediaMetadata(
                    MediaMetadata.Builder()
                        .setTitle(song.title)
                        .setArtist(song.artist)
                        .setAlbumTitle(song.album)
                        .setArtworkUri(if (song.imageUrl.isNotEmpty()) Uri.parse(song.imageUrl) else null)
                        .build()
                )
                .build()
        }
    }
}
