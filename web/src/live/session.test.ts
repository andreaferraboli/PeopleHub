import { Timestamp, type DocumentReference, type Firestore } from 'firebase/firestore'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { GameView } from '@/game/view'

const firestoreMocks = vi.hoisted(() => ({
    onSnapshot: vi.fn(),
    getDocFromServer: vi.fn(),
    setDoc: vi.fn(),
    doc: vi.fn((...parts: unknown[]) => ({
        id: String(parts.at(-1) ?? 'doc'),
        path: parts
            .map((p) => (typeof p === 'string' ? p : ((p as { path?: string })?.path ?? '')))
            .join('/'),
    })),
    collection: vi.fn((ref: { path?: string }, name: string) => ({
        path: `${ref?.path ?? ''}/${name}`,
    })),
    serverTimestamp: vi.fn(() => 'SERVER_TS'),
}))

const controllerMocks = vi.hoisted(() => ({
    advance: vi.fn(),
    publish: vi.fn(),
    recordVoted: vi.fn(),
}))

vi.mock('firebase/firestore', async (importOriginal) => {
    const actual = await importOriginal<typeof import('firebase/firestore')>()
    return {
        ...actual,
        onSnapshot: firestoreMocks.onSnapshot,
        getDocFromServer: firestoreMocks.getDocFromServer,
        setDoc: firestoreMocks.setDoc,
        doc: firestoreMocks.doc,
        collection: firestoreMocks.collection,
        serverTimestamp: firestoreMocks.serverTimestamp,
    }
})

vi.mock('./controller', () => ({
    advance: controllerMocks.advance,
    publish: controllerMocks.publish,
    recordVoted: controllerMocks.recordVoted,
}))

import { failure, isTransient, resolveGame, Unavailable } from './lobby'
import { Session, type Bridge } from './session'
import type { GameDoc } from './types'

const confirmedMeta = { fromCache: false, hasPendingWrites: false }
const makeRoot = () => ({ id: 'game-1', path: 'groupGames/game-1' }) as unknown as DocumentReference

function makeGameDoc(overrides: Partial<GameDoc> = {}): GameDoc {
    const now = Date.now()
    return {
        ownerUid: 'andrea',
        controllerUid: 'ctrl-1',
        code: 'AB23XY',
        game: 'questo_quello',
        roundCount: 3,
        spicy: false,
        openJoin: true,
        createdAt: Timestamp.fromMillis(now - 60_000),
        expireAt: Timestamp.fromMillis(now + 3_600_000),
        phase: 'answer',
        phaseStartedAt: Timestamp.fromMillis(now),
        round: 1,
        itemIds: ['qq-001', 'qq-146', 'qq-003'],
        optionCount: 2,
        protagonistId: null,
        guessStartedAt: null,
        endRequested: false,
        ...overrides,
    }
}

function makeBridge(): Bridge {
    return { onReady: vi.fn(), onEnded: vi.fn(), close: vi.fn() }
}

function makeDocSnap(data: unknown, exists = true) {
    return {
        metadata: confirmedMeta,
        exists: () => exists,
        data: () => (exists ? data : undefined),
    }
}

describe('lobby error mapping and transient classification', () => {
    beforeEach(() => {
        vi.clearAllMocks()
    })

    it('maps permission-denied to expired only in resolveGame and to error elsewhere', async () => {
        expect(failure({ code: 'permission-denied' })).toBe('error')
        expect(failure({ code: 'not-found' })).toBe('expired')
        expect(failure({ code: 'unavailable' })).toBe('offline')
        expect(failure(new Unavailable('expired'))).toBe('expired')

        firestoreMocks.getDocFromServer.mockRejectedValueOnce({ code: 'permission-denied' })
        const err = await resolveGame({} as Firestore, 'AB23XY').catch((e: unknown) => e)
        expect(err).toBeInstanceOf(Unavailable)
        expect(failure(err)).toBe('expired')

        firestoreMocks.getDocFromServer.mockRejectedValueOnce({ code: 'unavailable' })
        const netErr = await resolveGame({} as Firestore, 'AB23XY').catch((e: unknown) => e)
        expect(failure(netErr)).toBe('offline')
    })

    it('distinguishes transient errors from definitive errors', () => {
        for (const err of [
            { code: 'unavailable' },
            { code: 'aborted' },
            { code: 'deadline-exceeded' },
            { code: 'auth/network-request-failed' },
            new TypeError('Failed to fetch'),
            new Error('submit timeout'),
        ]) {
            expect(isTransient(err)).toBe(true)
        }
        for (const err of [
            { code: 'permission-denied' },
            { code: 'invalid-argument' },
            new Unavailable('expired'),
            new Unavailable('session'),
        ]) {
            expect(isTransient(err)).toBe(false)
        }
    })
})

