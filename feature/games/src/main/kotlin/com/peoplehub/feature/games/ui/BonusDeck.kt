package com.peoplehub.feature.games.ui

import com.peoplehub.core.domain.model.GameType
import com.peoplehub.feature.games.R
import com.peoplehub.feature.games.engine.GameRecap
import kotlin.random.Random

/**
 * Local conversation prompts, never game answers. Open with a challenge specific to this game,
 * then mix in a challenge about the recap if the pair has a result they can actually refer to.
 */
internal fun bonusDeck(
    type: GameType,
    recap: GameRecap,
    random: Random = Random.Default,
): IntArray {
    val cards =
        when (type) {
            GameType.INDIZI -> listOf(R.string.bonus_mime, R.string.bonus_alibi, R.string.bonus_suspect)
            GameType.ALBUM -> listOf(R.string.bonus_photo, R.string.bonus_sound, R.string.bonus_detail)
            GameType.PRIORITA -> listOf(R.string.bonus_auction, R.string.bonus_calendar, R.string.bonus_trade)
            GameType.PIU_MENO -> listOf(R.string.bonus_double, R.string.bonus_dial, R.string.bonus_swap)
            GameType.QUESTO_QUELLO -> listOf(R.string.bonus_defence, R.string.bonus_third, R.string.bonus_bargain)
            GameType.TRENTASEI -> listOf(R.string.bonus_sequel, R.string.bonus_performance, R.string.bonus_future)
            GameType.REGALI -> listOf(R.string.bonus_advert, R.string.bonus_parcel, R.string.bonus_budget)
        }.toMutableList()
    cards.shuffle(random)
    val wildcard =
        when {
            recap.close.isNotEmpty() -> R.string.bonus_close
            recap.missed.isNotEmpty() -> R.string.bonus_miss
            recap.matched.isNotEmpty() -> R.string.bonus_match
            else -> null
        }
    if (wildcard != null) cards.add(random.nextInt(1, cards.size + 1), wildcard)
    return cards.toIntArray()
}
