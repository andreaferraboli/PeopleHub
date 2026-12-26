import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { Reveal } from '@/screens/Results'
import { bonusDeck } from './bonus'
import { games } from './decks'
import { preview } from './memory'

describe.each(['it', 'en'] as const)('bonus challenges in %s', (lang) => {
    it.each(games)('deals a distinct, rotating hand for %s', (game) => {
        let last = ''
        for (let round = 0; round < 30; round++) {
            const deck = bonusDeck(lang, game, round, ['match', 'miss'])
            expect(new Set(deck).size).toBe(5)
            expect(deck.every((prompt) => prompt.trim().length > 0)).toBe(true)
            expect(deck[0]).not.toBe(last)
            expect(deck).toEqual(bonusDeck(lang, game, round, ['miss', 'match']))
            last = deck[0]
        }
    })

    it('offers the closed deck only in rounds with a revealed answer', async () => {
        const view = await preview(lang, 'regali', 'reveal', false)
        const label = lang === 'it' ? 'Carta bonus' : 'Bonus card'
        const render = (star: string) =>
            renderToStaticMarkup(
                <Reveal view={{ ...view, round: { ...view.round, star } }} send={() => {}} />,
            )
        const html = render(view.round.star)
        expect(html).toContain(label)
        expect(html).toContain('aria-expanded="false"')
        expect(html).toContain(view.cards[view.index].prompt)
        expect(render('')).not.toContain(label)
    })

    it('changes one challenge for the best submitted guess, including no votes', () => {
        const draw = (votes: Parameters<typeof bonusDeck>[3]) => bonusDeck(lang, 'priorita', 1, votes)
        expect(draw([])).toEqual(draw(['none']))
        expect(draw(['close', 'miss'])).toEqual(draw(['close']))
        expect(draw(['match', 'miss', 'close'])).toEqual(draw(['match']))
        const hands = [draw([]), draw(['match']), draw(['close']), draw(['miss'])]
        expect(new Set(hands.map((cards) => cards[0])).size).toBe(4)
        for (const cards of hands) expect(cards.slice(1)).toEqual(hands[0].slice(1))
    })
})
