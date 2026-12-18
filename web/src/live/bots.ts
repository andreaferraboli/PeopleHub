import type { Game } from '@/game/rules'
import type { GameDoc } from './types'

/**
 * Test sessions ("Partita di prova"): bot seats p01..pN, played by the controller WebView. The
 * Android owner writes the bot names on the seats; the web only needs the cap.
 */
export const maxBots = 8

/** G.testBots, optional: absent or malformed = 0, never above 8. */
export function testBotsOf(g: Pick<GameDoc, 'testBots'> | undefined) {
    const n = g?.testBots
    return typeof n === 'number' && Number.isInteger(n) && n >= 0 && n <= maxBots ? n : 0
}

export function botSeats(count: number) {
    return Array.from(
        { length: Math.max(0, Math.min(count, maxBots)) },
        (_, i) => 'p' + String(i + 1).padStart(2, '0'),
    )
}

export type Rng = () => number
export type InputKind = 'answers' | 'guesses'

function pick(rng: Rng, n: number) {
    return Math.min(n - 1, Math.floor(rng() * n))
}

/** A random value accepted by validValue in firestore.rules for this game and optionCount. */
export function botValue(game: Game, optionCount: number, rng: Rng): string {
    switch (game) {
        case 'questo_quello':
            return pick(rng, 2) ? 'b' : 'a'
        case 'indizi':
            return String(pick(rng, optionCount))
        case 'regali': {
            const r = rng()
            return r < 0.45 ? 'yes' : r < 0.8 ? 'no' : 'maybe'
        }
        case 'priorita': {
            const first = pick(rng, optionCount)
            const second = (first + 1 + pick(rng, optionCount - 1)) % optionCount
            return first + ',' + second
        }
        case 'piu_meno':
            return ['meno', 'indiff', 'piu'][pick(rng, 3)]
    }
}

/** Half the time the bot "knows" the protagonist and copies the real answer. */
export function botGuess(game: Game, optionCount: number, real: string | undefined, rng: Rng) {
    if (real && rng() < 0.5) return real
    return botValue(game, optionCount, rng)
}

/** Answer 1.5-6 s, guess 2-8 s, about one in eight slow at 10-15 s. */
export function botDelay(kind: InputKind, rng: Rng) {
    if (rng() < 1 / 8) return 10_000 + rng() * 5_000
    return kind === 'answers' ? 1_500 + rng() * 4_500 : 2_000 + rng() * 6_000
}

/** Every Firestore access a bot needs. Each bot writes with its own anonymous identity. */
export interface BotDriver {
    /** Sign the bot in and claim its seat with the normal claim transaction. */
    join(pid: string): Promise<void>
    /** The bot's own input document already exists (reload, retry). */
    has(pid: string, round: number, kind: InputKind): Promise<boolean>
    submit(pid: string, round: number, kind: InputKind, value: string): Promise<void>
    /** Controller read of the protagonist's answer, used only to fake a good guess. */
    real(round: number, protagonist: string): Promise<string | undefined>
}

export interface Crew {
    observe(g: GameDoc): void
    stop(): void
}

type Timers = {
    set: (fn: () => void, ms: number) => ReturnType<typeof setTimeout>
    clear: (handle: ReturnType<typeof setTimeout>) => void
}
export type CrewOptions = {
    rng?: Rng
    delay?: (kind: InputKind, rng: Rng) => number
    timers?: Timers
    /** Pause between a failed write and its retry. */
    retryMs?: number
    /** Pause before join attempt n + 1 after n failures. */
    joinBackoff?: (failures: number) => number
}
const maxAttempts = 3

/** 1 s, 2 s, 4 s, 8 s, then 15 s between lobby join attempts, with no limit. */
export const joinBackoff = (failures: number) => Math.min(15_000, 1_000 * 2 ** (failures - 1))

/**
 * Drives the bots from the controller's G listener. Each bot acts at most once per (round, phase),
 * checks its own document first and never presses Next: the regia keeps every command.
 */
export class BotCrew implements Crew {
    private readonly seats: string[]
    private readonly rng: Rng
    private readonly delay: (kind: InputKind, rng: Rng) => number
    private readonly timers: Timers
    private readonly retryMs: number
    private readonly joinBackoff: (failures: number) => number
    private key = ''
    private scheduled = new Set<string>()
    private pending = new Set<ReturnType<typeof setTimeout>>()
    private joined = new Set<string>()
    private joining = new Set<string>()
    private stopped = false

