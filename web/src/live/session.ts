import {
    collection,
    doc,
    getDocFromServer,
    onSnapshot,
    serverTimestamp,
    setDoc,
    type DocumentReference,
    type SnapshotMetadata,
    type Unsubscribe,
} from 'firebase/firestore'
import type { Language } from '@/game/decks'
import { storyCount, type Action, type GameView, type Player } from '@/game/view'
import { ServerClock, duration } from './clock'
import { advance, publish } from './controller'
import { claim, failure, host, participants, type Issue, Unavailable } from './lobby'
import { cardsFor, finish, project } from './projection'
import { toRound, toScores } from './summary'
import type { GameDoc, Input, Summary } from './types'
import { checkFinal, checkSummary } from './validate'

export interface Bridge {
    onReady(gameId: string, uid: string): void
    onEnded(gameId: string): void
    close(gameId: string): void
}
type Options = {
    root: DocumentReference
    code: string
    lang: Language
    uid: string
    bridge?: Bridge
    render: (view: GameView | null) => void
    error: (issue: Issue) => void
}
const confirmed = ({ metadata: m }: { metadata: SnapshotMetadata }) =>
    !m.fromCache && !m.hasPendingWrites
const metadata = { includeMetadataChanges: true }
type Step = { game: GameDoc; cleanups: Unsubscribe[]; moving: boolean }

/** One confirmed step owns all its subscriptions. Async continuations check identity before acting. */
export class Session {
    private step?: Step
    private view?: GameView
    private stopRoot?: Unsubscribe
    private timer?: ReturnType<typeof setInterval>
    private roster: Player[] = []
    private me = ''
    private history: Summary[] = []
    private clock = new ServerClock()
    private movingSince?: number
    private ready = false
    private ended = false
    private stopped = false

    constructor(private options: Options) {}

    start() {
        this.stopRoot = onSnapshot(
            this.options.root,
            metadata,
            (snap) => {
                if (!confirmed(snap) || this.stopped || this.ended) return
                const g = snap.data() as GameDoc | undefined
                if (!g || g.code !== this.options.code) return this.fail(new Unavailable('expired'))
                const last = this.step?.game
                if (
                    last &&
                    last.phaseStartedAt.isEqual(g.phaseStartedAt) &&
                    last.phase === g.phase &&
                    last.round === g.round &&
                    last.controllerUid === g.controllerUid
                )
                    return
                if (this.movingSince !== undefined)
                    this.clock.calibrate(g.phaseStartedAt, this.movingSince)
                this.movingSince = undefined
                this.resetStep()
                const step: Step = { game: g, cleanups: [], moving: false }
                this.step = step
                this.enter(step).catch((error) => this.fail(error, step))
            },
            this.fail,
        )
        this.timer = setInterval(() => this.tick(), 150)
        return () => this.stop()
    }

