import { describe, expect, it } from 'vitest'
import { duoChoice, duoHand, duoTurn, startDuo, type Duo } from './duo'
import { games } from './decks'

function vote(s: Duo, option: number) {
    return duoTurn(s, {
        type: 'vote',
        phase: s.step === 'answer' ? 'answer' : 'guess',
        index: s.index,
        code: s.cards[s.index].options[option].code,
    })
}

describe.each(['it', 'en'] as const)('duo %s', (lang) => {
    it('plays all five games, passes privately, alternates roles and deals fresh cards', async () => {
        const cards = await duoHand(lang)
        expect(new Set(cards.map((c) => c.game))).toEqual(new Set(games))
        expect(cards.some((c) => c.spicy)).toBe(false)
        let s = startDuo(lang, ['A', 'B'], cards)
        for (const [index, card] of cards.entries()) {
            expect(duoChoice(s).me).toBe(String(index % 2))
            const pick = (turn: Duo) =>
                card.game === 'priorita' ? vote(vote(turn, 0), 1) : vote(turn, 0)
            s = pick(s)
            expect(s.step).toBe('pass')
            expect(vote(s, 1)).toBe(s)
            s = duoTurn(s, { type: 'next' })
            expect(duoChoice(s).me).toBe(String(1 - (index % 2)))
            expect(duoChoice(s).round.answers).toEqual({})
            expect(duoTurn(s, { type: 'next' })).toBe(s)
            s = pick(s)
            expect(s.step).toBe('reveal')
            expect(vote(s, 1)).toBe(s)
            s = duoTurn(s, { type: 'next' })
        }
        expect(s.step).toBe('end')
        expect(s.results).toEqual(Array(5).fill('match'))
        const next = await duoHand(lang, cards)
        expect(next.some((c) => cards.some((old) => old.game === c.game && old.id === c.id))).toBe(false)
    })
    it('allows priority corrections and gives partial credit only for the first priority', async () => {
        const cards = (await duoHand(lang)).filter((c) => c.game === 'priorita')
        const s = startDuo(lang, ['A', 'B'], cards)
        expect(vote(vote(s, 0), 0).firstPick).toBeUndefined()
        const guess = duoTurn(vote(vote(s, 0), 1), { type: 'next' })
        expect(vote(vote(guess, 0), 2).results).toEqual(['close'])
        expect(vote(vote(guess, 1), 0).results).toEqual(['miss'])
        expect(duoTurn(guess, { type: 'vote', index: 1, phase: 'guess', code: '0' })).toBe(guess)
        expect(duoTurn(guess, { type: 'vote', index: 0, phase: 'answer', code: '0' })).toBe(guess)
    })
})
