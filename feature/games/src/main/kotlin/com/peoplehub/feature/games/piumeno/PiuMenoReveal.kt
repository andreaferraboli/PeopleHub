package com.peoplehub.feature.games.piumeno

import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameOutcome
import com.peoplehub.core.domain.model.Person
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.modifier.VellutoElevation
import com.peoplehub.core.ui.modifier.radialGlow
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.play.RevealTurn
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameHaptics
import com.peoplehub.feature.games.ui.GameIllustration
import com.peoplehub.feature.games.ui.GameRive
import com.peoplehub.feature.games.ui.OutcomeCelebration
import com.peoplehub.feature.games.ui.categoryLabel
import com.peoplehub.feature.games.ui.outcomeStyle
import com.peoplehub.feature.games.ui.shake
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sign

/** The statement settling in before the first marker appears. */
private const val INTRO_MILLIS = 520

/** First swing of a hunting marker; each next swing is slower, like a wheel running down. */
private const val HUNT_STEP_MILLIS = 190
private const val HUNT_SLOWDOWN_MILLIS = 70

/** Swings before the person's marker settles, and before "Tu" (a little more suspense the second time). */
private const val PERSON_SWEEPS = 2
private const val YOU_SWEEPS = 3

/** Suspense between the two markers, and before the outcome lands. */
private const val BETWEEN_MARKERS_MILLIS = 420L
private const val BEFORE_OUTCOME_MILLIS = 380L

/** After the outcome a tap moves on, but not straight away (so the tap that skipped ahead does not also leave). */
private const val TAP_GUARD_MILLIS = 650L

/** The match flash: how long the rings expand. */
private const val FLASH_MILLIS = 950

/** How far, in station widths, two "close" markers lean towards each other. */
private const val CLOSE_LEAN = 0.16f

/** Tilt of the emoji and of the markers by outcome (degrees), and the match pop of the emoji. */
private const val CLOSE_TILT_DEG = 7f
private const val MISS_TILT_DEG = -12f
private const val MARKER_MISS_TILT_DEG = 14f
private const val MATCH_EMOJI_POP = 0.16f
private const val MATCH_MARKER_POP = 0.1f
private const val ALMOST_PULSE = 0.09f
private const val ALMOST_PULSE_MILLIS = 520
private const val THREAD_ALPHA = 0.75f
private const val GLOW_ALPHA = 0.45f
private const val RING_ALPHA = 0.9f
private const val SECOND_RING_LAG = 0.3f

/** "Quasi!" pulses a few times and then rests, so the screen is still when the players read it. */
private const val ALMOST_PULSES = 3

/** Opacity of an unlit station's icon and label (the text2 grey of the dark stage over its glass). */
private const val STATION_DIM_ALPHA = 0.62f

private val MarkerSize = 40.dp
private val LaneGap = 9.dp
private val StationHeight = 38.dp
private val TagRowHeight = 28.dp
private val StationGap = 6.dp
private val MergeShift = 13.dp
private val PointerWidth = 10.dp
private val PointerHeight = 6.dp
private val FlashStart = 18.dp
private val FlashReach = 150.dp
private val OutcomeHeight = 88.dp
private val BottomSlotHeight = 56.dp

/** Height tiers of the statement: the emoji and the type shrink on short screens instead of being cut. */
private val TallStatement = 300.dp
private val MidStatement = 210.dp

/**
 * The reveal of a Più/Meno card, one after the other (block order: this content stays composed and
 * each card slides in, keyed on its index). The statement stands in the middle with its emoji on a
 * glow; below it a scale of three stations, Meno - Indifferente - Più. The person's marker (their
 * avatar) pops in above the scale and hunts from end to end, slowing down like a wheel, before it
 * springs onto their answer; after a pause "Tu" does the same from below. Then the outcome:
 * - MATCH: the two markers slot together on the station with a flash of rings and the shared
 *   [OutcomeCelebration];
 * - CLOSE: they lean towards each other one step apart, a thread between them, and "Quasi!" pulses;
 * - MISS: they turn away at the two ends of a dashed thread and the scale shakes.
 * The outcome title lands in the stage type with a comment line. A tap skips ahead to the outcome,
 * then (or "Avanti") moves on. With animations off everything is shown in its final place.
 */
