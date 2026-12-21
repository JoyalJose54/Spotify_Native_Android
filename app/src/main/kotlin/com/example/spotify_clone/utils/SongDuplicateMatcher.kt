package com.example.spotify_clone.utils

import com.example.spotify_clone.data.models.Song
import java.text.Normalizer
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Why two songs look like the same recording. [isSure] is false for "probably the same". */
data class MatchResult(
    val isMatch: Boolean,
    val isSure: Boolean = false,
    val reason: String = ""
)

/** Songs that are copies of one recording. [keep] is the copy suggested to keep. */
data class DuplicateGroup(
    val songs: List<Song>,
    val keep: Song,
    val isSure: Boolean,
    val reason: String
)

/**
 * Finds copies of the same recording.
 *
 * Titles are reduced to the song's name (no "Official Video", "(From …)", channel names), and two songs
 * only match when their names are the same or nearly so AND the artist, length or film agrees.
 * A remix, cover, slowed or live version is a different recording and never matches the original.
 */
object SongDuplicateMatcher {

    private val VERSION_WORDS = setOf(
        "remix", "slowed", "reverb", "sped", "speed", "nightcore", "live", "acoustic", "instrumental",
        "karaoke", "cover", "unplugged", "reprise", "lofi", "mashup", "male", "female", "8d",
        "extended", "bgm", "dj", "duet", "sad", "reprised", "orchestral", "piano", "flute", "violin", "guitar"
    )

    private val NOISE = Regex(
        "\\b(official|lyrics?|lyrical|music|video|audio|full|song|songs|hd|hq|4k|8k|visuali[sz]er|" +
            "title track|from|feat|ft|featuring|prod|with|new|latest|malayalam|tamil|telugu|hindi|" +
            "kannada|english|film|movie|movies|ost|soundtrack|original|motion picture|track|single|" +
            "theme|promo|teaser|out now|exclusive|premiere|scene)\\b"
    )
    private val WORD = Regex("[\\p{L}\\p{N}]+")
    private val MARKS = Regex("\\p{Mn}+")
    private val TITLE_END = Regex("\\s[|｜⧸]\\s?|\\s?[|｜⧸]\\s")
    private val SEGMENT = Regex("\\s?[|｜⧸]\\s?")
    private val BRACKETS = Regex("[(\\[{][^)\\]}]*[)\\]}]")
    private val FROM_FILM = Regex("[(\\[]\\s*from\\s+([^)\\]]*)[)\\]]")
    private val FEAT_TAIL = Regex("\\s(?:feat|ft)\\.?\\s.*$")
    private val QUOTES = Regex("[\"“”'‘’]")
    private val DASH = Regex("\\s[-–—:]\\s")
    private val ARTIST_SPLIT = Regex("\\s*(?:,|\\band\\b|;|/| x | feat\\.? | ft\\.? |&)\\s*")

    /** Everything the matcher needs about one song, worked out once. */
    private class Features(
        val song: Song,
        val names: Set<String>,
        val versions: Set<String>,
        val artists: Set<String>,
        val films: Set<String>,
        val seconds: Double
    )

    private fun fold(text: String): String =
        Normalizer.normalize(text, Normalizer.Form.NFKD).replace(MARKS, "").lowercase().replace("&", " and ")

    private fun words(text: String) = WORD.findAll(text).map { it.value }.toList()

    private fun artistNames(artist: String): Set<String> =
        fold(artist.removeSuffix(" - Topic")).split(ARTIST_SPLIT)
            .map { words(it).joinToString("") }
            .filter { it.length > 2 }
            .toSet()

    private fun versionTags(title: String): Set<String> = words(fold(title)).filter { it in VERSION_WORDS }.toSet()

    /** The possible song names in a title, e.g. both sides of "Artist - Song", minus the artist side. */
    private fun songNames(title: String, artists: Set<String>): Set<String> {
        var t = fold(title).split(TITLE_END).first()
        t = t.replace(BRACKETS, " ").replace(FEAT_TAIL, " ").replace(QUOTES, "")
        val parts = t.split(DASH).filter { it.isNotBlank() }
        val candidates = listOf(t) + if (parts.size > 1) parts else emptyList()
        val result = HashSet<String>()
        for (candidate in candidates) {
            val kept = words(candidate.replace(NOISE, " ")).filter { it !in VERSION_WORDS }
            if (kept.isEmpty()) continue
            val joined = kept.joinToString("")
            val isArtistSide = parts.size > 1 && candidate in parts &&
                artists.any { joined == it || (it.length > 3 && it.contains(joined)) }
            if (!isArtistSide) result.add(kept.joinToString(" "))
        }
        return result
    }

