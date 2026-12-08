package com.peoplehub.feature.games.ui

import androidx.annotation.DrawableRes
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/** Cards drawn in the fan (the deck itself may be longer). */
private const val FAN_CARDS = 7
private const val FAN_STAGGER_MILLIS = 70L
private const val FAN_HOLD_MILLIS = 650L
private const val FAN_SPREAD_DEG = 13f
private const val FAN_SPREAD_DP = 34f

/**
 * The shuffle: a stack of card backs fans out in 3D (each card turning on Y and Z with a spring,
 * in cascade), gathers back, then the 3-2-1 countdown Lottie plays and [onDone] is called. With
 * animations off it goes straight to [onDone].
 */
@Composable
fun ShuffleScreen(
    accent: GameAccent,
    @DrawableRes artwork: Int,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val done by rememberUpdatedState(onDone)
    var countdown by remember { mutableStateOf(false) }
    val spread = remember { List(FAN_CARDS) { Animatable(0f) } }
    LaunchedEffect(reduced) {
        if (reduced) {
            done()
            return@LaunchedEffect
        }
        coroutineScope {
            spread
                .mapIndexed { i, a ->
                    async {
                        delay(i * FAN_STAGGER_MILLIS)
                        a.animateTo(1f, spring(dampingRatio = 0.55f, stiffness = Spring.StiffnessLow))
                    }
                }.awaitAll()
        }
        delay(FAN_HOLD_MILLIS)
        coroutineScope {
            spread
                .mapIndexed { i, a ->
                    async {
                        delay((FAN_CARDS - 1 - i) * FAN_STAGGER_MILLIS / 2)
                        a.animateTo(0f, spring(dampingRatio = 0.8f, stiffness = Spring.StiffnessMediumLow))
                    }
                }.awaitAll()
        }
        countdown = true
    }
    val c = PeopleHubTheme.colors
    Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        if (!countdown) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Box(modifier = Modifier.fillMaxWidth().height(300.dp), contentAlignment = Alignment.Center) {
                    spread.forEachIndexed { i, a ->
                        val centered = i - (FAN_CARDS - 1) / 2f
                        val topCard = i == spread.lastIndex
                        val faceUp by remember(a) { derivedStateOf { a.value >= 0.5f } }
                        CardBack(
                            accent = accent,
                            artwork = artwork.takeIf { topCard && faceUp },
                            modifier =
                                Modifier.graphicsLayer {
                                    val p = a.value
                                    rotationZ = centered * FAN_SPREAD_DEG * p
                                    rotationY =
                                        if (topCard) {
                                            val halfTurn = if (faceUp) 0f else 180f
                                            (1f - p.coerceIn(0f, 1f)) * 180f - halfTurn
                                        } else {
                                            -centered * 9f * p
                                        }
                                    translationX = centered * FAN_SPREAD_DP * p * density
                                    translationY = kotlin.math.abs(centered) * 10f * p * density
                                    cameraDistance = 12f * density
                                },
                        )
                    }
                }
                Text(
                    text = stringResource(R.string.games_shuffling),
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        } else {
            GameLottie(
                res = R.raw.lottie_countdown,
                modifier = Modifier.fillMaxWidth().padding(24.dp),
                onFinished = { done() },
            )
        }
    }
}

/** The back of a game card: a deep gradient with the game colour and a hairline. */
@Composable
fun CardBack(
    accent: GameAccent,
    modifier: Modifier = Modifier,
    @DrawableRes artwork: Int? = null,
) {
    val c = PeopleHubTheme.colors
    Box(
        modifier =
            modifier
                .size(width = 150.dp, height = 214.dp)
                .clip(VellutoShapes.CardSmall)
                .background(Brush.linearGradient(listOf(accent.fill, c.heroBg)), VellutoShapes.CardSmall)
                .border(1.dp, c.hi, VellutoShapes.CardSmall),
        contentAlignment = Alignment.Center,
    ) {
        if (artwork == null) {
            Box(
                Modifier
                    .size(54.dp)
                    .border(2.dp, accent.onFill.copy(alpha = 0.5f), VellutoShapes.Pill),
            )
        } else {
            GameArtwork(artwork, Modifier.matchParentSize().padding(3.dp).clip(VellutoShapes.CardSmall))
        }
    }
}
