package com.example.spotify_clone.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import com.airbnb.lottie.compose.LottieAnimation
import com.airbnb.lottie.compose.LottieClipSpec
import com.airbnb.lottie.compose.LottieCompositionSpec
import com.airbnb.lottie.compose.animateLottieCompositionAsState
import com.airbnb.lottie.compose.rememberLottieComposition
import com.example.spotify_clone.R
import com.example.spotify_clone.ui.theme.SpotifyColors
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Last frame of R.raw.splash to play.
 * The file runs to frame 150, but the bars fade out one by one from frame 122
 * and are all gone by 137, leaving a plain green circle on screen.
 * Frame 122 is the last moment all three bars are fully visible, so we stop there.
 */
private const val SPLASH_END_FRAME = 122

/**
 * Startup sequence:
 * 1. App logo appears and fades in with a subtle scale (0–900ms)
 * 2. Splash Lottie plays (clipped to end on the full logo)
 * 3. onComplete() navigates on (Login / Home)
 *
 * Tapping anywhere during the splash skips straight to step 3.
 */
@Composable
fun SplashScreen(onComplete: () -> Unit) {
    // 0 = App Logo, 1 = Lottie Splash Animation
    var phase by remember { mutableStateOf(0) }

    // Make sure onComplete runs exactly once (tap + animation end can both fire)
    var finished by remember { mutableStateOf(false) }
    val currentOnComplete by rememberUpdatedState(onComplete)
    val finish: () -> Unit = {
        if (!finished) {
            finished = true
            currentOnComplete()
        }
    }

    // Phase 1: Logo animation
    val logoScale = remember { Animatable(0.75f) }
    val logoAlpha = remember { Animatable(0f) }
    val logoExitAlpha = remember { Animatable(1f) }

    // Phase 2: Lottie animation composition
    val composition by rememberLottieComposition(LottieCompositionSpec.RawRes(R.raw.splash))
    var startLottie by remember { mutableStateOf(false) }

    val lottieState = animateLottieCompositionAsState(
        composition = composition,
        isPlaying = startLottie && !finished,
        iterations = 1,
        speed = 1.0f,
        clipSpec = LottieClipSpec.Frame(min = 0, max = SPLASH_END_FRAME)
    )

    LaunchedEffect(Unit) {
        // Step 1: Logo fades in and gently scales up
        launch { logoAlpha.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
        launch { logoScale.animateTo(1f, tween(550, easing = FastOutSlowInEasing)) }

        delay(900)

        // Step 2: Smooth transition from logo to Lottie animation
        phase = 1
        launch { logoExitAlpha.animateTo(0f, tween(250, easing = FastOutSlowInEasing)) }
        delay(150)
        startLottie = true
    }

    // Step 3: Navigate as soon as the clipped animation reaches its last frame
    LaunchedEffect(lottieState.isAtEnd, startLottie) {
        if (startLottie && lottieState.isAtEnd) {
            finish()
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(SpotifyColors.black)
            // Tap anywhere to skip the splash
            .pointerInput(Unit) {
                detectTapGestures { finish() }
            },
        contentAlignment = Alignment.Center
    ) {
        // ── Phase 1: App Logo ──────────────────────────────────────────────────
        if (phase == 0 || logoExitAlpha.value > 0.01f) {
            Image(
                painter = painterResource(id = R.drawable.ic_spotify_icon_rgb_green),
                contentDescription = "Spotify",
                modifier = Modifier
                    .size(130.dp)
                    .graphicsLayer {
                        val s = logoScale.value
                        scaleX = s
                        scaleY = s
                        alpha = logoAlpha.value * logoExitAlpha.value
                    }
            )
        }

        // ── Phase 2: Splash Lottie Animation ───────────────────────────────────
        if (phase == 1 && composition != null) {
            LottieAnimation(
                composition = composition,
                progress = { lottieState.progress },
                modifier = Modifier.size(220.dp)
            )
        }
    }
}
