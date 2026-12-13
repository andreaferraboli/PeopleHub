import { describe, expect, it } from 'vitest'
import { deck, deal, games } from './decks'

describe.each(games)('%s', (game) => {
    it('uses the same ids, categories and codes in both languages', () => {
        const signature = (lang: 'it' | 'en') =>
            deck(game, lang, true).map((c) => [c.id, c.category, c.options.map((o) => o.code)])
        expect(signature('en')).toEqual(signature('it'))
        expect(deck(game, 'it').every((c) => !c.spicy)).toBe(true)
        expect(new Set(deal(game, 'it').map((c) => c.id)).size).toBe(5)
    })
})
it('only deals complete three-option clues and uses traits in group play', () => {
    expect(deck('indizi', 'en').every((c) => c.options.length === 3)).toBe(true)
    expect(deck('piu_meno', 'it')[0].prompt).toContain('una persona che ti fa ridere')
})
