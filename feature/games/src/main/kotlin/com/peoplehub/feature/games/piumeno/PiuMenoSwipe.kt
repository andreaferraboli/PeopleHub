package com.peoplehub.feature.games.piumeno

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.ui.SwipeAnswers

/**
 * The Più/Meno card swipe on the shared [com.peoplehub.feature.games.ui.SwipeAnswerCard]: right =
 * more, left = less, up = indifferent, only past the threshold.
 */
internal object PiuMenoSwipe {
    val answers: SwipeAnswers =
        SwipeAnswers(
            right = PiuMenoRules.MORE,
            left = PiuMenoRules.LESS,
            up = PiuMenoRules.NEUTRAL,
        )

    /** No fling: a quick flick must not answer by accident, the selector is there for picking fast. */
    val flingVelocity: Dp = 0.dp
}
