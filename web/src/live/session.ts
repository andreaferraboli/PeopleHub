import {
    collection,
    doc,
    getDocFromServer,
    onSnapshot,
    serverTimestamp,
    setDoc,
    type DocumentReference,
    type SnapshotMetadata,
    type Timestamp,
    type Unsubscribe,
} from 'firebase/firestore'
import type { Language } from '@/game/decks'
import { storyCount, validCode, type Action, type GameView, type Player } from '@/game/view'
import { ServerClock } from './clock'
import { same } from '@/lib/utils'
import { botSeats, testBotsOf, type Crew } from './bots'
import { advance, publish, recordVoted, type Command } from './controller'
import { claim, failure, host, isTransient, participants, type Issue, Unavailable } from './lobby'
import { cardsFor, finish, project } from './projection'
import { rememberSeat, takeSeat } from './seat'
import { toRound, toScores } from './summary'
import type { GameDoc, Input, Summary } from './types'
import { checkFinal, checkSummary } from './validate'

export interface Bridge {
    onReady(gameId: string, uid: string): void
    onEnded(gameId: string): void
    close(gameId: string): void
    rematch?(gameId: string): void
}
type Options = {
    root: DocumentReference
    code: string
    lang: Language
    uid: string
    bridge?: Bridge
    render: (view: GameView | null) => void
    error: (issue: Issue) => void
    backoff?: (attempt: number) => number
    submitTimeoutMs?: number
    /** Controller only, test sessions: starts the bot crew for G.testBots seats. */
    bots?: (count: number) => Crew
}
const defaultBackoff = (attempt: number) => Math.min(8000, 300 * 2 ** Math.min(attempt, 5))
const defaultSubmitTimeoutMs = 6000
const confirmed = ({ metadata: m }: { metadata: SnapshotMetadata }) =>
    !m.fromCache && !m.hasPendingWrites
const metadata = { includeMetadataChanges: true }
type Step = {
    game: GameDoc
    cleanups: Unsubscribe[]
    moving: boolean
    enterRetry?: ReturnType<typeof setTimeout>
    enterAttempts: number
    moveRetry?: ReturnType<typeof setTimeout>
    moveAttempts: number
    pendingCommand?: Command
    publishRetry?: ReturnType<typeof setTimeout>
    publishAttempts: number
    publishing: boolean
    /** Voters with a confirmed input seen by this client in the current answer/guess. */
    inputs: string[]
    votedSent?: string[]
    votedWriting: boolean
    votedRetry?: ReturnType<typeof setTimeout>
    votedAttempts: number
}

/** One confirmed step owns all its subscriptions. Async continuations check identity before acting. */
export class Session {
    private step?: Step
    private view?: GameView
    private stopRoot?: Unsubscribe
    private rootRetry?: ReturnType<typeof setTimeout>
    private rootAttempts = 0
    private timer?: ReturnType<typeof setInterval>
    private roster: Player[] = []
    private me = ''
    private history: Summary[] = []
    private clock = new ServerClock()
    private movingSince?: number
    private ready = false
    private ended = false
    private stopped = false
    /** The remembered rematch slot is looked up once per session. */
    private seatChecked = false
    private crew?: Crew

    constructor(private options: Options) {}

    start() {
        this.attachRoot()
        this.timer = setInterval(() => this.tick(), 1000)
        if (typeof window !== 'undefined') window.addEventListener('online', this.onOnline)
        return () => this.stop()
    }

    private delay(attempt: number) {
        return (this.options.backoff ?? defaultBackoff)(attempt)
    }

