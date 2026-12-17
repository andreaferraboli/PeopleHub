import type { Timestamp } from 'firebase/firestore'

/** Server time estimate. Only the 24 h expireAt limits a game: phases have no duration. */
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
}