    /** Film or album names: "(From "Film")" and the "| Film |" parts of YouTube titles. */
    private fun filmNames(title: String): Set<String> {
        val t = fold(title)
        val segments = t.split(SEGMENT).drop(1) + FROM_FILM.findAll(t).map { it.groupValues[1] }
        return segments.map { words(it.replace(NOISE, " ")).joinToString("") }.filter { it.length >= 4 }.toSet()
    }

    private fun features(song: Song, artist: String = song.artist, durationMs: Long = song.durationMs): Features {
        val artists = artistNames(artist)
        return Features(song, songNames(song.title, artists), versionTags(song.title), artists, filmNames(song.title), durationMs / 1000.0)
    }

    private fun similarity(a: String, b: String): Double {
        if (a == b) return 1.0
        val longer = max(a.length, b.length)
        if (min(a.length, b.length) < 6 || abs(a.length - b.length) > longer * 0.2) return 0.0
        return 1.0 - editDistance(a, b).toDouble() / longer
    }

    private fun editDistance(a: String, b: String): Int {
        var previous = IntArray(b.length + 1) { it }
        for (i in 1..a.length) {
            val current = IntArray(b.length + 1)
            current[0] = i
            for (j in 1..b.length) {
                current[j] = minOf(previous[j] + 1, current[j - 1] + 1, previous[j - 1] + if (a[i - 1] == b[j - 1]) 0 else 1)
            }
            previous = current
        }
        return previous[b.length]
    }

    /** "kanmani anbodu" and "kanmani anbodu kadhalan": one name is the start of the other. */
    private fun startsTheOther(a: String, b: String): Boolean {
        val (short, long) = if (a.length <= b.length) a to b else b to a
        return short.count { it == ' ' } >= 1 && long.startsWith("$short ")
    }

    private fun sameArtist(a: Set<String>, b: Set<String>) =
        a.any { x -> b.any { y -> x == y || (min(x.length, y.length) > 4 && (x.contains(y) || y.contains(x))) } }

    private fun sameFilm(a: Set<String>, b: Set<String>) =
        a.any { x -> b.any { y -> x == y || (min(x.length, y.length) >= 6 && (x.startsWith(y) || y.startsWith(x))) } }

    private fun compare(a: Features, b: Features): MatchResult? {
        val videoA = a.song.videoId
        if (videoA.isNotEmpty() && videoA == b.song.videoId) return MatchResult(true, true, "Same YouTube video")
        if (a.song.streamUrl.isNotEmpty() && a.song.streamUrl == b.song.streamUrl) return MatchResult(true, true, "Same audio file")
        if (a.versions != b.versions || a.names.isEmpty() || b.names.isEmpty()) return null

        var score = 0.0
        var name = ""
        var partial = false
        for (x in a.names) for (y in b.names) {
            val s = similarity(x, y)
            if (s > score) { score = s; name = x }
            if (startsTheOther(x, y)) partial = true
        }
        if (score < 0.88 && !partial) return null

        val gap = if (a.seconds > 0 && b.seconds > 0) abs(a.seconds - b.seconds) else null
        val artist = sameArtist(a.artists, b.artists)
        val film = sameFilm(a.films, b.films)
        val exact = score == 1.0
        val length = if (gap != null) ", ${gap.toInt()}s apart" else ""

        if (exact && film) {
            return if (gap == null || gap <= 20) MatchResult(true, true, "Same name \"$name\" from the same film")
            else MatchResult(true, false, "Same name \"$name\" from the same film, but different lengths$length")
        }
        if (gap != null && gap > 20) return null
        if (exact && artist && (gap == null || gap <= 8)) return MatchResult(true, true, "Same name \"$name\" by the same artist")
        if (exact && gap != null && gap <= 2) return MatchResult(true, true, "Same name \"$name\" and same length")
        if (score >= 0.88 && artist && (gap == null || gap <= 15)) return MatchResult(true, false, "Similar name by the same artist$length")
        if (score >= 0.88 && film) return MatchResult(true, false, "Similar name from the same film$length")
        if (partial && (artist || film) && (gap == null || gap <= 8)) return MatchResult(true, false, "One name is part of the other, same ${if (artist) "artist" else "film"}")
        if (exact && gap != null && gap <= 6) return MatchResult(true, false, "Same name \"$name\", similar length$length")
        return null
    }

