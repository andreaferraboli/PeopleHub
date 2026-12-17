import { validCode, storyCount } from './view'
export { storyCount } from './view'
import { deal, type Card, type Language } from './decks'
import { rotate, scoreRound, type Game, type Round } from './rules'
import type { Action, GameView, Phase, Screen } from './view'

const roster = [
    { id: 'a', name: 'Andrea', gender: 'male' },
    { id: 'b', name: 'Giulia', gender: 'female' },
    { id: 'c', name: 'Lollo' },
    { id: 'd', name: 'Sofia', gender: 'female' },
    { id: 'e', name: 'Nico' },
] as const
const ids = roster.map((p) => String(p.id))
// Long enough for every bot to vote. No phase has a time limit.
const allVoted = 10000
// Partial votes for direct screen entry: some bots voted, someone is still missing.
const someVoted = 4000
export const demoCode = 'VEL7TX'
const rematchCode = 'VEL8TX'
const finale: Phase[] = ['podium', 'wrapped', 'awards']

function newRound(v: Pick<GameView, 'cards' | 'index' | 'history'>): Round {
    const { game, category } = v.cards[v.index]
    return {
        game,
        category,
        star: rotate(
            ids.slice(1).concat(ids[0]),
            v.history.map((r) => r.star),
        )!,
        answers: {},
        guesses: {},
    }
}

function initialWithCards(lang: Language, cards: Card[], code = ''): GameView {
    const start = { cards, index: 0, history: [] }
    return {
        ...start,
        lang,
        code,
        phase: !code ? 'home' : validCode(code) ? 'names' : 'expired',
        freeEntry: true,
        players: [...roster],
        joined: ['a'],
        me: 'c',
        host: 'a',
        elapsed: 0,
        voted: [],
        round: newRound(start),
        scores: {},
        previous: {},
        story: 0,
    }
}

export async function initial(
    lang: Language,
    game: Game = 'questo_quello',
    code = '',
    spicy = false,
): Promise<GameView> {
    return initialWithCards(lang, await deal(game, lang, spicy), code)
}
function move(v: GameView, phase: Phase): GameView {
    const canRematch = finale.includes(phase) && v.me === v.host ? true : undefined
    return { ...v, phase, elapsed: 0, voted: [], firstPick: undefined, canRematch }
}
/** Same function as the live session: pids that voted in the current phase, never the values. */
function votedOf(v: GameView): string[] {
    if (v.phase !== 'answer' && v.phase !== 'guess') return []
    return Object.keys(v.round[v.phase === 'answer' ? 'answers' : 'guesses']).sort()
}
/** Rematch with the same group: back to a full lobby, same hand, fresh scores. */
function rematch(v: GameView): GameView {
    const start = { cards: v.cards, index: 0, history: [] }
    return move(
        {
            ...v,
            ...start,
            joined: ids,
            round: newRound(start),
            scores: {},
            previous: {},
            story: 0,
            recap: undefined,
            next: undefined,
        },
        'lobby',
    )
}
function enter(v: GameView, me: string) {
    const p = v.players.find((p) => p.id === me)!
    const ask = !p.gender && v.cards.some((card) => card.requiresGender)
    return move({ ...v, me, joined: [...new Set([v.host, me])] }, ask ? 'gender' : 'lobby')
}
function nextCard(v: GameView) {
    if (v.index + 1 >= v.cards.length) return move(v, 'podium')
    const next = { ...v, index: v.index + 1 }
    return move({ ...next, round: newRound(next) }, 'answer')
}
function reveal(v: GameView) {
    return move(
        {
            ...v,
            previous: v.scores,
            scores: scoreRound(ids, v.round, v.scores),
            history: [...v.history, v.round],
        },
        'reveal',
    )
}
function advance(v: GameView): GameView {
    switch (v.phase) {
        case 'lobby':
            return move({ ...v, joined: ids }, 'countdown')
        case 'countdown':
            return move(v, 'answer')
        case 'answer': {
            const eligible = ids.filter((id) => v.round.answers[id])
            const star = eligible.includes(v.round.star)
                ? v.round.star
                : rotate(
                      eligible,
                      v.history.map((r) => r.star),
                  )
            return star ? move({ ...v, round: { ...v.round, star } }, 'guess') : nextCard(v)
        }
        case 'guess':
            return reveal(v)
        case 'reveal':
            return (v.index + 1) % 2 === 0 ? move(v, 'ranking') : nextCard(v)
        case 'ranking':
            return nextCard(v)
        case 'podium':
            return move(v, 'wrapped')
        case 'wrapped':
            return v.story === storyCount - 1 ? move(v, 'awards') : { ...v, story: v.story + 1 }
        default:
            return v
    }
}

