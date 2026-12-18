import { readFile } from 'node:fs/promises'
import { initializeTestEnvironment, type RulesTestEnvironment } from '@firebase/rules-unit-testing'
import {
    doc,
    getDocFromServer,
    serverTimestamp,
    Timestamp,
    updateDoc,
    writeBatch,
    type Firestore,
} from 'firebase/firestore'
import { afterAll, beforeAll, describe, expect, it, vi } from 'vitest'
import type { Action, GameView, Phase } from '@/game/view'
import { botCrew } from './bot-driver'
import { botSeats, type Crew } from './bots'
import { claim, failure, resolveGame } from './lobby'
import { rememberSeat } from './seat'
import { Session, type Bridge } from './session'
import type { Final } from './types'

const gameId = 'c02dd078-6f02-4c23-bac4-01899a7c4560'
const code = 'AB23XY'
let env: RulesTestEnvironment
function client(uid: string, provider: 'anonymous' | 'google.com' = 'anonymous') {
    // The test SDK returns the compat wrapper, accepted by the modular API.
    return env
        .authenticatedContext(uid, { firebase: { sign_in_provider: provider } })
        .firestore() as unknown as Firestore
}
async function create(owner: Firestore, game: string, roundCount: number, at = { gameId, code }) {
    const root = doc(owner, 'groupGames', at.gameId)
    const expireAt = Timestamp.fromMillis(Date.now() + 86390000)
    await writeBatch(owner)
        .set(root, {
            ownerUid: 'andrea',
            controllerUid: null,
            code: at.code,
            game,
            roundCount,
            spicy: false,
            openJoin: true,
            createdAt: serverTimestamp(),
            expireAt,
            phase: 'lobby',
            phaseStartedAt: serverTimestamp(),
            round: 0,
            itemIds: [],
            optionCount: 0,
            protagonistId: null,
            guessStartedAt: null,
            endRequested: false,
        })
        .set(doc(owner, 'groupCodes', at.code), { gameId: at.gameId, expireAt })
        .commit()
    await writeBatch(owner)
        .set(doc(root, 'lobby/claims'), { byUid: {} })
        .set(doc(root, 'players/p01'), { name: 'Alex', uid: null })
        .set(doc(root, 'players/p02'), { name: 'Alex', uid: null })
        .set(doc(root, 'players/p03'), { name: 'Absent', uid: null })
        .commit()
    return root
}

async function phone(uid: string, bridge?: Bridge, gameCode = code, bots?: (count: number) => Crew) {
    const root = await resolveGame(client(uid), gameCode)
    let view: GameView | null = null
    let failure = ''
    const session = new Session({
        root,
        uid,
        code: gameCode,
        bridge,
        bots,
        lang: bridge ? 'it' : 'en',
        render: (v) => {
            view = v
        },
        error: (e) => {
            failure = e
        },
    })
    const stop = session.start()
    return {
        stop,
        root,
        view: () => view!,
        send: (action: Action) => session.send(action, view!),
        async wait(phase: Phase, index = 0) {
            await vi.waitFor(
                () => {
                    expect(failure).toBe('')
                    expect([uid, view?.phase, view?.index]).toEqual([uid, phase, index])
                },
                { timeout: 12000, interval: 35 },
            )
        },
    }
}

