package com.example.spotify_clone.playback.audio

import android.content.Context
import android.content.SharedPreferences
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlin.math.ln

enum class EqPreset(val label: String, val gains: List<Float>) {
    FLAT("Flat", listOf(0f, 0f, 0f, 0f, 0f)),
    BASS("Bass", listOf(6f, 4f, 0f, 0f, 0f)),
    POP("Pop", listOf(-1f, 2f, 4f, 2f, -1f)),
    ROCK("Rock", listOf(5f, 3f, -1f, 3f, 5f)),
    ELECTRONIC("Electronic", listOf(5f, 3f, 0f, 2f, 5f)),
    CLASSICAL("Classical", listOf(4f, 2f, -1f, 2f, 4f)),
    VOCAL("Vocal", listOf(-2f, -1f, 3f, 4f, 1f)),
    TREBLE("Treble", listOf(0f, 0f, 0f, 4f, 6f))
}

data class EqSettings(
    val enabled: Boolean = false,
    /** Gain in dB for each of [EqualizerManager.FREQUENCIES]. */
    val gains: List<Float> = EqPreset.FLAT.gains,
    /** 0 to 100. */
    val bassBoost: Int = 0
) {
    /** The preset these gains match, or null for a custom setting. */
    val preset: EqPreset? get() = EqPreset.entries.firstOrNull { it.gains == gains }
}

/**
 * Holds the equalizer settings and applies them to the music player.
 * Settings are kept separate from the phone's own bands, which differ between phones.
 */
object EqualizerManager {
    /** Frequencies shown in the app, in Hz. */
    val FREQUENCIES = listOf(60, 230, 910, 3600, 14000)
    const val MAX_GAIN_DB = 12f

    private const val TAG = "EqualizerManager"
    private var prefs: SharedPreferences? = null
    private var equalizer: Equalizer? = null
    private var bassBoost: BassBoost? = null

    private val _settings = MutableStateFlow(EqSettings())
    val settings: StateFlow<EqSettings> = _settings.asStateFlow()

    /** False once the phone has refused to create an equalizer. */
    private val _isSupported = MutableStateFlow(true)
    val isSupported: StateFlow<Boolean> = _isSupported.asStateFlow()

    fun init(context: Context) {
        if (prefs != null) return
        val store = context.applicationContext.getSharedPreferences("equalizer_prefs", Context.MODE_PRIVATE)
        prefs = store
        val gains = store.getString("gains", null)?.split(",")?.mapNotNull { it.toFloatOrNull() }
        _settings.value = EqSettings(
            enabled = store.getBoolean("enabled", false),
            gains = gains?.takeIf { it.size == FREQUENCIES.size } ?: EqPreset.FLAT.gains,
            bassBoost = store.getInt("bass_boost", 0).coerceIn(0, 100)
        )
    }

    fun update(settings: EqSettings) {
        _settings.value = settings
        prefs?.edit()
            ?.putBoolean("enabled", settings.enabled)
            ?.putString("gains", settings.gains.joinToString(","))
            ?.putInt("bass_boost", settings.bassBoost)
            ?.apply()
        apply()
    }

    /** Called by the playback service with the player's audio session. */
    fun attach(audioSessionId: Int) {
        release()
        if (audioSessionId == 0) return
        equalizer = runCatching { Equalizer(0, audioSessionId) }
            .onFailure { Log.w(TAG, "Equalizer unavailable: ${it.message}") }
            .getOrNull()
        bassBoost = runCatching { BassBoost(0, audioSessionId) }
            .onFailure { Log.w(TAG, "Bass boost unavailable: ${it.message}") }
            .getOrNull()
        _isSupported.value = equalizer != null
        apply()
    }

    fun release() {
        runCatching { equalizer?.release() }
        runCatching { bassBoost?.release() }
        equalizer = null
        bassBoost = null
    }

    private fun apply() {
        val current = _settings.value
        // Audio effects can be taken over by another app, which makes these calls throw
        runCatching {
            equalizer?.let { eq ->
                val range = eq.bandLevelRange
                for (band in 0 until eq.numberOfBands) {
                    val hz = eq.getCenterFreq(band.toShort()) / 1000
                    val level = (gainAt(hz, current.gains) * 100).toInt()
                        .coerceIn(range[0].toInt(), range[1].toInt())
                    eq.setBandLevel(band.toShort(), level.toShort())
                }
                eq.enabled = current.enabled
            }
        }.onFailure { Log.w(TAG, "Could not apply equalizer: ${it.message}") }
        runCatching {
            bassBoost?.let { bass ->
                if (bass.strengthSupported) bass.setStrength((current.bassBoost * 10).toShort())
                bass.enabled = current.enabled && current.bassBoost > 0
            }
        }.onFailure { Log.w(TAG, "Could not apply bass boost: ${it.message}") }
    }

    /** Gain at any frequency, blended between the two nearest sliders. */
    private fun gainAt(hz: Int, gains: List<Float>): Float {
        if (hz <= FREQUENCIES.first()) return gains.first()
        if (hz >= FREQUENCIES.last()) return gains.last()
        val upper = FREQUENCIES.indexOfFirst { it >= hz }
        val low = FREQUENCIES[upper - 1]
        val high = FREQUENCIES[upper]
        val t = (ln(hz.toFloat() / low) / ln(high.toFloat() / low))
        return gains[upper - 1] + (gains[upper] - gains[upper - 1]) * t
    }
}
