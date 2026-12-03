package com.peoplehub.feature.games.piumeno

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** How far the card travels before a release answers. */
private val SwipeThreshold = 104.dp

/** Distance the card is dealt in from, below its place. */
private val DealOffset = 90.dp
private val SelectorHeight = 64.dp
private const val TILT_DEG = 9f
private const val MAX_TILT_DEG = 22f
private const val DEAL_TILT_DEG = -7f
private const val DEAL_SCALE = 0.84f

/** A downward drag moves the card only this much: down is not an answer. */
private const val DOWN_RESISTANCE = 0.3f

/** How far past the card area it flies away (times the area size). */
private const val FLY_FACTOR = 1.25f
private const val FLY_MILLIS = 300

/**
 * One turn of Più/Meno. The statement is a card in the middle, dealt in with a spring. It answers
 * in two ways:
 * - a swipe: right = more, left = less, up = indifferent, the card tilting with the drag and the
 *   stamp of its direction fading in; past the threshold it flies away and answers, below it
 *   springs back;
 * - the three-way selector (meno / indifferente / più): the pill slides under the choice and the
 *   card leans that way; "Conferma" or a second tap on the chosen option sends it.
 * The card also exposes the three answers as accessibility actions.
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
    val scope = rememberCoroutineScope()
    val density = LocalDensity.current
    val thresholdPx = with(density) { SwipeThreshold.toPx() }
    val dealPx = with(density) { DealOffset.toPx() }
    val answer by rememberUpdatedState(onAnswer)
    val isPerson = turn.player == Player.PERSON

    val offsetX = remember(turn.index, turn.player) { Animatable(0f) }
    val offsetY = remember(turn.index, turn.player) { Animatable(0f) }
    val fade = remember(turn.index, turn.player) { Animatable(1f) }
    val deal = remember(turn.index, turn.player) { Animatable(if (reduced) 1f else 0f) }
    var selected by remember(turn.index, turn.player) { mutableStateOf<String?>(null) }
    var preview by remember(turn.index, turn.player) { mutableStateOf<String?>(null) }
    var committed by remember(turn.index, turn.player) { mutableStateOf(false) }
    var area by remember { mutableStateOf(IntSize.Zero) }

    suspend fun settle(code: String?) {
        // Never fight the fly-away animation of an answer already given.
        if (committed) return
        val (nx, ny) = if (code != null) PiuMenoSwipe.directionOf(code) else 0f to 0f
        val tx = nx * thresholdPx * PiuMenoSwipe.NUDGE
        val ty = ny * thresholdPx * PiuMenoSwipe.NUDGE
        if (reduced) {
            offsetX.snapTo(tx)
            offsetY.snapTo(ty)
        } else {
            val spec = spring<Float>(dampingRatio = 0.55f, stiffness = Spring.StiffnessMediumLow)
            coroutineScope {
                launch { offsetX.animateTo(tx, spec) }
                launch { offsetY.animateTo(ty, spec) }
            }
        }
    }

    fun commit(code: String) {
        if (committed) return
        committed = true
        selected = code
        GameHaptics.light(haptic)
        if (reduced) {
            answer(code)
            return
        }
        scope.launch {
            val (dx, dy) = PiuMenoSwipe.directionOf(code)
            val spec = tween<Float>(FLY_MILLIS, easing = FastOutLinearInEasing)
            coroutineScope {
                launch { offsetX.animateTo(dx * area.width * FLY_FACTOR, spec) }
                launch { offsetY.animateTo(dy * area.height * FLY_FACTOR, spec) }
                launch { fade.animateTo(0f, tween(FLY_MILLIS)) }
            }
            answer(code)
        }
    }

    // Deal the card in.
    LaunchedEffect(deal) {
        if (!reduced) deal.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessLow))
    }
    // The card leans towards the option picked on the selector.
    LaunchedEffect(selected) {
        if (!committed) settle(selected)
    }
    // Crossing the threshold while dragging: a tick, and the selector follows the swipe.
    LaunchedEffect(offsetX, offsetY) {
        snapshotFlow { PiuMenoSwipe.answerAt(offsetX.value, offsetY.value, thresholdPx) }
            .collect { code ->
                if (code != null && !committed) GameHaptics.light(haptic)
                preview = code
            }
    }

    val labels = PiuMenoRules.scale.associateWith { stringResource(labelOf(it)) }
    val prompt = PiuMenoRules.prompt(turn.card, turn.person.gender)

    Column(
        modifier = modifier.fillMaxSize().padding(horizontal = s.gutter, vertical = s.m),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        TurnHeader(turn = turn, isPerson = isPerson)
        Box(
            modifier =
                Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { area = it },
            contentAlignment = Alignment.Center,
        ) {
            PiuMenoCardFace(
                card = turn.card,
                prompt = prompt,
                accent = turn.accent,
                modifier =
                    Modifier
                        .padding(vertical = s.l)
                        .aspectRatio(CARD_RATIO, matchHeightConstraintsFirst = true)
                        .graphicsLayer {
                            val d = deal.value
                            translationX = offsetX.value
                            translationY = offsetY.value + (1f - d) * dealPx
                            rotationZ =
                                (offsetX.value / thresholdPx * TILT_DEG).coerceIn(-MAX_TILT_DEG, MAX_TILT_DEG) +
                                (1f - d) * DEAL_TILT_DEG
                            val scale = DEAL_SCALE + (1f - DEAL_SCALE) * d
                            scaleX = scale
                            scaleY = scale
                            alpha = fade.value * d.coerceIn(0f, 1f)
                        }.pointerInput(committed) {
                            if (committed) return@pointerInput
                            detectDragGestures(
                                onDragEnd = {
                                    val code = PiuMenoSwipe.answerAt(offsetX.value, offsetY.value, thresholdPx)
                                    if (code != null) commit(code) else scope.launch { settle(selected) }
                                },
                                onDragCancel = { scope.launch { settle(selected) } },
                                onDrag = { change, amount ->
                                    change.consume()
                                    if (!committed) {
                                        scope.launch {
                                            offsetX.snapTo(offsetX.value + amount.x)
                                            val dy = if (offsetY.value + amount.y > 0f) amount.y * DOWN_RESISTANCE else amount.y
                                            offsetY.snapTo(offsetY.value + dy)
                                        }
                                    }
                                },
                            )
                        }.semantics {
                            customActions =
                                PiuMenoRules.scale.map { code ->
                                    CustomAccessibilityAction(labels.getValue(code)) {
                                        commit(code)
                                        true
                                    }
                                }
                        },
                overlay = {
                    SwipeStamps(
                        labels = labels,
                        alphaOf = { code -> PiuMenoSwipe.stampAlpha(code, offsetX.value, offsetY.value, thresholdPx) },
                    )
                },
            )
        }
        Text(
            text = stringResource(R.string.games_piu_meno_hint),
            style = MaterialTheme.typography.bodySmall,
            color = c.text2,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(bottom = s.m),
        )
        PiuMenoSelector(
            shown = preview ?: selected,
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
                        committed = true
                        onSkip()
                    }
                },
                color = c.text2,
                modifier = Modifier.padding(top = s.xs),
            )
        }
    }
}

/** Who answers now: the person ("Cosa ne pensi?") or Andrea ("Cosa ha risposto <nome>?"). */
@Composable
private fun TurnHeader(
    turn: AnswerTurn<PiuMenoCard>,
    isPerson: Boolean,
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
    }
}

