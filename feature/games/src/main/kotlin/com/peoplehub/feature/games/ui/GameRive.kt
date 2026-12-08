package com.peoplehub.feature.games.ui

import android.content.Context
import android.util.Log
import android.view.MotionEvent
import android.view.View
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.startup.AppInitializer
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.RiveInitializer
import app.rive.runtime.kotlin.controllers.RiveFileController
import app.rive.runtime.kotlin.core.Fit
import app.rive.runtime.kotlin.core.PlayableInstance
import app.rive.runtime.kotlin.core.errors.RiveException
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

internal enum class GameIllustration(
    val artboard: String,
    val finishTimeoutMillis: Long = 0,
) {
    Countdown("Countdown", finishTimeoutMillis = 4_000L),
    Lock("Lock", finishTimeoutMillis = 2_500L),
    Flame("Flame"),
    Gift("Gift"),
    Miss("Miss"),
}

private const val PLAY_TIMELINE = "Play"

/**
 * Rive artboards carry their own pose for reduced motion and their own playback mode. For the
 * countdown and lock the timeline's completion advances the game, with a timeout if rendering stalls.
 */
@Composable
internal fun GameRive(
    illustration: GameIllustration,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    onFinished: (() -> Unit)? = null,
) {
    val animate = playing && !PeopleHubTheme.motion.reduced
    val finished by rememberUpdatedState(onFinished)
    key(illustration, animate) {
        val completion = remember { CompletableDeferred<Unit>() }
        val listener = remember { PlaybackListener(completion) }

        if (animate && onFinished != null) {
            LaunchedEffect(Unit) {
                withTimeoutOrNull(illustration.finishTimeoutMillis) { completion.await() }
                finished?.invoke()
            }
        }

        AndroidView(
            modifier = modifier,
            factory = { context ->
                AppInitializer.getInstance(context).initializeComponent(RiveInitializer::class.java)
                DecorativeRiveView(context).apply {
                    if (animate && onFinished != null) registerListener(listener)
                    try {
                        setRiveResource(
                            resId = R.raw.peoplehub_games,
                            artboardName = illustration.artboard,
                            animationName = PLAY_TIMELINE,
                            autoplay = animate,
                            fit = Fit.CONTAIN,
                        )
                    } catch (error: RiveException) {
                        Log.e("GameRive", "Unable to load ${illustration.artboard}", error)
                        completion.complete(Unit)
                    }
                }
            },
            onRelease = { view -> view.unregisterListener(listener) },
        )
    }
}

private class PlaybackListener(private val completion: CompletableDeferred<Unit>) : RiveFileController.Listener {
    override fun notifyStop(animation: PlayableInstance) {
        if (animation.name == PLAY_TIMELINE) completion.complete(Unit)
    }

    override fun notifyPlay(animation: PlayableInstance) = Unit

    override fun notifyPause(animation: PlayableInstance) = Unit

    override fun notifyLoop(animation: PlayableInstance) = Unit

    override fun notifyStateChanged(stateMachineName: String, stateName: String) = Unit
}

private class DecorativeRiveView(context: Context) : RiveAnimationView(context) {
    init {
        importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        isOpaque = false
    }

    // Let Compose handle touches, including the switch row containing the flame.
    override fun onTouchEvent(event: MotionEvent): Boolean = false
}