    private attachRoot() {
        if (this.stopped || (this.ended && this.options.bridge)) return
        this.stopRoot?.()
        this.stopRoot = onSnapshot(
            this.options.root,
            metadata,
            (snap) => {
                if (!confirmed(snap) || this.stopped) return
                this.rootAttempts = 0
                const g = snap.data() as GameDoc | undefined
                // Guests keep listening after ended only to follow a rematch. Cleanup is silent.
                if (this.ended) return this.followNext(g)
                if (!g || g.code !== this.options.code) return this.fail(new Unavailable('expired'))
                this.observeBots(g)
                const last = this.step?.game
                if (
                    this.step &&
                    last &&
                    last.phaseStartedAt.isEqual(g.phaseStartedAt) &&
                    last.phase === g.phase &&
                    last.round === g.round &&
                    last.controllerUid === g.controllerUid
                ) {
                    // Same step: only `voted` or `next` may have changed.
                    this.step.game = g
                    this.refreshVoted(this.step)
                    return
                }
                if (this.movingSince !== undefined)
                    this.clock.calibrate(g.phaseStartedAt, this.movingSince)
                this.movingSince = undefined
                this.resetStep()
                const step: Step = {
                    game: g,
                    cleanups: [],
                    moving: false,
                    enterAttempts: 0,
                    moveAttempts: 0,
                    publishAttempts: 0,
                    publishing: false,
                    inputs: [],
                    votedWriting: false,
                    votedAttempts: 0,
                }
                this.step = step
                this.runEnter(step)
            },
            (error) => this.handleRootError(error),
        )
    }

    /** Bots run only in the bound regia WebView of a test session, from the same G listener. */
    private observeBots(g: GameDoc) {
        const { bridge, bots, uid } = this.options
        const count = testBotsOf(g)
        if (!bridge || !bots || !count || g.controllerUid !== uid) return
        this.crew ??= bots(count)
        this.crew.observe(g)
    }

    private handleRootError(error: unknown) {
        if (this.stopped) return
        if (this.ended && !isTransient(error)) {
            this.stopRoot?.()
            this.stopRoot = undefined
            return
        }
        if (!isTransient(error)) return this.fail(error)
        this.stopRoot?.()
        this.stopRoot = undefined
        clearTimeout(this.rootRetry)
        this.rootRetry = setTimeout(() => {
            this.rootRetry = undefined
            this.attachRoot()
        }, this.delay(this.rootAttempts++))
    }

    private onOnline = () => {
        if (this.stopped) return
        if (this.rootRetry) {
            clearTimeout(this.rootRetry)
            this.rootRetry = undefined
            this.rootAttempts = 0
            this.attachRoot()
        }
        const step = this.step
        if (!step || this.ended) return
        if (step.enterRetry) {
            clearTimeout(step.enterRetry)
            step.enterRetry = undefined
            step.enterAttempts = 0
            this.runEnter(step)
        }
        if (step.moveRetry && step.pendingCommand) {
            const cmd = step.pendingCommand
            clearTimeout(step.moveRetry)
            step.moveRetry = undefined
            step.pendingCommand = undefined
            step.moveAttempts = 0
            this.move(step, cmd)
        }
        if (step.publishRetry) {
            clearTimeout(step.publishRetry)
            step.publishRetry = undefined
            step.publishAttempts = 0
            this.runPublish(step)
        }
    }

    private clearStepListeners(step: Step) {
        step.cleanups.forEach((stop) => stop())
        step.cleanups = []
    }

    private clearStepTimers(step: Step) {
        clearTimeout(step.enterRetry)
        clearTimeout(step.moveRetry)
        clearTimeout(step.publishRetry)
        clearTimeout(step.votedRetry)
        step.enterRetry = undefined
        step.moveRetry = undefined
        step.publishRetry = undefined
        step.votedRetry = undefined
        step.pendingCommand = undefined
    }

    private resetStep() {
        if (this.step) {
            this.clearStepTimers(this.step)
            this.clearStepListeners(this.step)
        }
        this.step = undefined
        this.view = undefined
    }

    private stop() {
        this.stopped = true
        clearTimeout(this.rootRetry)
        this.rootRetry = undefined
        this.stopRoot?.()
        this.stopRoot = undefined
        clearInterval(this.timer)
        if (typeof window !== 'undefined') window.removeEventListener('online', this.onOnline)
        this.crew?.stop()
        this.resetStep()
    }

