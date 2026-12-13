import type { Issue, Player } from '@/game/view'

export type { Issue } from '@/game/view'

export class Unavailable extends Error {
    constructor(readonly reason: Issue) {
        super(reason)
    }
}

const TRANSIENT_CODES = new Set([
    'unavailable',
    'aborted',
    'deadline-exceeded',
    'resource-exhausted',
    'auth/network-request-failed',
    'network-request-failed',
])

export function isTransient(e: unknown): boolean {
    if (e instanceof Unavailable) return false
    const code = (e as { code?: string })?.code
    if (typeof code === 'string') return TRANSIENT_CODES.has(code)
    if (e instanceof TypeError) return true
    if (e instanceof Error && /network|offline|timeout|failed to fetch|load failed/i.test(e.message))
        return true
    return false
}

export function failure(e: unknown): Issue {
    if (e instanceof Unavailable) return e.reason
    const code = (e as { code?: string })?.code
    if (code === 'not-found') return 'expired'
    if (code === 'unavailable' || code === 'deadline-exceeded' || code === 'auth/network-request-failed')
        return 'offline'
    return 'error'
}

export function displayNames(roster: Player[]) {
    return roster.map((p) =>
        roster.some((other) => other.id !== p.id && other.name.toLowerCase() === p.name.toLowerCase())
            ? { ...p, name: p.name + ' · ' + (p.id === 'host' ? 'Host' : p.id.slice(1)) }
            : p,
    )
}
