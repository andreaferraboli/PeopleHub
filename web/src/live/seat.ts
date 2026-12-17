import { validCode } from '@/game/view'

/** Guest slots a rematch can hand back: p01..p19, the same list the rules accept. */
const seatPattern = /^p(0[1-9]|1[0-9])$/
const prefix = 'peoplehub.rematchSeat.'
/** A rematch lobby lives far less than this; older entries are ignored. */
const maxAgeMs = 24 * 60 * 60 * 1000

function storage(): Storage | undefined {
    try {
        return typeof localStorage === 'undefined' ? undefined : localStorage
    } catch {
        return undefined
    }
}

/** Remembers the guest's old slot for the rematch announced under `code`. Best effort. */
export function rememberSeat(code: string, seat: string, now = Date.now()) {
    if (!validCode(code) || !seatPattern.test(seat)) return
    try {
        storage()?.setItem(prefix + code, JSON.stringify({ seat, at: now }))
    } catch {
        // Storage full or blocked: the guest just picks the slot by hand.
    }
}

/** Returns and forgets the slot remembered for `code`, only if it is a valid guest slot. */
export function takeSeat(code: string, now = Date.now()): string | undefined {
    const store = storage()
    if (!store || !validCode(code)) return undefined
    let raw: string | null = null
    try {
        raw = store.getItem(prefix + code)
        store.removeItem(prefix + code)
    } catch {
        return undefined
    }
    if (!raw) return undefined
    try {
        const { seat, at } = JSON.parse(raw) as { seat?: unknown; at?: unknown }
        if (typeof seat !== 'string' || !seatPattern.test(seat)) return undefined
        if (typeof at !== 'number' || now - at < 0 || now - at > maxAgeMs) return undefined
        return seat
    } catch {
        return undefined
    }
}