    private fail = (error: unknown, step?: Step) => {
        // After ended the stories stay on screen whatever happens to the room.
        if (this.stopped || this.ended || (step && step !== this.step)) return
        this.stop()
        this.options.error(failure(error))
    }

    private runEnter(step: Step) {
        this.enter(step).catch((error) => this.handleStepError(step, error))
    }

    private handleStepError(step: Step, error: unknown) {
        if (this.stopped || this.ended || step !== this.step) return
        if (!isTransient(error)) return this.fail(error, step)
        this.clearStepListeners(step)
        clearTimeout(step.enterRetry)
        clearTimeout(step.publishRetry)
        step.publishRetry = undefined
        step.publishing = false
        step.enterRetry = setTimeout(() => {
            step.enterRetry = undefined
            if (this.step === step && !this.stopped && !this.ended) this.runEnter(step)
        }, this.delay(step.enterAttempts++))
    }

    private hasSummary(round: number) {
        return round > 0 && this.history.length >= round && Boolean(this.history[round - 1])
    }

    private show(view: GameView) {
        const next = this.options.bridge ? { ...view, canClose: true } : view
        this.view = next
        this.options.render(next)
    }

    private async enter(step: Step) {
        const { game: g } = step
        const { uid, root, lang, bridge } = this.options
        if (bridge) {
            if (!this.ready) {
                this.ready = true
                bridge.onReady(root.id, uid)
            }
            if (!g.controllerUid) return
            if (g.controllerUid !== uid) throw new Unavailable('session')
            if (g.phase === 'ended') bridge.onEnded(root.id)
        }
        const cards = await cardsFor(g, lang)
        if (this.step !== step) return
        if (g.phase === 'lobby') {
            this.watchLobby(step, project(g, lang, cards, [], ''))
            return
        }
        if (!this.me) {
            const result = await participants(root, uid, !!bridge)
            if (this.step !== step) return
            this.me = result.me
            this.roster = result.roster
        }
        const view = project(g, lang, cards, this.roster, this.me)
        if (g.phase === 'ended') {
            const data = await getDocFromServer(doc(root, 'results/final'))
            if (step !== this.step) return
            const final = checkFinal(data.data(), g, cards, this.roster)
            this.ended = true
            clearInterval(this.timer)
            if (bridge) {
                clearTimeout(this.rootRetry)
                this.stopRoot?.()
                this.stopRoot = undefined
                this.show({ ...finish(view, final), canRematch: Boolean(bridge.rematch) })
                return
            }
            this.show(finish(view, final))
            // The rematch may already be published, e.g. after a reload.
            this.followNext(step.game)
            return
        }
        // Fill holes on resume. Guests need only the preceding score for a leaderboard.
        const first = bridge
            ? this.history.length
            : g.phase === 'leaderboard'
              ? Math.max(0, g.round - 2)
              : g.round - 1
        const missing = cards.slice(first, g.round - 1).map(async (card, i) => {
            const data = await getDocFromServer(doc(root, 'rounds', String(first + i + 1)))
            if (step === this.step)
                this.history[first + i] = checkSummary(data.data(), card, view.joined)
        })
        await Promise.all(missing)
        if (step !== this.step) return
        if (g.phase === 'answer' || g.phase === 'guess') await this.watchInputs(step, view)
        else this.watchSummary(step, view)
    }

