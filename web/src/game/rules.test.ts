import { describe, expect, it } from 'vitest'
import { rotate, scoreRound, wrapped, type Game, type Round } from './rules'

const ids = ['a', 'b', 'c', 'd', 'e']
const vote = (answer: string, ms = 1000) => ({ answer, ms })
const round: Round = {
  star: 'a', game: 'questo_quello', category: 'Cibo', limitMs: 10000,
  answers: { a: vote('a'), b: vote('a'), c: vote('b'), d: vote('a'), e: vote('b') },
  guesses: { b: vote('a', 2000), c: vote('b', 10), d: vote('a', 10000) },
}

describe('rotate', () => {
  it('gives each player one turn per cycle', () => {
    const history: string[] = []
    for (let i = 0; i < 30; i++) {
      const next = rotate(ids, history)!
      expect(history.slice(1 - ids.length)).not.toContain(next)
      history.push(next)
    }
    expect(history.filter(id => id === 'e')).toHaveLength(6)
  })

  it('handles roster changes and breaks equal counts by least recent turn', () => {
    expect(rotate([], ['a'])).toBeUndefined()
    expect(rotate(['a', 'b'], ['gone', 'b', 'a'])).toBe('b')
    expect(rotate(['a', 'b', 'c'], ['b', 'a', 'c', 'c', 'a'])).toBe('b')
  })
})

describe('scoreRound', () => {
  it('scores speed, streak, star and timeouts without changing earlier results', () => {
    const first = scoreRound(ids, round, {})
    expect(first.a).toEqual({ delta: 50, points: 50, outcome: null, streak: 0 })
    expect(first.b).toEqual({ delta: 140, points: 140, outcome: 'match', streak: 1 })
    expect(first.c).toEqual({ delta: 0, points: 0, outcome: 'miss', streak: 0 })
    expect(first.d.delta).toBe(100)
    expect(first.e.outcome).toBe('miss')
    const second = scoreRound(ids, round, first)
    expect(second.b).toEqual({ delta: 150, points: 290, outcome: 'match', streak: 2 })
    expect(first.b.points).toBe(140)
    const third = scoreRound(ids, { ...round, star: 'b' }, second)
    expect(third.b).toEqual({ delta: 25, points: 315, outcome: null, streak: 2 })
  })

  it('caps streak bonus and rejects late guesses', () => {
    const previous = { b: { points: 1000, streak: 8, outcome: null, delta: 0 } }
    const fast = scoreRound(ids, { ...round, guesses: { b: vote('a', 0) } }, previous)
    expect(fast.b.delta).toBe(200)
    const late = scoreRound(ids, { ...round, guesses: { b: vote('a', 10001) } }, fast)
    expect(late.b).toEqual({ delta: 0, points: 1200, outcome: 'miss', streak: 0 })
    expect(late.a.delta).toBe(0)
  })

  it('voids a round without the star answer, preserving points and streaks', () => {
    const first = scoreRound(ids, round, {})
    const next = scoreRound(ids, { ...round, answers: {} }, first)
    expect(next.b).toEqual({ delta: 0, points: 140, outcome: null, streak: 1 })
    expect(next.a.delta).toBe(0)
  })

  it.each<[Game, string, string, string, number]>([
    ['priorita', '1,0', '1,0', 'match', 145],
    ['priorita', '1,0', '1,2', 'close', 50],
    ['priorita', '1,0', '0,1', 'miss', 0],
    ['priorita', '1,0', '1,1', 'miss', 0],
    ['priorita', '1,0', '1', 'miss', 0],
    ['indizi', '0', '1', 'miss', 0],
    ['regali', 'maybe', 'yes', 'close', 50],
    ['regali', 'no', 'yes', 'miss', 0],
    ['piu_meno', 'piu', 'indiff', 'close', 50],
    ['piu_meno', 'piu', 'meno', 'miss', 0],
  ])('%s scores %s vs %s as %s', (game, actual, guess, outcome, delta) => {
    const result = scoreRound(ids, {
      ...round, game, answers: { a: vote(actual) }, guesses: { b: vote(guess) },
    }, {})
    expect(result.b).toMatchObject({ outcome, delta, streak: outcome === 'match' ? 1 : 0 })
    expect(result.a.delta).toBe(outcome === 'match' ? 25 : 0)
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
      fastest: { id: 'b', value: 2500 },
      categories: [{ category: 'Cibo', percent: 80 }, { category: 'Viaggi', percent: 0 }],
    })
    expect(wrapped(ids, rounds, 'b').youKnowBest).toEqual({ id: 'a', value: 2 })
  })

  it('omits empty awards, skipped rounds and minority ties', () => {
    expect(wrapped(ids, [{ ...round, answers: {} }], 'a')).toEqual({
      knowsYouBest: null, youKnowBest: null, soulmate: null, contrarian: null,
      predictable: null, mysterious: null, fastest: null, categories: [],
    })
    const split = { ...round, answers: { a: vote('a'), b: vote('b') }, guesses: {} }
    expect(wrapped(ids, [split], 'a').contrarian).toBeNull()
  })
})
