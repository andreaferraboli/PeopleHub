package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.CategoryChip
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.play.GameResult
import com.peoplehub.feature.games.play.SaveStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

private const val DIGIT_STAGGER_MILLIS = 220
private const val DIGIT_ROLL_MILLIS = 900
private const val CHIP_STAGGER_MILLIS = 90L
private const val CHIP_HOLD_MILLIS = 1_800L
private const val CHIP_FLY_MILLIS = 700
private const val MAX_FLYING_CHIPS = 8

/**
 * The end of a game: the trophy Lottie, the score counting up digit by digit, the new facts as
 * chips that fly into the person's avatar, the save status and the way out ("Done" and "Play again"
 * are disabled while the save runs; the back gesture waits too, see [com.peoplehub.feature.games.play.BackAction]).
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun GameEndScreen(
    person: Person,
    result: GameResult,
    accent: GameAccent,
    onDone: () -> Unit,
    onPlayAgain: () -> Unit,
    onRetrySave: () -> Unit,
    onOpenPerson: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    var avatarCenter by remember { mutableStateOf(Offset.Unspecified) }
    Column(
        modifier =
            modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Box(contentAlignment = Alignment.Center) {
            GameLottie(res = R.raw.lottie_trophy, modifier = Modifier.size(190.dp))
        }
        val scoreText = stringResource(R.string.games_end_percent_a11y, result.percent)
        Row(
            modifier = Modifier.clearAndSetSemantics { contentDescription = scoreText },
            verticalAlignment = Alignment.Bottom,
        ) {
            CountUpNumber(value = result.percent)
            Text(text = "%", style = PeopleHubTheme.type.kpiMedium, color = accent.fill, modifier = Modifier.padding(bottom = 10.dp))
        }
        Text(
            text = stringResource(R.string.games_end_title, person.firstName),
            style = MaterialTheme.typography.headlineMedium,
            color = c.text,
            textAlign = TextAlign.Center,
        )
        if (result.scoredCount > 0) {
            Text(
                text = stringResource(R.string.games_end_points, formatPoints(result.score), result.scoredCount),
                style = MaterialTheme.typography.bodyMedium,
                color = c.text2,
                textAlign = TextAlign.Center,
            )
        }
        PersonAvatar(
            initials = person.initials,
            photoPath = person.photoPath,
            size = 72.dp,
            ringColor = accent.fill,
            modifier =
                Modifier
                    .padding(top = 8.dp)
                    .onGloballyPositioned { avatarCenter = it.boundsInRoot().center },
        )
        if (result.facts.isNotEmpty()) {
            FlyingFacts(facts = result.facts, target = avatarCenter)
            Text(
                text = stringResource(R.string.games_end_facts, result.facts.size, person.firstName),
                style = MaterialTheme.typography.bodySmall,
                color = c.text2,
                textAlign = TextAlign.Center,
            )
        }
        SaveLine(status = result.save, name = person.firstName, onRetry = onRetrySave, onOpenPerson = onOpenPerson)
        // While the answers are being saved there is no way out: leaving now could lose them.
        val saving = result.save == SaveStatus.SAVING
        VellutoButton(
            text = stringResource(R.string.games_end_done),
            onClick = onDone,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        )
        VellutoButton(
            text = stringResource(R.string.games_end_again),
            onClick = onPlayAgain,
            style = VellutoButtonStyle.Ghost,
            enabled = !saving,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

/** "7.5" or "7": the points of a game. */
private fun formatPoints(points: Double): String =
    if (points % 1.0 == 0.0) points.toLong().toString() else points.toString().replace('.', ',')

/** The number rolling up from 0, each digit landing a little after the previous one. */
@Composable
private fun CountUpNumber(value: Int) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val digits = value.coerceAtLeast(0).toString().map { it - '0' }
    val rolls = remember(value) { digits.map { Animatable(if (reduced) it.toFloat() else 0f) } }
    LaunchedEffect(value) {
        if (reduced) return@LaunchedEffect
        coroutineScope {
            rolls.mapIndexed { i, a ->
                async {
                    delay((i * DIGIT_STAGGER_MILLIS).toLong())
                    a.animateTo(digits[i].toFloat(), tween(DIGIT_ROLL_MILLIS + i * DIGIT_STAGGER_MILLIS, easing = FastOutSlowInEasing))
                }
            }.awaitAll()
        }
    }
    Row {
        rolls.forEach { a ->
            Text(
                text = a.value.toInt().toString(),
                style = PeopleHubTheme.type.kpiHero,
                color = c.text,
            )
        }
    }
}

/**
 * The new facts as chips: they appear in cascade, hold, then fly into [target] (the avatar centre),
 * shrinking and fading. With animations off they simply stay listed.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FlyingFacts(
    facts: List<String>,
    target: Offset,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val shown = facts.take(MAX_FLYING_CHIPS)
    val appear = remember(facts) { shown.map { Animatable(if (reduced) 1f else 0f) } }
    val fly = remember(facts) { shown.map { Animatable(0f) } }
    val centers = remember(facts) { Array(shown.size) { Offset.Unspecified } }
    LaunchedEffect(facts, reduced) {
        if (reduced) return@LaunchedEffect
        coroutineScope {
            appear.mapIndexed { i, a ->
                async {
                    delay(i * CHIP_STAGGER_MILLIS)
                    a.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow))
                }
            }.awaitAll()
        }
        delay(CHIP_HOLD_MILLIS)
        coroutineScope {
            fly.mapIndexed { i, a ->
                async {
                    delay(i * CHIP_STAGGER_MILLIS)
                    a.animateTo(1f, tween(CHIP_FLY_MILLIS, easing = FastOutSlowInEasing))
                }
            }.awaitAll()
        }
    }
    FlowRow(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        shown.forEachIndexed { i, fact ->
            CategoryChip(
                label = fact,
                modifier =
                    Modifier
                        .onGloballyPositioned { if (fly[i].value == 0f) centers[i] = it.boundsInRoot().center }
                        .graphicsLayer {
                            val a = appear[i].value
                            val f = fly[i].value
                            val from = centers[i]
                            val dx = if (from.isSpecified && target.isSpecified) (target.x - from.x) * f else 0f
                            val dy = if (from.isSpecified && target.isSpecified) (target.y - from.y) * f else 0f
                            translationX = dx
                            translationY = dy + (1f - a) * 24f * density
                            val s = (0.85f + 0.15f * a) * (1f - 0.75f * f)
                            scaleX = s
                            scaleY = s
                            alpha = a * (1f - f)
                        },
            )
        }
    }
}

/** "Salvato nel profilo di Giulia" / saving / failed with retry. */
@Composable
private fun SaveLine(
    status: SaveStatus,
    name: String,
    onRetry: () -> Unit,
    onOpenPerson: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    when (status) {
        SaveStatus.SAVING ->
            Text(text = stringResource(R.string.games_saving), style = MaterialTheme.typography.bodySmall, color = c.text2)
        SaveStatus.SAVED ->
            TextAction(label = stringResource(R.string.games_saved, name), onClick = onOpenPerson)
        SaveStatus.FAILED ->
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(text = stringResource(R.string.games_save_failed), style = MaterialTheme.typography.bodySmall, color = c.err)
                TextAction(label = stringResource(R.string.games_retry), onClick = onRetry)
            }
        SaveStatus.IDLE -> Unit
    }
}
