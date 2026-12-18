import {
    doc,
    getDocFromServer,
    serverTimestamp,
    setDoc,
    type DocumentReference,
    type Firestore,
} from 'firebase/firestore'
import { BotCrew, type BotDriver, type CrewOptions } from './bots'
import { claim } from './lobby'

type Connect = (pid: string) => Promise<{ db: Firestore; uid: string }>

/** Bots write through their own Firestore client; only real() reads with the controller's. */
export function firestoreBots(root: DocumentReference, connect: Connect): BotDriver {
    const botRoot = async (pid: string) => {
        const { db, uid } = await connect(pid)
        return { ref: doc(db, 'groupGames', root.id), uid }
    }
    const input = async (pid: string, round: number, kind: string) =>
        doc((await botRoot(pid)).ref, 'rounds', String(round), kind, pid)
    return {
        async join(pid) {
            const { ref, uid } = await botRoot(pid)
            // claim() answers null when another uid holds the seat: only the seat itself is success.
            const seat = await claim(ref, uid, { id: pid })
            if (seat !== pid) throw new Error('seat taken')
        },
        async has(pid, round, kind) {
            return (await getDocFromServer(await input(pid, round, kind))).exists()
        },
        async submit(pid, round, kind, value) {
            await setDoc(await input(pid, round, kind), { value, at: serverTimestamp() })
        },
        async real(round, protagonist) {
            const snap = await getDocFromServer(
                doc(root, 'rounds', String(round), 'answers', protagonist),
            )
            const value = snap.data()?.value
            return typeof value === 'string' ? value : undefined
        },
    }
}

export function botCrew(
    root: DocumentReference,
    count: number,
    connect: Connect,
    options?: CrewOptions,
) {
    return new BotCrew(firestoreBots(root, connect), count, options)
}
