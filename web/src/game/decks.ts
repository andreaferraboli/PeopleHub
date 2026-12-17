import type { Game } from './rules'

export type Language = 'it' | 'en'
export type Option = { code: string; label: string; emoji?: string }
export type Card = {
    id: string
    game: Game
    category: string
    spicy: boolean
    prompt: string
    emoji?: string
    options: Option[]
    requiresGender?: boolean
}
export const games: Game[] = ['questo_quello', 'indizi', 'regali', 'priorita', 'piu_meno']

// Keep malformed or missing translations from breaking builds of the Italian game.
// Load only the deck needed for the active game so all five JSON decks stay out of the main chunk.
const sources = import.meta.glob<string>(
    [
        '../../../feature/games/src/main/assets/games/{questo_quello,indizi,regali,priorita,piu_meno}.json',
        '../../../feature/games/src/main/assets/games/en/{questo_quello,indizi,regali,priorita,piu_meno}.json',
    ],
    { query: '?raw', import: 'default' },
)
const sourceCache = new Map<string, string>()

async function readSource(key: string): Promise<string | undefined> {
    const cached = sourceCache.get(key)
    if (cached !== undefined) return cached
    const loader = sources[key]
    if (!loader) return undefined
    const raw = await loader()
    sourceCache.set(key, raw)
    return raw
}

function labels(codes: string[], names: string[]) {
    return codes.map((code, i) => ({ code, label: names[i] }))
}

function text(value: unknown): value is string {
    return typeof value === 'string' && value.trim().length > 0
}

function object(value: unknown): value is Record<string, unknown> {
    return typeof value === 'object' && value !== null && !Array.isArray(value)
}

function icon(value: unknown) {
    return typeof value === 'string' ? value : ''
}

/** Mirrors DeckParser. Cards in piu_meno are already neutral (forMale === forFemale). */
function parseCard(game: Game, lang: Language, entry: unknown): Card | undefined {
    if (!object(entry)) return
    const {
        id,
        category,
        spicy,
        a,
        b,
        prompt,
        subject,
        options,
        title,
        trait,
        forMale,
        forFemale,
        emoji,
    } = entry
    if (!text(id) || typeof category !== 'string') return
    const base = { id, category, game, spicy: spicy === true }
    const it = lang === 'it'
    switch (game) {
        case 'questo_quello':
            if (!object(a) || !object(b) || !text(a.label) || !text(b.label)) return
            return {
                ...base,
                prompt: it ? 'Cosa scegli?' : 'Which one?',
                options: [
                    { code: 'a', label: a.label, emoji: icon(a.emoji) },
                    { code: 'b', label: b.label, emoji: icon(b.emoji) },
                ],
            }
        case 'indizi':
        case 'priorita':
            if (
                !text(prompt) ||
                !text(subject) ||
                !text(category) ||
                !Array.isArray(options) ||
                options.length < 3 ||
                options.length > 5 ||
                !options.every(text) ||
                new Set(options).size !== options.length
            )
                return
            return { ...base, prompt, options: options.map((label, i) => ({ code: String(i), label })) }
        case 'regali':
            if (!text(title)) return
            return {
                ...base,
                prompt: title,
                emoji: icon(emoji),
                options: labels(
                    ['no', 'maybe', 'yes'],
                    it ? ['No', 'Forse', 'Sì'] : ['No', 'Maybe', 'Yes'],
                ),
            }
        case 'piu_meno':
            if (!text(forMale) || !text(forFemale) || !text(trait)) return
            return {
                ...base,
                prompt: forMale,
                emoji: icon(emoji),
                options: labels(
                    ['meno', 'indiff', 'piu'],
                    it ? ['Meno', 'Indifferente', 'Più'] : ['Less', 'Indifferent', 'More'],
                ),
            }
    }
}

function parse(game: Game, lang: Language, source: string) {
    const cards = new Map<string, Card>()
    let data: unknown
    try {
        data = JSON.parse(source)
    } catch {
        return cards
    }
    if (!object(data)) return cards
    const entries = game === 'questo_quello' ? data.pairs : game === 'regali' ? data.gifts : data.cards
    if (Array.isArray(entries))
        for (const entry of entries) {
            const card = parseCard(game, lang, entry)
            if (card && !cards.has(card.id)) cards.set(card.id, card)
        }
    return cards
}

/** DeckLocalization overlays only labels and prompts. Order, codes, emoji and flags stay Italian. */
export function localize(game: Game, canonical: string, english?: string): Card[] {
    const cards = Array.from(parse(game, 'it', canonical).values())
    if (!english) return cards
    const translations = parse(game, 'en', english)
    return cards.map((card) => {
        const translated = translations.get(card.id)
        if (!translated || translated.options.length !== card.options.length) return card
        return {
            ...card,
            prompt: translated.prompt,
            options: card.options.map((option, i) => ({
                ...option,
                label: translated.options[i].label,
            })),
        }
    })
}

/** spicyOnly implies spicy: only cards marked spicy == true are kept. */
export async function deck(
    game: Game,
    lang: Language,
    spicy = false,
    spicyOnly = false,
): Promise<Card[]> {
    const path = '../../../feature/games/src/main/assets/games/'
    const file = game + '.json'
    const [canonical, english] = await Promise.all([
        readSource(path + file),
        lang === 'en' ? readSource(path + 'en/' + file) : Promise.resolve(undefined),
    ])
    if (!canonical) return []
    return localize(game, canonical, english).filter((card) =>
        spicyOnly ? card.spicy : spicy || !card.spicy,
    )
}

/** Fisher–Yates on a copy of the canonical, already filtered deck. */
export function shuffle(cards: Card[], count: number): Card[] {
    if (!Number.isInteger(count) || count < 1 || count > cards.length)
        throw new RangeError('Insufficient cards')
    const hand = [...cards]
    for (let i = hand.length - 1; i > 0; i--) {
        const j = Math.floor(Math.random() * (i + 1))
        const held = hand[i]
        hand[i] = hand[j]
        hand[j] = held
    }
    return hand.slice(0, count)
}

// Deal across categories so that even a short demo has a meaningful recap.
export async function deal(
    game: Game,
    lang: Language,
    spicy = false,
    spicyOnly = false,
): Promise<Card[]> {
    const cards = await deck(game, lang, spicy, spicyOnly)
    const first = new Map<string, Card>()
    const rest: Card[] = []
    for (const card of cards) {
        if (first.has(card.category)) rest.push(card)
        else first.set(card.category, card)
    }
    const hand = [...first.values(), ...rest].slice(0, 5)
    const special = cards.find((card) => card.spicy)
    if (spicy && special) hand[hand.length - 1] = special
    return hand
}

export function answerText(card: Card, answer?: string) {
    return (
        answer
            ?.split(',')
            .map((code) => card.options.find((o) => o.code === code)?.label)
            .join(' → ') || '—'
    )
}
