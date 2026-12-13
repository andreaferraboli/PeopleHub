import { describe, expect, it } from 'vitest'
import { games } from './decks'
import { initial, preview, reduce, storyCount } from './memory'
import { screen, type GameView, type Screen } from './view'
import { screens } from '@/lib/locale'

const tick = (v: GameView, ms = 16000) => reduce(v, { type: 'tick', ms })
describe.each(games)('simulation %s', (game) => {
    it('previews every screen in both roles', async () => {
        for (const name of Object.keys(screens) as Screen[]) {
            for (const host of [true, false]) {
                expect(screen(await preview('it', game, name, host))).toBe(name)
            }
        }
    })
    it('runs a full guest game including timeouts and stories', async () => {
        let v = reduce(await initial('it', game, 'VEL7TX'), { type: 'select', id: 'c' })
        expect(v.phase).toBe('lobby')
        for (let i = 0; i < 30 && v.phase !== 'podium'; i++) v = tick(v)
        expect(v.phase).toBe('podium')
        expect(v.history).toHaveLength(5)
        expect(v.history.every((r) => !!r.answers[r.star])).toBe(true)
        for (let i = 0; i <= storyCount; i++) v = reduce(v, { type: 'next' })
        expect(v.phase).toBe('awards')
    })
    it('advances as soon as the last answer arrives and ignores stale taps', async () => {
        let v = tick(await preview('it', game, 'answer', true), 8000)
        const vote = {
            type: 'vote',
            phase: 'answer',
            index: 0,
            code: v.cards[0].options[0].code,
        } as const
        v = reduce(v, vote)
        if (game === 'priorita') {
            expect(v.firstPick).toBe('0')
            expect(reduce(v, vote).firstPick).toBeUndefined()
            v = reduce(v, { ...vote, code: '1' })
            expect(v.round.answers.a?.answer).toBe('0,1')
        }
        expect(v.phase).toBe('guess')
        expect(reduce(v, vote)).toBe(v)
    })
})
it('guards entry and host commands', async () => {
    const v = await initial('en', 'indizi', 'ABC247')
    expect(reduce(v, { type: 'select', id: 'a' })).toBe(v)
    const guest = reduce(reduce(v, { type: 'custom' }), { type: 'name', name: ' Mia ' })
    expect(guest.players.find((p) => p.id === guest.me)?.name).toBe('Mia')
    expect(reduce(guest, { type: 'finish' })).toBe(guest)
    const lobby = tick(await preview('en', 'indizi', 'lobby', true))
    const started = reduce(lobby, { type: 'start' })
    expect(started.phase).toBe('countdown')
    expect(reduce(tick(started), { type: 'skip' }).index).toBe(1)
})