    private resetStep() {
        this.step?.cleanups.forEach((stop) => stop())
        this.step = undefined
        this.view = undefined
    }
    private stop() {
        this.stopped = true
        this.stopRoot?.()
        clearInterval(this.timer)
        this.resetStep()
    }
    private fail = (error: unknown, step?: Step) => {
        if (this.stopped || (step && step !== this.step)) return
        this.stop()
        this.options.error(failure(error))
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
        const cards = cardsFor(g, lang)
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
            this.stopRoot?.()
            clearInterval(this.timer)
            this.show(finish(view, final))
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
                    const roster = [
                        host,
                        ...snapshot.docs.map((d) => ({ id: d.id, name: d.data().name as string })),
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
                    })
                    if (bridge && !attempted && joined.length > 1) {
                        attempted = true
                        this.move(step, 'start')
                    }
                },
                (error) => this.fail(error, step),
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
        const receive = (inputs: Record<string, Input>) => {
            if (this.step !== step) return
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
                elapsed: this.clock.elapsed(g),
                round: { ...current.round, [kind]: votes },
            })
            if (bridge && Object.keys(inputs).length === this.roster.length - Number(guessing))
                this.move(step, 'next')
        }
        const fail = (e: unknown) => this.fail(e, step)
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
                    fail,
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
                    fail,
                ),
            )
    }

    private watchSummary(step: Step, view: GameView) {
        const { root, bridge } = this.options
        const g = step.game
        const ref = doc(root, 'rounds', String(g.round))
        let publishing = false
        step.cleanups.push(
            onSnapshot(
                ref,
                metadata,
                (s) => {
                    if (!confirmed(s) || this.step !== step) return
                    if (!s.exists()) {
                        if (bridge && !publishing && g.phase === 'reveal') {
                            publishing = true
                            publish(root, g, this.roster, this.history).catch((e) => this.fail(e, step))
                        }
                        return
                    }
                    try {
                        const card = view.cards[view.index]
                        const summary = checkSummary(s.data(), card, view.joined)
                        if (summary.protagonistId !== g.protagonistId) throw new Unavailable('update')
                        this.history[view.index] = summary
                        const prev = this.history[view.index - 1]
                        this.show({
                            ...view,
                            round: toRound(card, summary),
                            scores: toScores(summary),
                            previous: prev ? toScores(prev) : {},
                        })
                        if (g.endRequested) this.move(step, 'next')
                    } catch (e) {
                        this.fail(e, step)
                    }
                },
                (e) => this.fail(e, step),
            ),
        )
    }

    private tick() {
        const step = this.step
        if (!step || this.ended) return
        const g = step.game
        if (this.clock.isCalibrated() && this.clock.now() >= g.expireAt.toMillis())
            return this.fail(new Unavailable('expired'))
        if (!this.view || !duration[g.phase]) return
        const elapsed = this.clock.elapsed(g)
        if ((g.phase === 'answer' || g.phase === 'guess') && this.view.elapsed !== elapsed)
            this.show({ ...this.view, elapsed })
        if (elapsed >= duration[g.phase]) this.move(step, 'next')
    }

    private move(step: Step, command: 'start' | 'next' | 'skip' | 'finish') {
        if (!this.options.bridge || step.moving || this.step !== step || this.ended) return
        step.moving = true
        this.movingSince = performance.now()
        advance(this.options.root, step.game, this.roster, this.history, command)
            .then((changed) => {
                if (!changed && this.step === step) {
                    this.movingSince = undefined
                    step.moving = false
                }
            })
            .catch((e) => {
                if (step === this.step && command === 'start' && this.view) {
                    step.moving = false
                    this.movingSince = undefined
                    this.show({ ...this.view, notice: 'retry' })
                } else this.fail(e, step)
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
        const value = view.firstPick ? view.firstPick + ',' + code : code
        const ref = doc(root, 'rounds', String(g.round), kind, this.me)
        this.show({ ...view, busy: true, notice: undefined, firstPick: undefined })
        const sent = performance.now()
        let committed = true
        try {
            await setDoc(ref, { value, at: serverTimestamp() })
        } catch {
            committed = false
        }
        const confirmedAt = performance.now()
        // A lost acknowledgement and a rejected duplicate can both mean our vote already exists.
        const own = await getDocFromServer(ref)
        if (committed && own.exists()) this.clock.calibrate(own.data().at, sent, confirmedAt)
        if (this.step !== step || !this.view) return
        this.show({ ...this.view, busy: false, notice: own.exists() ? undefined : 'late' })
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
            this.move(step, action.type)
            return
        }
        if (v.busy) return
        if (action.type === 'vote' && v.phase === action.phase && action.index === v.index)
            this.submit(step, v, action.code).catch((e) => this.fail(e, step))
        if (action.type === 'custom' && v.freeEntry)
            this.show({ ...v, phase: 'custom', notice: undefined })
        if (action.type === 'back' && v.phase === 'custom') this.show({ ...v, phase: 'names' })
        if ((action.type === 'select' || action.type === 'name') && !this.options.bridge && !v.me) {
            this.show({ ...v, busy: true, notice: undefined })
            claim(this.options.root, this.options.uid, action)
                .then((id) => {
                    if (this.step !== step || !this.view) return
                    this.show({
                        ...this.view,
                        busy: false,
                        notice: id ? undefined : 'taken',
                        phase: id ? this.view.phase : 'names',
                    })
                })
                .catch((e) => this.fail(e, step))
        }
    }
}
