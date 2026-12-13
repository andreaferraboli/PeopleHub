import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { GameScreen } from './GameScreen'
import { games } from './game/decks'
import { preview, reduce, storyCount } from './game/memory'
import type { GameView, Screen } from './game/view'
import { screens } from './lib/locale'

const render = (view: GameView) => renderToStaticMarkup(<GameScreen view={view} send={() => {}} />)
describe.each(['it', 'en'] as const)('static screen rendering in %s', (lang) => {
    it.each(games)('renders every %s preview without a browser', (game) => {
        for (const name of Object.keys(screens) as Screen[]) {
            const html = render(preview(lang, game, name, true))
            expect(html).toBeTruthy()
            expect(html).not.toContain('NaN')
        }
    })
    it('only shows host controls to the host', () => {
        for (const host of [false, true])
            expect(render(preview(lang, 'regali', 'lobby', host)).includes('<nav')).toBe(host)
    })
    it('navigates through every story to the public awards', () => {
        let v = preview(lang, 'indizi', 'wrapped', false)
        for (let i = 0; i < storyCount; i++) {
            expect(v.story).toEqual(i)
            expect(render(v)).toContain(i + 1 + ' / ' + storyCount)
            v = reduce(v, { type: 'next' })
        }
        expect(v.phase).toBe('awards')
        expect(reduce(v, { type: 'back' }).story).toBe(storyCount - 1)
    })
})
it('renders a two-player podium and caps the stack in a full room', () => {
    const v = preview('it', 'indizi', 'podium', true)
    expect(render({ ...v, players: v.players.slice(0, 2) })).not.toContain('#3')
    const reveal = preview('it', 'indizi', 'reveal', true)
    const guests = Array.from({ length: 15 }, (_, i) => ({ id: 'p' + i, name: 'Guest ' + i }))
    const scores = Object.fromEntries(
        guests.map(({ id }) => [id, { points: 100, delta: 100, streak: 1, outcome: 'match' as const }]),
    )
    const html = render({
        ...reveal,
        players: [...v.players, ...guests],
        scores: { ...reveal.scores, ...scores },
    })
    expect(html).toContain('Guest 14')
    expect(html).toMatch(/>\+1\d<\/span>/)
})
