package com.peoplehub.feature.games.piumeno

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.peoplehub.core.ui.components.CapsLabel
import com.peoplehub.core.ui.components.PersonAvatar
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.components.VellutoButton
import com.peoplehub.core.ui.modifier.glassSurface
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.engine.Player
import com.peoplehub.feature.games.play.AnswerTurn
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameHaptics
import com.peoplehub.feature.games.ui.SwipeAnswerCard
import com.peoplehub.feature.games.ui.SwipeStamp
import com.peoplehub.feature.games.ui.SwipeStamps
import com.peoplehub.feature.games.ui.rememberSwipeAnswerState
import kotlin.math.roundToInt

/** Distance the card is dealt in from, below its place. */
private val DealOffset = 90.dp
private val SelectorHeight = 64.dp
private const val DEAL_TILT_DEG = -7f
private const val DEAL_SCALE = 0.84f

/**
 * One turn of Più/Meno. The statement is a card in the middle, dealt in with a spring. It answers
 * in two ways:
 * - a swipe on the shared [SwipeAnswerCard]: right = more, left = less, up = indifferent, the card
 *   tilting with the drag and the stamp of its direction fading in; past the threshold it flies away
 *   and answers, below it springs back (no fling, so a flick never answers by accident);
 * - the three-way selector (meno / indifferente / più): the pill slides under the choice and the
 *   card leans that way; "Conferma" or a second tap on the chosen option sends it.
 * The card also exposes the three answers as accessibility actions. The game goes by block, so this
 * content stays composed from card to card: every piece of state is keyed on the card, and the next
 * one is dealt in as soon as the previous one has flown away.
 */
@Composable
internal fun PiuMenoAnswer(
    turn: AnswerTurn<PiuMenoCard>,
    onAnswer: (String) -> Unit,
    onSkip: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val s = PeopleHubTheme.spacing
    val reduced = PeopleHubTheme.motion.reduced
    val haptic = LocalHapticFeedback.current
    val dealPx = with(LocalDensity.current) { DealOffset.toPx() }
    val isPerson = turn.player == Player.PERSON
    val answers = PiuMenoSwipe.answers
    // Andrea goes only through the cards the person answered.
    val (position, total) =
        when (turn.player) {
            Player.PERSON -> turn.index to turn.total
            Player.ANDREA -> {
                val answered = turn.ritual.answeredIndices
                answered.indexOf(turn.index).coerceAtLeast(0) to answered.size
            }
        }

    val swipe = rememberSwipeAnswerState(turn.index, turn.player)
    val deal = remember(turn.index, turn.player) { Animatable(if (reduced) 1f else 0f) }
    var selected by remember(turn.index, turn.player) { mutableStateOf<String?>(null) }
    var skipped by remember(turn.index, turn.player) { mutableStateOf(false) }
    val committed = swipe.flying || skipped

    fun commit(code: String) {
        if (skipped || swipe.flying) return
        selected = code
        answers.directionOf(code)?.let(swipe::answer)
    }

    // Deal the card in.
    LaunchedEffect(deal) {
        if (!reduced) deal.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow))
    }
    // The card leans towards the option picked on the selector.
    LaunchedEffect(swipe, selected) {
        swipe.lean(selected?.let(answers::directionOf))
    }

    val labels = PiuMenoRules.scale.associateWith { stringResource(labelOf(it)) }
    val prompt = PiuMenoRules.prompt(turn.card, turn.person.gender)
    val stamps =
        SwipeStamps(
            right = SwipeStamp(labels.getValue(PiuMenoRules.MORE), c.ok),
            left = SwipeStamp(labels.getValue(PiuMenoRules.LESS), c.err),
            up = SwipeStamp(labels.getValue(PiuMenoRules.NEUTRAL), c.text),
        )

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = s.gutter, vertical = s.m),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TurnHeader(turn = turn, isPerson = isPerson, position = position, total = total)
        Box(
            modifier = Modifier.weight(1f).fillMaxWidth(),
            contentAlignment = Alignment.Center,
        ) {
            SwipeAnswerCard(
                state = swipe,
                answers = answers,
                stamps = stamps,
                onAnswer = onAnswer,
                enabled = !skipped,
                flingVelocity = PiuMenoSwipe.flingVelocity,
                modifier =
                    Modifier
                        .padding(vertical = s.l)
                        .aspectRatio(CARD_RATIO, matchHeightConstraintsFirst = true)
                        .graphicsLayer {
                            val d = deal.value
                            translationY = (1f - d) * dealPx
                            rotationZ = (1f - d) * DEAL_TILT_DEG
                            val scale = DEAL_SCALE + (1f - DEAL_SCALE) * d
                            scaleX = scale
                            scaleY = scale
                            alpha = d.coerceIn(0f, 1f)
                        },
            ) {
                PiuMenoCardFace(
                    card = turn.card,
                    prompt = prompt,
                    accent = turn.accent,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
        Text(
            text = stringResource(R.string.games_piu_meno_hint),
            style = MaterialTheme.typography.bodySmall,
            color = c.text2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = s.m),
        )
        PiuMenoSelector(
            shown = swipe.armed?.let(answers::codeOf) ?: selected,
            labels = labels,
            accent = turn.accent,
            enabled = !committed,
            onSelect = { code ->
                if (code == selected) {
                    commit(code)
                } else {
                    selected = code
                    GameHaptics.light(haptic)
                }
            },
        )
        VellutoButton(
            text = stringResource(R.string.games_piu_meno_confirm),
            onClick = { selected?.let { commit(it) } },
            enabled = selected != null && !committed,
            modifier = Modifier.fillMaxWidth().padding(top = s.m),
        )
        if (isPerson) {
            TextAction(
                label = stringResource(R.string.games_skip),
                onClick = {
                    if (!committed) {
                        skipped = true
                        onSkip()
                    }
                },
                color = c.text2,
                modifier = Modifier.padding(top = s.xs),
            )
        }
    }
}