    private watchLobby(step: Step, base: GameView) {
        const { bridge, root, uid } = this.options
        let attempted = false
        step.cleanups.push(
            onSnapshot(
                collection(root, 'players'),
                metadata,
                (snapshot) => {
                    if (!confirmed(snapshot) || step !== this.step) return
                    step.enterAttempts = 0
                    const bots = botSeats(testBotsOf(step.game))
                    // A guest of a test session never sees the free bot seats among the names.
                    const listed = snapshot.docs.filter(
                        (d) => bridge || !bots.includes(d.id) || d.data().uid,
                    )
                    const roster = [
                        host,
                        ...listed.map((d) => ({ id: d.id, name: d.data().name as string })),
                    ]
                    const joined = [
                        'host',
                        ...snapshot.docs.filter((d) => d.data().uid).map((d) => d.id),
                    ]
                    const me = bridge
                        ? 'host'
                        : (snapshot.docs.find((d) => d.data().uid === uid)?.id ?? '')
                    const view = project(step.game, base.lang, base.cards, roster, me)
                    const custom = this.view?.phase === 'custom' && view.freeEntry
                    this.show({
                        ...view,
                        joined,
                        phase: me ? 'lobby' : custom ? 'custom' : 'names',
                        busy: this.view?.busy,
                        notice: this.view?.notice,
                    })
                    if (!bridge && !me && !this.seatChecked) {
                        this.seatChecked = true
                        const seat = takeSeat(this.options.code)
                        const free = snapshot.docs.find((d) => d.id === seat)
                        if (seat && free && free.data().uid === null) this.claimSeat(step, seat)
                    }
                    // A test session starts by itself only once every bot sat down and a human
                    // tester joined too: claims are allowed only in the lobby. Bots alone wait for
                    // the manual Avvia of the regia.
                    const ready = bots.length
                        ? bots.every((id) => snapshot.docs.find((d) => d.id === id)?.data().uid) &&
                          snapshot.docs.some((d) => !bots.includes(d.id) && d.data().uid)
                        : joined.length > 1
                    if (bridge && !attempted && ready) {
                        attempted = true
                        this.move(step, 'start')
                    }
                },
                (error) => this.handleStepError(step, error),
            ),
        )
    }

    private async watchInputs(step: Step, view: GameView) {
        const { root, bridge } = this.options
        const { game: g } = step
        const round = doc(root, 'rounds', String(g.round))
        const guessing = g.phase === 'guess'
        const kind = guessing ? 'guesses' : 'answers'
        const star = guessing && this.me === g.protagonistId
        if (star) {
            const own = await getDocFromServer(doc(round, 'answers', this.me))
            if (this.step !== step) return
            const val = own.data()?.value as string | undefined
            if (val) view.round.answers[this.me] = { answer: val, ms: 0 }
        }
        const voters = this.roster
            .map((p) => p.id)
            .filter((id) => !guessing || id !== g.protagonistId)
        const receive = (inputs: Record<string, Input>) => {
            if (this.step !== step) return
            step.enterAttempts = 0
            step.inputs = voters.filter((id) => Object.hasOwn(inputs, id)).sort()
            // The controller needs the count, never render another player's choice in this phase.
            const votes = Object.fromEntries(
                Object.entries(inputs).map(([id, input]) => [
                    id,
                    { answer: id === this.me ? input.value : '', ms: 0 },
                ]),
            )
            const current = this.view ?? view
            this.show({
                ...current,
                voted: this.votedOf(step, current),
                round: { ...current.round, [kind]: votes },
            })
            if (!bridge) return
            // Everyone who must vote did: advance by itself. The transaction re-reads every input.
            if (step.inputs.length === voters.length) this.move(step, 'auto')
            else this.writeVoted(step)
        }
        const onError = (e: unknown) => this.handleStepError(step, e)
        const inputs = collection(round, kind)
        if (bridge) {
            step.cleanups.push(
                onSnapshot(
                    inputs,
                    metadata,
                    (s) => {
                        if (confirmed(s))
                            receive(Object.fromEntries(s.docs.map((d) => [d.id, d.data() as Input])))
                    },
                    onError,
                ),
            )
        } else if (star) receive({})
        else
            step.cleanups.push(
                onSnapshot(
                    doc(inputs, this.me),
                    metadata,
                    (s) => {
                        if (confirmed(s)) receive(s.exists() ? { [this.me]: s.data() as Input } : {})
                    },
                    onError,
                ),
            )
    }

