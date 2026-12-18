import type { Timestamp } from 'firebase/firestore'
import type { Game, Score } from '@/game/rules'

export type GameDoc = {
    ownerUid: string
    controllerUid: string | null
    code: string
    game: Game
    roundCount: number
    spicy: boolean
    /** Optional, absent = false. true implies spicy: only spicy == true cards are dealt. */
    spicyOnly?: boolean
    openJoin: boolean
    createdAt: Timestamp
    expireAt: Timestamp
    phase: 'lobby' | 'answer' | 'guess' | 'reveal' | 'leaderboard' | 'ended'
    phaseStartedAt: Timestamp
    round: number
    itemIds: string[]
    optionCount: number
    protagonistId: string | null
    guessStartedAt: Timestamp | null
    endRequested: boolean
    /** Optional, absent = []. Controller-written pids that submitted in the current answer/guess. */
    voted?: string[]
    /** Optional, absent = null. Owner writes it once in ended: the rematch game. */
    next?: { gameId: string; code: string } | null
    /** Optional, absent = 0, 0..8, fixed at create. >0 = test session with bot seats p01..pN. */
    testBots?: number
}

export type Input = { value: string; at: Timestamp }
export type Outcome = NonNullable<Score['outcome']>
export type Summary = {
    itemId: string
    protagonistId: string | null
    answers: Record<string, Input>
    guesses: Record<string, Input & { elapsedMs: number; outcome: Outcome }>
    scores: Record<string, { delta: number; total: number; streak: number }>
}

export type Answer = {
    round: number
    itemId: string
    real: string
    at: Timestamp
    guess: string | null
    outcome: Outcome | null
}
export type Category = {
    category: string
    answers: number
    guesses: number
    matches: number
    close: number
    misses: number
}
export type Final = {
    game: Game
    endedAt: Timestamp
    players: Record<
        string,
        {
            name: string
            points: number
            rank: number
            knownBy: string | null
            knows: string | null
            twin: string | null
            answers: Answer[]
        }
    >
    awards: Record<'contrarian' | 'predictable' | 'mysterious' | 'fastest', string | null>
    categories: Category[]
}
