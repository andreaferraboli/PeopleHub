import {
    doc,
    FieldPath,
    getDocFromServer,
    runTransaction,
    type Firestore,
    type DocumentReference,
} from 'firebase/firestore'
import type { Issue, Player } from '@/game/view'
import type { GameDoc } from './types'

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

export async function resolveGame(db: Firestore, code: string) {
    let lookup
    try {
        lookup = await getDocFromServer(doc(db, 'groupCodes', code))
    } catch (e) {
        const errCode = (e as { code?: string })?.code
        if (errCode === 'permission-denied' || errCode === 'not-found')
            throw new Unavailable('expired')
        throw e
    }
    const id = lookup.data()?.gameId
    if (!id) throw new Unavailable('expired')
    return doc(db, 'groupGames', id)
}

export const seats = Array.from({ length: 19 }, (_, i) => 'p' + String(i + 1).padStart(2, '0'))
export const host = { id: 'host', name: 'Andrea' }
type Choice = { id: string } | { name: string }

export function claim(root: DocumentReference, uid: string, choice: Choice) {
    return runTransaction(root.firestore, async (tx) => {
        const claims = doc(root, 'lobby/claims')
        const [gameDoc, index] = await Promise.all([tx.get(root), tx.get(claims)])
        if (!gameDoc.exists() || !index.exists()) throw new Unavailable('expired')
        const game = gameDoc.data() as GameDoc
        const byUid: Record<string, string> = index.data().byUid ?? {}
        if (Object.hasOwn(byUid, uid)) return byUid[uid]
        if (game.phase !== 'lobby') throw new Unavailable('started')
        if ('id' in choice) {
            if (!seats.includes(choice.id)) return null
            const slot = doc(root, 'players', choice.id)
            if ((await tx.get(slot)).data()?.uid !== null) return null
            tx.update(slot, { uid })
            tx.update(claims, new FieldPath('byUid', uid), choice.id)
            return choice.id
        }
        const name = choice.name.trim()
        if (!game.openJoin || !name || name.length > 32 || /[\r\n]/.test(name)) return null
        // Reads of absent slots also participate in conflict detection.
        const slots = await Promise.all(seats.map((id) => tx.get(doc(root, 'players', id))))
        const slot = slots.find((s) => !s.exists())
        if (!slot) return null
        tx.set(slot.ref, { uid, name })
        tx.update(claims, new FieldPath('byUid', uid), slot.id)
        return slot.id
    })
}

export function displayNames(roster: Player[]) {
    return roster.map((p) =>
        roster.some((other) => other.id !== p.id && other.name.toLowerCase() === p.name.toLowerCase())
            ? { ...p, name: p.name + ' · ' + (p.id === 'host' ? 'Host' : p.id.slice(1)) }
            : p,
    )
}

export async function participants(root: DocumentReference, uid: string, controller: boolean) {
    const claimsData = (await getDocFromServer(doc(root, 'lobby/claims'))).data()
    if (!claimsData?.byUid) throw new Unavailable('expired')
    const byUid: Record<string, string> = claimsData.byUid
    const me = controller ? 'host' : byUid[uid]
    if (!me) throw new Unavailable('started')
    const guests = await Promise.all(
        Object.values(byUid)
            .sort()
            .map(async (id) => {
                const slot = (await getDocFromServer(doc(root, 'players', id))).data()
                if (!slot?.uid || byUid[slot.uid] !== id) throw new Unavailable('update')
                return { id, name: slot.name as string }
            }),
    )
    return { me, roster: [host, ...guests] }
}
