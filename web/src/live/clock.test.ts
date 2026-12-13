import { Timestamp } from 'firebase/firestore'
import { describe, expect, it } from 'vitest'
import { ServerClock } from './clock'
import type { GameDoc } from './types'

function docWith(phase: GameDoc['phase'], startMs: number, expireMs: number): GameDoc {
    return {
        ownerUid: 'owner',
        controllerUid: 'ctrl',
        code: 'AB23XY',
        game: 'questo_quello',
        roundCount: 3,
        spicy: false,
        openJoin: true,
        createdAt: Timestamp.fromMillis(startMs),
        expireAt: Timestamp.fromMillis(expireMs),
        phase,
        phaseStartedAt: Timestamp.fromMillis(startMs),
        round: 1,
        itemIds: ['qq-001', 'qq-146', 'qq-003'],
        optionCount: 2,
        protagonistId: null,
        guessStartedAt: null,
        endRequested: false,
    }
}

describe('ServerClock', () => {
    it('tracks calibration state and prefers tighter round-trips', () => {
        const clock = new ServerClock()
        expect(clock.isCalibrated()).toBe(false)

        clock.calibrate(Timestamp.fromMillis(100_000), 1000, 1400)
        expect(clock.isCalibrated()).toBe(true)
        const offsetFirst = clock.now()

        // Slower round-trip is ignored.
        clock.calibrate(Timestamp.fromMillis(500_000), 1500, 2500)
        expect(Math.abs(clock.now() - offsetFirst)).toBeLessThan(1000)

        // Tighter round-trip refines the offset.
        clock.calibrate(Timestamp.fromMillis(200_000), 2000, 2040)
        expect(clock.now()).toBeGreaterThan(150_000)
    })

    it('clamps elapsed within phase bounds and caps deadline at expireAt', () => {
        const clock = new ServerClock()
        const now = performance.now()
        const serverNow = 1_700_000_000_000
        clock.calibrate(Timestamp.fromMillis(serverNow), now - 10, now + 10)

        // 5s into a 20s answer phase.
        const active = docWith('answer', serverNow - 5000, serverNow + 60_000)
        const elapsed = clock.elapsed(active)
        expect(elapsed).toBeGreaterThanOrEqual(4900)
        expect(elapsed).toBeLessThanOrEqual(5200)

        // Game already past expireAt saturates to full limit.
        const expired = docWith('answer', serverNow - 2000, serverNow - 100)
        expect(clock.elapsed(expired)).toBe(20000)

        // Untimed phases report 0.
        expect(clock.elapsed(docWith('lobby', serverNow - 5000, serverNow + 60_000))).toBe(0)
    })
})
