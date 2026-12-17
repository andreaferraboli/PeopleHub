import { describe, expect, it } from 'vitest'
import { rotate, scoreRound, valid, wrapped, type Game, type Round } from './rules'

const ids = ['a', 'b', 'c', 'd', 'e']
const vote = (answer: string, ms = 1000) => ({ answer, ms })
const round: Round = {
    star: 'a',
    game: 'questo_quello',
    category: 'Cibo',
    answers: { a: vote('a'), b: vote('a'), c: vote('b'), d: vote('a'), e: vote('b') },
    guesses: { b: vote('a', 3000), c: vote('b', 10), d: vote('a', 15000) },
}

describe('rotate', () => {
    it('gives each player one turn per cycle', () => {
        const history: string[] = []
        for (let i = 0; i < 30; i++) {
            const next = rotate(ids, history)!
            expect(history.slice(1 - ids.length)).not.toContain(next)
            history.push(next)
        }
        expect(history.filter((id) => id === 'e')).toHaveLength(6)
    })

    it('handles roster changes and breaks equal counts by least recent turn', () => {
        expect(rotate([], ['a'])).toBeUndefined()
        expect(rotate(['a', 'b'], ['gone', 'b', 'a'])).toBe('b')
        expect(rotate(['a', 'b', 'c'], ['b', 'a', 'c', 'c', 'a'])).toBe('b')
    })
})

describe('scoreRound', () => {
    it('scores streak, star and missing guesses without a speed bonus or earlier changes', () => {
        const first = scoreRound(ids, round, {})
        expect(first.a).toEqual({ delta: 500, points: 500, outcome: null, streak: 0 })
        expect(first.b).toEqual({ delta: 1000, points: 1000, outcome: 'match', streak: 1 })
        expect(first.c).toEqual({ delta: 0, points: 0, outcome: 'miss', streak: 0 })
        expect(first.d.delta).toBe(1000)
        expect(first.e.outcome).toBe('miss')
        const second = scoreRound(ids, round, first)
        expect(second.b).toEqual({ delta: 1100, points: 2100, outcome: 'match', streak: 2 })
        expect(first.b.points).toBe(1000)
        const third = scoreRound(ids, { ...round, star: 'b' }, second)
        expect(third.b).toEqual({ delta: 250, points: 2350, outcome: null, streak: 2 })
    })

    it('caps streak bonus and accepts guesses at any time', () => {
        const previous = { b: { points: 1000, streak: 8, outcome: null, delta: 0 } }
        const fast = scoreRound(ids, { ...round, guesses: { b: vote('a', 0) } }, previous)
        expect(fast.b.delta).toBe(1500)
        const late = scoreRound(ids, { ...round, guesses: { b: vote('a', 600_000) } }, fast)
        expect(late.b).toEqual({ delta: 1500, points: 4000, outcome: 'match', streak: 10 })
        expect(late.a.delta).toBe(250)
        const invalid = scoreRound(ids, { ...round, guesses: { b: vote('a', -1) } }, fast)
        expect(invalid.b).toMatchObject({ delta: 0, outcome: 'miss', streak: 0 })
    })

    it('voids a round without the star answer, preserving points and streaks', () => {
        const first = scoreRound(ids, round, {})
        const next = scoreRound(ids, { ...round, answers: {} }, first)
        expect(next.b).toEqual({ delta: 0, points: 1000, outcome: null, streak: 1 })
        expect(next.a.delta).toBe(0)
    })

    it.each<[Game, string, string, string, number]>([
        ['priorita', '1,0', '1,0', 'match', 1000],
        ['priorita', '1,0', '1,2', 'close', 500],
        ['priorita', '1,0', '0,1', 'miss', 0],
        ['priorita', '1,0', '1,1', 'miss', 0],
        ['priorita', '1,0', '1', 'miss', 0],
        ['indizi', '0', '1', 'miss', 0],
        ['regali', 'maybe', 'yes', 'close', 500],
        ['regali', 'no', 'yes', 'miss', 0],
        ['piu_meno', 'piu', 'indiff', 'close', 500],
        ['piu_meno', 'piu', 'meno', 'miss', 0],
    ])('%s scores %s vs %s as %s', (game, actual, guess, outcome, delta) => {
        const result = scoreRound(
            ids,
            {
                ...round,
                game,
                answers: { a: vote(actual) },
                guesses: { b: vote(guess) },
            },
            {},
        )
        expect(result.b).toMatchObject({ outcome, delta, streak: outcome === 'match' ? 1 : 0 })
        expect(result.a.delta).toBe(outcome === 'match' ? 250 : outcome === 'close' ? 125 : 0)
    })
})

