package com.peoplehub.feature.games.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.peoplehub.core.domain.model.GameType
import com.peoplehub.core.ui.components.GlassPanel
import com.peoplehub.core.ui.components.TextAction
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.GameRecap

/** A score-free encore. Closing and reopening keeps the same card, including across rotation. */
@Composable
internal fun BonusCard(
    type: GameType,
    recap: GameRecap,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    val space = PeopleHubTheme.spacing
    val motion = PeopleHubTheme.motion
    val haptic = LocalHapticFeedback.current
    val deck = rememberSaveable(type, recap) { bonusDeck(type, recap) }
    var index by rememberSaveable(type, recap) { mutableIntStateOf(0) }
    var open by rememberSaveable(type, recap) { mutableStateOf(false) }
    val deal = remember { Animatable(1f) }
    LaunchedEffect(index, open, motion.reduced) {
        if (open && !motion.reduced) {
            deal.snapTo(0f)
            deal.animateTo(1f, tween(motion.popMillis, easing = motion.easing))
        } else {
            deal.snapTo(1f)
        }
    }

    GlassPanel(modifier = modifier.fillMaxWidth()) {
        Column(Modifier.background(Brush.horizontalGradient(listOf(c.accentSoft, c.glass)))) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .clickable(
                            role = Role.Button,
                            onClickLabel = if (open) stringResource(R.string.bonus_close_deck) else null,
                        ) {
                            open = !open
                            if (open) GameHaptics.light(haptic)
                        }.padding(horizontal = space.ml, vertical = space.s),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(space.m),
            ) {
                BonusFan { deal.value }
                Column(Modifier.weight(1f)) {
                    Text(stringResource(R.string.bonus_title), style = MaterialTheme.typography.titleLarge, color = c.text)
                    Text(
                        text =
                            if (open) {
                                stringResource(R.string.bonus_count, index + 1, deck.size)
                            } else {
                                stringResource(R.string.bonus_invite)
                            },
                        style = MaterialTheme.typography.bodySmall,
                        color = c.text2,
                    )
                }
                Icon(
                    imageVector = if (open) VellutoIcons.ChevronUp else VellutoIcons.ChevronDown,
                    contentDescription = null,
                    tint = c.accentText,
                )
            }
            if (open) {
                Text(
                    text = stringResource(deck[index]),
                    color = c.text,
                    style = MaterialTheme.typography.bodyLarge,
                    modifier =
                        Modifier
                            .padding(horizontal = space.l)
                            .semantics { liveRegion = LiveRegionMode.Polite }
                            .graphicsLayer {
                                alpha = deal.value
                                translationY = motion.riseOffset.toPx() * (1f - deal.value)
                            },
                )
                TextAction(
                    label = stringResource(R.string.bonus_again),
                    modifier = Modifier.padding(horizontal = space.sm),
                    onClick = {
                        index = (index + 1) % deck.size
                        GameHaptics.light(haptic)
                    },
                )
            }
        }
    }
}

/** Three foil cards open around a shared pivot. Draw-phase reads keep the text layout still. */
@Composable
private fun BonusFan(progress: () -> Float) {
    val c = PeopleHubTheme.colors
    val spark = remember { starPath(4, 1f, 0.28f) }
    val foil = remember(c) { Brush.linearGradient(listOf(c.g1, c.g3, c.g2), Offset(17f, 4f), Offset(38f, 40f)) }
    Canvas(Modifier.size(56.dp)) {
        scale(size.minDimension / 56f, Offset.Zero) {
            val spread = progress()
            val top = Offset(16f, 6f)
            val card = Size(24f, 35f)
            val corner = CornerRadius(4f)
            val pivot = Offset(28f, 40f)
            drawCircle(c.glowSoft, 25f, Offset(28f, 28f))
            for (side in -1..1 step 2) {
                rotate(side * (10f + 18f * spread), pivot) {
                    drawRoundRect(c.surfaceHi, top, card, corner)
                    drawRoundRect(c.g3, top, card, corner, style = Stroke(1.3f))
                }
            }
            translate(top = (1f - spread) * 7f) {
                drawRoundRect(foil, top, card, corner)
                drawRoundRect(c.g5, Offset(18f, 8f), Size(20f, 31f), CornerRadius(3f), style = Stroke(0.7f))
                translate(28f, 23.5f) {
                    rotate(90f * spread, Offset.Zero) {
                        scale(8f, Offset.Zero) { drawPath(spark, c.onAccent) }
                    }
                }
            }
        }
    }
}
