import { describe, expect, it } from 'vitest'
import { games } from './decks'
import { initial, preview, reduce, storyCount } from './memory'
import { screen, type GameView, type Screen } from './view'
import { missingNames } from '@/components/turn-state'
import { screens } from '@/lib/locale'

const tick = (v: GameView, ms = 16000) => reduce(v, { type: 'tick', ms })
/** Everyone who must vote, minus the guest that the test drives by hand. */
const missingSelf = (v: GameView) =>
    v.joined.filter((id) => id !== v.me && (v.phase === 'answer' || id !== v.round.star)).sort()
function voteAll(v: GameView) {
    const codes = v.cards[v.index].options.map((o) => o.code)
    const phase = v.phase as 'answer' | 'guess'
    for (const code of v.round.game === 'priorita' ? codes.slice(0, 2) : codes.slice(0, 1))
        v = reduce(v, { type: 'vote', phase, index: v.index, code })
    return v
}
describe.each(games)('simulation %s', (game) => {
    it('previews every screen in both roles', async () => {
        for (const name of Object.keys(screens) as Screen[]) {
            for (const host of [true, false]) {
                expect(screen(await preview('it', game, name, host))).toBe(name)
            }
        }
    })
    it('runs a full guest game without time limits, then follows the rematch', async () => {
        let v = reduce(await initial('it', game, 'VEL7TX'), { type: 'select', id: 'c' })
        expect(v.phase).toBe('lobby')
        for (let i = 0; i < 60 && v.phase !== 'podium'; i++) {
            const before = v
            v = tick(v)
            // Nothing moves past answer/guess while the guest has not voted.
            if (['answer', 'guess'].includes(before.phase) && v.phase === before.phase) {
                expect(tick(v, 60000).phase).toBe(v.phase)
                expect(v.voted).toEqual(missingSelf(v))
                v = voteAll(v)
            }
        }
        expect(v.phase).toBe('podium')
        expect(v.history).toHaveLength(5)
        expect(v.history.every((r) => !!r.answers[r.star])).toBe(true)
        expect(v.canRematch).toBeUndefined()
        v = tick(v, 7000)
        expect(v.next).toBe('VEL8TX')
        for (let i = 0; i <= storyCount; i++) v = reduce(v, { type: 'next' })
        expect(v.phase).toBe('awards')
        expect(v.next).toBe('VEL8TX')
        const joined = reduce(v, { type: 'join' })
        expect([joined.phase, joined.code, joined.index, joined.next]).toEqual([
            'lobby',
            'VEL8TX',
            0,
            undefined,
        ])
    })
    it('waits for the host in reveal and ranking, shows partial votes and mixed outcomes', async () => {
        for (const name of ['answer', 'guess', 'protagonist'] as const) {
            for (const host of [true, false]) {
                const v = await preview('it', game, name, host)
                const key = v.phase === 'answer' ? 'answers' : 'guesses'
                expect(v.voted).toEqual(Object.keys(v.round[key]).sort())
                expect(v.voted.length).toBeGreaterThan(0)
                expect(missingNames(v).length).toBeGreaterThan(0)
            }
        }
        const reveal = await preview('it', game, 'reveal', true)
        expect(reveal.voted).toEqual([])
        expect(tick(reveal, 600000)).toBe(reveal)
        expect(tick(await preview('it', game, 'ranking', true), 600000).phase).toBe('ranking')
        const outcomes = new Set(Object.values(reveal.scores).map((s) => s.outcome))
        expect(outcomes.has('match')).toBe(true)
        expect(Object.keys(reveal.round.guesses).length).toBeLessThan(4)
        // A demo guest sees Andrea press Avanti after a few seconds.
        expect(tick(await preview('it', game, 'reveal', false), 8000).phase).not.toBe('reveal')
    })
    it('lets the host start a rematch from the finale', async () => {
        const podium = await preview('it', game, 'podium', true)
        expect(podium.canRematch).toBe(true)
        expect(tick(podium, 10000).next).toBeUndefined()
        const lobby = reduce(podium, { type: 'rematch' })
        expect([lobby.phase, lobby.history.length, lobby.canRematch]).toEqual(['lobby', 0, undefined])
        expect(reduce(await preview('it', game, 'podium', false), { type: 'rematch' }).phase).toBe(
            'podium',
        )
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
