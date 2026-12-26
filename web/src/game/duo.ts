import { deck, games, shuffle, type Card, type Language } from './decks'
import { judge } from './rules'
import type { Action, GameView } from './view'

export type Duo = {
    lang: Language
    names: [string, string]
    cards: Card[]
    index: number
    step: 'answer' | 'pass' | 'guess' | 'reveal' | 'end'
    firstPick?: string
    answer?: string
    guess?: string
    results: ReturnType<typeof judge>[]
}

// One safe card per game. A rematch never deals a card just played.
export async function duoHand(lang: Language, previous: Card[] = []) {
    const picks = await Promise.all(
        games.map(async (game) => {
            const available = (await deck(game, lang)).filter(
                (card) => !previous.some((old) => old.game === game && old.id === card.id),
            )
            return shuffle(available, 1)[0]
        }),
    )
    return shuffle(picks, picks.length)
}

export function startDuo(lang: Language, names: Duo['names'], cards: Card[]): Duo {
    return { lang, names, cards, index: 0, step: 'answer', results: [] }
}

export function duoTurn(s: Duo, action: Action): Duo {
    const { step, index, cards, firstPick } = s
    if (action.type === 'next') {
        if (step === 'pass') return { ...s, step: 'guess' }
        if (step !== 'reveal') return s
        return index + 1 === cards.length
            ? { ...s, step: 'end' }
            : { ...s, index: index + 1, step: 'answer', answer: undefined, guess: undefined }
    }
    if (action.type !== 'vote' || action.index !== index || action.phase !== step) return s
    const { code } = action
    const card = cards[index]
    if (!card.options.some((option) => option.code === code)) return s
    if (card.game === 'priorita' && (!firstPick || firstPick === code))
        return { ...s, firstPick: firstPick ? undefined : code }
    const pick = firstPick ? firstPick + ',' + code : code
    if (step === 'answer') return { ...s, step: 'pass', firstPick: undefined, answer: pick }
    return {
        ...s,
        step: 'reveal',
        firstPick: undefined,
        guess: pick,
        results: [...s.results, judge(card.game, s.answer!, pick)],
    }
}

// Reuse the group choice controls without exposing the secret answer or a live session.
export function duoChoice(s: Duo): GameView {
    const { cards, index, names, lang, firstPick } = s
    const { game, category } = cards[index]
    const players = names.map((name, i) => ({ id: String(i), name }))
    const star = String(index % 2)
    return {
        lang,
        cards,
        index,
        firstPick,
        players,
        phase: s.step === 'guess' ? 'guess' : 'answer',
        me: s.step === 'guess' ? String(1 - (index % 2)) : star,
        round: { game, category, star, answers: {}, guesses: {} },
        host: '',
        code: '',
        voted: [],
        joined: [],
        freeEntry: false,
        elapsed: 0,
        history: [],
        scores: {},
        previous: {},
        story: 0,
    }
}