@Composable
internal fun PiuMenoReveal(
    turn: RevealTurn<PiuMenoCard>,
    onNext: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val reduced = PeopleHubTheme.motion.reduced
    AnimatedContent(
        targetState = turn,
        contentKey = { it.index },
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                val enter =
                    fadeIn(tween(280, delayMillis = 60)) +
                        slideInHorizontally(spring(dampingRatio = 0.82f, stiffness = Spring.StiffnessMediumLow)) { it / 3 }
                val exit = fadeOut(tween(180)) + slideOutHorizontally(tween(240)) { -it / 4 }
                enter togetherWith exit
            }.using(SizeTransform(clip = false))
        },
        label = "piuMenoReveal",
        modifier = modifier.fillMaxSize(),
    ) { shown ->
        RevealStage(turn = shown, onNext = onNext)
    }
}

/**
 * Every moving part of one reveal, so the sequence can run (or be skipped ahead) in one place and
 * the drawing reads the values in the layout and draw phases only.
 */
@Stable
private class RevealMotion(
    reduced: Boolean,
    val personStation: Int,
    val youStation: Int?,
) {
    private val start = if (reduced) 1f else 0f
    val intro = Animatable(start)
    val personX = Animatable(if (reduced) personStation.toFloat() else PiuMenoRevealPlan.CENTRE)
    val personIn = Animatable(start)
    val youX = Animatable(if (reduced) (youStation ?: 1).toFloat() else PiuMenoRevealPlan.CENTRE)
    val youIn = Animatable(start)

    /** 0 -> 1 when the outcome lands: the markers slot together, lean, or turn away. */
    val meet = Animatable(start)

    /** The match flash, 0 -> 1 (invisible at both ends). */
    val flash = Animatable(start)

    var hunting by mutableStateOf(false)
    var landed by mutableStateOf(reduced)

    /**
     * How lit [station] is (0..1): full while a marker sits on it, fading as the marker moves away.
     * It reads the marker positions, so call it in the draw phase only.
     */
    fun litOf(station: Int): Float {
        val person = (1f - abs(personX.value - station)).coerceIn(0f, 1f) * personIn.value.coerceIn(0f, 1f)
        val you =
            if (youStation != null) {
                (1f - abs(youX.value - station)).coerceIn(0f, 1f) * youIn.value.coerceIn(0f, 1f)
            } else {
                0f
            }
        return maxOf(person, you)
    }

    /** Jumps to the moment both markers have settled. */
    suspend fun skipToAnswers() {
        intro.snapTo(1f)
        personIn.snapTo(1f)
        personX.snapTo(personStation.toFloat())
        youIn.snapTo(1f)
        youX.snapTo((youStation ?: 1).toFloat())
    }

    /** The suspense: the statement settles, then each marker pops in and hunts along the scale. */
    suspend fun playSuspense(
        haptic: HapticFeedback,
        easing: Easing,
    ) {
        intro.animateTo(1f, tween(INTRO_MILLIS, easing = easing))
        hunting = true
        coroutineScope {
            launch { personIn.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)) }
            personX.hunt(personStation, PERSON_SWEEPS, haptic)
        }
        delay(BETWEEN_MARKERS_MILLIS)
        if (youStation != null) {
            coroutineScope {
                launch { youIn.animateTo(1f, spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMediumLow)) }
                youX.hunt(youStation, YOU_SWEEPS, haptic)
            }
        }
        delay(BEFORE_OUTCOME_MILLIS)
    }

    /** The outcome lands: the markers meet (or not) and, on a match, the rings flash. */
    suspend fun playOutcome(outcome: GameOutcome) {
        hunting = false
        landed = true
        coroutineScope {
            if (outcome == GameOutcome.MATCH) launch { flash.animateTo(1f, tween(FLASH_MILLIS, easing = FastOutSlowInEasing)) }
            val bounce = if (outcome == GameOutcome.MATCH) 0.42f else 0.55f
            meet.animateTo(1f, spring(dampingRatio = bounce, stiffness = Spring.StiffnessMediumLow))
        }
    }
}

