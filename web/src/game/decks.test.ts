import { describe, expect, it } from 'vitest'
import { deck, deal, games, localize, shuffle, answerText } from './decks'

describe.each(games)('%s', (game) => {
    it('uses the same ids, categories and codes in both languages', async () => {
        const signature = async (lang: 'it' | 'en') =>
            (await deck(game, lang, true)).map((c) => [c.id, c.category, c.options.map((o) => o.code)])
        expect(await signature('en')).toEqual(await signature('it'))
        expect((await deck(game, 'it')).every((c) => !c.spicy)).toBe(true)
        expect(new Set((await deal(game, 'it')).map((c) => c.id)).size).toBe(5)
    })
    it('deals only spicy cards with spicyOnly, whatever their number', async () => {
        for (const lang of ['it', 'en'] as const) {
            const all = await deck(game, lang, true)
            const only = await deck(game, lang, false, true)
            expect(only).toEqual(all.filter((c) => c.spicy))
            expect(await deck(game, lang, true, true)).toEqual(only)
            const hand = await deal(game, lang, true, true)
            expect(hand.every((c) => c.spicy)).toBe(true)
            expect(hand.length).toBe(Math.min(5, only.length))
        }
    })
})
it('preserves 3–5 choices, ordered pairs and neutral group prompts in both languages', async () => {
    expect(new Set((await deck('indizi', 'en')).map((c) => c.options.length))).toEqual(
        new Set([3, 4, 5]),
    )
    const first = (await deck('priorita', 'it'))[0]
    expect(answerText(first, '2,0')).toBe(first.options[2].label + ' → ' + first.options[0].label)
    expect((await deck('piu_meno', 'it'))[0].prompt).toBe(
        'Risate fino alle lacrime per battute pessime',
    )
    expect((await deck('piu_meno', 'en'))[0].prompt).toBe(
        'Laughing until we cry at terrible jokes',
    )
    expect((await deck('piu_meno', 'it'))[0].options).toEqual([
        { code: 'meno', label: 'Meno' },
        { code: 'indiff', label: 'Indifferente' },
        { code: 'piu', label: 'Più' },
    ])
    expect((await deck('piu_meno', 'en'))[0].options).toEqual([
        { code: 'meno', label: 'Less' },
        { code: 'indiff', label: 'Indifferent' },
        { code: 'piu', label: 'More' },
    ])
    expect((await deck('regali', 'en'))[0].options.map((o) => o.code)).toEqual(['no', 'maybe', 'yes'])
})

it('uses the first valid card, preserves canonical metadata and ignores unknown ids', () => {
    const gift = { id: 'a', title: 'Libro', category: 'Cultura', spicy: true, emoji: '📚' }
    const it = JSON.stringify({
        gifts: [null, { ...gift, title: ' ' }, gift, { ...gift, title: 'Duplicato' }],
    })
    const en = JSON.stringify({
        gifts: [
            { ...gift, id: 'b' },
            { ...gift, title: 'Book', spicy: false, category: 'Fake', emoji: 'X' },
            { ...gift, title: 'Duplicate' },
        ],
    })
    const cards = localize('regali', it, en)
    expect(cards).toHaveLength(1)
    expect(cards[0]).toMatchObject({
        id: 'a',
        category: 'Cultura',
        spicy: true,
        emoji: '📚',
        prompt: 'Book',
    })
    expect(localize('regali', it, '{')[0].prompt).toBe('Libro')
})

it('rejects invalid options and falls back to the full Italian card on a translation mismatch', () => {
    const card = {
        id: 'x',
        subject: 'Test',
        prompt: 'Quale?',
        category: 'Cibo',
        options: ['A', 'B', 'C'],
    }
    const it = JSON.stringify({ cards: [card] })
    for (const options of [
        ['A', 'A', 'B'],
        ['A', ' ', 'C'],
        ['A', 'B', 'C', 'D'],
        ['A', 42, 'C'],
        ['A', 'B'],
    ]) {
        const en = JSON.stringify({ cards: [{ ...card, prompt: 'Which?', options }] })
        expect(localize('indizi', it, en)).toEqual(localize('indizi', it))
    }
})

it('deals without replacement or mutating the original and refuses insufficient decks', async () => {
    const cards = await deck('indizi', 'en')
    const original = cards.map((c) => c.id)
    expect(new Set(shuffle(cards, 30).map((c) => c.id)).size).toBe(30)
    expect(cards.map((c) => c.id)).toEqual(original)
    expect(() => shuffle(cards, cards.length + 1)).toThrow(RangeError)
})
