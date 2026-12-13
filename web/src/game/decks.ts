import type { Game } from './rules'
import pairs from '../../../feature/games/src/main/assets/games/questo_quello.json'
import pairsEn from '../../../feature/games/src/main/assets/games/en/questo_quello.json'
import clues from '../../../feature/games/src/main/assets/games/indizi.json'
import cluesEn from '../../../feature/games/src/main/assets/games/en/indizi.json'
import gifts from '../../../feature/games/src/main/assets/games/regali.json'
import giftsEn from '../../../feature/games/src/main/assets/games/en/regali.json'
import priorities from '../../../feature/games/src/main/assets/games/priorita.json'
import prioritiesEn from '../../../feature/games/src/main/assets/games/en/priorita.json'
import traits from '../../../feature/games/src/main/assets/games/piu_meno.json'
import traitsEn from '../../../feature/games/src/main/assets/games/en/piu_meno.json'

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

// Keep Italian ids, categories, availability and order even if a translation is missing.
function localize<T extends { id: string; category: string; spicy?: boolean }>(
    canonical: T[],
    english: T[],
    language: Language,
    display: (entry: T, it: boolean) => Pick<Card, 'prompt' | 'options' | 'emoji'>,
) {
    const translations = new Map(english.map((item) => [item.id, item]))
    return canonical.map((item) => {
        const translation = language === 'en' ? translations.get(item.id) : undefined
        return {
            id: item.id,
            category: item.category,
            spicy: item.spicy ?? false,
            ...display(translation ?? item, !translation),
        }
    })
}

function labels(codes: string[], names: string[]) {
    return codes.map((code, i) => ({ code, label: names[i] }))
}

function entries(game: Game, lang: Language) {
    switch (game) {
        case 'questo_quello':
            return localize(pairs.pairs, pairsEn.pairs, lang, ({ a, b }, it) => ({
                prompt: it ? 'Cosa scegli?' : 'Which one?',
                options: [
                    { code: 'a', ...a },
                    { code: 'b', ...b },
                ],
            }))
        case 'indizi':
        case 'priorita':
            return localize(
                game === 'indizi' ? clues.cards : priorities.cards,
                game === 'indizi' ? cluesEn.cards : prioritiesEn.cards,
                lang,
                ({ prompt, options }) => ({
                    prompt,
                    options: options.map((label, i) => ({ code: String(i), label })),
                }),
            ).filter((card) => game !== 'indizi' || card.options.length === 3)
        case 'regali':
            return localize(gifts.gifts, giftsEn.gifts, lang, ({ title, emoji }, it) => ({
                prompt: title,
                emoji,
                options: labels(
                    ['no', 'maybe', 'yes'],
                    it ? ['No', 'Forse', 'Sì'] : ['No', 'Maybe', 'Yes'],
                ),
            }))
        case 'piu_meno':
            return localize(traits.cards, traitsEn.cards, lang, ({ trait, emoji }, it) => ({
                prompt: it
                    ? `Quanto ti piace una persona che ${trait}?`
                    : `How do you feel about someone who ${trait}?`,
                emoji,
                options: labels(
                    ['meno', 'indiff', 'piu'],
                    it ? ['Meno', 'Indifferente', 'Più'] : ['Less', 'Neutral', 'More'],
                ),
            }))
    }
}

export function deck(game: Game, lang: Language, spicy = false): Card[] {
    return entries(game, lang)
        .filter((card) => spicy || !card.spicy)
        .map((card) => ({ ...card, game }))
}

// Deal across categories so that even a short demo has a meaningful recap.
export function deal(game: Game, lang: Language, spicy = false) {
    const cards = deck(game, lang, spicy)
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