/** Swings between the two ends of the scale ([PiuMenoRevealPlan.huntPath]), then springs onto [target]. */
private suspend fun Animatable<Float, AnimationVector1D>.hunt(
    target: Int,
    sweeps: Int,
    haptic: HapticFeedback,
) {
    val path = PiuMenoRevealPlan.huntPath(target, sweeps)
    path.dropLast(1).forEachIndexed { i, stop ->
        animateTo(stop, tween(HUNT_STEP_MILLIS + i * HUNT_SLOWDOWN_MILLIS, easing = FastOutSlowInEasing))
        GameHaptics.light(haptic)
    }
    animateTo(path.last(), spring(dampingRatio = 0.38f, stiffness = Spring.StiffnessLow))
    GameHaptics.light(haptic)
}

/** One revealed card: header, statement, the scale with the two markers, the outcome, "Avanti". */
@Composable
private fun RevealStage(
    turn: RevealTurn<PiuMenoCard>,
    onNext: () -> Unit,
) {
    val s = PeopleHubTheme.spacing
    val reduced = PeopleHubTheme.motion.reduced
    val easing = PeopleHubTheme.motion.easing
    val haptic = LocalHapticFeedback.current
    val item = turn.item
    val outcome = item.outcome ?: GameOutcome.MISS
    val motion =
        remember {
            RevealMotion(
                reduced = reduced,
                personStation = PiuMenoRevealPlan.stationOf(item.real) ?: 1,
                youStation = PiuMenoRevealPlan.stationOf(item.guess),
            )
        }
    var skipAhead by remember { mutableStateOf(false) }
    var tapReady by remember { mutableStateOf(false) }
    var shakeTrigger by remember { mutableIntStateOf(0) }
    var advanced by remember { mutableStateOf(false) }
    val next by rememberUpdatedState(onNext)
    val advance: () -> Unit = {
        if (!advanced) {
            advanced = true
            next()
        }
    }

    LaunchedEffect(skipAhead) {
        if (reduced || motion.landed) return@LaunchedEffect
        if (skipAhead) motion.skipToAnswers() else motion.playSuspense(haptic, easing)
        when (outcome) {
            GameOutcome.CLOSE -> GameHaptics.light(haptic)
            GameOutcome.MISS -> shakeTrigger++
            // The strong haptic of a match comes with OutcomeCelebration.
            GameOutcome.MATCH -> Unit
        }
        motion.playOutcome(outcome)
        delay(TAP_GUARD_MILLIS)
        tapReady = true
    }

    val reveals = turn.ritual.answeredIndices
    val position = reveals.indexOf(turn.index).coerceAtLeast(0)
    val prompt = PiuMenoRules.prompt(turn.card, turn.person.gender)
    val tapLabel = stringResource(if (motion.landed) R.string.games_next else R.string.games_piu_meno_reveal_skip_a11y)

    Box(
        modifier =
            Modifier
                .fillMaxSize()
                .then(
                    if (reduced) {
                        Modifier
                    } else {
                        Modifier.clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = null,
                            onClickLabel = tapLabel,
                        ) {
                            when {
                                !motion.landed -> skipAhead = true
                                tapReady -> advance()
                            }
                        }
                    },
                ),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(start = s.gutter, end = s.gutter, bottom = VellutoElevation.GlowRoom),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            RevealHeader(card = turn.card, accent = turn.accent, position = position + 1, total = reveals.size)
            Statement(
                card = turn.card,
                prompt = prompt,
                accent = turn.accent,
                motion = motion,
                outcome = outcome,
                modifier = Modifier.weight(1f).fillMaxWidth(),
            )
            ScaleBoard(
                person = turn.person,
                accent = turn.accent,
                motion = motion,
                outcome = outcome,
                modifier = Modifier.fillMaxWidth().shake(shakeTrigger),
            )
            OutcomeLine(
                index = turn.index,
                outcome = outcome,
                motion = motion,
                personName = turn.person.firstName,
                noGuess = item.guess == null,
                accent = turn.accent,
                modifier = Modifier.fillMaxWidth().height(OutcomeHeight),
            )
            BottomSlot(landed = motion.landed, reduced = reduced, onNext = advance)
        }
        OutcomeCelebration(
            outcome = if (motion.landed && outcome == GameOutcome.MATCH) GameOutcome.MATCH else null,
            key = turn.index,
            delayMillis = 0L,
            accent = turn.accent.fill,
        )
    }
}

