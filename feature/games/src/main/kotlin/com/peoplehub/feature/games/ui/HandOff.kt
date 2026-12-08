package com.peoplehub.feature.games.ui

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.Player
import kotlinx.coroutines.delay

/** How long the "answer sealed" lock stays on screen when animations are off. */
private const val SEAL_STATIC_MILLIS = 900L

/** The phone's flight, in dp from the centre: from the left hand to just before the receiver. */
private const val PHONE_FROM_DP = -110f
private const val PHONE_TO_DP = 60f
private const val PHONE_ARC_DP = 46f

/**
 * The covered phone between two turns: "Passa il telefono a <name>" (or "Ora tocca a te" for
 * Andrea), a phone drawn in Compose travelling from one hand to the other, and the
 * [SlideToUnlock]. When [sealed] is true (the person has just answered) the lock closes on
 * the answer first.
 *
 * @param to who receives the phone.
 * @param subtitle an optional line under the title (e.g. "10 coppie, 5 secondi ciascuna").
 */
@Composable
fun HandOffScreen(
    person: Person,
    to: Player,
    accent: GameAccent,
    onUnlocked: () -> Unit,
    modifier: Modifier = Modifier,
    sealed: Boolean = false,
    subtitle: String? = null,
) {
    val c = PeopleHubTheme.colors
    var sealing by remember(to, sealed) { mutableStateOf(sealed) }
    val reduced = PeopleHubTheme.motion.reduced
    LaunchedEffect(sealing, reduced) {
        if (sealing && reduced) {
            delay(SEAL_STATIC_MILLIS)
            sealing = false
        }
    }
    AnimatedContent(
        targetState = sealing,
        transitionSpec = { (fadeIn(tween(400)) + scaleIn(initialScale = 0.92f)) togetherWith fadeOut(tween(250)) },
        label = "handoff",
        modifier = modifier.fillMaxSize(),
    ) { isSealing ->
        if (isSealing) {
            Column(
                modifier = Modifier.fillMaxSize().padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                GameRive(
                    illustration = GameIllustration.Lock,
                    modifier = Modifier.size(200.dp),
                    onFinished = { sealing = false },
                )
                Text(
                    text = stringResource(R.string.games_sealed),
                    style = MaterialTheme.typography.headlineSmall,
                    color = c.text,
                    textAlign = TextAlign.Center,
                )
            }
        } else {
            Column(
                modifier = Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                PassingPhone(person = person, to = to, accent = accent)
                Spacer(Modifier.height(40.dp))
                Text(
                    text =
                        if (to == Player.PERSON) {
                            stringResource(R.string.games_pass_phone_to, person.firstName)
                        } else {
                            stringResource(R.string.games_your_turn)
                        },
                    style = MaterialTheme.typography.displaySmall,
                    color = c.text,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text =
                        subtitle ?: if (to == Player.PERSON) {
                            stringResource(R.string.games_pass_phone_hint, person.firstName)
                        } else {
                            stringResource(R.string.games_your_turn_hint, person.firstName)
                        },
                    style = MaterialTheme.typography.bodyMedium,
                    color = c.text2,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(top = 10.dp),
                )
                Spacer(Modifier.weight(1f))
                SlideToUnlock(
                    label = stringResource(R.string.games_slide_to_start),
                    onUnlocked = onUnlocked,
                    accent = accent.fill,
                    onAccent = accent.onFill,
                )
            }
        }
    }
}

/**
 * A phone travelling on an arc from the previous player to [to] (whose avatar waits on the right),
 * then floating gently. Still when animations are off.
 */
@Composable
private fun PassingPhone(
    person: Person,
    to: Player,
    accent: GameAccent,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val travel = remember(to) { Animatable(if (reduced) 1f else 0f) }
    LaunchedEffect(to) {
        if (!reduced) {
            delay(150)
            travel.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessVeryLow))
        }
    }
    val bob =
        if (reduced) {
            null
        } else {
            rememberInfiniteTransition(label = "bob").animateFloat(
                initialValue = -1f,
                targetValue = 1f,
                animationSpec = infiniteRepeatable(tween(2400, easing = FastOutSlowInEasing), RepeatMode.Reverse),
                label = "bobY",
            )
        }
    Box(modifier = Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
        // The receiver: the person's avatar, or a soft accent halo for Andrea.
        Box(
            modifier =
                Modifier
                    .align(Alignment.CenterEnd)
                    .padding(end = 12.dp)
                    .size(96.dp)
                    .graphicsLayer {
                        val t = travel.value
                        alpha = 0.4f + 0.6f * t
                        scaleX = 0.9f + 0.1f * t
                        scaleY = 0.9f + 0.1f * t
                    }.background(accent.soft, RoundedCornerShape(48.dp)),
            contentAlignment = Alignment.Center,
        ) {
            if (to == Player.PERSON) {
                PersonAvatar(initials = person.initials, photoPath = person.photoPath, size = 80.dp)
            } else {
                Text(text = stringResource(R.string.games_you_short), style = MaterialTheme.typography.titleMedium, color = c.text)
            }
        }
        // The phone: dark slab with an accent screen glow, flying on an arc and tilting.
        Box(
            modifier =
                Modifier
                    .align(Alignment.Center)
                    .graphicsLayer {
                        val t = travel.value
                        translationX = (PHONE_FROM_DP + (PHONE_TO_DP - PHONE_FROM_DP) * t) * density
                        translationY = (-PHONE_ARC_DP * kotlin.math.sin(t * Math.PI.toFloat()) + (bob?.value ?: 0f) * 6f) * density
                        rotationZ = -24f + 30f * t
                        rotationY = 20f * (1f - t)
                        cameraDistance = 12f * density
                    }.width(64.dp)
                    .height(112.dp)
                    .background(c.surfaceHi, RoundedCornerShape(14.dp))
                    .border(2.dp, c.line, RoundedCornerShape(14.dp))
                    .padding(5.dp),
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .background(accent.glow, RoundedCornerShape(10.dp)),
            )
        }
    }
}
