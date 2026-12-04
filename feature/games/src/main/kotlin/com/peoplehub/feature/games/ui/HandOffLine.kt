package com.peoplehub.feature.games.ui

import androidx.annotation.PluralsRes
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.pluralStringResource
import com.peoplehub.feature.games.engine.Player

/**
 * The hand-off subtitle of a game played by block: the person answers [personCount] cards in a row,
 * then Andrea guesses [andreaCount] of them. [personLine] and [andreaLine] are plurals taking the
 * count as `%1$d` ("10 carte: più, indifferente o meno?", "8 carte da indovinare").
 */
@Composable
internal fun blockHandOffLine(
    player: Player,
    personCount: Int,
    andreaCount: Int,
    @PluralsRes personLine: Int,
    @PluralsRes andreaLine: Int,
): String =
    when (player) {
        Player.PERSON -> pluralStringResource(personLine, personCount, personCount)
        Player.ANDREA -> pluralStringResource(andreaLine, andreaCount, andreaCount)
    }