// Deterministic bots make the same situation reproducible across languages.
function botVote(v: GameView, i: number, guess: boolean) {
    const options = v.cards[v.index].options
    const n = options.length
    const first = (i + v.index + Math.floor((i * v.index) / 2)) % n
    const ordered = v.round.game === 'priorita'
    const actual = v.round.answers[v.round.star]?.answer
    const right = guess && actual && (i + v.index) % 3 !== 0
    const pick =
        guess && actual
            ? (Number(options.findIndex((o) => o.code === actual.split(',')[0])) + 1) % n
            : first
    const own = options[pick].code + (ordered ? ',' + options[(pick + 1 + (i % (n - 1))) % n].code : '')
    return {
        answer: right ? actual : own,
        ms: 1400 + ((i * 3 + v.index * 2 + (guess ? 1 : 0)) % 5) * 1150,
    }
}
function tick(v: GameView, ms: number, simulateMe = false): GameView {
    const elapsed = v.elapsed + ms
    const updated = { ...v, elapsed }
    const auto = v.host !== v.me
    switch (v.phase) {
        case 'lobby': {
            const order = [...new Set([v.host, v.me, ...ids])]
            const joined = order.slice(0, (auto ? 2 : 1) + Math.floor(elapsed / 850))
            return auto && elapsed >= 5000 ? advance(updated) : { ...updated, joined }
        }
        case 'countdown':
            return elapsed >= 3750 ? advance(updated) : updated
        // Only the host's Avanti moves on. A demo guest sees Andrea press it after a few seconds.
        case 'reveal':
            return auto && elapsed >= 7500 ? advance(updated) : v
        case 'ranking':
            return auto && elapsed >= 4500 ? advance(updated) : v
        case 'podium':
        case 'wrapped':
        case 'awards':
            // A demo guest receives Andrea's rematch a few seconds into the finale.
            if (!auto || v.next) return v
            return elapsed >= 6000 ? { ...updated, next: rematchCode } : updated
        case 'answer':
        case 'guess': {
            const guess = v.phase === 'guess'
            const key = guess ? 'guesses' : 'answers'
            const votes = { ...v.round[key] }
            ids.forEach((id, i) => {
                if ((!simulateMe && id === v.me) || votes[id] || (guess && id === v.round.star)) return
                const vote = botVote(v, i, guess)
                if (elapsed >= vote.ms) votes[id] = vote
            })
            const state = { ...updated, round: { ...v.round, [key]: votes } }
            // No time limit: the phase ends when everyone who must vote has voted.
            return Object.keys(votes).length === ids.length - Number(guess)
                ? advance(state)
                : { ...state, voted: votedOf(state) }
        }
        default:
            return v
    }
}

