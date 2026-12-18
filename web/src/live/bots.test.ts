import { Timestamp } from 'firebase/firestore'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { Game } from '@/game/rules'
import {
    BotCrew,
    botDelay,
    botGuess,
    joinBackoff,
    maxBots,
    botSeats,
    botValue,
    testBotsOf,
    type BotDriver,
    type Rng,
} from './bots'
import type { GameDoc } from './types'

/** Deterministic mulberry32. */
function seeded(seed: number): Rng {
    let a = seed >>> 0
    return () => {
        a = (a + 0x6d2b79f5) >>> 0
        let t = a
        t = Math.imul(t ^ (t >>> 15), t | 1)
        t ^= t + Math.imul(t ^ (t >>> 7), t | 61)
        return ((t ^ (t >>> 14)) >>> 0) / 4294967296
    }
}

/** Mirror of validValue in firestore.rules. */
function valid(game: Game, optionCount: number, v: string) {
    switch (game) {
        case 'questo_quello':
            return ['a', 'b'].includes(v)
        case 'piu_meno':
            return ['piu', 'indiff', 'meno'].includes(v)
        case 'regali':
            return ['yes', 'no', 'maybe'].includes(v)
        case 'indizi':
            return /^[0-4]$/.test(v) && Number(v) < optionCount
        case 'priorita':
            return (
                /^[0-4],[0-4]$/.test(v) &&
                v[0] !== v[2] &&
                Number(v[0]) < optionCount &&
                Number(v[2]) < optionCount
            )
    }
}

const counts: Record<Game, number[]> = {
    questo_quello: [2],
    regali: [3],
    piu_meno: [3],
    indizi: [2, 3, 4, 5],
    priorita: [2, 3, 4, 5],
}

describe('bot values', () => {
    it.each(Object.keys(counts) as Game[])('always passes the rules for %s', (game) => {
        const rng = seeded(7)
        for (const n of counts[game]) {
            const seen = new Set<string>()
            for (let i = 0; i < 400; i++) {
                const v = botValue(game, n, rng)
                expect(valid(game, n, v), `${game} ${n} ${v}`).toBe(true)
                seen.add(v)
                expect(valid(game, n, botGuess(game, n, undefined, rng))).toBe(true)
            }
            // Every legal value eventually shows up.
            if (game === 'indizi') expect(seen.size).toBe(n)
            if (game === 'priorita') expect(seen.size).toBe(n * (n - 1))
        }
        expect(botValue(game, counts[game][0], () => 0.999999)).toSatisfy((v: string) =>
            valid(game, counts[game][0], v),
        )
    })

    it('weights gifts 45/35/20 and copies the real answer about half the time', () => {
        const rng = seeded(11)
        const tally = { yes: 0, no: 0, maybe: 0 } as Record<string, number>
        for (let i = 0; i < 10_000; i++) tally[botValue('regali', 3, rng)]++
        expect(tally.yes / 10_000).toBeCloseTo(0.45, 1)
        expect(tally.no / 10_000).toBeCloseTo(0.35, 1)
        expect(tally.maybe / 10_000).toBeCloseTo(0.2, 1)
        let copies = 0
        for (let i = 0; i < 10_000; i++) if (botGuess('indizi', 5, '4', rng) === '4') copies++
        // 50% copy plus 1/5 of the random guesses.
        expect(copies / 10_000).toBeCloseTo(0.6, 1)
    })

    it('keeps delays within bounds with about one in eight slow', () => {
        const rng = seeded(3)
        let slow = 0
        for (let i = 0; i < 4000; i++) {
            const answer = botDelay('answers', rng)
            const guess = botDelay('guesses', rng)
            for (const [ms, lo, hi] of [
                [answer, 1500, 6000],
                [guess, 2000, 8000],
            ]) {
                if (ms >= 10_000) {
                    slow++
                    expect(ms).toBeLessThanOrEqual(15_000)
                } else {
                    expect(ms).toBeGreaterThanOrEqual(lo)
                    expect(ms).toBeLessThanOrEqual(hi)
                }
            }
        }
        expect(slow / 8000).toBeCloseTo(1 / 8, 1)
    })

    it('reads testBots defensively and names the seats in order', () => {
        expect(testBotsOf({})).toBe(0)
        expect(testBotsOf({ testBots: 3 })).toBe(3)
        for (const bad of [9, -1, 1.5, '3' as unknown as number])
            expect(testBotsOf({ testBots: bad })).toBe(0)
        expect(botSeats(3)).toEqual(['p01', 'p02', 'p03'])
        expect(maxBots).toBe(8)
        expect(botSeats(8).length).toBe(maxBots)
        expect(botSeats(9).length).toBe(maxBots)
    })
})

