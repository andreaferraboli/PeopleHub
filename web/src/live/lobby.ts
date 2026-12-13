import {
    doc,
    FieldPath,
    getDocFromServer,
    runTransaction,
    type Firestore,
    type DocumentReference,
} from 'firebase/firestore'
import { Unavailable } from './errors'
import type { GameDoc } from './types'

export { displayNames, failure, isTransient, Unavailable, type Issue } from './errors'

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