describe('wrapped', () => {
    it('distinguishes personal matches, shared answers and group awards', () => {
        const rounds = [
            round,
            { ...round, star: 'b', guesses: { a: vote('a', 5000) } },
            { ...round, category: 'Viaggi', star: 'c', guesses: { b: vote('a') } },
            { ...round, guesses: { b: vote('a', 3000), a: vote('a', 1) } },
        ]
        expect(wrapped(ids, rounds, 'a')).toEqual({
            knowsYouBest: { id: 'b', value: 2 },
            youKnowBest: { id: 'b', value: 1 },
            soulmate: { id: 'b', value: 4 },
            contrarian: { id: 'c', value: 4 },
            predictable: { id: 'b', value: 100 },
            mysterious: { id: 'c', value: 0 },
            fastest: { id: 'b', value: 3000 },
            categories: [
                {
                    category: 'Cibo',
                    percent: 80,
                    answers: 15,
                    guesses: 5,
                    matches: 4,
                    close: 0,
                    misses: 1,
                },
                {
                    category: 'Viaggi',
                    percent: 0,
                    answers: 5,
                    guesses: 1,
                    matches: 0,
                    close: 0,
                    misses: 1,
                },
            ],
        })
        expect(wrapped(ids, rounds, 'b').youKnowBest).toEqual({ id: 'a', value: 2 })
    })

    it('omits empty awards and minority ties but keeps categories with no votes', () => {
        expect(wrapped(ids, [{ ...round, answers: {} }], 'a')).toEqual({
            knowsYouBest: null,
            youKnowBest: null,
            soulmate: null,
            contrarian: null,
            predictable: null,
            mysterious: null,
            fastest: null,
            categories: [
                {
                    category: 'Cibo',
                    percent: 0,
                    answers: 0,
                    guesses: 0,
                    matches: 0,
                    close: 0,
                    misses: 0,
                },
            ],
        })
        const split = { ...round, answers: { a: vote('a'), b: vote('b') }, guesses: {} }
        expect(wrapped(ids, [split], 'a').contrarian).toBeNull()
    })
})

it('applies the circular tie break to the whole roster, including missed rounds', () => {
    expect(rotate(ids, ['', ''], ['b', 'd', 'e'])).toBe('d')
    expect(rotate(ids, ['a'], ['a', 'c'])).toBe('c')
    expect(rotate(ids, ['a'], [])).toBeUndefined()
})

it('validates canonical values against optionCount', () => {
    expect(valid('indizi', '4', 5)).toBe(true)
    expect(valid('indizi', '4', 4)).toBe(false)
    expect(valid('indizi', '01', 3)).toBe(false)
    expect(valid('priorita', '2,0', 3)).toBe(true)
    for (const value of ['2,2', '1, 0', '0,3', '3,0', '1,01', 'A,1', '1,0,2']) {
        expect(valid('priorita', value, 3)).toBe(false)
    }
})

it('gives half credit for close guesses regardless of speed, and breaks streaks', () => {
    const first = scoreRound(ids, round, {})
    const next = scoreRound(
        ids,
        {
            ...round,
            game: 'priorita',
            answers: { a: vote('0,1') },
            guesses: { b: vote('0,2', 3000), c: vote('0,2', 1), d: vote('1,0') },
        },
        first,
    )
    expect(next.b).toEqual({ delta: 500, points: 1500, streak: 0, outcome: 'close' })
    expect(next.c.delta).toBe(500)
    expect(next.d.streak).toBe(0)
    expect(next.a.delta).toBe(250)
})

it('weights partial matches and breaks ties by pid rather than array order', () => {
    const r: Round = {
        ...round,
        game: 'regali',
        answers: { a: vote('yes'), b: vote('no'), c: vote('no') },
        guesses: { c: vote('maybe'), b: vote('maybe') },
    }
    const stats = wrapped(['c', 'b', 'a'], [r, { ...r, star: 'b', guesses: { a: vote('maybe') } }], 'a')
    expect(stats.knowsYouBest).toEqual({ id: 'b', value: 0.5 })
    expect(stats.youKnowBest).toEqual({ id: 'b', value: 0.5 })
    expect(stats.predictable).toEqual({ id: 'a', value: 50 })
    expect(stats.mysterious).toBeNull()
    expect(stats.fastest).toBeNull()
    expect(stats.categories[0]).toMatchObject({
        answers: 6,
        guesses: 3,
        close: 3,
        matches: 0,
        misses: 0,
    })
})

it('includes answers without a protagonist in twin and minority awards', () => {
    const stats = wrapped([...ids].reverse(), [{ ...round, star: '', guesses: {} }], 'a')
    expect(stats.soulmate).toEqual({ id: 'b', value: 1 })
    expect(stats.contrarian).toEqual({ id: 'c', value: 1 })
    expect(stats.predictable).toBeNull()
    expect(stats.categories[0]).toMatchObject({ guesses: 0, answers: 5 })
})

it('compares means before rounding', () => {
    const attempts = [1000, 1001, 1000].map((ms, i) => ({
        ...round,
        guesses: { c: vote('a', ms), b: vote('a', i < 2 ? 1000 : 1002) },
    }))
    expect(wrapped(ids, attempts, 'a').fastest?.id).toBe('c')
})
