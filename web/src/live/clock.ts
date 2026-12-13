import type { Timestamp } from 'firebase/firestore'
import type { GameDoc } from './types'

export const duration = {
    answer: 20000,
    guess: 15000,
    reveal: 6000,
    leaderboard: 5000,
    lobby: 0,
    ended: 0,
}

export class ServerClock {
    private offset = Date.now() - performance.now()
    private best = Infinity

    calibrate(at: Timestamp, sent: number, confirmed = performance.now()) {
        const delay = confirmed - sent
        if (delay > this.best) return
        this.offset = at.toMillis() - (sent + confirmed) / 2
        this.best = delay
    }

    isCalibrated() {
        return this.best < Infinity
    }

    now() {
        return performance.now() + this.offset
    }

    elapsed(g: GameDoc) {
        const start = g.phaseStartedAt.toMillis()
        const limit = duration[g.phase]
        const deadline = Math.min(start + limit, g.expireAt.toMillis())
        return Math.max(0, Math.min(limit, limit - (deadline - this.now())))
    }
}
