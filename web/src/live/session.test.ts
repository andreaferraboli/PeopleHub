import { Timestamp, type DocumentReference, type Firestore } from 'firebase/firestore'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import type { GameView } from '@/game/view'

const firestoreMocks = vi.hoisted(() => ({
    onSnapshot: vi.fn(),
    getDocFromServer: vi.fn(),
    setDoc: vi.fn(),
    doc: vi.fn((...parts: unknown[]) => ({
        id: String(parts.at(-1) ?? 'doc'),
        path: parts.map((p) => (typeof p === 'string' ? p : (p as { path?: string })?.path ?? '')).join('/'),
    })),
    collection: vi.fn((ref: { path?: string }, name: string) => ({
        path: `${ref?.path ?? ''}/${name}`,
    })),
    serverTimestamp: vi.fn(() => 'SERVER_TS'),
}))

const controllerMocks = vi.hoisted(() => ({
    advance: vi.fn(),
    publish: vi.fn(),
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
        itemIds: ['qq-001', 'qq-002', 'qq-003'],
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

    it('retries publish() on transient error in reveal and never calls advance() before summary arrives', async () => {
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
        const session = new Session({
            root: makeRoot(),
            code: 'AB23XY',
            lang: 'it',
            uid: 'ctrl-1',
            bridge: makeBridge(),
            render: () => {},
            error: (issue) => errors.push(issue),
            backoff: (attempt) => 100 * 2 ** attempt,
        })
        const stop = session.start()

        // Enter reveal whose 6s timer has ALREADY expired, before summary exists.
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

        // Several 150ms ticks pass while summary is still absent -> advance MUST NOT be called.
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
        listeners.get('groupGames/game-1/rounds/1')!.next(makeDocSnap(summary, true))
        await vi.advanceTimersByTimeAsync(0)
        expect(controllerMocks.advance).toHaveBeenCalledTimes(1)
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
