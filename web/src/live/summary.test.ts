import { Timestamp } from 'firebase/firestore'
import { describe, expect, it } from 'vitest'
import { deck } from '@/game/decks'
import { finalResult, summarize, toRound, toScores } from './summary'

const ids = ['p02', 'host', 'p01']
const roster = ids.map((id) => ({ id, name: id === 'host' ? 'Andrea' : 'Ali' }))
const cards = await deck('priorita', 'it')
const start = new Timestamp(1_800_000_000, 999_500_000)
const input = (value: string, at = start) => ({ value, at })

describe('server round summaries', () => {
    it('subtracts timestamps before flooring, preserves original timestamps and scores close guesses', () => {
        const at = new Timestamp(start.seconds + 4, 499_000)
        const summary = summarize(
            cards[0],
            ids,
            undefined,
            'p01',
            start,
            { p01: input('2,0') },
            { host: input('2,1', at) },
        )
        expect(summary.guesses.host).toEqual({ value: '2,1', at, elapsedMs: 3000, outcome: 'close' })
        expect(summary.guesses.host.at).toBe(at)
        expect(summary.scores).toEqual({
            host: { total: 500, delta: 500, streak: 0 },
            p01: { total: 250, delta: 250, streak: 0 },
            p02: { total: 0, delta: 0, streak: 0 },
        })
        expect(toRound(cards[0], summary).guesses.host).toEqual({ answer: '2,1', ms: 3000 })
        expect(toScores(summary).p02.outcome).toBeNull()
    })

    it('clamps early guesses to zero, keeps late ones unbounded and preserves streaks on skipped rounds', () => {
        const first = summarize(
            cards[0],
            ids,
            undefined,
            'host',
            start,
            { host: input('0,1') },
            {
                p01: input('0,1', Timestamp.fromMillis(start.toMillis() - 20)),
                p02: input('0,1', Timestamp.fromMillis(start.toMillis() + 3_600_000)),
            },
        )
        expect(first.guesses.p01.elapsedMs).toBe(0)
        expect(first.guesses.p02.elapsedMs).toBe(3_600_000)
        // No speed bonus: an hour-late exact guess scores like an instant one.
        expect(first.scores.p02).toEqual(first.scores.p01)
        expect(first.scores.p01).toEqual({ total: 1000, streak: 1, delta: 1000 })
        const skipped = summarize(cards[1], ids, first, null, null, {}, {})
        expect(skipped.scores.p01).toEqual({ total: 1000, streak: 1, delta: 0 })
        expect(toRound(cards[1], skipped).star).toBe('')
    })

    it('rejects invalid codes, missing protagonist answers and guesses by the protagonist', () => {
        expect(() =>
            summarize(cards[0], ids, undefined, null, null, { p01: input('0,0') }, {}),
        ).toThrow()
        expect(() => summarize(cards[0], ids, undefined, 'host', start, {}, {})).toThrow()
        expect(() =>
            summarize(
                cards[0],
                ids,
                undefined,
                'host',
                start,
                { host: input('0,1') },
                { host: input('0,1') },
            ),
        ).toThrow()
    })
})

describe('final snapshot', () => {
    it('exports only actual self-answers and keeps a missed host guess on the right protagonist', () => {
        const first = summarize(
            cards[0],
            ids,
            undefined,
            'p01',
            start,
            { host: input('1,2'), p01: input('0,1'), p02: input('0,1') },
            { host: input('1,2') },
        )
        const second = summarize(cards[1], ids, first, null, null, { p01: input('2,0') }, {})
        const result = finalResult(roster, [first, second], cards)
        expect(result.players.p01.answers).toEqual([
            { round: 1, itemId: cards[0].id, real: '0,1', at: start, guess: '1,2', outcome: 'miss' },
            { round: 2, itemId: cards[1].id, real: '2,0', at: start, guess: null, outcome: null },
        ])
        expect(result.players.host.answers).toHaveLength(1)
        expect(result.players.host.answers[0].guess).toBeNull()
        expect(result.players.p02.answers[0].guess).toBeNull()
        expect(ids.map((id) => result.players[id].rank)).toEqual([3, 1, 2])
        expect(result.players.p01.twin).toBe('p02')
        expect(result.awards).toEqual({
            predictable: 'p01',
            mysterious: null,
            fastest: null,
            contrarian: 'host',
        })
        expect(result.categories[0]).toEqual({
            category: cards[0].category,
            answers: cards[1].category === cards[0].category ? 4 : 3,
            guesses: 1,
            misses: 1,
            close: 0,
            matches: 0,
        })
    })
})