describe('Session transient retries, reveal gating, and offline submit', () => {
    beforeEach(() => {
        vi.useFakeTimers()
        vi.clearAllMocks()
    })

    afterEach(() => {
        vi.useRealTimers()
    })

    it('retries root listener on transient errors with backoff and fails only on definitive errors', async () => {
        const rootCallbacks: Array<{
            next: (snap: ReturnType<typeof makeDocSnap>) => void
            error: (err: unknown) => void
        }> = []
        firestoreMocks.onSnapshot.mockImplementation((ref, _opts, next, error) => {
            if ((ref as { path: string }).path === 'groupGames/game-1') {
                rootCallbacks.push({ next, error })
            }
            return vi.fn()
        })

        const errors: string[] = []
        const delays: number[] = []
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid: 'ctrl-1',
            bridge: makeBridge(),
            render: () => {},
            error: (issue) => errors.push(issue),
            backoff: (attempt) => {
                const ms = 100 * 2 ** attempt
                delays.push(ms)
                return ms
            },
        })
        const stop = session.start()

        expect(rootCallbacks).toHaveLength(1)
        rootCallbacks[0].error({ code: 'unavailable' })
        expect(errors).toEqual([])
        expect(delays).toEqual([100])

        await vi.advanceTimersByTimeAsync(99)
        expect(rootCallbacks).toHaveLength(1)
        await vi.advanceTimersByTimeAsync(1)
        expect(rootCallbacks).toHaveLength(2)

        rootCallbacks[1].error({ code: 'deadline-exceeded' })
        expect(errors).toEqual([])
        expect(delays).toEqual([100, 200])

        await vi.advanceTimersByTimeAsync(200)
        expect(rootCallbacks).toHaveLength(3)

        // Definitive error stops the session and reports 'error' (not 'expired').
        rootCallbacks[2].error({ code: 'permission-denied' })
        expect(errors).toEqual(['error'])
        stop()
    })

    it('retries advance() with backoff on transient errors without failing the session', async () => {
        const listeners = new Map<
            string,
            { next: (snap: unknown) => void; error: (err: unknown) => void }
        >()
        firestoreMocks.onSnapshot.mockImplementation((ref, _opts, next, error) => {
            listeners.set((ref as { path: string }).path, { next, error })
            return vi.fn()
        })
        firestoreMocks.getDocFromServer.mockImplementation(async (ref: { path: string }) => {
            if (ref.path.endsWith('/lobby/claims')) return makeDocSnap({ byUid: { u1: 'p01' } })
            if (ref.path.endsWith('/players/p01')) return makeDocSnap({ name: 'Ali', uid: 'u1' })
            return makeDocSnap(undefined, false)
        })
        controllerMocks.advance
            .mockRejectedValueOnce({ code: 'aborted' })
            .mockRejectedValueOnce({ code: 'unavailable' })
            .mockResolvedValueOnce(true)

        const errors: string[] = []
        let latestView: GameView | null = null
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid: 'ctrl-1',
            bridge: makeBridge(),
            render: (v) => {
                latestView = v
            },
            error: (issue) => errors.push(issue),
            backoff: (attempt) => 100 * 2 ** attempt,
        })
        const stop = session.start()

        const game = makeGameDoc({ phase: 'answer', round: 1 })
        listeners.get('groupGames/game-1')!.next(makeDocSnap(game))
        await vi.waitFor(() => expect(listeners.has('groupGames/game-1/rounds/1/answers')).toBe(true))

        // Deliver initial empty answers so view renders.
        listeners.get('groupGames/game-1/rounds/1/answers')!.next({
            metadata: confirmedMeta,
            docs: [],
        })
        expect(latestView).not.toBeNull()

        // Host presses skip -> 1st call fails with 'aborted', 2nd with 'unavailable', 3rd succeeds.
        session.send({ type: 'skip' }, latestView!)
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(1)
        expect(errors).toEqual([])

        await vi.advanceTimersByTimeAsync(100)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(2)
        expect(errors).toEqual([])

        await vi.advanceTimersByTimeAsync(200)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(3)
        expect(errors).toEqual([])

        stop()
    })

    it('retries publish() on transient error in reveal and advances only on the host Avanti after the summary', async () => {
        const listeners = new Map<
            string,
            { next: (snap: unknown) => void; error: (err: unknown) => void }
        >()
        firestoreMocks.onSnapshot.mockImplementation((ref, _opts, next, error) => {
            listeners.set((ref as { path: string }).path, { next, error })
            return vi.fn()
        })
        firestoreMocks.getDocFromServer.mockImplementation(async (ref: { path: string }) => {
            if (ref.path.endsWith('/lobby/claims')) return makeDocSnap({ byUid: { u1: 'p01' } })
            if (ref.path.endsWith('/players/p01')) return makeDocSnap({ name: 'Ali', uid: 'u1' })
            return makeDocSnap(undefined, false)
        })
        controllerMocks.publish
            .mockRejectedValueOnce({ code: 'unavailable' })
            .mockResolvedValueOnce(undefined)
        controllerMocks.advance.mockResolvedValue(true)

        const errors: string[] = []
        let latestView: GameView | null = null
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid: 'ctrl-1',
            bridge: makeBridge(),
            render: (v) => {
                latestView = v
            },
            error: (issue) => errors.push(issue),
            backoff: (attempt) => 100 * 2 ** attempt,
        })
        const stop = session.start()

        // Enter a reveal started long ago, before summary exists.
        const expiredReveal = makeGameDoc({
            phase: 'reveal',
            round: 1,
            phaseStartedAt: Timestamp.fromMillis(Date.now() - 10_000),
        })
        listeners.get('groupGames/game-1')!.next(makeDocSnap(expiredReveal))
        await vi.waitFor(() => expect(listeners.has('groupGames/game-1/rounds/1')).toBe(true))

        // Summary does not exist yet -> publish runs and fails transiently once.
        listeners.get('groupGames/game-1/rounds/1')!.next(makeDocSnap(undefined, false))
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.publish).toHaveBeenCalledTimes(1)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(0)
        expect(errors).toEqual([])

        // Time passes while summary is still absent -> advance MUST NOT be called.
        await vi.advanceTimersByTimeAsync(450)
        expect(controllerMocks.publish).toHaveBeenCalledTimes(2)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(0)
        expect(errors).toEqual([])

        // Now the published summary arrives -> advance is called once.
        const summary = {
            itemId: 'qq-001',
            protagonistId: null,
            answers: {},
            guesses: {},
            scores: {
                host: { delta: 0, total: 0, streak: 0 },
                p01: { delta: 0, total: 0, streak: 0 },
            },
        }
        listeners.get('groupGames/game-1')!.next(makeDocSnap(expiredReveal))
        listeners.get('groupGames/game-1/rounds/1')!.next(makeDocSnap(summary, true))
        // No phase duration: the reveal stays until the host presses Avanti.
        await vi.advanceTimersByTimeAsync(120_000)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(0)
        expect((latestView as GameView | null)?.phase).toBe('reveal')
        session.send({ type: 'next' }, latestView!)
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(1)
        expect(controllerMocks.advance.mock.calls[0][4]).toBe('next')
        expect(errors).toEqual([])

        stop()
    })

    it('unblocks busy with a clear error notice when vote submission hangs offline', async () => {
        const listeners = new Map<
            string,
            { next: (snap: unknown) => void; error: (err: unknown) => void }
        >()
        firestoreMocks.onSnapshot.mockImplementation((ref, _opts, next, error) => {
            listeners.set((ref as { path: string }).path, { next, error })
            return vi.fn()
        })
        firestoreMocks.getDocFromServer.mockImplementation(async (ref: { path: string }) => {
            if (ref.path.endsWith('/lobby/claims')) return makeDocSnap({ byUid: { u1: 'p01' } })
            if (ref.path.endsWith('/players/p01')) return makeDocSnap({ name: 'Ali', uid: 'u1' })
            throw { code: 'unavailable' }
        })
        // Simulate Firestore offline queued write: Promise never settles.
        firestoreMocks.setDoc.mockImplementation(() => new Promise(() => {}))

        const errors: string[] = []
        let latestView: GameView | null = null
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid: 'u1',
            render: (v) => {
                latestView = v
            },
            error: (issue) => errors.push(issue),
            submitTimeoutMs: 500,
        })
        const stop = session.start()

        const game = makeGameDoc({ phase: 'answer', round: 1 })
        listeners.get('groupGames/game-1')!.next(makeDocSnap(game))
        await vi.waitFor(() =>
            expect(listeners.has('groupGames/game-1/rounds/1/answers/p01')).toBe(true),
        )
        listeners.get('groupGames/game-1/rounds/1/answers/p01')!.next(makeDocSnap(undefined, false))
        expect(latestView).not.toBeNull()

        session.send({ type: 'vote', phase: 'answer', index: 0, code: 'a' }, latestView!)
        expect(latestView!.busy).toBe(true)

        await vi.advanceTimersByTimeAsync(500)
        expect(latestView!.busy).toBe(false)
        expect(latestView!.notice).toBe('failed')
        expect(errors).toEqual([])

        // Player can retry voting once online again.
        const voteAt = Timestamp.fromMillis(Date.now())
        firestoreMocks.setDoc.mockResolvedValueOnce(undefined)
        firestoreMocks.getDocFromServer.mockResolvedValueOnce(
            makeDocSnap({ value: 'a', at: voteAt }, true),
        )
        session.send({ type: 'vote', phase: 'answer', index: 0, code: 'a' }, latestView!)
        await vi.advanceTimersByTimeAsync(0)
        expect(latestView!.busy).toBe(false)
        expect(latestView!.notice).toBeUndefined()
        expect(errors).toEqual([])

        stop()
    })

    it('reports late notice when vote is rejected by deadline and absent on server', async () => {
        const listeners = new Map<
            string,
            { next: (snap: unknown) => void; error: (err: unknown) => void }
        >()
        firestoreMocks.onSnapshot.mockImplementation((ref, _opts, next, error) => {
            listeners.set((ref as { path: string }).path, { next, error })
            return vi.fn()
        })
        firestoreMocks.getDocFromServer.mockImplementation(async (ref: { path: string }) => {
            if (ref.path.endsWith('/lobby/claims')) return makeDocSnap({ byUid: { u1: 'p01' } })
            if (ref.path.endsWith('/players/p01')) return makeDocSnap({ name: 'Ali', uid: 'u1' })
            return makeDocSnap(undefined, false)
        })
        firestoreMocks.setDoc.mockRejectedValueOnce({ code: 'permission-denied' })

        const errors: string[] = []
        let latestView: GameView | null = null
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid: 'u1',
            render: (v) => {
                latestView = v
            },
            error: (issue) => errors.push(issue),
            submitTimeoutMs: 500,
        })
        const stop = session.start()

        listeners.get('groupGames/game-1')!.next(makeDocSnap(makeGameDoc({ phase: 'answer', round: 1 })))
        await vi.waitFor(() =>
            expect(listeners.has('groupGames/game-1/rounds/1/answers/p01')).toBe(true),
        )
        listeners.get('groupGames/game-1/rounds/1/answers/p01')!.next(makeDocSnap(undefined, false))

        session.send({ type: 'vote', phase: 'answer', index: 0, code: 'a' }, latestView!)
        await vi.advanceTimersByTimeAsync(0)
        expect(latestView!.busy).toBe(false)
        expect(latestView!.notice).toBe('late')
        expect(errors).toEqual([])

        stop()
    })
})