function game(overrides: Partial<GameDoc> = {}): GameDoc {
    const now = Timestamp.fromMillis(1_000_000)
    return {
        ownerUid: 'andrea',
        controllerUid: 'ctrl',
        code: 'AB23XY',
        game: 'indizi',
        roundCount: 3,
        spicy: false,
        openJoin: true,
        createdAt: now,
        expireAt: now,
        phase: 'answer',
        phaseStartedAt: now,
        round: 1,
        itemIds: ['x', 'y', 'z'],
        optionCount: 4,
        protagonistId: null,
        guessStartedAt: null,
        endRequested: false,
        testBots: 3,
        ...overrides,
    }
}

function fakeDriver(existing = new Set<string>()) {
    const writes: { pid: string; round: number; kind: string; value: string }[] = []
    const driver: BotDriver = {
        join: vi.fn(async () => {}),
        has: vi.fn(async (pid, round, kind) => existing.has(`${round}/${kind}/${pid}`)),
        submit: vi.fn(async (pid, round, kind, value) => {
            writes.push({ pid, round, kind, value })
        }),
        real: vi.fn(async () => '2'),
    }
    return { driver, writes }
}

describe('BotCrew', () => {
    beforeEach(() => vi.useFakeTimers())
    afterEach(() => vi.useRealTimers())

    it('claims every bot seat in the lobby once', async () => {
        const { driver } = fakeDriver()
        const crew = new BotCrew(driver, 3, { rng: seeded(1) })
        crew.observe(game({ phase: 'lobby', round: 0 }))
        crew.observe(game({ phase: 'lobby', round: 0 }))
        await vi.runAllTimersAsync()
        crew.observe(game({ phase: 'lobby', round: 0 }))
        await vi.runAllTimersAsync()
        expect(vi.mocked(driver.join).mock.calls.map((c) => c[0])).toEqual(['p01', 'p02', 'p03'])
    })

    it('answers once per phase and skips the protagonist in guess', async () => {
        const { driver, writes } = fakeDriver()
        const crew = new BotCrew(driver, 3, { rng: seeded(2) })
        const answer = game()
        crew.observe(answer)
        crew.observe({ ...answer, voted: ['p01'] })
        await vi.advanceTimersByTimeAsync(1000)
        expect(writes).toEqual([])
        await vi.runAllTimersAsync()
        expect(writes.map((w) => w.pid).sort()).toEqual(['p01', 'p02', 'p03'])
        expect(writes.every((w) => w.kind === 'answers' && valid('indizi', 4, w.value))).toBe(true)
        crew.observe({ ...answer, voted: ['p01', 'p02', 'p03'] })
        await vi.runAllTimersAsync()
        expect(writes.length).toBe(3)

        const guess = game({
            phase: 'guess',
            protagonistId: 'p02',
            phaseStartedAt: Timestamp.fromMillis(2),
        })
        crew.observe(guess)
        crew.observe(guess)
        await vi.runAllTimersAsync()
        const guesses = writes.filter((w) => w.kind === 'guesses')
        expect(guesses.map((w) => w.pid).sort()).toEqual(['p01', 'p03'])
        expect(driver.real).toHaveBeenCalledWith(1, 'p02')
    })

    it('does not write again after a reload when its input exists', async () => {
        const { driver, writes } = fakeDriver(new Set(['1/answers/p01']))
        const crew = new BotCrew(driver, 2, { rng: seeded(4) })
        crew.observe(game())
        await vi.runAllTimersAsync()
        expect(writes.map((w) => w.pid)).toEqual(['p02'])
    })

    it('drops pending votes when the phase moves on or the game ends, and never advances', async () => {
        const { driver, writes } = fakeDriver()
        const crew = new BotCrew(driver, 3, { rng: seeded(5) })
        crew.observe(game())
        crew.observe(game({ phase: 'reveal' }))
        await vi.runAllTimersAsync()
        expect(writes).toEqual([])
        crew.observe(game({ round: 2 }))
        crew.observe(game({ round: 2, phase: 'ended' }))
        await vi.runAllTimersAsync()
        crew.observe(game({ round: 3 }))
        await vi.runAllTimersAsync()
        expect(writes).toEqual([])
    })

    it('retries a failed write a bounded number of times', async () => {
        const { driver } = fakeDriver()
        vi.mocked(driver.submit).mockRejectedValue(new Error('unavailable'))
        const crew = new BotCrew(driver, 1, { rng: seeded(6) })
        crew.observe(game())
        await vi.runAllTimersAsync()
        expect(driver.submit).toHaveBeenCalledTimes(3)
    })

    it('retries a failed vote again on the next snapshot of the same phase, still once', async () => {
        const { driver, writes } = fakeDriver()
        const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
        const submit = vi.mocked(driver.submit).getMockImplementation()!
        vi.mocked(driver.submit).mockRejectedValue(new Error('offline'))
        const crew = new BotCrew(driver, 1, { rng: seeded(6) })
        crew.observe(game())
        await vi.runAllTimersAsync()
        expect(driver.submit).toHaveBeenCalledTimes(3)
        expect(warn).toHaveBeenCalledWith('[bot]', 'p01', expect.any(Error))
        // Back online: the next G snapshot queues p01 again.
        vi.mocked(driver.submit).mockImplementation(submit)
        crew.observe({ ...game(), voted: [] })
        await vi.runAllTimersAsync()
        expect(writes.map((w) => w.pid)).toEqual(['p01'])
        // A bot that voted is not queued again in the same phase.
        crew.observe({ ...game(), voted: ['p01'] })
        await vi.runAllTimersAsync()
        expect(driver.has).toHaveBeenCalledTimes(4)
        expect(writes.length).toBe(1)
        warn.mockRestore()
    })

    it('keeps retrying a failed join with backoff while the crew is active', async () => {
        const { driver } = fakeDriver()
        const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
        let failures = 6
        vi.mocked(driver.join).mockImplementation(async () => {
            if (failures-- > 0) throw new Error('seat taken')
        })
        const crew = new BotCrew(driver, 1, { rng: () => 0 })
        crew.observe(game({ phase: 'lobby', round: 0 }))
        await vi.advanceTimersByTimeAsync(300)
        expect(driver.join).toHaveBeenCalledTimes(1)
        // Snapshots while a retry waits do not start a second chain.
        crew.observe(game({ phase: 'lobby', round: 0 }))
        // 1 s, 2 s, 4 s, 8 s, 15 s, 15 s.
        for (const [ms, calls] of [
            [999, 1],
            [1, 2],
            [2_000, 3],
            [4_000, 4],
            [8_000, 5],
            [15_000, 6],
            [15_000, 7],
        ]) {
            await vi.advanceTimersByTimeAsync(ms)
            expect(driver.join).toHaveBeenCalledTimes(calls)
        }
        await vi.runAllTimersAsync()
        expect(driver.join).toHaveBeenCalledTimes(7)
        expect(warn).toHaveBeenCalledTimes(6)
        expect(warn).toHaveBeenCalledWith('[bot]', 'p01', expect.any(Error))
        expect([1, 2, 3, 4, 5, 9].map(joinBackoff)).toEqual([1_000, 2_000, 4_000, 8_000, 15_000, 15_000])
        warn.mockRestore()
    })

    it('stops retrying a join when the crew stops', async () => {
        const { driver } = fakeDriver()
        const warn = vi.spyOn(console, 'warn').mockImplementation(() => {})
        vi.mocked(driver.join).mockRejectedValue(new Error('unavailable'))
        const crew = new BotCrew(driver, 1, { rng: () => 0 })
        crew.observe(game({ phase: 'lobby', round: 0 }))
        await vi.advanceTimersByTimeAsync(300)
        crew.stop()
        await vi.runAllTimersAsync()
        expect(driver.join).toHaveBeenCalledTimes(1)
        warn.mockRestore()
    })
})
