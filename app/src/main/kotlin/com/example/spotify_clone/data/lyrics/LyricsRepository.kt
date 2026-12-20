package com.example.spotify_clone.data.lyrics

import android.content.Context
import android.util.Log
import com.example.spotify_clone.data.models.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlin.math.abs

/** [timeMs] is when the line is sung, or -1 in lyrics without times. */
data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(val lines: List<LyricLine>, val isSynced: Boolean)

sealed interface LyricsResult {
    data class Found(val lyrics: Lyrics) : LyricsResult
    data object NotFound : LyricsResult
    data object Failed : LyricsResult
}

/** Lyrics from lrclib.net, a free lyrics library. Found lyrics are kept on the phone. */
object LyricsRepository {
    private val client by lazy {
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    suspend fun load(context: Context, song: Song, durationMs: Long): LyricsResult = withContext(Dispatchers.IO) {
        val file = File(File(context.noBackupFilesDir, "lyrics").apply { mkdirs() }, "${song.id}.json")
        readSaved(file, durationMs)?.let { return@withContext LyricsResult.Found(it) }
        try {
            val match = search(song, durationMs) ?: return@withContext LyricsResult.NotFound
            val lyrics = parse(match.synced, match.plain) ?: return@withContext LyricsResult.NotFound
            file.writeText(
                JSONObject().put("duration", durationMs).put("synced", match.synced).put("plain", match.plain).toString()
            )
            LyricsResult.Found(lyrics)
        } catch (e: IOException) {
            Log.w("LyricsRepository", "Lyrics search failed: ${e.message}")
            LyricsResult.Failed
        } catch (e: JSONException) {
            Log.w("LyricsRepository", "Unreadable lyrics answer: ${e.message}")
            LyricsResult.Failed
        }
    }

    private fun readSaved(file: File, durationMs: Long): Lyrics? {
        if (!file.exists()) return null
        return try {
            val saved = JSONObject(file.readText())
            val savedDuration = saved.getLong("duration")
            // The length decides whether the times fit, so lyrics found without it are looked up again
            if (durationMs > 0 && abs(savedDuration - durationMs) > 3_000) null
            else parse(saved.getString("synced"), saved.getString("plain"))
        } catch (e: JSONException) {
            null
        }
    }

    // ── Finding the right song ────────────────────────────────────────────────

    private class Match(val synced: String, val plain: String, val score: Int, val lengthGap: Double)

    private fun search(song: Song, durationMs: Long): Match? {
        val title = cleanTitle(song.title)
        if (title.isEmpty()) return null
        // YouTube titles are often "Artist - Song"
        val titles = (listOf(title) + title.split(" - ").map { it.trim() })
            .map { normalize(it) }.filter { it.isNotEmpty() }.toSet()
        val firstArtist = song.artist.removeSuffix(" - Topic").split(ARTIST_SEPARATOR).first().trim()

        val searches = buildList {
            add(listOf("track_name" to title, "artist_name" to firstArtist))
            add(listOf("track_name" to title))
            if (titles.size > 1) add(listOf("q" to title))
        }
        var best: Match? = null
        for (query in searches) {
            val results = fetch(query)
            for (i in 0 until results.length()) {
                val match = check(results.getJSONObject(i), song, titles, durationMs) ?: continue
                val current = best
                if (current == null || match.score > current.score ||
                    (match.score == current.score && match.lengthGap < current.lengthGap)
                ) best = match
            }
            if (best != null && best.synced.isNotEmpty()) return best
        }
        return best
    }

    /** Returns null unless it's clearly the same song, as wrong lyrics are worse than none. */
    private fun check(result: JSONObject, song: Song, titles: Set<String>, durationMs: Long): Match? {
        if (normalize(cleanTitle(result.text("trackName"))) !in titles) return null

        val ourArtists = normalize(song.artist)
        val ourTitle = normalize(song.title)
        val sameArtist = result.text("artistName").split(ARTIST_SEPARATOR).map { normalize(it) }
            .any { it.length > 2 && (it in ourArtists || it in ourTitle) }
        val lengthGap = if (durationMs > 0) abs(result.optDouble("duration", 0.0) - durationMs / 1000.0) else 999.0
        val isSame = if (sameArtist) durationMs <= 0 || lengthGap <= 15 else lengthGap <= 2
        if (!isSame) return null

        // The times only fit if both recordings have the same length
        val synced = if (lengthGap <= 3) result.text("syncedLyrics") else ""
        val plain = result.text("plainLyrics").ifEmpty { result.text("syncedLyrics").replace(TIME_TAG, "").trim() }
        if (synced.isEmpty() && plain.isEmpty()) return null
        return Match(synced, plain, (if (synced.isNotEmpty()) 2 else 0) + (if (sameArtist) 1 else 0), lengthGap)
    }

    private fun fetch(query: List<Pair<String, String>>): JSONArray {
        val url = "https://lrclib.net/api/search".toHttpUrl().newBuilder()
            .apply { query.forEach { (name, value) -> addQueryParameter(name, value) } }
            .build()
        val request = Request.Builder().url(url).header("User-Agent", "SpotifyClone/1.0").build()
        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            return JSONArray(response.body?.string().orEmpty())
        }
    }

    // optString turns a JSON null into the word "null"
    private fun JSONObject.text(name: String) = if (isNull(name)) "" else optString(name)

    private val ARTIST_SEPARATOR = Regex("\\s*(?:,|&|;|/| x | feat\\.? | ft\\.? )\\s*", RegexOption.IGNORE_CASE)
    private val TITLE_END = Regex("\\s*[|｜⧸]\\s*")
    private val BRACKETS = Regex("[(\\[][^)\\]]*[)\\]]")
    private val VIDEO_WORDS =
        Regex("\\b(official|lyrical|lyrics?|music|full|audio|video|song|4k|hd)\\b", RegexOption.IGNORE_CASE)

    private fun cleanTitle(title: String): String =
        title.split(TITLE_END).first().replace(BRACKETS, " ").replace(VIDEO_WORDS, " ")
            .replace(Regex("\\s+"), " ").trim(' ', '-', '–', ':')

    private fun normalize(text: String) = text.lowercase().replace(Regex("[^\\w]"), "")

    // ── Reading the lyrics ────────────────────────────────────────────────────

    private val TIME_TAG = Regex("\\[(\\d{1,3}):(\\d{2}(?:\\.\\d{1,3})?)\\]")

    private fun parse(synced: String, plain: String): Lyrics? {
        val timed = synced.lines().flatMap { line ->
            val text = line.replace(TIME_TAG, "").trim()
            // One line can carry several times, for a repeated chorus
            TIME_TAG.findAll(line).map { tag ->
                val (minutes, seconds) = tag.destructured
                LyricLine(minutes.toLong() * 60_000 + (seconds.toDouble() * 1000).toLong(), text)
            }.toList()
        }.sortedBy { it.timeMs }
        if (timed.any { it.text.isNotEmpty() }) return Lyrics(timed, isSynced = true)

        if (plain.isBlank()) return null
        return Lyrics(plain.trim().lines().map { LyricLine(-1, it.trim()) }, isSynced = false)
    }
}
