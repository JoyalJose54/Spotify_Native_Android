package com.example.spotify_clone.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Shader
import android.widget.RemoteViews
import androidx.compose.ui.graphics.toArgb
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.example.spotify_clone.MainActivity
import com.example.spotify_clone.R
import com.example.spotify_clone.data.models.Song
import com.example.spotify_clone.playback.MediaPlaybackService
import com.example.spotify_clone.playback.PlayerConnection
import com.example.spotify_clone.ui.theme.PaletteCache
import com.example.spotify_clone.utils.thumbnailUrl
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/** Home screen widget showing the current or last song, with previous, play/pause and next. */
class NowPlayingWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        refresh(context).invokeOnCompletion { pending.finish() }
    }

    companion object {
        private const val ART_SIZE_PX = 192
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        private var job: Job? = null
        private var loadedArt: Pair<String, Bitmap>? = null

        /** Set by the playback service. False again whenever the app's process restarts. */
        var isPlaying = false

        /** Redraws every copy of the widget. Call on the main thread. */
        fun refresh(context: Context): Job {
            job?.cancel()
            return scope.launch { draw(context.applicationContext) }.also { job = it }
        }

        private suspend fun draw(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, NowPlayingWidget::class.java))
            if (ids.isEmpty()) return

            val song = PlayerConnection.loadLastSong(context)
            val imageUrl = song?.imageUrl.orEmpty()
            manager.updateAppWidget(ids, buildViews(context, song, loadedArt?.takeIf { it.first == imageUrl }?.second))

            if (imageUrl.isEmpty()) return
            if (loadedArt?.first != imageUrl) {
                loadArt(context, imageUrl)?.let { loadedArt = imageUrl to it }
            }
            PaletteCache.extractColors(context, imageUrl)
            manager.updateAppWidget(ids, buildViews(context, song, loadedArt?.takeIf { it.first == imageUrl }?.second))
        }

        private fun buildViews(context: Context, song: Song?, art: Bitmap?): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_now_playing)
            views.setTextViewText(R.id.widget_title, song?.title ?: "Nothing played yet")
            views.setTextViewText(R.id.widget_artist, song?.artist ?: "Tap to open the app")
            if (art != null) views.setImageViewBitmap(R.id.widget_art, art)
            else views.setImageViewResource(R.id.widget_art, R.drawable.widget_art_placeholder)

            val background = song?.imageUrl?.let { PaletteCache.get(it) }?.bgColor?.toArgb() ?: 0xFF242424.toInt()
            views.setInt(R.id.widget_background, "setColorFilter", background)

            views.setImageViewResource(
                R.id.widget_play,
                if (isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
            )
            views.setContentDescription(R.id.widget_play, if (isPlaying) "Pause" else "Play")

            views.setOnClickPendingIntent(
                R.id.widget_root,
                PendingIntent.getActivity(
                    context, 0, Intent(context, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE
                )
            )
            views.setOnClickPendingIntent(R.id.widget_previous, action(context, MediaPlaybackService.ACTION_WIDGET_PREVIOUS))
            views.setOnClickPendingIntent(R.id.widget_play, action(context, MediaPlaybackService.ACTION_WIDGET_TOGGLE))
            views.setOnClickPendingIntent(R.id.widget_next, action(context, MediaPlaybackService.ACTION_WIDGET_NEXT))
            return views
        }

        // A foreground start works even when the app is closed
        private fun action(context: Context, action: String): PendingIntent =
            PendingIntent.getForegroundService(
                context,
                0,
                Intent(context, MediaPlaybackService::class.java).setAction(action),
                PendingIntent.FLAG_IMMUTABLE
            )

        private suspend fun loadArt(context: Context, url: String): Bitmap? {
            val request = ImageRequest.Builder(context)
                .data(thumbnailUrl(url, ART_SIZE_PX))
                .size(ART_SIZE_PX, ART_SIZE_PX)
                .allowHardware(false)
                .build()
            val result = SingletonImageLoader.get(context).execute(request) as? SuccessResult ?: return null
            return roundCorners(result.image.toBitmap())
        }

        private fun roundCorners(source: Bitmap): Bitmap {
            // Centre-crop to a square, then draw it with rounded corners
            val side = minOf(source.width, source.height)
            val square = Bitmap.createBitmap(source, (source.width - side) / 2, (source.height - side) / 2, side, side)
            val output = Bitmap.createBitmap(side, side, Bitmap.Config.ARGB_8888)
            val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                shader = BitmapShader(square, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            }
            val radius = side * 0.16f
            Canvas(output).drawRoundRect(0f, 0f, side.toFloat(), side.toFloat(), radius, radius, paint)
            return output
        }
    }
}
