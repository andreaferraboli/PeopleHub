import type { Card, Language } from './decks'
import type { Round, Score, wrapped } from './rules'

export type Gender = 'male' | 'female' | 'neutral'
export type Issue = 'expired' | 'offline' | 'started' | 'session' | 'update' | 'error'
export type Player = { id: string; name: string; gender?: Gender }
export type Phase =
    | 'home'
    | 'names'
    | 'custom'
    | 'gender'
    | 'lobby'
    | 'countdown'
    | 'answer'
    | 'guess'
    | 'reveal'
    | 'ranking'
    | 'podium'
    | 'wrapped'
    | 'awards'
    | 'expired'
    | 'offline'
export type Screen = Phase | 'waiting' | 'waitingGuess' | 'protagonist'

/** Local presentation model. No Firestore types or private identifiers. */
export type GameView = {
    lang: Language
    code: string
    phase: Phase
    freeEntry: boolean
    players: Player[]
    joined: string[]
    me: string
    host: string
    cards: Card[]
    index: number
    /** Demo simulation clock and pre-game countdown only. Never rendered as a voting timer. */
    elapsed: number
    /**
     * Pids that already submitted in the current answer/guess phase, ASCII sorted.
     * Only the fact of having voted, never the value. Empty outside answer/guess.
     */
    voted: string[]
    firstPick?: string
    round: Round
    history: Round[]
    scores: Record<string, Score>
    previous: Record<string, Score>
    story: number
    live?: boolean
    canClose?: boolean
    issue?: Issue
    busy?: boolean
    notice?: 'taken' | 'late' | 'retry' | 'failed'
    recap?: ReturnType<typeof wrapped>
    /** Host only, ended: the Android bridge exposes rematch(gameId). */
    canRematch?: boolean
    /** Guests only, ended: code of the rematch game published in G.next. */
    next?: string
    /** Test session (G.testBots > 0): nothing is saved. */
    test?: boolean
    /** Bot seats of a test session, p01..pN. */
    bots?: string[]
}
export function validCode(code: string) {
    return /^[A-HJ-NP-Z2-9]{6}$/.test(code)
}
export const storyCount = 9

export type Action =
    | { type: 'code'; code: string }
    | { type: 'select'; id: string }
    | { type: 'name'; name: string }
    | { type: 'gender'; gender: Gender }
    | { type: 'vote'; code: string; phase: 'answer' | 'guess'; index: number }
    | { type: 'tick'; ms: number }
    /** Host in ended: bridge.rematch(gameId). Guest with view.next: open /g/<next>. */
    | { type: 'rematch' }
    | { type: 'join' }
    | { type: 'custom' | 'back' | 'start' | 'next' | 'skip' | 'finish' | 'home' | 'retry' | 'close' }

export type ScreenProps = { view: GameView; send: (action: Action) => void }

export function screen(v: GameView): Screen {
    if (v.phase === 'answer' && v.round.answers[v.me]) return 'waiting'
    if (v.phase === 'guess') {
        if (v.round.star === v.me) return 'protagonist'
        if (v.round.guesses[v.me]) return 'waitingGuess'
    }
    return v.phase
}

/** Who must vote in the current answer/guess phase: every participant, minus the star in guess. */
export function voters(v: GameView): string[] {
    if (v.phase === 'guess') return v.joined.filter((id) => id !== v.round.star)
    return v.phase === 'answer' ? v.joined : []
}

export function isBot(v: GameView, id: string) {
    return Boolean(v.test && v.bots?.includes(id))
}

export function findPlayer(v: GameView, id: string) {
    return v.players.find((p) => p.id === id)
}

export function player(v: GameView, id: string) {
    return findPlayer(v, id)!
}

export function standings(v: GameView, previous = false) {
    const scores = previous ? v.previous : v.scores
    return [...v.players].sort(
        (a, b) =>
            (scores[b.id]?.points ?? 0) - (scores[a.id]?.points ?? 0) ||
            (a.id < b.id ? -1 : a.id > b.id ? 1 : 0),
    )
}