describe.skipIf(!process.env.FIRESTORE_EMULATOR_HOST)(
    'the actual session against Firestore rules',
    () => {
        beforeAll(async () => {
            env = await initializeTestEnvironment({
                projectId: 'demo-peoplehub',
                firestore: {
                    rules: await readFile(new URL('../../../firestore.rules', import.meta.url), 'utf8'),
                },
            })
        }, 30000)
        afterAll(async () => env?.cleanup())
        it.each(['questo_quello', 'priorita'])(
            'plays %s with host and three guests',
            async (game) => {
                await env.clearFirestore()
                const count = game === 'priorita' ? 2 : 4
                const root = await create(client('andrea', 'google.com'), game, count)
                const guests = await Promise.all(['a', 'b', 'c'].map((uid) => phone(uid)))
                const ended = vi.fn()
                const bridge: Bridge = {
                    onReady(id, uid) {
                        expect(id).toBe(gameId)
                        void updateDoc(root, { controllerUid: uid })
                    },
                    onEnded: ended,
                    close: vi.fn(),
                }
                const all = [...guests]
                const wait = (phase: Phase, index = 0) =>
                    Promise.all(all.map((p) => p.wait(phase, index)))
                try {
                    await wait('names')
                    expect(guests[0].view().players[1].name).toContain('01')
                    guests[0].send({ type: 'select', id: 'p01' })
                    guests[1].send({ type: 'select', id: 'p02' })
                    guests[2].send({ type: 'custom' })
                    guests[2].send({ type: 'name', name: ' Lea ' })
                    await wait('lobby')
                    expect(await claim(guests[0].root, 'a', { id: 'p03' })).toBe('p01')
                    expect(guests[2].view().me).toBe('p04')
                    all.unshift(await phone('regia', bridge))
                    const vote = (p: (typeof all)[number], phase: 'answer' | 'guess', index: number) => {
                        const codes =
                            game === 'priorita'
                                ? ['0', phase === 'guess' && p === all[0] ? '2' : '1']
                                : ['a']
                        for (const code of codes) p.send({ type: 'vote', phase, index, code })
                    }
                    for (let i = 0; i < count; i++) {
                        await wait('answer', i)
                        expect(all[0].view().players).toHaveLength(4)
                        if (i === 0) {
                            // The regia mirrors who voted into G.voted; guests see it, not the value.
                            vote(all[0], 'answer', i)
                            await vi.waitFor(
                                () => {
                                    for (const p of all) expect(p.view().voted).toEqual(['host'])
                                },
                                { timeout: 12000, interval: 35 },
                            )
                            expect(all[1].view().round.answers.host).toBeUndefined()
                            for (const p of all.slice(1)) vote(p, 'answer', i)
                        } else for (const p of all) vote(p, 'answer', i)
                        await wait('guess', i)
                        const star = all[i].view().me
                        expect(all[1].view().round.star).toEqual(star)
                        if (i === 1) {
                            all[0].stop()
                            all[0] = await phone('regia', bridge)
                            all[1].stop()
                            all[1] = await phone('a')
                            await wait('guess', i)
                            expect(all[1].view().round.answers.p01?.answer).toBeTruthy()
                        }
                        for (const p of all) if (p.view().me !== star) vote(p, 'guess', i)
                        await wait('reveal', i)
                        expect(all[0].view().scores[star].delta).toBeGreaterThan(0)
                        expect(Object.keys(all[2].view().round.answers)).toHaveLength(4)
                        // Reveal and leaderboard wait for the host's Avanti, never for a timer.
                        await new Promise((resolve) => setTimeout(resolve, 1500))
                        expect(all[1].view().phase).toBe('reveal')
                        all[0].send({ type: 'next' })
                        if (i === 2) {
                            await wait('ranking', i)
                            all[0].send({ type: 'next' })
                        }
                    }
                    await wait('podium', count - 1)
                    expect(ended).toHaveBeenCalledExactlyOnceWith(gameId)
                    const result = (await getDocFromServer(doc(root, 'results/final'))).data() as Final
                    expect(result.players.p01.answers).toHaveLength(count)
                    expect(result.players.p01.answers[1].outcome).toBe(
                        game === 'priorita' ? 'close' : 'match',
                    )
                    expect(result.players.host.answers.every((a) => a.guess === null)).toBe(true)
                    expect(result.players.p04.name).toBe('Lea')
                    expect(result.players.p03).toBeUndefined()
                    expect(result.categories.reduce((n, c) => n + c.guesses, 0)).toEqual(count * 3)
                    // Rematch: the owner announces the new game once, guests pick it up.
                    expect(all[0].view().canRematch).toBe(false)
                    await updateDoc(root, {
                        next: { gameId: 'd13ee189-7f13-4d34-8cd5-12899a7c4561', code: 'CD34ZW' },
                    })
                    await vi.waitFor(
                        () => {
                            for (const p of all.slice(1)) expect(p.view().next).toBe('CD34ZW')
                        },
                        { timeout: 12000, interval: 35 },
                    )
                    for (const p of all) {
                        for (let i = 0; i < 10; i++) p.send({ type: 'next' })
                        expect(p.view().phase).toBe('awards')
                    }
                } finally {
                    all.forEach((p) => p.stop())
                }
            },
            90000,
        )

        it('takes back the remembered slot in the rematch lobby only when it is free', async () => {
            await env.clearFirestore()
            const data = new Map<string, string>()
            vi.stubGlobal('localStorage', {
                getItem: (k: string) => data.get(k) ?? null,
                setItem: (k: string, v: string) => void data.set(k, v),
                removeItem: (k: string) => void data.delete(k),
            })
            const rematch = { gameId: 'd13ee189-7f13-4d34-8cd5-12899a7c4561', code: 'CD34ZW' }
            const root = await create(client('andrea', 'google.com'), 'questo_quello', 2, rematch)
            const seen: ReturnType<typeof phone>[] = []
            try {
                rememberSeat(rematch.code, 'p02')
                const back = await phone('a', undefined, rematch.code)
                seen.push(Promise.resolve(back))
                await back.wait('lobby')
                expect(back.view().me).toBe('p02')
                expect(data.size).toBe(0)
                // The old slot is taken by someone else: the normal choice, no notice.
                expect(await claim(doc(client('z'), root.path), 'z', { id: 'p01' })).toBe('p01')
                rememberSeat(rematch.code, 'p01')
                const late = await phone('b', undefined, rematch.code)
                seen.push(Promise.resolve(late))
                await late.wait('names')
                await new Promise((resolve) => setTimeout(resolve, 500))
                expect(late.view().phase).toBe('names')
                expect(late.view().me).toBe('')
                expect(late.view().notice).toBeUndefined()
            } finally {
                for (const p of await Promise.all(seen)) p.stop()
                vi.unstubAllGlobals()
            }
        }, 30000)

        it('handles skipped rounds, early termination, late joiners, host resume on ended, and missing codes', async () => {
            await env.clearFirestore()
            const missing = await resolveGame(client('guest'), 'ZZZZZZ').catch((e: unknown) => e)
            expect(failure(missing)).toBe('expired')
            const root = await create(client('andrea', 'google.com'), 'piu_meno', 4)
            const g1 = await phone('a')
            const g2 = await phone('b')
            const ended = vi.fn()
            const bridge: Bridge = {
                onReady(id, uid) {
                    expect(id).toBe(gameId)
                    void updateDoc(root, { controllerUid: uid })
                },
                onEnded: ended,
                close: vi.fn(),
            }
            const all = [g1, g2]
            const wait = (phase: Phase, index = 0) => Promise.all(all.map((p) => p.wait(phase, index)))
            let resumedHost: Awaited<ReturnType<typeof phone>> | undefined
            try {
                await wait('names')
                g1.send({ type: 'select', id: 'p01' })
                g2.send({ type: 'select', id: 'p02' })
                await wait('lobby')
                const hostPhone = await phone('regia', bridge)
                all.unshift(hostPhone)
                await wait('answer', 0)

                // Late joiner after start sees "started".
                const lateRoot = await resolveGame(client('late'), code)
                let lateError = ''
                const lateSession = new Session({
                    root: lateRoot,
                    uid: 'late',
                    code,
                    lang: 'it',
                    render: () => {},
                    error: (e) => {
                        lateError = e
                    },
                })
                const stopLate = lateSession.start()
                await vi.waitFor(() => expect(lateError).toBe('started'), { timeout: 6000 })
                stopLate()

                // Round 1: host skips during answer -> reveal with no protagonist and zero answers.
                all[0].send({ type: 'skip' })
                await wait('reveal', 0)
                expect(all[0].view().round.star).toBe('')
                expect(Object.keys(all[0].view().round.answers)).toHaveLength(0)
                all[0].send({ type: 'next' })

                // Round 2: everyone answers, then host finishes early during guess.
                await wait('answer', 1)
                for (const p of all) p.send({ type: 'vote', phase: 'answer', index: 1, code: 'piu' })
                await wait('guess', 1)
                const star = all[0].view().round.star
                for (const p of all) {
                    if (p.view().me !== star)
                        p.send({ type: 'vote', phase: 'guess', index: 1, code: 'indiff' })
                }
                all[0].send({ type: 'finish' })

                // Should publish round 2 summary and immediately conclude into podium.
                await wait('podium', 1)
                expect(ended).toHaveBeenCalledTimes(1)
                const final = (await getDocFromServer(doc(root, 'results/final'))).data() as Final
                expect(final.game).toBe('piu_meno')
                expect(Object.keys(final.players).sort()).toEqual(['host', 'p01', 'p02'])
                expect(final.players.p01.answers).toHaveLength(1)
                expect(final.players.p01.answers[0].round).toBe(2)

                // Host reloads after ended -> onEnded fires again and final stays readable.
                all[0].stop()
                resumedHost = await phone('regia', bridge)
                await resumedHost.wait('podium', 1)
                expect(ended).toHaveBeenCalledTimes(2)
                expect(resumedHost.view().recap).toBeTruthy()
            } finally {
                all.forEach((p) => p.stop())
                resumedHost?.stop()
            }
        }, 90000)

        it('plays a test session where three bots answer and guess by themselves', async () => {
            await env.clearFirestore()
            const owner = client('andrea', 'google.com')
            const root = doc(owner, 'groupGames', gameId)
            const expireAt = Timestamp.fromMillis(Date.now() + 86390000)
            await writeBatch(owner)
                .set(root, {
                    ownerUid: 'andrea',
                    controllerUid: null,
                    code,
                    game: 'indizi',
                    roundCount: 2,
                    spicy: false,
                    openJoin: true,
                    createdAt: serverTimestamp(),
                    expireAt,
                    phase: 'lobby',
                    phaseStartedAt: serverTimestamp(),
                    round: 0,
                    itemIds: [],
                    optionCount: 0,
                    protagonistId: null,
                    guessStartedAt: null,
                    endRequested: false,
                    testBots: 3,
                })
                .set(doc(owner, 'groupCodes', code), { gameId, expireAt })
                .commit()
            const seats = writeBatch(owner).set(doc(root, 'lobby/claims'), { byUid: {} })
            // The names Android writes on the bot seats.
            const botNames = ['Bot Ada', 'Bot Bruno', 'Bot Carla']
            botSeats(3).forEach((id, i) =>
                seats.set(doc(root, 'players', id), { name: botNames[i], uid: null }),
            )
            await seats.commit()

            const tester = await phone('tester')
            const ended = vi.fn()
            const bridge: Bridge = {
                onReady: (_id, uid) => void updateDoc(root, { controllerUid: uid }),
                onEnded: ended,
                close: vi.fn(),
            }
            const fast = { delay: () => 40, retryMs: 200 }
            const bots = (count: number) =>
                botCrew(
                    doc(client('regia'), 'groupGames', gameId),
                    count,
                    async (pid) => ({ db: client('bot-' + pid), uid: 'bot-' + pid }),
                    fast,
                )
            const all = [tester]
            const wait = (phase: Phase, index = 0) => Promise.all(all.map((p) => p.wait(phase, index)))
            try {
                await tester.wait('names')
                // Free bot seats are not offered to a guest.
                expect(tester.view().players.map((p) => p.id)).toEqual(['host'])
                tester.send({ type: 'custom' })
                tester.send({ type: 'name', name: 'Tester' })
                await tester.wait('lobby')
                expect(tester.view().me).toBe('p04')
                // The tester already sat down: the regia plays the bots and starts by itself once
                // they all sat down too.
                all.unshift(await phone('regia', bridge, code, bots))
                for (let i = 0; i < 2; i++) {
                    await wait('answer', i)
                    expect(all[0].view().test).toBe(true)
                    expect(all[0].view().players).toHaveLength(5)
                    for (const p of all) p.send({ type: 'vote', phase: 'answer', index: i, code: '0' })
                    await wait('guess', i)
                    const star = all[0].view().round.star
                    for (const p of all)
                        if (p.view().me !== star)
                            p.send({ type: 'vote', phase: 'guess', index: i, code: '1' })
                    await wait('reveal', i)
                    const round = all[0].view().round
                    expect(Object.keys(round.answers).sort()).toEqual([
                        'host',
                        'p01',
                        'p02',
                        'p03',
                        'p04',
                    ])
                    expect(Object.keys(round.guesses)).not.toContain(star)
                    expect(Object.keys(round.guesses)).toHaveLength(4)
                    // Bots never press Next.
                    await new Promise((resolve) => setTimeout(resolve, 600))
                    expect(all[1].view().phase).toBe('reveal')
                    all[0].send({ type: 'next' })
                }
                await wait('podium', 1)
                expect(ended).toHaveBeenCalledOnce()
                const result = (await getDocFromServer(doc(root, 'results/final'))).data() as Final
                expect(Object.keys(result.players).sort()).toEqual(['host', 'p01', 'p02', 'p03', 'p04'])
                expect(result.players.p02.name).toBe('Bot Bruno')
                expect(result.players.p02.answers).toHaveLength(2)
            } finally {
                all.forEach((p) => p.stop())
            }
        }, 90000)
    },
)