/** Category (and the flame of a spicy card) on the left, "2 / 8" reveals on the right. */
@Composable
private fun RevealHeader(
    card: PiuMenoCard,
    accent: GameAccent,
    position: Int,
    total: Int,
) {
    val c = PeopleHubTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().height(32.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        CapsLabel(text = categoryLabel(card.category), color = accent.fill)
        if (card.spicy) {
            val spicy = stringResource(R.string.games_piu_meno_spicy)
            GameRive(
                illustration = GameIllustration.Flame,
                modifier = Modifier.size(24.dp).semantics { contentDescription = spicy },
            )
        }
        Box(modifier = Modifier.weight(1f))
        Text(
            text = stringResource(R.string.games_piu_meno_counter, position, total),
            style = PeopleHubTheme.type.kpiTile,
            color = c.text,
        )
    }
}

/**
 * The statement, the protagonist: the emoji on a soft glow and the prompt in the stage serif,
 * rising in with the intro. The emoji reacts to the outcome (pops on a match, wobbles when close,
 * hangs its head on a miss). Sizes follow the available height so nothing is cut on a 360dp phone.
 */
@Composable
private fun Statement(
    card: PiuMenoCard,
    prompt: String,
    accent: GameAccent,
    motion: RevealMotion,
    outcome: GameOutcome,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val rise = with(LocalDensity.current) { PeopleHubTheme.motion.riseOffset.toPx() }
    BoxWithConstraints(modifier = modifier, contentAlignment = Alignment.Center) {
        val tier =
            when {
                maxHeight >= TallStatement -> StatementTier(emoji = 84, halo = 136.dp, lines = 4)
                maxHeight >= MidStatement -> StatementTier(emoji = 56, halo = 92.dp, lines = 4)
                else -> StatementTier(emoji = 40, halo = 62.dp, lines = 3)
            }
        val promptStyle =
            when {
                maxHeight >= TallStatement -> MaterialTheme.typography.headlineMedium
                maxHeight >= MidStatement -> MaterialTheme.typography.headlineSmall
                else -> MaterialTheme.typography.titleMedium
            }
        Column(
            modifier =
                Modifier.graphicsLayer {
                    val p = motion.intro.value
                    alpha = p
                    translationY = (1f - p) * rise
                },
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (card.emoji.isNotBlank()) {
                Box(
                    modifier = Modifier.size(tier.halo).radialGlow(accent.glow),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        text = card.emoji,
                        style = emojiStyle(tier.emoji),
                        modifier =
                            Modifier
                                .graphicsLayer {
                                    val m = motion.meet.value
                                    val intro = motion.intro.value
                                    val pop = if (outcome == GameOutcome.MATCH) 1f + MATCH_EMOJI_POP * m else 1f
                                    scaleX = pop * (EMOJI_INTRO_SCALE + (1f - EMOJI_INTRO_SCALE) * intro)
                                    scaleY = scaleX
                                    rotationZ =
                                        when (outcome) {
                                            GameOutcome.MATCH -> 0f
                                            GameOutcome.CLOSE -> CLOSE_TILT_DEG * m
                                            GameOutcome.MISS -> MISS_TILT_DEG * m
                                        }
                                }.clearAndSetSemantics { },
                    )
                }
            }
            Text(
                text = prompt,
                style = promptStyle,
                color = c.text,
                textAlign = TextAlign.Center,
                maxLines = tier.lines,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
    }
}

/** Sizes of the statement for one height tier. */
private data class StatementTier(
    val emoji: Int,
    val halo: Dp,
    val lines: Int,
)

private const val EMOJI_INTRO_SCALE = 0.6f

/**
 * The scale: a tag row ("Quasi!"), the person's lane, the three stations, the "Tu" lane. Stations
 * light up as a marker passes over them; behind the markers a thread joins them once they have
 * settled, and a match bursts rings from the shared station.
 */
@Composable
private fun ScaleBoard(
    person: Person,
    accent: GameAccent,
    motion: RevealMotion,
    outcome: GameOutcome,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val density = LocalDensity.current
    val labels = PiuMenoRules.scale.map { stringResource(labelOf(it)) }
    val personLabel = labels[motion.personStation]
    val youLabel = motion.youStation?.let { labels[it] } ?: stringResource(R.string.games_piu_meno_no_answer)
    val description =
        stringResource(
            R.string.games_piu_meno_answers_a11y,
            stringResource(R.string.games_piu_meno_answer_a11y, person.firstName, personLabel),
            stringResource(R.string.games_piu_meno_answer_a11y, stringResource(R.string.games_you_short), youLabel),
        )
    val tone = outcomeStyle(outcome)
    val hasYou = motion.youStation != null

    BoxWithConstraints(
        modifier =
            modifier
                .height(TagRowHeight + MarkerSize * 2 + LaneGap * 2 + StationHeight)
                .clearAndSetSemantics { contentDescription = description },
    ) {
        val geometry =
            with(density) {
                BoardGeometry(
                    segment = maxWidth.toPx() / PiuMenoRevealPlan.STATIONS,
                    marker = MarkerSize.toPx(),
                    personTop = TagRowHeight.toPx(),
                    trackCentre = (TagRowHeight + MarkerSize + LaneGap + StationHeight / 2).toPx(),
                    youTop = (TagRowHeight + MarkerSize + LaneGap * 2 + StationHeight).toPx(),
                    mergeShift = MergeShift.toPx(),
                )
            }
        // Thread and flash, under the markers.
        Canvas(modifier = Modifier.fillMaxSize()) {
            if (!motion.landed) return@Canvas
            if (outcome == GameOutcome.MATCH) {
                drawMatchFlash(geometry, motion, tone.content)
            } else if (hasYou) {
                drawThread(geometry, motion, outcome, tone.content)
            }
        }
        // The three stations.
        Row(
            modifier =
                Modifier
                    .offset(y = TagRowHeight + MarkerSize + LaneGap)
                    .fillMaxWidth()
                    .height(StationHeight),
        ) {
            labels.forEachIndexed { i, label ->
                Station(
                    label = label,
                    station = i,
                    motion = motion,
                    accent = accent,
                    matchTone = if (outcome == GameOutcome.MATCH && i == motion.personStation) tone.content else null,
                    modifier = Modifier.weight(1f).padding(horizontal = StationGap / 2),
                )
            }
        }
        if (outcome == GameOutcome.CLOSE && hasYou && motion.landed) {
            AlmostTag(
                modifier =
                    Modifier
                        .align(Alignment.TopStart)
                        .fillMaxWidth()
                        .height(TagRowHeight),
                centreX = geometry.stationCentreX(PiuMenoRevealPlan.midpoint(motion.personStation, motion.youStation ?: 1)),
            )
        }
        // The markers, positioned in the layout phase.
        Box(
            modifier =
                Modifier
                    .offset { geometry.personCorner(motion, outcome) }
                    .marker(appear = motion.personIn, meet = motion.meet, outcome = outcome, tilt = -MARKER_MISS_TILT_DEG)
                    .pointer(color = accent.fill, down = true),
        ) {
            PersonAvatar(initials = person.initials, photoPath = person.photoPath, size = MarkerSize, ringColor = accent.fill)
        }
        if (hasYou) {
            Box(
                modifier =
                    Modifier
                        .offset { geometry.youCorner(motion, outcome) }
                        .marker(appear = motion.youIn, meet = motion.meet, outcome = outcome, tilt = MARKER_MISS_TILT_DEG)
                        .pointer(color = accent.fill, down = false)
                        .size(MarkerSize)
                        .background(c.bg, CircleShape)
                        .border(2.dp, accent.fill, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = stringResource(R.string.games_you_short), style = MaterialTheme.typography.labelLarge, color = c.text)
            }
        }
    }
}

/** The thread between two markers that did not meet: solid when close, dashed when far apart. */
private fun DrawScope.drawThread(
    geometry: BoardGeometry,
    motion: RevealMotion,
    outcome: GameOutcome,
    color: Color,
) {
    drawLine(
        color = color.copy(alpha = THREAD_ALPHA * motion.meet.value.coerceIn(0f, 1f)),
        start = geometry.personCentre(motion, outcome),
        end = geometry.youCentre(motion, outcome),
        strokeWidth = 2.dp.toPx(),
        cap = StrokeCap.Round,
        pathEffect = if (outcome == GameOutcome.MISS) PathEffect.dashPathEffect(floatArrayOf(DASH, DASH)) else null,
    )
}

/** The match: a glow on the shared station and two rings expanding from it. */
private fun DrawScope.drawMatchFlash(
    geometry: BoardGeometry,
    motion: RevealMotion,
    color: Color,
) {
    val centre = Offset(geometry.stationCentreX(motion.personStation.toFloat()), geometry.trackCentre)
    val glow = (GLOW_ALPHA * motion.meet.value).coerceIn(0f, 1f)
    val reach = FlashReach.toPx()
    drawCircle(
        brush = Brush.radialGradient(listOf(color.copy(alpha = glow), Color.Transparent), centre, reach / 2),
        radius = reach / 2,
        center = centre,
    )
    val f = motion.flash.value
    listOf(f, (f - SECOND_RING_LAG) / (1f - SECOND_RING_LAG)).forEach { p ->
        if (p >= 0f && p < 1f) {
            drawCircle(
                color = color.copy(alpha = RING_ALPHA * (1f - p)),
                radius = FlashStart.toPx() + (reach - FlashStart.toPx()) * p,
                center = centre,
                style = Stroke(width = 1.dp.toPx() + 4.dp.toPx() * (1f - p)),
            )
        }
    }
}

/** A marker popping in with [appear], popping a little more on a match, turning away by [tilt] on a miss. */
private fun Modifier.marker(
    appear: Animatable<Float, AnimationVector1D>,
    meet: Animatable<Float, AnimationVector1D>,
    outcome: GameOutcome,
    tilt: Float,
): Modifier =
    graphicsLayer {
        val shown = appear.value
        val pop = if (outcome == GameOutcome.MATCH) 1f + MATCH_MARKER_POP * meet.value else 1f
        scaleX = shown * pop
        scaleY = shown * pop
        alpha = shown.coerceIn(0f, 1f)
        rotationZ = if (outcome == GameOutcome.MISS) tilt * meet.value else 0f
    }

private const val DASH = 10f

/** Pixel geometry of the board: where a station sits and where each marker is at any moment. */
private class BoardGeometry(
    val segment: Float,
    val marker: Float,
    val personTop: Float,
    val trackCentre: Float,
    val youTop: Float,
    val mergeShift: Float,
) {
    fun stationCentreX(station: Float): Float = (station + 0.5f) * segment

    /** Horizontal lean of a "close" marker towards the other one. */
    private fun lean(
        motion: RevealMotion,
        towards: Int?,
        from: Int,
    ): Float {
        val other = towards ?: return 0f
        return sign((other - from).toFloat()) * CLOSE_LEAN * segment * motion.meet.value
    }

    fun personCentre(
        motion: RevealMotion,
        outcome: GameOutcome,
    ): Offset {
        val m = motion.meet.value
        val x =
            stationCentreX(motion.personX.value) +
                when (outcome) {
                    GameOutcome.MATCH -> -mergeShift * m
                    GameOutcome.CLOSE -> lean(motion, motion.youStation, motion.personStation)
                    GameOutcome.MISS -> 0f
                }
        val restY = personTop + marker / 2
        val y = if (outcome == GameOutcome.MATCH) restY + (trackCentre - restY) * m else restY
        return Offset(x, y)
    }

    fun youCentre(
        motion: RevealMotion,
        outcome: GameOutcome,
    ): Offset {
        val m = motion.meet.value
        val x =
            stationCentreX(motion.youX.value) +
                when (outcome) {
                    GameOutcome.MATCH -> mergeShift * m
                    GameOutcome.CLOSE -> lean(motion, motion.personStation, motion.youStation ?: motion.personStation)
                    GameOutcome.MISS -> 0f
                }
        val restY = youTop + marker / 2
        val y = if (outcome == GameOutcome.MATCH) restY - (restY - trackCentre) * m else restY
        return Offset(x, y)
    }

    fun personCorner(
        motion: RevealMotion,
        outcome: GameOutcome,
    ): IntOffset = corner(personCentre(motion, outcome))

    fun youCorner(
        motion: RevealMotion,
        outcome: GameOutcome,
    ): IntOffset = corner(youCentre(motion, outcome))

    private fun corner(centre: Offset): IntOffset = IntOffset((centre.x - marker / 2).roundToInt(), (centre.y - marker / 2).roundToInt())
}

/** A small pin pointer under (or above) a marker, aimed at the scale. */
private fun Modifier.pointer(
    color: Color,
    down: Boolean,
): Modifier =
    drawBehind {
        val w = PointerWidth.toPx()
        val h = PointerHeight.toPx()
        val cx = size.width / 2
        val path =
            Path().apply {
                if (down) {
                    moveTo(cx - w / 2, size.height - 1f)
                    lineTo(cx + w / 2, size.height - 1f)
                    lineTo(cx, size.height + h)
                } else {
                    moveTo(cx - w / 2, 1f)
                    lineTo(cx + w / 2, 1f)
                    lineTo(cx, -h)
                }
                close()
            }
        drawPath(path, color)
    }

/**
 * One station of the scale. It lights up while a marker passes over it (the drum roll follows the
 * markers), and glows in the match colour when both answers meet on it. The markers move every frame
 * for seconds, so the light is read in the draw phase only (pill fill and edge in `drawBehind`, icon
 * and label opacity in `graphicsLayer`): the station never recomposes while they hunt.
 */
@Composable
private fun Station(
    label: String,
    station: Int,
    motion: RevealMotion,
    accent: GameAccent,
    matchTone: Color?,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val tone = matchTone?.takeIf { motion.landed }
    Box(
        modifier =
            modifier
                .fillMaxSize()
                .drawBehind {
                    val lit = if (tone != null) 0f else motion.litOf(station)
                    val fill = tone?.copy(alpha = 0.22f) ?: lerp(c.glass, accent.soft, lit)
                    val edge = tone ?: lerp(c.line, accent.fill, lit)
                    val stroke = 1.dp.toPx()
                    drawRoundRect(color = fill, cornerRadius = CornerRadius(size.height / 2))
                    drawRoundRect(
                        color = edge,
                        topLeft = Offset(stroke / 2, stroke / 2),
                        size = size.copy(width = size.width - stroke, height = size.height - stroke),
                        cornerRadius = CornerRadius((size.height - stroke) / 2),
                        style = Stroke(width = stroke),
                    )
                },
        contentAlignment = Alignment.Center,
    ) {
        Row(
            modifier =
                Modifier.graphicsLayer {
                    val lit = if (tone != null) 1f else motion.litOf(station)
                    alpha = STATION_DIM_ALPHA + (1f - STATION_DIM_ALPHA) * lit
                },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
            Icon(
                imageVector = iconOf(PiuMenoRules.scale[station]),
                contentDescription = null,
                tint = c.text,
                modifier = Modifier.size(14.dp),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = c.text,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

/** "Quasi!" between two close markers: it pops in and pulses [ALMOST_PULSES] times (still with animations off). */
@Composable
private fun AlmostTag(
    centreX: Float,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val pop = remember { Animatable(if (reduced) 1f else 0f) }
    val pulse = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        if (reduced) return@LaunchedEffect
        launch { pop.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMedium)) }
        repeat(ALMOST_PULSES) {
            pulse.animateTo(1f, tween(ALMOST_PULSE_MILLIS, easing = FastOutSlowInEasing))
            pulse.animateTo(0f, tween(ALMOST_PULSE_MILLIS, easing = FastOutSlowInEasing))
        }
    }
    Box(modifier = modifier) {
        var tagWidth by remember { mutableIntStateOf(0) }
        Text(
            text = stringResource(R.string.games_piu_meno_reveal_almost),
            style = MaterialTheme.typography.labelLarge,
            color = c.warn,
            maxLines = 1,
            modifier =
                Modifier
                    .offset { IntOffset((centreX - tagWidth / 2f).roundToInt(), 0) }
                    .onSizeChanged { tagWidth = it.width }
                    .graphicsLayer {
                        val scale = pop.value * (1f + ALMOST_PULSE * pulse.value)
                        scaleX = scale
                        scaleY = scale
                    }.background(c.warnSoft, VellutoShapes.Pill)
                    .border(1.dp, c.warn, VellutoShapes.Pill)
                    .padding(horizontal = 10.dp, vertical = 3.dp),
        )
    }
}

/** The comment lines of each outcome, rotating card after card. */
@StringRes
private fun commentOf(
    outcome: GameOutcome,
    index: Int,
    noGuess: Boolean,
): Int {
    if (noGuess) return R.string.games_piu_meno_reveal_no_guess
    val lines =
        when (outcome) {
            GameOutcome.MATCH ->
                listOf(
                    R.string.games_piu_meno_reveal_match_1,
                    R.string.games_piu_meno_reveal_match_2,
                    R.string.games_piu_meno_reveal_match_3,
                )
            GameOutcome.CLOSE ->
                listOf(
                    R.string.games_piu_meno_reveal_close_1,
                    R.string.games_piu_meno_reveal_close_2,
                    R.string.games_piu_meno_reveal_close_3,
                )
            GameOutcome.MISS ->
                listOf(
                    R.string.games_piu_meno_reveal_miss_1,
                    R.string.games_piu_meno_reveal_miss_2,
                    R.string.games_piu_meno_reveal_miss_3,
                )
        }
    return lines[PiuMenoRevealPlan.lineOf(index, lines.size)]
}

/**
 * Under the scale: "Rullo di tamburi…" while the markers hunt, then the outcome title in the stage
 * serif and the outcome colour, with its comment line.
 */
@Composable
private fun OutcomeLine(
    index: Int,
    outcome: GameOutcome,
    motion: RevealMotion,
    personName: String,
    noGuess: Boolean,
    accent: GameAccent,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val stage =
        when {
            motion.landed -> 2
            motion.hunting -> 1
            else -> 0
        }
    AnimatedContent(
        targetState = stage,
        transitionSpec = {
            if (reduced) {
                fadeIn(tween(0)) togetherWith fadeOut(tween(0))
            } else {
                val bounce = spring<Float>(dampingRatio = 0.45f, stiffness = Spring.StiffnessMediumLow)
                (fadeIn(tween(220)) + scaleIn(bounce, initialScale = 0.6f)) togetherWith fadeOut(tween(140))
            }.using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.Center,
        label = "outcomeLine",
        modifier = modifier,
    ) { shown ->
        Column(
            modifier = Modifier.fillMaxSize(),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            when (shown) {
                2 -> {
                    val tone = outcomeStyle(outcome)
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(imageVector = tone.icon, contentDescription = null, tint = tone.content, modifier = Modifier.size(26.dp))
                        Text(
                            text = stringResource(tone.label),
                            style = MaterialTheme.typography.displaySmall,
                            color = tone.content,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite },
                        )
                    }
                    Text(
                        text = stringResource(commentOf(outcome, index, noGuess), personName),
                        style = MaterialTheme.typography.bodyMedium,
                        color = c.text2,
                        textAlign = TextAlign.Center,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
                1 -> CapsLabel(text = stringResource(R.string.games_piu_meno_reveal_drumroll), color = accent.fill)
                else -> Unit
            }
        }
    }
}

/** "Avanti" once the outcome has landed; before that the hint that a tap skips ahead. */
@Composable
private fun BottomSlot(
    landed: Boolean,
    reduced: Boolean,
    onNext: () -> Unit,
) {
    val c = PeopleHubTheme.colors
    AnimatedContent(
        targetState = landed,
        transitionSpec = {
            val spec = if (reduced) fadeIn(tween(0)) togetherWith fadeOut(tween(0)) else fadeIn(tween(300)) togetherWith fadeOut(tween(150))
            // No clipping: the primary button's glow spills past its bounds.
            spec.using(SizeTransform(clip = false))
        },
        contentAlignment = Alignment.Center,
        label = "bottomSlot",
        modifier = Modifier.fillMaxWidth().height(BottomSlotHeight),
    ) { done ->
        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            if (done) {
                VellutoButton(text = stringResource(R.string.games_next), onClick = onNext, modifier = Modifier.fillMaxWidth())
            } else {
                Text(
                    text = stringResource(R.string.games_piu_meno_reveal_tap_skip),
                    style = MaterialTheme.typography.bodySmall,
                    color = c.text2,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}
