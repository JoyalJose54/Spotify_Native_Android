package com.example.spotify_clone.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.spotify_clone.playback.audio.EqPreset
import com.example.spotify_clone.playback.audio.EqualizerManager
import com.example.spotify_clone.ui.theme.SpotifyColors
import com.example.spotify_clone.ui.theme.SpotifyMixFontFamily
import kotlin.math.roundToInt

/** Presets, five frequency sliders and bass boost. Changes are heard immediately. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun EqualizerSheet(onDismiss: () -> Unit) {
    val settings by EqualizerManager.settings.collectAsState()
    val isSupported by EqualizerManager.isSupported.collectAsState()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color(0xFF222222),
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp)
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .padding(bottom = 24.dp)
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Equalizer",
                    fontFamily = SpotifyMixFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 20.sp,
                    color = Color.White,
                    modifier = Modifier.weight(1f)
                )
                Switch(
                    checked = settings.enabled,
                    onCheckedChange = { EqualizerManager.update(settings.copy(enabled = it)) },
                    enabled = isSupported,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = SpotifyColors.green
                    )
                )
            }

            if (!isSupported) {
                Text(
                    text = "This phone doesn't allow apps to use an equalizer.",
                    fontFamily = SpotifyMixFontFamily,
                    fontSize = 14.sp,
                    color = SpotifyColors.lightGrey,
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 16.dp)
                )
                return@Column
            }

            Spacer(modifier = Modifier.height(16.dp))

            // Choosing a preset or moving a slider also switches the equalizer on
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                EqPreset.entries.forEach { preset ->
                    val selected = settings.enabled && settings.preset == preset
                    Text(
                        text = preset.label,
                        fontFamily = SpotifyMixFontFamily,
                        fontWeight = FontWeight.Bold,
                        fontSize = 13.sp,
                        color = if (selected) Color.Black else Color.White,
                        modifier = Modifier
                            .clip(RoundedCornerShape(16.dp))
                            .background(if (selected) SpotifyColors.green else SpotifyColors.surfaceLight)
                            .clickable {
                                EqualizerManager.update(settings.copy(enabled = true, gains = preset.gains))
                            }
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                EqualizerManager.FREQUENCIES.forEachIndexed { index, hz ->
                    BandSlider(
                        label = if (hz >= 1000) "${"%.1f".format(hz / 1000f).removeSuffix(".0")}k" else "$hz",
                        gain = settings.gains[index],
                        active = settings.enabled,
                        onGainChange = { gain ->
                            val latest = EqualizerManager.settings.value
                            val gains = latest.gains.toMutableList().also { it[index] = gain }
                            EqualizerManager.update(latest.copy(enabled = true, gains = gains))
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Bass boost",
                    fontFamily = SpotifyMixFontFamily,
                    fontWeight = FontWeight.Bold,
                    fontSize = 14.sp,
                    color = Color.White
                )
                Slider(
                    value = settings.bassBoost / 100f,
                    onValueChange = {
                        EqualizerManager.update(
                            settings.copy(enabled = true, bassBoost = (it * 100).roundToInt())
                        )
                    },
                    colors = SliderDefaults.colors(
                        thumbColor = Color.White,
                        activeTrackColor = if (settings.enabled) SpotifyColors.green else SpotifyColors.medGrey,
                        inactiveTrackColor = SpotifyColors.surfaceLight
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 16.dp)
                        .semantics { contentDescription = "Bass boost" }
                )
                Text(
                    text = "${settings.bassBoost}%",
                    fontFamily = SpotifyMixFontFamily,
                    fontSize = 13.sp,
                    color = SpotifyColors.lightGrey,
                    modifier = Modifier.width(40.dp)
                )
            }
        }
    }
}

@Composable
private fun BandSlider(
    label: String,
    gain: Float,
    active: Boolean,
    onGainChange: (Float) -> Unit
) {
    val max = EqualizerManager.MAX_GAIN_DB
    val currentOnGainChange by rememberUpdatedState(onGainChange)
    val color = if (active) SpotifyColors.green else SpotifyColors.medGrey

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            text = gain.roundToInt().let { if (it > 0) "+$it" else "$it" },
            fontFamily = SpotifyMixFontFamily,
            fontSize = 12.sp,
            color = Color.White
        )
        Spacer(modifier = Modifier.height(8.dp))
        Canvas(
            modifier = Modifier
                .width(48.dp)
                .height(180.dp)
                .semantics {
                    contentDescription = "$label hertz"
                    progressBarRangeInfo = ProgressBarRangeInfo(gain, -max..max)
                    setProgress { target ->
                        currentOnGainChange(target.coerceIn(-max, max).roundToInt().toFloat())
                        true
                    }
                }
                .pointerInput(Unit) {
                    val inset = 10.dp.toPx()
                    fun gainFor(y: Float): Float {
                        val fraction = ((y - inset) / (size.height - 2 * inset)).coerceIn(0f, 1f)
                        return (max - fraction * 2 * max).roundToInt().toFloat()
                    }
                    awaitEachGesture {
                        // Consuming the touch stops the sheet from being dragged down
                        val down = awaitFirstDown()
                        down.consume()
                        currentOnGainChange(gainFor(down.position.y))
                        drag(down.id) { change ->
                            change.consume()
                            currentOnGainChange(gainFor(change.position.y))
                        }
                    }
                }
        ) {
            val inset = 10.dp.toPx()
            val x = size.width / 2
            val centre = size.height / 2
            val y = inset + (max - gain) / (2 * max) * (size.height - 2 * inset)
            val stroke = 4.dp.toPx()
            drawLine(SpotifyColors.surfaceLight, Offset(x, inset), Offset(x, size.height - inset), stroke, StrokeCap.Round)
            drawLine(color, Offset(x, centre), Offset(x, y), stroke, StrokeCap.Round)
            drawCircle(Color.White, radius = 9.dp.toPx(), center = Offset(x, y))
        }
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = label,
            fontFamily = SpotifyMixFontFamily,
            fontSize = 12.sp,
            color = SpotifyColors.lightGrey
        )
    }
}
