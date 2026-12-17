import { Timestamp } from 'firebase/firestore'
import { describe, expect, it } from 'vitest'
import { ServerClock } from './clock'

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
})
