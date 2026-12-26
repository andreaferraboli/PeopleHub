package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameFact
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.CategoryChip
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.components.VellutoButtonStyle
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.TrophyTier
import com.peoplehub.feature.games.play.GameResult
import com.peoplehub.feature.games.play.SaveStatus
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private const val DIGIT_STAGGER_MILLIS = 220
private const val DIGIT_ROLL_MILLIS = 900
private const val CHIP_STAGGER_MILLIS = 90L
private const val CHIP_HOLD_MILLIS = 1_800L
private const val CHIP_FLY_MILLIS = 700
private const val MAX_FLYING_CHIPS = 8

/**
 * The swipe hint shows only when the page goes on below by more than this, and only while what comes
 * next (the recap, else the buttons) is still below the fold: with less overflow it would just cover
 * the end of the page, buttons included.
 */
private val HintMinOverflow = 48.dp

/** The confetti leaves from the cup's bowl, at this share of the trophy stage's height. */
private const val CUP_BOWL_SHARE = 0.4f

/** The beats of the end screen's intro: the cup falling, the score rolling up, then everything else. */
private enum class EndBeat { DROP, LANDED, SCORED }

/**
 * The end of a game, staged as a moment: the cup of the score's [TrophyTier] falls in and lands
 * ([TrophyStage], with confetti bursting from it for gold and silver, [ConfettiBurst]), then the score
 * rolls up digit by digit, then the recap by outcome rises in cascade ([EndRecap]) while the new facts
 * fly into the person's avatar. While the recap is still below the fold (and the page overflows by
 * more than [HintMinOverflow]), a [SwipeHint] at the bottom of the viewport points down to it (gone at
 * the first scroll; a tap scrolls there).
 * Any touch during the intro skips to its end; with animations removed everything is shown at rest
 * at once, and an intro already seen does not replay after a rotation. Below: the save status and the
 * way out ("Done" and "Play again" are disabled while the save runs, "Play again" also after it failed,
 * leaving "Retry"; the back gesture waits too, see [com.peoplehub.feature.games.play.BackAction]).
 */