    constructor(
        private driver: BotDriver,
        count: number,
        options: CrewOptions = {},
    ) {
        this.seats = botSeats(count)
        this.rng = options.rng ?? Math.random
        this.delay = options.delay ?? botDelay
        this.timers = options.timers ?? {
            set: (fn, ms) => setTimeout(fn, ms),
            clear: (h) => clearTimeout(h),
        }
        this.retryMs = options.retryMs ?? 2_000
        this.joinBackoff = options.joinBackoff ?? joinBackoff
    }

    observe(g: GameDoc) {
        if (this.stopped) return
        if (g.phase === 'ended') return this.stop()
        const key = g.round + ':' + g.phase
        if (key !== this.key) {
            this.clearTimers()
            this.key = key
            this.scheduled.clear()
            // A join retry belongs to the lobby: its timer is gone, so the seat may be tried again.
            this.joining.clear()
        }
        if (g.phase === 'lobby') {
            this.seats.forEach((pid, i) => this.join(pid, i))
            return
        }
        if (g.phase !== 'answer' && g.phase !== 'guess') return
        const kind: InputKind = g.phase === 'answer' ? 'answers' : 'guesses'
        for (const pid of this.seats) {
            if (this.scheduled.has(pid) || (kind === 'guesses' && pid === g.protagonistId)) continue
            this.scheduled.add(pid)
            this.later(() => this.act(pid, g, kind, key, 1), this.delay(kind, this.rng))
        }
    }

    stop() {
        this.stopped = true
        this.clearTimers()
    }

    private clearTimers() {
        this.pending.forEach((h) => this.timers.clear(h))
        this.pending.clear()
    }

    private later(fn: () => void, ms: number) {
        const handle = this.timers.set(() => {
            this.pending.delete(handle)
            if (!this.stopped) fn()
        }, ms)
        this.pending.add(handle)
    }

    /** Retries with backoff for as long as the crew is active in the lobby: a bot never gives up. */
    private join(pid: string, order: number, failures = 0) {
        if (this.joined.has(pid) || this.joining.has(pid)) return
        this.joining.add(pid)
        const key = this.key
        const run = () =>
            this.driver.join(pid).then(
                () => {
                    this.joining.delete(pid)
                    this.joined.add(pid)
                },
                (error) => {
                    console.warn('[bot]', pid, error)
                    if (this.stopped || this.key !== key) {
                        this.joining.delete(pid)
                        return
                    }
                    // pid stays in joining while it waits, so later snapshots do not start a twin.
                    this.later(
                        () => {
                            this.joining.delete(pid)
                            this.join(pid, order, failures + 1)
                        },
                        this.joinBackoff(failures + 1),
                    )
                },
            )
        if (failures > 0) run()
        // Staggered, so the lobby fills one name at a time.
        else this.later(run, 300 + order * 400 + this.rng() * 300)
    }

    private async act(pid: string, g: GameDoc, kind: InputKind, key: string, attempt: number) {
        if (this.key !== key || this.stopped) return
        try {
            if (await this.driver.has(pid, g.round, kind)) return
            const value =
                kind === 'answers'
                    ? botValue(g.game, g.optionCount, this.rng)
                    : botGuess(
                          g.game,
                          g.optionCount,
                          g.protagonistId
                              ? await this.driver.real(g.round, g.protagonistId).catch((error) => {
                                    console.warn('[bot]', pid, error)
                                    return undefined
                                })
                              : undefined,
                          this.rng,
                      )
            if (this.key !== key || this.stopped) return
            await this.driver.submit(pid, g.round, kind, value)
        } catch (error) {
            console.warn('[bot]', pid, error)
            if (this.key !== key || this.stopped) return
            if (attempt < maxAttempts)
                this.later(() => this.act(pid, g, kind, key, attempt + 1), this.retryMs)
            // Out of attempts (e.g. a network drop): the next snapshot of this phase queues it again,
            // and has() keeps it at one vote. Meanwhile Andrea can still force Next.
            else this.scheduled.delete(pid)
        }
    }
}