    private runPublish(step: Step) {
        const g = step.game
        if (
            !this.options.bridge ||
            step.publishing ||
            this.step !== step ||
            this.stopped ||
            this.ended ||
            g.phase !== 'reveal' ||
            this.hasSummary(g.round)
        )
            return
        step.publishing = true
        publish(this.options.root, g, this.roster, this.history)
            .then(() => {
                if (this.step === step) {
                    step.publishing = false
                    step.publishAttempts = 0
                }
            })
            .catch((e) => {
                if (this.stopped || this.ended || this.step !== step) return
                step.publishing = false
                if (isTransient(e)) {
                    clearTimeout(step.publishRetry)
                    step.publishRetry = setTimeout(() => {
                        step.publishRetry = undefined
                        this.runPublish(step)
                    }, this.delay(step.publishAttempts++))
                } else {
                    this.fail(e, step)
                }
            })
    }

    private watchSummary(step: Step, view: GameView) {
        const { root, bridge } = this.options
        const g = step.game
        const ref = doc(root, 'rounds', String(g.round))
        step.cleanups.push(
            onSnapshot(
                ref,
                metadata,
                (s) => {
                    if (!confirmed(s) || this.step !== step) return
                    step.enterAttempts = 0
                    if (!s.exists()) {
                        if (bridge && g.phase === 'reveal') this.runPublish(step)
                        return
                    }
                    try {
                        const card = view.cards[view.index]
                        const summary = checkSummary(s.data(), card, view.joined)
                        if (summary.protagonistId !== g.protagonistId) throw new Unavailable('update')
                        clearTimeout(step.publishRetry)
                        step.publishRetry = undefined
                        step.publishAttempts = 0
                        this.history[view.index] = summary
                        const prev = this.history[view.index - 1]
                        this.show({
                            ...view,
                            round: toRound(card, summary),
                            scores: toScores(summary),
                            previous: prev ? toScores(prev) : {},
                        })
                        // Reveal and leaderboard wait for the host, except a requested ending.
                        if (g.endRequested) this.move(step, 'next')
                    } catch (e) {
                        this.fail(e, step)
                    }
                },
                (e) => this.handleStepError(step, e),
            ),
        )
    }

    /** No phase has a duration: only the 24 h expireAt ends a game by time. */
    private tick() {
        const step = this.step
        if (!step || this.ended) return
        if (this.clock.isCalibrated() && this.clock.now() >= step.game.expireAt.toMillis())
            this.fail(new Unavailable('expired'))
    }

    /** Own confirmed inputs (all of them for the host) united with G.voted, roster only, ASCII order. */
    private votedOf(step: Step, view: GameView) {
        const g = step.game
        if (g.phase !== 'answer' && g.phase !== 'guess') return []
        const shared = Array.isArray(g.voted) ? g.voted : []
        const ids = new Set([...step.inputs, ...shared])
        return view.joined
            .filter((id) => ids.has(id) && (g.phase === 'answer' || id !== g.protagonistId))
            .sort()
    }

    private refreshVoted(step: Step) {
        const view = this.view
        if (this.step !== step || !view || (view.phase !== 'answer' && view.phase !== 'guess')) return
        const voted = this.votedOf(step, view)
        if (!same(voted, view.voted)) this.show({ ...view, voted })
    }

    /** Regia only: mirror the confirmed inputs into G.voted so guests can see who is missing. */
    private writeVoted(step: Step) {
        const { bridge, root } = this.options
        if (!bridge || this.step !== step || this.ended || this.stopped || step.votedWriting) return
        const want = step.inputs
        const shared = Array.isArray(step.game.voted) ? step.game.voted : []
        if (same(want, shared) || (step.votedSent && same(want, step.votedSent))) return
        step.votedWriting = true
        step.votedSent = want
        recordVoted(root, step.game, want)
            .then(() => {
                step.votedWriting = false
                step.votedAttempts = 0
                // Inputs may have changed while writing.
                this.writeVoted(step)
            })
            .catch((e) => {
                step.votedWriting = false
                step.votedSent = undefined
                if (this.step !== step || this.stopped || this.ended || !isTransient(e)) return
                // Best effort: a failed mirror never blocks the game, the next input retries too.
                clearTimeout(step.votedRetry)
                step.votedRetry = setTimeout(() => {
                    step.votedRetry = undefined
                    this.writeVoted(step)
                }, this.delay(step.votedAttempts++))
            })
    }