@Composable
fun GameEndScreen(
    person: Person,
    result: GameResult,
    accent: GameAccent,
    onDone: () -> Unit,
    onPlayAgain: () -> Unit,
    onRetrySave: () -> Unit,
    onOpenPerson: () -> Unit,
    type: GameType,
    modifier: Modifier = Modifier,
) {
    if (type == GameType.ALBUM) {
        MemoryEndScreen(person, result, onDone, onPlayAgain, onRetrySave, onOpenPerson, modifier)
        return
    }
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val tier = TrophyTier.of(result.percent, result.scoredCount)
    var introSeen by rememberSaveable { mutableStateOf(reduced) }
    val startedSettled = remember { introSeen }
    var skipped by remember { mutableStateOf(false) }
    var beat by remember { mutableStateOf(if (startedSettled) EndBeat.SCORED else EndBeat.DROP) }
    var celebrating by remember { mutableStateOf(false) }
    val instant = startedSettled || skipped
    val skip = {
        skipped = true
        beat = EndBeat.SCORED
        introSeen = true
    }
    var avatarCenter by remember { mutableStateOf(Offset.Unspecified) }
    val anchors = remember { EndAnchors() }
    var recapTop by remember { mutableIntStateOf(-1) }
    var actionsTop by remember { mutableIntStateOf(-1) }
    val scroll = rememberScrollState()
    Box(modifier = modifier.fillMaxSize().onGloballyPositioned { anchors.screen = it.boundsInRoot() }) {
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .verticalScroll(scroll)
                    .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            TrophyStage(
                tier = tier,
                accent = accent,
                instant = instant,
                onLanded = {
                    if (beat == EndBeat.DROP) beat = EndBeat.LANDED
                    celebrating = tier == TrophyTier.GOLD || tier == TrophyTier.SILVER
                },
                onSkip = skip,
                modifier =
                    Modifier.onGloballyPositioned {
                        val b = it.boundsInRoot()
                        anchors.cup = Offset(b.center.x, b.top + b.height * CUP_BOWL_SHARE)
                    },
            )
            val scoreText = stringResource(R.string.games_end_percent_a11y, result.percent)
            Row(
                modifier = Modifier.clearAndSetSemantics { contentDescription = scoreText },
                verticalAlignment = Alignment.Bottom,
            ) {
                CountUpNumber(
                    value = result.percent,
                    running = beat != EndBeat.DROP,
                    instant = instant,
                    onDone = {
                        beat = EndBeat.SCORED
                        introSeen = true
                    },
                )
                Text(text = "%", style = PeopleHubTheme.type.kpiMedium, color = accent.fill, modifier = Modifier.padding(bottom = 10.dp))
            }
            Text(
                text = stringResource(R.string.games_end_title, person.firstName),
                style = MaterialTheme.typography.headlineMedium,
                color = c.text,
                textAlign = TextAlign.Center,
            )
            Text(
                text = tagline(tier, result.scoredCount),
                style = MaterialTheme.typography.bodyLarge,
                color = accent.fill,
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
            if (beat == EndBeat.SCORED) {
                if (result.facts.isNotEmpty()) {
                    FlyingFacts(facts = result.facts.map { factText(it) }, target = avatarCenter)
                    Text(
                        text = stringResource(R.string.games_end_facts, result.facts.size, person.firstName),
                        style = MaterialTheme.typography.bodySmall,
                        color = c.text2,
                        textAlign = TextAlign.Center,
                    )
                }
                Column(
                    modifier = Modifier.padding(top = 8.dp).onGloballyPositioned { recapTop = it.positionInParent().y.toInt() },
                    verticalArrangement = Arrangement.spacedBy(PeopleHubTheme.spacing.m),
                ) {
                    if (result.answered > 0) BonusCard(type = type, recap = result.recap)
                    EndRecap(recap = result.recap, name = person.firstName, accent = accent)
                }
            }
            SaveLine(status = result.save, name = person.firstName, onRetry = onRetrySave, onOpenPerson = onOpenPerson)
            // While the answers are being saved there is no way out: leaving now could lose them. After
            // a failed save a new game is off too: the way forward is "Retry" (or leaving, confirmed).
            val saving = result.save == SaveStatus.SAVING
            val saveFailed = result.save == SaveStatus.FAILED
            VellutoButton(
                text = stringResource(R.string.games_end_done),
                onClick = onDone,
                enabled = !saving,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .onGloballyPositioned { actionsTop = it.positionInParent().y.toInt() },
            )
            VellutoButton(
                text = stringResource(R.string.games_end_again),
                onClick = onPlayAgain,
                style = VellutoButtonStyle.Ghost,
                enabled = !saving && !saveFailed,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        EndScrollHint(
            ready = beat == EndBeat.SCORED,
            scroll = scroll,
            nextTop = if (recapTop >= 0) recapTop else actionsTop,
            accent = accent,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
        if (celebrating && !skipped) {
            // The confetti bursts from the cup that just landed, and the side cannons answer.
            ConfettiBurst(
                modifier = Modifier.fillMaxSize().clearAndSetSemantics { },
                launch = ConfettiLaunch(cannons = true, burst = fractionOf(anchors.cup, anchors.screen)),
                accent = accent.fill,
                onFinished = { celebrating = false },
            )
        }
        if (beat != EndBeat.SCORED) {
            // Tap anywhere to skip the intro: this layer takes the first touch, then goes away.
            Box(
                modifier =
                    Modifier
                        .matchParentSize()
                        .pointerInput(Unit) {
                            awaitEachGesture {
                                awaitFirstDown().consume()
                                skip()
                            }
                        },
            )
        }
    }
}

@Composable
private fun EndScrollHint(
    ready: Boolean,
    scroll: ScrollState,
    nextTop: Int,
    accent: GameAccent,
    modifier: Modifier,
) {
    val reduced = PeopleHubTheme.motion.reduced
    val scope = rememberCoroutineScope()
    var hintDismissed by rememberSaveable { mutableStateOf(false) }
    val hintMinOverflow = with(LocalDensity.current) { HintMinOverflow.roundToPx() }
    LaunchedEffect(scroll) {
        snapshotFlow { scroll.value > 0 }.first { it }
        hintDismissed = true
    }
    // The bonus and recap share one anchor in scrolled content coordinates.
    SwipeHint(
        visible =
            ready &&
                !hintDismissed &&
                nextTop >= 0 &&
                scroll.maxValue > hintMinOverflow &&
                nextTop - scroll.value > scroll.viewportSize - hintMinOverflow,
        scrollState = scroll,
        onClick = {
            scope.launch {
                val target = (if (nextTop >= 0) nextTop else scroll.viewportSize / 2).coerceAtMost(scroll.maxValue)
                if (reduced) scroll.scrollTo(target) else scroll.animateScrollTo(target, spring(stiffness = Spring.StiffnessLow))
            }
        },
        accent = accent.fill,
        modifier = modifier,
    )
}

/**
 * Where the screen and the cup are, in root coordinates, for the confetti burst. Plain fields, not
 * state: they change on every scroll and are read only when the confetti starts.
 */
private class EndAnchors {
    var screen: Rect = Rect.Zero
    var cup: Offset = Offset.Unspecified
}

/** [point] (in root coordinates) as fractions of [bounds]; unspecified until both are measured. */
private fun fractionOf(
    point: Offset,
    bounds: Rect,
): Offset =
    if (point.isSpecified && bounds.width > 0f && bounds.height > 0f) {
        Offset((point.x - bounds.left) / bounds.width, (point.y - bounds.top) / bounds.height)
    } else {
        Offset.Unspecified
    }

/** The line under the title, in the tone of the cup (a gentle tease for the consolation one). */
@Composable
private fun tagline(
    tier: TrophyTier,
    scoredCount: Int,
): String =
    stringResource(
        when {
            scoredCount == 0 -> R.string.games_end_tagline_unscored
            tier == TrophyTier.GOLD -> R.string.games_end_tagline_gold
            tier == TrophyTier.SILVER -> R.string.games_end_tagline_silver
            tier == TrophyTier.BRONZE -> R.string.games_end_tagline_bronze
            else -> R.string.games_end_tagline_consolation
        },
    )

/** "7.5" or "7": the points of a game. */
private fun formatPoints(points: Double): String =
    if (points % 1.0 == 0.0) points.toLong().toString() else points.toString().replace('.', ',')

/**
 * The number rolling up from 0 once [running], each digit landing a little after the previous one,
 * then [onDone]. [instant] shows the number at once and reports [onDone] at once.
 */
@Composable
private fun CountUpNumber(
    value: Int,
    running: Boolean,
    instant: Boolean,
    onDone: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    val digits = value.coerceAtLeast(0).toString().map { it - '0' }
    val rolls = remember(value) { digits.map { Animatable(if (instant) it.toFloat() else 0f) } }
    val done by rememberUpdatedState(onDone)
    LaunchedEffect(value, running, instant) {
        if (instant) {
            rolls.forEachIndexed { i, a -> a.snapTo(digits[i].toFloat()) }
            done()
            return@LaunchedEffect
        }
        if (!running) return@LaunchedEffect
        coroutineScope {
            rolls
                .mapIndexed { i, a ->
                    async {
                        delay((i * DIGIT_STAGGER_MILLIS).toLong())
                        a.animateTo(digits[i].toFloat(), tween(DIGIT_ROLL_MILLIS + i * DIGIT_STAGGER_MILLIS, easing = FastOutSlowInEasing))
                    }
                }.awaitAll()
        }
        done()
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
            appear
                .mapIndexed { i, a ->
                    async {
                        delay(i * CHIP_STAGGER_MILLIS)
                        a.animateTo(1f, spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessLow))
                    }
                }.awaitAll()
        }
        delay(CHIP_HOLD_MILLIS)
        coroutineScope {
            fly
                .mapIndexed { i, a ->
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

/** [fact] in the user's language: "More: …", "Yes: …", "Tea over Coffee". */
@Composable
private fun factText(fact: GameFact): String =
    when (fact) {
        is GameFact.More -> stringResource(R.string.games_fact_more, fact.trait)
        is GameFact.Less -> stringResource(R.string.games_fact_less, fact.trait)
        is GameFact.Yes -> stringResource(R.string.games_fact_yes, fact.gift)
        is GameFact.No -> stringResource(R.string.games_fact_no, fact.gift)
        is GameFact.Prefers -> stringResource(R.string.games_fact_prefers, fact.chosen, fact.other)
        is GameFact.Detail -> stringResource(R.string.games_portrait_detail, fact.subject, fact.answer)
    }

@Composable
private fun MemoryEndScreen(
    person: Person,
    result: GameResult,
    onDone: () -> Unit,
    onPlayAgain: () -> Unit,
    onRetrySave: () -> Unit,
    onOpenPerson: () -> Unit,
    modifier: Modifier,
) {
    val c = PeopleHubTheme.colors
    val title = if (result.facts.isEmpty()) R.string.games_album_empty else R.string.games_album_collected
    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Text(stringResource(title), style = MaterialTheme.typography.headlineLarge, color = c.text)
        if (result.answered > 0) BonusCard(type = GameType.ALBUM, recap = result.recap)
        result.facts.forEach { fact ->
            Text(factText(fact), style = MaterialTheme.typography.bodyLarge, color = c.text2)
        }
        SaveLine(status = result.save, name = person.firstName, onRetry = onRetrySave, onOpenPerson = onOpenPerson)
        VellutoButton(
            text = stringResource(R.string.games_end_done),
            onClick = onDone,
            enabled = result.save != SaveStatus.SAVING,
            modifier = Modifier.fillMaxWidth(),
        )
        VellutoButton(
            text = stringResource(R.string.games_end_again),
            onClick = onPlayAgain,
            style = VellutoButtonStyle.Ghost,
            enabled = result.save == SaveStatus.IDLE || result.save == SaveStatus.SAVED,
            modifier = Modifier.fillMaxWidth(),
        )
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
