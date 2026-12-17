import {
    collection,
    doc,
    getDocsFromServer,
    runTransaction,
    serverTimestamp,
    waitForPendingWrites,
    type DocumentReference,
    type Transaction,
} from 'firebase/firestore'
import { deck, shuffle, type Card } from '@/game/decks'
import { rotate } from '@/game/rules'
import type { Player } from '@/game/view'
import { finalResult, summarize } from './summary'
import type { GameDoc, Input, Summary } from './types'

/** 'auto' advances answer/guess only when every expected input exists in the transaction. */
export type Command = 'start' | 'next' | 'skip' | 'finish' | 'auto'

/** Retries, duplicate taps and a second WebView must never advance a later step. */
async function current(tx: Transaction, root: DocumentReference, expected: GameDoc) {
    const g = (await tx.get(root)).data() as GameDoc | undefined
    if (
        g &&
        g.round === expected.round &&
        g.phase === expected.phase &&
        g.phaseStartedAt.isEqual(expected.phaseStartedAt)
    )
        return g
}

function handFrom(cards: Card[], g: GameDoc) {
    if (g.phase === 'lobby') return shuffle(cards, g.roundCount)
    const byId = new Map(cards.map((c) => [c.id, c]))
    return g.itemIds.map((id) => {
        const card = byId.get(id)
        if (!card) throw new Error('Unknown item')
        return card
    })
}

export async function advance(
    root: DocumentReference,
    expected: GameDoc,
    roster: Player[],
    history: Summary[],
    command: Command,
): Promise<boolean> {
    const deckCards = await deck(expected.game, 'it', expected.spicy, expected.spicyOnly ?? false)
    return runTransaction(root.firestore, async (tx) => {
        const g = await current(tx, root, expected)
        if (!g || g.phase === 'ended' || (g.phase === 'lobby') !== (command === 'start')) return false
        const ending = command === 'finish' || g.endRequested
        const transition = (phase: GameDoc['phase'], changes: Partial<GameDoc> = {}) => {
            tx.update(root, {
                ...changes,
                phase,
                phaseStartedAt: serverTimestamp(),
                voted: [],
                ...(ending && !g.endRequested ? { endRequested: true } : {}),
            })
            return true
        }

        switch (g.phase) {
            case 'lobby': {
                const claims = await tx.get(doc(root, 'lobby/claims'))
                if (!Object.keys(claims.data()?.byUid ?? {}).length) return false
                const cards = handFrom(deckCards, g)
                return transition('answer', {
                    round: 1,
                    itemIds: cards.map((c) => c.id),
                    optionCount: cards[0].options.length,
                })
            }
            case 'answer': {
                if (history.length !== g.round - 1) return false
                const ids = roster.map((p) => p.id).sort()
                // Include missing answers: a concurrent arrival must invalidate this read set.
                const votes = await Promise.all(
                    ids.map((id) => tx.get(doc(root, 'rounds', String(g.round), 'answers', id))),
                )
                if (command === 'auto' && !votes.every((s) => s.exists())) return false
                if (command === 'next' || command === 'auto') {
                    const eligible = votes.filter((s) => s.exists()).map((s) => s.id)
                    const protagonistId = rotate(
                        ids,
                        history.map((s) => s.protagonistId ?? ''),
                        eligible,
                    )
                    if (protagonistId) return transition('guess', { protagonistId })
                }
                return transition('reveal')
            }
            case 'guess': {
                const ids = roster.map((p) => p.id).filter((id) => id !== g.protagonistId)
                // Read every expected guess, missing ones too: a vote in flight forces a retry,
                // so the reveal never freezes the round before a confirmed vote is in.
                const votes = await Promise.all(
                    ids.sort().map((id) => tx.get(doc(root, 'rounds', String(g.round), 'guesses', id))),
                )
                if (command === 'auto' && !votes.every((s) => s.exists())) return false
                return transition('reveal', { guessStartedAt: g.phaseStartedAt })
            }
            case 'reveal':
            case 'leaderboard': {
                if (history.length !== g.round) return false
                if (ending || g.round === g.roundCount) {
                    const final = finalResult(roster, history, handFrom(deckCards, g))
                    tx.set(doc(root, 'results/final'), { ...final, endedAt: serverTimestamp() })
                    return transition('ended')
                }
                if (g.phase === 'reveal' && g.round % 3 === 0) return transition('leaderboard')
                return transition('answer', {
                    round: g.round + 1,
                    optionCount: handFrom(deckCards, g)[g.round].options.length,
                    protagonistId: null,
                    guessStartedAt: null,
                })
            }
        }
    })
}

function same(a: readonly string[], b: readonly string[]) {
    return a.length === b.length && a.every((id, i) => id === b[i])
}

/**
 * Publish who already voted in the current answer/guess, never the values. Touches only `voted`
 * and only while round, phase and phaseStartedAt are unchanged. Resolves false when nothing changed.
 */
export async function recordVoted(
    root: DocumentReference,
    expected: GameDoc,
    voted: string[],
): Promise<boolean> {
    const sorted = [...voted].sort()
    return runTransaction(root.firestore, async (tx) => {
        const g = await current(tx, root, expected)
        if (!g || (g.phase !== 'answer' && g.phase !== 'guess')) return false
        if (same(Array.isArray(g.voted) ? g.voted : [], sorted)) return false
        tx.update(root, { voted: sorted })
        return true
    })
}

async function inputs(round: DocumentReference, kind: 'answers' | 'guesses') {
    const snapshot = await getDocsFromServer(collection(round, kind))
    return Object.fromEntries(snapshot.docs.map((d) => [d.id, d.data() as Input]))
}

/** Publish separately. The summary must already exist when the next transition commits. */
export async function publish(
    root: DocumentReference,
    expected: GameDoc,
    roster: Player[],
    history: Summary[],
): Promise<void> {
    const deckCards = await deck(expected.game, 'it', expected.spicy, expected.spicyOnly ?? false)
    // Even a server query can include a local overlay for a late host vote awaiting rejection.
    await waitForPendingWrites(root.firestore)
    return runTransaction(root.firestore, async (tx) => {
        const g = await current(tx, root, expected)
        if (!g || g.phase !== 'reveal' || history.length !== g.round - 1) return
        const round = doc(root, 'rounds', String(g.round))
        if ((await tx.get(round)).exists()) return
        // At reveal the rules freeze both collections. Ignore potentially incomplete listener state.
        const [answers, guesses] = await Promise.all([
            inputs(round, 'answers'),
            inputs(round, 'guesses'),
        ])
        const summary = summarize(
            handFrom(deckCards, g)[g.round - 1],
            roster.map((p) => p.id),
            history.at(-1),
            g.protagonistId,
            g.guessStartedAt,
            answers,
            guesses,
        )
        tx.set(round, summary)
    })
}