/**
 * The stamps of the swipe: "PIÙ" top left (the card goes right), "MENO" top right, "INDIFFERENTE"
 * at the bottom; [alphaOf] is read in the draw phase only. Decorative: the answers are reachable
 * through the selector and the card's accessibility actions.
 */
@Composable
private fun BoxScope.SwipeStamps(
    labels: Map<String, String>,
    alphaOf: (String) -> Float,
) {
    val c = PeopleHubTheme.colors
    Stamp(
        text = labels.getValue(PiuMenoRules.MORE),
        color = c.ok,
        rotation = -14f,
        modifier = Modifier.align(Alignment.TopStart).graphicsLayer { alpha = alphaOf(PiuMenoRules.MORE) },
    )
    Stamp(
        text = labels.getValue(PiuMenoRules.LESS),
        color = c.err,
        rotation = 14f,
        modifier = Modifier.align(Alignment.TopEnd).graphicsLayer { alpha = alphaOf(PiuMenoRules.LESS) },
    )
    Stamp(
        text = labels.getValue(PiuMenoRules.NEUTRAL),
        color = c.text,
        rotation = -4f,
        modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = alphaOf(PiuMenoRules.NEUTRAL) },
    )
}

@Composable
private fun Stamp(
    text: String,
    color: Color,
    rotation: Float,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text.uppercase(),
        style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = 2.sp),
        color = color,
        maxLines = 1,
        modifier =
            modifier
                .clearAndSetSemantics { }
                .padding(top = 28.dp, bottom = 4.dp)
                .graphicsLayer { rotationZ = rotation }
                .border(3.dp, color, VellutoShapes.Tile)
                .padding(horizontal = 12.dp, vertical = 4.dp),
    )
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