    /** Guests after ended: open the rematch announced in G.next. Anything else is ignored. */
    private followNext(g: GameDoc | undefined) {
        const view = this.view
        if (this.options.bridge || !this.ended || !view || !g || g.code !== this.options.code) return
        const next = g.next
        if (
            !next ||
            typeof next !== 'object' ||
            typeof next.gameId !== 'string' ||
            typeof next.code !== 'string' ||
            !validCode(next.code) ||
            next.code === this.options.code ||
            view.next === next.code
        )
            return
        // Banner or redirect: either way the guest asks for the same slot in the new lobby.
        rememberSeat(next.code, this.me)
        this.show({ ...view, next: next.code })
    }

    private move(step: Step, command: Command, manual = false) {
        if (!this.options.bridge || this.step !== step || this.ended || this.stopped) return
        if (
            (step.game.phase === 'reveal' || step.game.phase === 'leaderboard') &&
            !this.hasSummary(step.game.round)
        )
            return
        if (step.moving) return
        if (step.moveRetry) {
            if (!manual) return
            clearTimeout(step.moveRetry)
            step.moveRetry = undefined
            step.pendingCommand = undefined
            step.moveAttempts = 0
        }
        step.moving = true
        this.movingSince = performance.now()
        advance(this.options.root, step.game, this.roster, this.history, command)
            .then((changed) => {
                if (!changed && this.step === step) {
                    this.movingSince = undefined
                    step.moving = false
                    step.moveAttempts = 0
                }
            })
            .catch((e) => {
                if (this.stopped || this.ended || step !== this.step) return
                step.moving = false
                this.movingSince = undefined
                if (isTransient(e)) {
                    if (command === 'start' && this.view) this.show({ ...this.view, notice: 'retry' })
                    clearTimeout(step.moveRetry)
                    step.pendingCommand = command
                    step.moveRetry = setTimeout(() => {
                        step.moveRetry = undefined
                        step.pendingCommand = undefined
                        if (this.step === step && !this.stopped && !this.ended)
                            this.move(step, command)
                    }, this.delay(step.moveAttempts++))
                    return
                }
                if (command === 'start' && this.view) this.show({ ...this.view, notice: 'retry' })
                else this.fail(e, step)
            })
    }

    private withTimeout<T>(promise: Promise<T>, ms: number): Promise<T> {
        return new Promise<T>((resolve, reject) => {
            const timer = setTimeout(() => reject(new Error('submit timeout')), ms)
            promise.then(
                (value) => {
                    clearTimeout(timer)
                    resolve(value)
                },
                (err) => {
                    clearTimeout(timer)
                    reject(err)
                },
            )
        })
    }

    private async submit(step: Step, view: GameView, code: string) {
        const { root } = this.options
        const { game: g } = step
        const kind = g.phase === 'guess' ? 'guesses' : 'answers'
        if (view.round[kind][this.me] || g.protagonistId === this.me) return
        if (!view.cards[view.index].options.some((o) => o.code === code)) return
        if (g.game === 'priorita' && (!view.firstPick || view.firstPick === code)) {
            this.show({ ...view, firstPick: view.firstPick ? undefined : code })
            return
        }
        if (typeof navigator !== 'undefined' && navigator.onLine === false) {
            this.show({ ...view, busy: false, notice: 'failed' })
            return
        }
        const value = view.firstPick ? view.firstPick + ',' + code : code
        const ref = doc(root, 'rounds', String(g.round), kind, this.me)
        this.show({ ...view, busy: true, notice: undefined, firstPick: undefined })
        const timeout = this.options.submitTimeoutMs ?? defaultSubmitTimeoutMs
        const sent = performance.now()
        let committed = true
        let writeErr: unknown
        try {
            await this.withTimeout(setDoc(ref, { value, at: serverTimestamp() }), timeout)
        } catch (e) {
            committed = false
            writeErr = e
        }
        const confirmedAt = performance.now()
        // A lost acknowledgement and a rejected duplicate can both mean our vote already exists.
        let ownExists = false
        let ownAt: Timestamp | undefined
        let readErr: unknown
        try {
            const own = await this.withTimeout(getDocFromServer(ref), Math.min(timeout, 3000))
            if (own.exists()) {
                ownExists = true
                ownAt = own.data().at as Timestamp | undefined
            }
        } catch (e) {
            readErr = e
        }
        if (committed && ownExists && ownAt) this.clock.calibrate(ownAt, sent, confirmedAt)
        if (this.step !== step || !this.view) return
        if (ownExists || (committed && (!readErr || isTransient(readErr)))) {
            // Show our own tick at once, before G.voted catches up.
            if (!step.inputs.includes(this.me)) step.inputs = [...step.inputs, this.me].sort()
            this.show({
                ...this.view,
                busy: false,
                notice: undefined,
                voted: this.votedOf(step, this.view),
            })
            return
        }
        if ((!committed && isTransient(writeErr)) || (readErr && isTransient(readErr))) {
            this.show({ ...this.view, busy: false, notice: 'failed' })
            return
        }
        if (readErr) {
            this.show({ ...this.view, busy: false })
            this.fail(readErr, step)
            return
        }
        this.show({ ...this.view, busy: false, notice: 'late' })
    }

