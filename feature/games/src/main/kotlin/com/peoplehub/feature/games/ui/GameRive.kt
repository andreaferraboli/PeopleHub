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
import app.rive.runtime.kotlin.RiveAnimationView
import app.rive.runtime.kotlin.controllers.RiveFileController
import app.rive.runtime.kotlin.core.Fit
import app.rive.runtime.kotlin.core.PlayableInstance
import app.rive.runtime.kotlin.core.errors.RiveException
import com.peoplehub.core.ui.theme.PeopleHubTheme
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull

// Free exports include a splash watermark. Enable only with a splash-free .riv export.
internal const val RIVE_ENABLED = false

internal enum class GameIllustration(
    val artboard: String,
    val durationMillis: Int,
    val finishTimeoutMillis: Long = 0,
) {
    Countdown("Countdown", 2500, finishTimeoutMillis = 4_000L),
    Lock("Lock", 900, finishTimeoutMillis = 2_500L),
    Flame("Flame", 1667),
    Gift("Gift", 1400),
    Miss("Miss", 1050),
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
    if (!RIVE_ENABLED) {
        GameMotion(illustration, modifier, animate, onFinished)
        return
    }
    val finished by rememberUpdatedState(onFinished)
    key(illustration, animate) {
        val completion = remember { CompletableDeferred<Unit>() }
        val listener = remember { PlaybackListener(completion) }

        val gameFile = GameAssets.rememberAnimations { completion.complete(Unit) }
        val loaded = gameFile != null

        if (animate && onFinished != null) {
            LaunchedEffect(loaded) {
                // The timeout covers a stalled playback, not loading the file. A load
                // failure completes the deferred, so this never waits forever.
                if (loaded) {
                    withTimeoutOrNull(illustration.finishTimeoutMillis) { completion.await() }
                } else {
                    completion.await()
                }
                finished?.invoke()
            }
        }

        if (gameFile == null) {
            GameMotion(illustration, modifier, animate = false)
            return@key
        }
        AndroidView(
            modifier = modifier,
            factory = { context ->
                DecorativeRiveView(context).apply {
                    if (animate && onFinished != null) registerListener(listener)
                    try {
                        setRiveFile(
                            file = gameFile,
                            artboardName = illustration.artboard,
                            animationName = PLAY_TIMELINE,
                            autoplay = animate,
                            fit = Fit.CONTAIN,
                        )
                        // Rive 10.3.2 retains each new artboard in File.dependencies AND
                        // in the controller. Leave its lifetime with the controller so a
                        // process-wide File doesn't accumulate every card ever displayed.
                        // This relies on Rive 10.3.2 refcount internals (NativeObject.dependencies,
                        // RefCount.release): recheck it whenever the rive dependency is bumped.
                        controller.activeArtboard?.let { board ->
                            if (gameFile.dependencies.remove(board)) board.release()
                        }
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
