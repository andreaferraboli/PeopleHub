package com.peoplehub.feature.games.piumeno

import com.peoplehub.feature.games.engine.PiuMenoRules
import com.peoplehub.feature.games.ui.SwipeAnswers

/**
 * The Più/Meno card swipe on the shared [com.peoplehub.feature.games.ui.SwipeAnswerCard]: right =
 * more, left = less, up = indifferent.
 */
internal object PiuMenoSwipe {
    val answers: SwipeAnswers =
        SwipeAnswers(
            right = PiuMenoRules.MORE,
            left = PiuMenoRules.LESS,
            up = PiuMenoRules.NEUTRAL,
        )
}
