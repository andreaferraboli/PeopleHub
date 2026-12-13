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
    elapsed: number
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
