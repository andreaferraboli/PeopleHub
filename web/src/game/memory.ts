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
const limitMs = 15000
export const demoCode = 'VEL7TX'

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
        limitMs,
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
    return { ...v, phase, elapsed: 0, firstPick: undefined }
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
        case 'reveal':
            return auto && elapsed >= 7500 ? advance(updated) : v
        case 'ranking':
            return auto && elapsed >= 4500 ? advance(updated) : v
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
            return elapsed >= v.round.limitMs || Object.keys(votes).length === ids.length - Number(guess)
                ? advance(state)
                : state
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
        v = tick(tick(v, limitMs, true), limitMs, true)
        if (i === completed - 1 && ['wrapped', 'awards', 'podium'].includes(screen))
            return move(v, screen as Phase)
        v = nextCard(v)
    }
    if (screen === 'answer') return v
    if (screen === 'waiting') return tick(v, 5000, true)
    v = tick(v, limitMs, true)
    if (screen === 'guess' || screen === 'protagonist') return v
    if (screen === 'waitingGuess') return tick(v, 4000, true)
    v = tick(v, limitMs, true)
    return screen === 'ranking' ? move(v, 'ranking') : v
}