describe('Session voting without timers, voted mirror and rematch', () => {
    type Listener = { next: (snap: unknown) => void; error: (err: unknown) => void }
    let listeners: Map<string, Listener>
    const rootPath = 'groupGames/game-1'
    const inputsSnap = (ids: string[]) => ({
        metadata: confirmedMeta,
        docs: ids.map((id) => ({ id, data: () => ({ value: 'a', at: Timestamp.now() }) })),
    })

    beforeEach(() => {
        vi.useFakeTimers()
        vi.clearAllMocks()
        listeners = new Map()
        firestoreMocks.onSnapshot.mockImplementation((ref, _opts, next, error) => {
            listeners.set((ref as { path: string }).path, { next, error })
            return vi.fn()
        })
        firestoreMocks.getDocFromServer.mockImplementation(async (ref: { path: string }) => {
            if (ref.path.endsWith('/lobby/claims'))
                return makeDocSnap({ byUid: { u1: 'p01', u2: 'p02' } })
            if (ref.path.endsWith('/players/p01')) return makeDocSnap({ name: 'Ali', uid: 'u1' })
            if (ref.path.endsWith('/players/p02')) return makeDocSnap({ name: 'Bea', uid: 'u2' })
            return makeDocSnap(undefined, false)
        })
        controllerMocks.advance.mockResolvedValue(true)
        controllerMocks.recordVoted.mockResolvedValue(true)
    })

    afterEach(() => {
        vi.useRealTimers()
    })

    function open(uid: string, bridge?: Bridge) {
        const state = { view: null as GameView | null, errors: [] as string[] }
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid,
            bridge,
            render: (v) => {
                state.view = v
            },
            error: (issue) => state.errors.push(issue),
        })
        const stop = session.start()
        return { session, stop, state }
    }

    it('mirrors confirmed inputs into G.voted and advances answer only when everyone answered', async () => {
        const { stop, state } = open('ctrl-1', makeBridge())
        const game = makeGameDoc({ phase: 'answer', round: 1 })
        listeners.get(rootPath)!.next(makeDocSnap(game))
        await vi.waitFor(() => expect(listeners.has(`${rootPath}/rounds/1/answers`)).toBe(true))
        const answers = listeners.get(`${rootPath}/rounds/1/answers`)!

        answers.next(inputsSnap(['p02', 'host']))
        expect(state.view!.voted).toEqual(['host', 'p02'])
        expect(controllerMocks.recordVoted).toHaveBeenCalledTimes(1)
        expect(controllerMocks.recordVoted.mock.calls[0][2]).toEqual(['host', 'p02'])
        await vi.advanceTimersByTimeAsync(0)
        // The same set is not written twice.
        answers.next(inputsSnap(['p02', 'host']))
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.recordVoted).toHaveBeenCalledTimes(1)
        // A minute later nothing advanced by time.
        await vi.advanceTimersByTimeAsync(60_000)
        expect(controllerMocks.advance).not.toHaveBeenCalled()

        answers.next(inputsSnap(['p02', 'host', 'p01']))
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(1)
        expect(controllerMocks.advance.mock.calls[0][4]).toBe('auto')
        expect(state.errors).toEqual([])
        stop()
    })

    it('advances guess when everyone but the protagonist guessed', async () => {
        const { stop, state } = open('ctrl-1', makeBridge())
        listeners
            .get(rootPath)!
            .next(makeDocSnap(makeGameDoc({ phase: 'guess', round: 1, protagonistId: 'p01' })))
        await vi.waitFor(() => expect(listeners.has(`${rootPath}/rounds/1/guesses`)).toBe(true))
        const guesses = listeners.get(`${rootPath}/rounds/1/guesses`)!
        guesses.next(inputsSnap(['host']))
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).not.toHaveBeenCalled()
        expect(state.view!.voted).toEqual(['host'])
        guesses.next(inputsSnap(['host', 'p02']))
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(1)
        expect(controllerMocks.advance.mock.calls[0][4]).toBe('auto')
        stop()
    })

    it('shows guests who voted from G.voted, never the values, and their own vote at once', async () => {
        const { session, stop, state } = open('u1')
        const game = makeGameDoc({ phase: 'answer', round: 1 })
        listeners.get(rootPath)!.next(makeDocSnap(game))
        await vi.waitFor(() => expect(listeners.has(`${rootPath}/rounds/1/answers/p01`)).toBe(true))
        listeners.get(`${rootPath}/rounds/1/answers/p01`)!.next(makeDocSnap(undefined, false))
        expect(state.view!.voted).toEqual([])

        // Same step, only voted changed: the step is not recreated, the view updates.
        const subscriptions = firestoreMocks.onSnapshot.mock.calls.length
        listeners.get(rootPath)!.next(makeDocSnap({ ...game, voted: ['p02', 'host', 'ghost'] }))
        expect(state.view!.voted).toEqual(['host', 'p02'])
        expect(state.view!.round.answers).toEqual({})
        expect(firestoreMocks.onSnapshot.mock.calls.length).toBe(subscriptions)

        firestoreMocks.setDoc.mockResolvedValueOnce(undefined)
        firestoreMocks.getDocFromServer.mockResolvedValueOnce(
            makeDocSnap({ value: 'b', at: Timestamp.now() }, true),
        )
        session.send({ type: 'vote', phase: 'answer', index: 0, code: 'b' }, state.view!)
        await vi.advanceTimersByTimeAsync(0)
        expect(state.view!.voted).toEqual(['host', 'p01', 'p02'])
        expect(controllerMocks.recordVoted).not.toHaveBeenCalled()
        expect(controllerMocks.advance).not.toHaveBeenCalled()
        stop()
    })

    async function finale(uid: string, bridge?: Bridge) {
        const { deck } = await import('@/game/decks')
        const { finalResult, summarize } = await import('./summary')
        const game = makeGameDoc({ phase: 'ended', round: 3 })
        const all = await deck('questo_quello', 'it')
        const cards = game.itemIds.map((id) => all.find((c) => c.id === id)!)
        const roster = [
            { id: 'host', name: 'Andrea' },
            { id: 'p01', name: 'Ali' },
            { id: 'p02', name: 'Bea' },
        ]
        const ids = roster.map((p) => p.id)
        const history: ReturnType<typeof summarize>[] = []
        for (const card of cards) history.push(summarize(card, ids, history.at(-1), null, null, {}, {}))
        const final = { ...finalResult(roster, history, cards), endedAt: game.phaseStartedAt }
        firestoreMocks.getDocFromServer.mockImplementation(async (ref: { path: string }) => {
            if (ref.path.endsWith('/lobby/claims'))
                return makeDocSnap({ byUid: { u1: 'p01', u2: 'p02' } })
            if (ref.path.endsWith('/players/p01')) return makeDocSnap({ name: 'Ali', uid: 'u1' })
            if (ref.path.endsWith('/players/p02')) return makeDocSnap({ name: 'Bea', uid: 'u2' })
            if (ref.path.endsWith('/results/final')) return makeDocSnap(final)
            return makeDocSnap(undefined, false)
        })
        const opened = open(uid, bridge)
        listeners.get(rootPath)!.next(makeDocSnap(game))
        await vi.waitFor(() => expect(opened.state.view?.phase).toBe('podium'))
        return { ...opened, game }
    }

    it('lets guests follow G.next after ended and ignores the room disappearing', async () => {
        const { stop, state, game, session } = await finale('u1')
        expect(state.view!.next).toBeUndefined()
        expect(state.view!.canRematch).toBeUndefined()
        const root = listeners.get(rootPath)!
        // Invalid announcements are ignored.
        root.next(makeDocSnap({ ...game, next: { gameId: 'x', code: 'bad' } }))
        root.next(makeDocSnap({ ...game, next: { gameId: 7, code: 'CD34ZW' } }))
        expect(state.view!.next).toBeUndefined()
        session.send({ type: 'next' }, state.view!)
        expect(state.view!.phase).toBe('wrapped')
        root.next(makeDocSnap({ ...game, next: { gameId: 'new-game', code: 'CD34ZW' } }))
        expect(state.view!.next).toBe('CD34ZW')
        expect(state.view!.phase).toBe('wrapped')
        // Cleanup and errors after ended never drop the stories.
        root.next(makeDocSnap(undefined, false))
        root.error({ code: 'permission-denied' })
        await vi.advanceTimersByTimeAsync(10_000)
        expect(state.errors).toEqual([])
        expect(state.view!.next).toBe('CD34ZW')
        stop()
    })

    it('offers the rematch to the regia only when the bridge exposes it', async () => {
        const plain = await finale('ctrl-1', makeBridge())
        expect(plain.state.view!.canRematch).toBe(false)
        plain.stop()
        const withRematch = await finale('ctrl-1', { ...makeBridge(), rematch: vi.fn() })
        expect(withRematch.state.view!.canRematch).toBe(true)
        expect(withRematch.state.view!.next).toBeUndefined()
        withRematch.stop()
    })
})

