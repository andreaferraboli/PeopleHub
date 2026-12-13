import type { Timestamp } from 'firebase/firestore'
import type { Card } from '@/game/decks'
import { judge, valid } from '@/game/rules'
import type { Player } from '@/game/view'
import type { Final, GameDoc, Summary } from './types'

function check(condition: unknown): asserts condition {
    if (!condition) throw new Error('Invalid group game result')
}

function fields(data: unknown, keys?: string[]) {
    check(data && typeof data === 'object' && !Array.isArray(data))
    if (keys)
        check(Object.keys(data).length === keys.length && keys.every((k) => Object.hasOwn(data, k)))
}

function count(n: number) {
    return Number.isSafeInteger(n) && n >= 0
}

function stamp(at: Timestamp) {
    check(
        at &&
            typeof at.toMillis === 'function' &&
            Number.isInteger(at.seconds) &&
            count(at.nanoseconds) &&
            at.nanoseconds < 1e9,
    )
}

function code(card: Card, value: string) {
    check(typeof value === 'string' && valid(card.game, value, card.options.length))
}

export function checkSummary(data: unknown, card: Card, ids: string[]): Summary {
    fields(data, ['itemId', 'protagonistId', 'answers', 'guesses', 'scores'])
    const summary = data as Summary
    const { answers, guesses, scores, protagonistId: star } = summary
    check(summary.itemId === card.id)
    fields(answers)
    fields(guesses)
    fields(scores, ids)
    check(star === null || (ids.includes(star) && Object.hasOwn(answers, star)))
    for (const [id, answer] of Object.entries(answers)) {
        check(ids.includes(id))
        fields(answer, ['value', 'at'])
        stamp(answer.at)
        code(card, answer.value)
    }
    for (const [id, guess] of Object.entries(guesses)) {
        check(star !== null && id !== star && ids.includes(id))
        fields(guess, ['value', 'at', 'elapsedMs', 'outcome'])
        stamp(guess.at)
        code(card, guess.value)
        check(count(guess.elapsedMs) && guess.elapsedMs <= 15000)
        check(guess.outcome === judge(card.game, answers[star].value, guess.value))
    }
    for (const [id, score] of Object.entries(scores)) {
        fields(score, ['delta', 'total', 'streak'])
        check(
            count(score.total) &&
                count(score.delta) &&
                score.total >= score.delta &&
                count(score.streak),
        )
        if (star === null || (id !== star && !guesses[id])) check(score.delta === 0)
    }
    return summary
}

/** The owner may have started removing round documents when a participant reconnects. */
export function checkFinal(data: unknown, game: GameDoc, cards: Card[], roster: Player[]): Final {
    fields(data, ['game', 'endedAt', 'players', 'awards', 'categories'])
    const final = data as Final
    const { players, awards, categories, endedAt } = final
    check(final.game === game.game && game.phase === 'ended')
    stamp(endedAt)
    check(
        endedAt.seconds === game.phaseStartedAt.seconds &&
            endedAt.nanoseconds === game.phaseStartedAt.nanoseconds,
    )
    const ids = roster.map((p) => p.id)
    fields(players, ids)
    fields(awards, ['contrarian', 'predictable', 'mysterious', 'fastest'])
    for (const id of Object.values(awards)) check(id === null || ids.includes(id))
    check(!awards.mysterious || awards.mysterious !== awards.predictable)

    const totals = new Map<string, { answers: number; possibleGuesses: number }>()
    for (let i = 0; i < game.round; i++) {
        const card = cards[i]
        check(card && card.game === game.game && card.id === game.itemIds[i])
        const total = totals.get(card.category) ?? { answers: 0, possibleGuesses: 0 }
        total.possibleGuesses += ids.length - 1
        totals.set(card.category, total)
    }
    const hostGuesses = new Set<number>()
    for (const { id, name } of roster) {
        const player = players[id]
        fields(player, ['name', 'points', 'rank', 'knownBy', 'knows', 'twin', 'answers'])
        check(player.name === name && count(player.points) && Array.isArray(player.answers))
        for (const other of [player.knownBy, player.knows, player.twin])
            check(other === null || (other !== id && ids.includes(other)))
        let previous = 0
        for (const answer of player.answers) {
            fields(answer, ['round', 'itemId', 'real', 'at', 'guess', 'outcome'])
            const { round, itemId, real, guess, outcome } = answer
            check(count(round) && round > previous && round <= game.round)
            previous = round
            const card = cards[round - 1]
            check(itemId === card.id)
            totals.get(card.category)!.answers++
            stamp(answer.at)
            code(card, real)
            if (guess === null) check(outcome === null)
            else {
                check(id !== 'host' && !hostGuesses.has(round))
                check(round !== game.round || game.protagonistId === id)
                hostGuesses.add(round)
                code(card, guess)
                check(outcome === judge(card.game, real, guess))
            }
        }
    }
    ids.sort().sort((a, b) => players[b].points - players[a].points)
    ids.forEach((id, i) => check(players[id].rank === i + 1))

    check(Array.isArray(categories) && categories.length === totals.size)
    let index = 0
    for (const [name, total] of totals) {
        const category = categories[index++]
        fields(category, ['category', 'answers', 'guesses', 'matches', 'close', 'misses'])
        const { answers, guesses, matches, close, misses } = category
        check(category.category === name && answers === total.answers)
        check([guesses, matches, close, misses].every(count) && guesses <= total.possibleGuesses)
        check(matches + close + misses === guesses)
    }
    return final
}