    send(action: Action, source: GameView) {
        const v = this.view,
            step = this.step
        if (!v || !step || source.phase !== v.phase || source.index !== v.index) return
        if (this.ended) {
            if (action.type === 'next' && v.phase === 'podium') this.show({ ...v, phase: 'wrapped' })
            else if (action.type === 'next' && v.phase === 'wrapped')
                this.show(
                    v.story + 1 === storyCount
                        ? { ...v, phase: 'awards' }
                        : { ...v, story: v.story + 1 },
                )
            else if (action.type === 'back')
                this.show({
                    ...v,
                    phase: 'wrapped',
                    story: v.phase === 'awards' ? storyCount - 1 : Math.max(0, v.story - 1),
                })
            return
        }
        if (
            action.type === 'start' ||
            action.type === 'skip' ||
            action.type === 'next' ||
            action.type === 'finish'
        ) {
            this.move(step, action.type, true)
            return
        }
        if (v.busy) return
        if (action.type === 'vote' && v.phase === action.phase && action.index === v.index)
            this.submit(step, v, action.code).catch((e) => this.fail(e, step))
        if (action.type === 'custom' && v.freeEntry)
            this.show({ ...v, phase: 'custom', notice: undefined })
        if (action.type === 'back' && v.phase === 'custom') this.show({ ...v, phase: 'names' })
        if ((action.type === 'select' || action.type === 'name') && !this.options.bridge && !v.me) {
            if (typeof navigator !== 'undefined' && navigator.onLine === false) {
                this.show({ ...v, busy: false, notice: 'failed' })
                return
            }
            this.runClaim(step, action, 'taken')
        }
    }

    /** Rematch: take back the old slot with the normal claim; if it fails, the normal choice stays. */
    private claimSeat(step: Step, seat: string) {
        if (typeof navigator !== 'undefined' && navigator.onLine === false) return
        this.runClaim(step, { id: seat }, undefined)
    }

    private runClaim(step: Step, choice: { id: string } | { name: string }, lost: 'taken' | undefined) {
        const v = this.view
        if (!v) return
        const timeout = this.options.submitTimeoutMs ?? defaultSubmitTimeoutMs
        this.show({ ...v, busy: true, notice: undefined })
        this.withTimeout(claim(this.options.root, this.options.uid, choice), timeout)
            .then((id) => {
                if (this.step !== step || !this.view) return
                this.show({
                    ...this.view,
                    busy: false,
                    notice: id ? undefined : lost,
                    phase: id ? this.view.phase : 'names',
                })
            })
            .catch((e) => {
                if (this.step !== step || !this.view) return
                if (isTransient(e)) this.show({ ...this.view, busy: false, notice: lost && 'failed' })
                else this.fail(e, step)
            })
    }
}