/**
 * Who answers now: the person ("Cosa ne pensi?") or Andrea ("Cosa ha risposto <nome>?"), and the
 * card count of this turn ("3 / 10").
 */
@Composable
private fun TurnHeader(
    turn: AnswerTurn<PiuMenoCard>,
    isPerson: Boolean,
    position: Int,
    total: Int,
) {
    val c = PeopleHubTheme.colors
    Row(
        modifier = Modifier.fillMaxWidth().padding(bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (isPerson) {
            PersonAvatar(
                initials = turn.person.initials,
                photoPath = turn.person.photoPath,
                size = 44.dp,
                ringColor = turn.accent.fill,
            )
        } else {
            Box(
                modifier = Modifier.size(44.dp).background(turn.accent.soft, VellutoShapes.Pill),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = stringResource(R.string.games_you_short), style = MaterialTheme.typography.titleSmall, color = c.text)
            }
        }
        Column(modifier = Modifier.weight(1f)) {
            CapsLabel(
                text = if (isPerson) turn.person.firstName else stringResource(R.string.games_you_short),
                color = turn.accent.fill,
            )
            Text(
                text =
                    if (isPerson) {
                        stringResource(R.string.games_piu_meno_person_prompt)
                    } else {
                        stringResource(R.string.games_piu_meno_andrea_prompt, turn.person.firstName)
                    },
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { heading() },
            )
        }
        Text(
            text = stringResource(R.string.games_piu_meno_counter, position + 1, total),
            style = PeopleHubTheme.type.kpiTile,
            color = c.text,
        )
    }
}

/**
 * The three-way selector: meno / indifferente / più on a glass pill, with an accent pill that
 * springs under [shown] and squashes under the finger. [onSelect] gets every tap, also on the
 * option already chosen (the caller treats it as "confirm").
 */
@Composable
private fun PiuMenoSelector(
    shown: String?,
    labels: Map<String, String>,
    accent: GameAccent,
    enabled: Boolean,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val reduced = PeopleHubTheme.motion.reduced
    val options = PiuMenoRules.scale
    val index = shown?.let { options.indexOf(it) }?.takeIf { it >= 0 }
    val slide: AnimationSpec<Float> = if (reduced) snap() else spring(dampingRatio = 0.58f, stiffness = Spring.StiffnessMediumLow)
    val position by animateFloatAsState(targetValue = (index ?: 1).toFloat(), animationSpec = slide, label = "pillPosition")
    val visible by animateFloatAsState(targetValue = if (index != null) 1f else 0f, animationSpec = slide, label = "pillVisible")
    val sources = remember { options.map { MutableInteractionSource() } }
    val pressed = sources.map { it.collectIsPressedAsState() }
    val squashOn = index != null && pressed[index].value
    val squash by animateFloatAsState(
        targetValue = if (squashOn) 1f else 0f,
        animationSpec = if (reduced) snap() else spring(dampingRatio = 0.5f, stiffness = Spring.StiffnessMedium),
        label = "pillSquash",
    )

    BoxWithConstraints(
        modifier =
            modifier
                .fillMaxWidth()
                .height(SelectorHeight)
                .glassSurface(c, VellutoShapes.Pill)
                .selectableGroup(),
    ) {
        val segment = maxWidth / options.size
        Box(
            modifier =
                Modifier
                    .offset { IntOffset((segment.toPx() * position).roundToInt(), 0) }
                    .width(segment)
                    .fillMaxHeight()
                    .padding(4.dp)
                    .graphicsLayer {
                        alpha = visible.coerceIn(0f, 1f)
                        val appear = 0.7f + 0.3f * visible
                        scaleX = appear * (1f + 0.07f * squash)
                        scaleY = appear * (1f - 0.14f * squash)
                    }.background(accent.fill, VellutoShapes.Pill),
        )
        Row(modifier = Modifier.fillMaxSize()) {
            options.forEachIndexed { i, code ->
                val isShown = i == index
                val tint by animateColorAsState(
                    targetValue = if (isShown) accent.onFill else c.text2,
                    animationSpec = if (reduced) snap() else tween(PeopleHubTheme.motion.quickMillis),
                    label = "optionTint",
                )
                Column(
                    modifier =
                        Modifier
                            .weight(1f)
                            .fillMaxHeight()
                            .selectable(
                                selected = isShown,
                                interactionSource = sources[i],
                                indication = null,
                                enabled = enabled,
                                role = Role.RadioButton,
                                onClick = { onSelect(code) },
                            ).graphicsLayer {
                                val press = if (pressed[i].value && !isShown) 0.9f else 1f
                                scaleX = press
                                scaleY = press
                            },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(imageVector = iconOf(code), contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                    Text(
                        text = labels.getValue(code),
                        style = MaterialTheme.typography.labelLarge,
                        color = tint,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}