describe('Session in a test session (bots)', () => {
    type Listener = { next: (snap: unknown) => void; error: (err: unknown) => void }
    let listeners: Map<string, Listener>
    const rootPath = 'groupGames/game-1'
    const playersSnap = (seats: [string, string, string | null][]) => ({
        metadata: confirmedMeta,
        docs: seats.map(([id, name, uid]) => ({ id, data: () => ({ name, uid }) })),
    })

    beforeEach(() => {
        vi.useFakeTimers()
        vi.clearAllMocks()
        listeners = new Map()
        firestoreMocks.onSnapshot.mockImplementation((ref, _opts, next, error) => {
            listeners.set((ref as { path: string }).path, { next, error })
            return vi.fn()
        })
        controllerMocks.advance.mockResolvedValue(true)
    })
    afterEach(() => vi.useRealTimers())

    function open(uid: string, bridge?: Bridge) {
        const state = { view: null as GameView | null }
        const crew = { observe: vi.fn(), stop: vi.fn() }
        const bots = vi.fn(() => crew)
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid,
            bridge,
            bots: bridge ? bots : undefined,
            render: (v) => {
                state.view = v
            },
            error: () => {},
        })
        const stop = session.start()
        return { stop, state, crew, bots, session }
    }
    const lobby = (overrides: Partial<GameDoc> = {}) =>
        makeGameDoc({ phase: 'lobby', round: 0, itemIds: [], optionCount: 0, testBots: 2, ...overrides })

    it('auto-starts once every bot seat is claimed and a human tester joined', async () => {
        const { stop, state, crew, bots } = open('ctrl-1', makeBridge())
        listeners.get(rootPath)!.next(makeDocSnap(lobby()))
        expect(bots).toHaveBeenCalledWith(2)
        expect(crew.observe).toHaveBeenCalledTimes(1)
        await vi.waitFor(() => expect(listeners.has(`${rootPath}/players`)).toBe(true))
        const players = listeners.get(`${rootPath}/players`)!
        players.next(
            playersSnap([
                ['p01', 'Bot Ada', 'b1'],
                ['p02', 'Bot Bruno', null],
                ['p03', 'Lollo', 'u3'],
            ]),
        )
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).not.toHaveBeenCalled()
        expect(state.view!.test).toBe(true)
        expect(state.view!.bots).toEqual(['p01', 'p02'])
        players.next(
            playersSnap([
                ['p01', 'Bot Ada', 'b1'],
                ['p02', 'Bot Bruno', 'b2'],
                ['p03', 'Lollo', 'u3'],
            ]),
        )
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(1)
        expect(controllerMocks.advance.mock.calls[0][4]).toBe('start')
        stop()
        expect(crew.stop).toHaveBeenCalled()
    })

    it('waits in the lobby with bots only, so a late tester can still join, until Avvia', async () => {
        const { stop, state, session } = open('ctrl-1', makeBridge())
        listeners.get(rootPath)!.next(makeDocSnap(lobby()))
        await vi.waitFor(() => expect(listeners.has(`${rootPath}/players`)).toBe(true))
        listeners.get(`${rootPath}/players`)!.next(
            playersSnap([
                ['p01', 'Bot Ada', 'b1'],
                ['p02', 'Bot Bruno', 'b2'],
            ]),
        )
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).not.toHaveBeenCalled()
        expect(state.view!.phase).toBe('lobby')
        expect(state.view!.joined).toEqual(['host', 'p01', 'p02'])
        // The regia's manual Avvia still starts with no human guest.
        session.send({ type: 'start' }, state.view!)
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(1)
        expect(controllerMocks.advance.mock.calls[0][4]).toBe('start')
        stop()
    })

    it('hides free bot seats from a guest and never runs bots outside the regia', async () => {
        const { stop, state, bots } = open('u9')
        listeners.get(rootPath)!.next(makeDocSnap(lobby()))
        expect(bots).not.toHaveBeenCalled()
        await vi.waitFor(() => expect(listeners.has(`${rootPath}/players`)).toBe(true))
        listeners.get(`${rootPath}/players`)!.next(
            playersSnap([
                ['p01', 'Bot Ada', 'b1'],
                ['p02', 'Bot Bruno', null],
            ]),
        )
        expect(state.view!.phase).toBe('names')
        expect(state.view!.players.map((p) => p.id)).toEqual(['host', 'p01'])
        expect(state.view!.joined).toEqual(['host', 'p01'])
        expect(controllerMocks.advance).not.toHaveBeenCalled()
        stop()
    })

    it('keeps the normal lobby rules without testBots', async () => {
        const { stop, bots } = open('ctrl-1', makeBridge())
        listeners.get(rootPath)!.next(makeDocSnap(lobby({ testBots: undefined })))
        expect(bots).not.toHaveBeenCalled()
        await vi.waitFor(() => expect(listeners.has(`${rootPath}/players`)).toBe(true))
        listeners.get(`${rootPath}/players`)!.next(playersSnap([['p01', 'Ali', null]]))
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).not.toHaveBeenCalled()
        stop()
    })
})