export function reduce(v: GameView, action: Action): GameView {
    const host = v.me === v.host
    switch (action.type) {
        case 'tick':
            return tick(v, action.ms)
        case 'code':
            return v.phase === 'home' && validCode(action.code)
                ? move({ ...v, code: action.code }, 'names')
                : v
        case 'custom':
            return v.phase === 'names' && v.freeEntry ? move(v, 'custom') : v
        case 'select':
            return v.phase === 'names' && ids.includes(action.id) && !v.joined.includes(action.id)
                ? enter(v, action.id)
                : v
        case 'name': {
            const name = action.name.trim()
            if (v.phase !== 'custom' || !name || !v.freeEntry) return v
            const me = 'e'
            return enter(
                { ...v, players: v.players.map((p) => (p.id === me ? { id: me, name } : p)) },
                me,
            )
        }
        case 'gender':
            return v.phase === 'gender'
                ? move(
                      {
                          ...v,
                          players: v.players.map((p) =>
                              p.id === v.me ? { ...p, gender: action.gender } : p,
                          ),
                      },
                      'lobby',
                  )
                : v
        case 'back': {
            if (v.phase === 'wrapped') return { ...v, story: Math.max(0, v.story - 1) }
            if (v.phase === 'awards') return move({ ...v, story: storyCount - 1 }, 'wrapped')
            if (v.phase === 'custom') return move(v, 'names')
            if (v.phase === 'names') return move(v, 'home')
            return v
        }
        case 'vote': {
            if (v.phase !== action.phase || v.index !== action.index) return v
            const key = v.phase === 'answer' ? 'answers' : 'guesses'
            if (v.round[key][v.me] || (key === 'guesses' && v.round.star === v.me)) return v
            if (!v.cards[v.index].options.some((o) => o.code === action.code)) return v
            if (v.round.game === 'priorita' && (!v.firstPick || v.firstPick === action.code)) {
                return { ...v, firstPick: v.firstPick ? undefined : action.code }
            }
            const answer = v.firstPick ? v.firstPick + ',' + action.code : action.code
            const votes = { ...v.round[key], [v.me]: { answer, ms: v.elapsed } }
            return tick({ ...v, firstPick: undefined, round: { ...v.round, [key]: votes } }, 0)
        }
        case 'rematch':
            return host && finale.includes(v.phase) ? rematch(v) : v
        case 'join':
            return !host && v.next ? rematch({ ...v, code: v.next }) : v
        case 'start':
            return host && v.phase === 'lobby' && v.joined.length === ids.length ? advance(v) : v
        case 'skip':
            return host && ['answer', 'guess'].includes(v.phase) ? nextCard(v) : v
        case 'finish':
            return host && ['answer', 'guess', 'ranking', 'reveal', 'lobby'].includes(v.phase)
                ? move(v, 'podium')
                : v
        case 'next':
            return ['wrapped', 'podium'].includes(v.phase) ||
                (host && ['answer', 'guess', 'ranking', 'reveal'].includes(v.phase))
                ? advance(v)
                : v
        case 'home':
            return initialWithCards(v.lang, v.cards)
        case 'retry':
            return v.phase === 'offline' ? initialWithCards(v.lang, v.cards, v.code) : v
        case 'close':
            return v
    }
}

/** Direct screen entry uses the same votes, rotation and scoring as the running game. */
export async function preview(
    lang: Language,
    game: Game,
    screen: Screen,
    asHost: boolean,
    spicy = false,
): Promise<GameView> {
    const start = await initial(lang, game, demoCode, spicy)
    let v = { ...start, me: asHost ? 'a' : 'c' }
    if (['home', 'names', 'custom', 'gender', 'expired', 'offline'].includes(screen))
        return move({ ...v, me: 'c' }, screen as Phase)
    v = enter(v, v.me)
    if (screen === 'lobby') return v
    v = advance(v)
    if (screen === 'countdown') return v
    v = advance(v)
    const completed = ['wrapped', 'awards', 'podium'].includes(screen)
        ? v.cards.length
        : screen === 'protagonist'
          ? asHost
              ? 4
              : 1
          : screen === 'reveal' && asHost
            ? 2
            : ['ranking', 'reveal'].includes(screen)
              ? 3
              : 0
    for (let i = 0; i < completed; i++) {
        v = tick(tick(v, allVoted, true), allVoted, true)
        if (i === completed - 1 && ['wrapped', 'awards', 'podium'].includes(screen))
            return move(v, screen as Phase)
        v = nextCard(v)
    }
    // Voting screens show a partial `voted`: some ticks, someone still missing.
    if (screen === 'answer') return tick(v, someVoted)
    if (screen === 'waiting') return tick(v, 5000, true)
    v = tick(v, allVoted, true)
    if (screen === 'guess' || screen === 'protagonist') return tick(v, someVoted)
    if (screen === 'waitingGuess') return tick(v, 4000, true)
    // The host forces Avanti with someone missing: the reveal mixes outcomes and a non-voter.
    v = tick(v, someVoted, true)
    if (v.phase === 'guess') v = advance(v)
    return screen === 'ranking' ? move(v, 'ranking') : v
}
