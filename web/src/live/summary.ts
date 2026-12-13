import type { Card } from '@/game/decks'
import { judge, scoreRound, valid, wrapped, type Round, type Score } from '@/game/rules'
import type { Player } from '@/game/view'
import type { Answer, Final, GameDoc, Input, Summary } from './types'

const guessDuration = 15000

/** Subtract before truncation to preserve sub-millisecond offsets across second boundaries. */
function elapsed(at: Input['at'], start: Input['at']) {
    const nanos = (at.seconds - start.seconds) * 1e9 + at.nanoseconds - start.nanoseconds
    return Math.max(0, Math.min(guessDuration, Math.floor(nanos / 1e6)))
}

export function toRound(card: Card, summary: Summary): Round {
    return {
        game: card.game,
        category: card.category,
        star: summary.protagonistId ?? '',
        answers: Object.fromEntries(
            Object.entries(summary.answers).map(([id, input]) => [id, { answer: input.value, ms: 0 }]),
        ),
        guesses: Object.fromEntries(
            Object.entries(summary.guesses).map(([id, input]) => [
                id,
                { answer: input.value, ms: input.elapsedMs },
            ]),
        ),
        limitMs: guessDuration,
    }
}

export function toScores(summary: Summary): Record<string, Score> {
    return Object.fromEntries(
        Object.entries(summary.scores).map(([id, score]) => [
            id,
            {
                points: score.total,
                delta: score.delta,
                streak: score.streak,
                outcome: summary.guesses[id]?.outcome ?? null,
            },
        ]),
    )
}

export function summarize(
    card: Card,
    ids: string[],
    previous: Summary | undefined,
    protagonistId: string | null,
    guessStartedAt: GameDoc['guessStartedAt'],
    answers: Record<string, Input>,
    guesses: Record<string, Input>,
): Summary {
    for (const [id, input] of [...Object.entries(answers), ...Object.entries(guesses)]) {
        if (!ids.includes(id) || !valid(card.game, input.value, card.options.length))
            throw new Error('Invalid round input')
    }
    const actual = protagonistId && answers[protagonistId]
    if (protagonistId && (!actual || !guessStartedAt)) throw new Error('Missing protagonist answer')
    const summary: Summary = { itemId: card.id, protagonistId, answers, guesses: {}, scores: {} }
    for (const [id, guess] of Object.entries(guesses)) {
        if (!actual || !guessStartedAt || id === protagonistId) throw new Error('Invalid guess')
        summary.guesses[id] = {
            value: guess.value,
            at: guess.at,
            elapsedMs: elapsed(guess.at, guessStartedAt),
            outcome: judge(card.game, actual.value, guess.value),
        }
    }
    const scores = scoreRound(ids, toRound(card, summary), previous ? toScores(previous) : {})
    for (const [id, { points, streak, delta }] of Object.entries(scores)) {
        summary.scores[id] = { total: points, streak, delta }
    }
    return summary
}

function personalAnswers(id: string, history: Summary[]): Answer[] {
    const answers: Answer[] = []
    history.forEach((summary, i) => {
        const input = summary.answers[id]
        if (!input) return
        const guess = id !== 'host' && summary.protagonistId === id ? summary.guesses.host : undefined
        answers.push({
            round: i + 1,
            itemId: summary.itemId,
            real: input.value,
            at: input.at,
            guess: guess?.value ?? null,
            outcome: guess?.outcome ?? null,
        })
    })
    return answers
}

/** This document must suffice for Android import even after all raw inputs are deleted. */
export function finalResult(
    roster: Player[],
    history: Summary[],
    cards: Card[],
): Omit<Final, 'endedAt'> {
    const ids = roster.map((p) => p.id).sort()
    const scores = history[history.length - 1].scores
    const ranking = [...ids].sort((a, b) => scores[b].total - scores[a].total)
    const rounds = history.map((summary, i) => {
        if (cards[i].id !== summary.itemId) throw new Error('Inconsistent round history')
        return toRound(cards[i], summary)
    })
    const players: Final['players'] = {}
    const group = wrapped(ids, rounds, 'host')
    for (const { id, name } of roster) {
        const stats = id === 'host' ? group : wrapped(ids, rounds, id)
        players[id] = {
            name,
            points: scores[id].total,
            rank: ranking.indexOf(id) + 1,
            knownBy: stats.knowsYouBest?.id ?? null,
            knows: stats.youKnowBest?.id ?? null,
            twin: stats.soulmate?.id ?? null,
            answers: personalAnswers(id, history),
        }
    }
    return {
        game: cards[0].game,
        players,
        awards: {
            contrarian: group.contrarian?.id ?? null,
            predictable: group.predictable?.id ?? null,
            mysterious: group.mysterious?.id ?? null,
            fastest: group.fastest?.id ?? null,
        },
        categories: group.categories.map(({ category, answers, guesses, matches, close, misses }) => ({
            category,
            answers,
            guesses,
            matches,
            close,
            misses,
        })),
    }
}
