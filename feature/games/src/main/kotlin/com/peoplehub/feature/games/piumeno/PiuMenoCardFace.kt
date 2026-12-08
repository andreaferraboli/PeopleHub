package com.peoplehub.feature.games.piumeno

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.peoplehub.core.ui.components.CategoryChip
import com.peoplehub.core.ui.icon.VellutoIcons
import com.peoplehub.core.ui.modifier.VellutoElevation
import com.peoplehub.core.ui.modifier.lightEdge
import com.peoplehub.core.ui.modifier.softShadow
import com.peoplehub.core.ui.theme.PeopleHubTheme
import com.peoplehub.core.ui.theme.VellutoShapes
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.deck.PiuMenoCard
import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.ui.GameAccent
import com.peoplehub.feature.games.ui.GameArtwork
import com.peoplehub.feature.games.ui.GameIllustration
import com.peoplehub.feature.games.ui.GameRive
import com.peoplehub.feature.games.ui.categoryLabel

/** Width over height of the Più/Meno card. */
internal const val CARD_RATIO: Float = 0.74f

/** The label of an answer code ("Più", "Indifferente", "Meno"). */
@StringRes
internal fun labelOf(code: String): Int =
    when (code) {
        PiuMenoRules.MORE -> R.string.games_piu_meno_more
        PiuMenoRules.LESS -> R.string.games_piu_meno_less
        else -> R.string.games_piu_meno_neutral
    }

/** The arrow of an answer code, the same direction as its swipe. */
internal fun iconOf(code: String): ImageVector =
    when (code) {
        PiuMenoRules.MORE -> VellutoIcons.ChevronRight
        PiuMenoRules.LESS -> VellutoIcons.ChevronLeft
        else -> VellutoIcons.ChevronUp
    }

/** The big emoji of a card face. */
@Composable
internal fun emojiStyle(size: Int): TextStyle =
    MaterialTheme.typography.displayLarge.copy(fontSize = size.sp, lineHeight = (size * EMOJI_LINE_HEIGHT).sp)

/**
 * The face of a Più/Meno card: category chip (and a small flame on spicy cards), the emoji and the
 * statement, on a lit surface gradient.
 */
@Composable
internal fun PiuMenoCardFace(
    card: PiuMenoCard,
    prompt: String,
    accent: GameAccent,
    modifier: Modifier = Modifier,
) {
    val c = PeopleHubTheme.colors
    Box(
        modifier =
            modifier
                .softShadow(c.dropShadow, VellutoShapes.Hero, VellutoElevation.Raised)
                .clip(VellutoShapes.Hero)
                .background(Brush.verticalGradient(listOf(c.surfaceHi, c.surface)))
                .lightEdge(VellutoShapes.Hero, highlight = c.hi, border = c.line),
    ) {
        GameArtwork(R.drawable.games_scale, Modifier.matchParentSize().graphicsLayer { alpha = 0.16f })
        Row(
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 20.dp, start = 20.dp, end = 20.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            CategoryChip(label = categoryLabel(card.category), tint = accent.fill)
            if (card.spicy) {
                val spicy = stringResource(R.string.games_piu_meno_spicy)
                GameRive(
                    illustration = GameIllustration.Flame,
                    modifier = Modifier.size(28.dp).semantics { contentDescription = spicy },
                )
            }
        }
        Column(
            modifier = Modifier.fillMaxSize().padding(start = 20.dp, end = 20.dp, top = 56.dp, bottom = 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            if (card.emoji.isNotBlank()) {
                Text(text = card.emoji, style = emojiStyle(EMOJI_SIZE), textAlign = TextAlign.Center)
            }
            Text(
                text = prompt,
                style = MaterialTheme.typography.headlineSmall,
                color = c.text,
                textAlign = TextAlign.Center,
                maxLines = PROMPT_MAX_LINES,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 16.dp),
            )
        }
    }
}

private const val EMOJI_SIZE = 72
private const val EMOJI_LINE_HEIGHT = 1.1f
private const val PROMPT_MAX_LINES = 6