    /** Groups the library's copies of the same recording, surest groups first. Slow for big libraries: run off the main thread. */
    fun findDuplicatesInLibrary(songs: List<Song>): List<DuplicateGroup> {
        if (songs.size < 2) return emptyList()
        val all = songs.map { features(it) }
        val parent = IntArray(all.size) { it }
        fun root(i: Int): Int {
            var r = i
            while (parent[r] != r) { parent[r] = parent[parent[r]]; r = parent[r] }
            return r
        }
        val links = HashMap<Int, MutableList<MatchResult>>()
        for (i in all.indices) for (j in i + 1 until all.size) {
            val match = compare(all[i], all[j]) ?: continue
            parent[root(i)] = root(j)
            links.getOrPut(i) { mutableListOf() }.add(match)
        }
        return all.indices.groupBy { root(it) }.values
            .filter { it.size > 1 }
            .map { members ->
                val matches = members.flatMap { links[it].orEmpty() }
                val groupSongs = members.map { all[it].song }.sortedByDescending { keepScore(it) }
                DuplicateGroup(
                    songs = groupSongs,
                    keep = groupSongs.first(),
                    isSure = matches.all { it.isSure },
                    reason = (matches.firstOrNull { !it.isSure } ?: matches.first()).reason
                )
            }
            .sortedWith(compareByDescending<DuplicateGroup> { it.isSure }.thenBy { it.keep.title.lowercase() })
    }

    /** Prefers the copy with a clean title, a known length and a cover, then the oldest. */
    private fun keepScore(song: Song): Double {
        val title = fold(song.title)
        var score = 0.0
        if (song.durationMs > 0) score += 3
        if (!Regex("lyric|video|official|\\|").containsMatchIn(title)) score += 2
        if (song.imageUrl.isNotEmpty()) score += 1
        if (song.streamUrl.isNotEmpty()) score += 4
        return score - (song.createdAt?.time ?: Long.MAX_VALUE / 2) / 1e13
    }

    /** Library songs that are the same recording as a YouTube result, surest first. */
    fun findMatchesInLibrary(
        title: String,
        allSongs: List<Song>,
        artist: String = "",
        durationMs: Long = 0L,
        videoId: String = ""
    ): List<Pair<Song, MatchResult>> {
        if (title.isBlank() || allSongs.isEmpty()) return emptyList()
        val target = features(Song(id = "", title = title, artist = artist, videoId = videoId), artist, durationMs)
        return allSongs.mapNotNull { song -> compare(target, features(song))?.let { song to it } }
            .sortedByDescending { it.second.isSure }
    }

    /**
     * Library songs a typed search is clearly about: every word of the song's name is in the search, and
     * any other words are its artist's. "channa mereya arijit" finds Channa Mereya; "love" finds nothing.
     */
    fun findMatchesForQuery(query: String, allSongs: List<Song>): List<Pair<Song, MatchResult>> {
        val queryWords = words(fold(query).replace(NOISE, " ")).toSet()
        if (queryWords.isEmpty()) return emptyList()
        return allSongs.mapNotNull { song ->
            val artistWords = words(fold(song.artist)).toSet()
            val f = features(song)
            val name = f.names.map { it.split(' ').toSet() }.filter { queryWords.containsAll(it) }.maxByOrNull { it.size }
                ?: return@mapNotNull null
            if (!queryWords.containsAll(f.versions)) return@mapNotNull null
            val rest = queryWords - name
            if (rest.all { it in artistWords || it in f.versions }) song to MatchResult(true, rest.isNotEmpty() || f.names.size == 1, "\"${song.title}\" by ${song.artist}")
            else null
        }
    }
}
