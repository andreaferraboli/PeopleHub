import { Timestamp } from 'firebase/firestore'
import { describe, expect, it } from 'vitest'
import { deal } from '@/game/decks'
import { finalResult, summarize } from './summary'
import { checkFinal, checkSummary } from './validate'
import type { GameDoc } from './types'

const cards = await deal('priorita', 'en')
const roster = [
    { id: 'host', name: 'Andrea' },
    { id: 'p02', name: 'Bernie' },
]
const ids = roster.map((p) => p.id)
const at = Timestamp.fromMillis(1000)
const endedAt = Timestamp.fromMillis(2000)
const game: GameDoc = {
    game: 'priorita',
    roundCount: cards.length,
    itemIds: cards.map((c) => c.id),
    round: 2,
    protagonistId: 'p02',
    optionCount: cards[1].options.length,
    phase: 'ended',
    endRequested: true,
    createdAt: at,
    expireAt: Timestamp.fromMillis(86401000),
    guessStartedAt: at,
    phaseStartedAt: endedAt,
    ownerUid: 'owner',
    controllerUid: 'controller',
    code: 'AB23XY',
    spicy: false,
    openJoin: true,
}

const skipped = summarize(cards[0], ids, undefined, null, null, {}, {})
const summary = summarize(
    cards[1],
    ids,
    skipped,
    'p02',
    at,
    { p02: { at, value: '1,0' } },
    { host: { at, value: '1,2' } },
)
const final = () => ({ ...finalResult(roster, [skipped, summary], cards), endedAt })

describe('round validation', () => {
    it('accepts a skipped round and a close guess by someone who skipped their answer', () => {
        expect(checkSummary(skipped, cards[0], ids)).toBe(skipped)
        expect(checkSummary(summary, cards[1], ids)).toBe(summary)
        // Guesses have no time limit: elapsedMs only feeds the fastest award.
        const slow = { ...summary, guesses: { host: { ...summary.guesses.host, elapsedMs: 600_000 } } }
        expect(checkSummary(slow, cards[1], ids)).toBe(slow)
    })
    it('rejects unknown slots, missing scores, missing star, mismatched cards and invalid guesses', () => {
        for (const patch of [
            { answers: { ...summary.answers, p01: summary.answers.p02 } },
            { scores: { host: summary.scores.host } },
            { protagonistId: 'host' },
            { itemId: cards[0].id },
            { guesses: { host: { ...summary.guesses.host, elapsedMs: -1 } } },
            { guesses: { host: { ...summary.guesses.host, elapsedMs: 1.5 } } },
            { guesses: { host: { ...summary.guesses.host, outcome: 'match' } } },
            { guesses: { host: { ...summary.guesses.host, value: '1,1' } } },
            { guesses: { host: { ...summary.guesses.host, at: 1000 } } },
        ])
            expect(() => checkSummary({ ...summary, ...patch }, cards[1], ids)).toThrow()
    })
})

describe('final validation', () => {
    it('accepts a self-contained snapshot of an early ending', () => {
        const data = final()
        expect(checkFinal(data, game, cards, roster)).toBe(data)
    })
    it('rejects inconsistent game, roster, awards, ranks and category statistics', () => {
        const data = final()
        for (const patch of [
            { game: 'regali' },
            { endedAt: at },
            { players: {} },
            { awards: { ...data.awards, fastest: 'p01' } },
            { categories: [] },
            { categories: data.categories.map((c) => ({ ...c, matches: 3 })) },
            { players: { ...data.players, host: { ...data.players.host, rank: 2 } } },
            { players: { ...data.players, host: { ...data.players.host, twin: 'host' } } },
        ])
            expect(() => checkFinal({ ...data, ...patch }, game, cards, roster)).toThrow()
    })
    it('rejects invalid codes, duplicate rounds, host self-guesses and inconsistent outcomes', () => {
        const data = final()
        const [answer] = data.players.p02.answers
        for (const patch of [
            { real: '1,1' },
            { guess: '3,9' },
            { outcome: 'match' },
            { outcome: null },
            { guess: null },
            { round: 0 },
            { itemId: cards[0].id },
            { at: null },
        ]) {
            const invalid = final()
            Object.assign(invalid.players.p02.answers[0], patch)
            expect(() => checkFinal(invalid, game, cards, roster)).toThrow()
        }
        for (const id of ids) {
            const invalid = final()
            invalid.players[id].answers.push(answer)
            expect(() => checkFinal(invalid, game, cards, roster)).toThrow()
        }
    })
})
