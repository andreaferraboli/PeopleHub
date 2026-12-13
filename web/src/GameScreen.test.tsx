import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { GameScreen } from './GameScreen'
import { games } from './game/decks'
import { preview, reduce, storyCount } from './game/memory'
import type { GameView, Screen } from './game/view'
import { screens } from './lib/locale'

const render = (view: GameView) => renderToStaticMarkup(<GameScreen view={view} send={() => {}} />)
describe.each(['it', 'en'] as const)('static screen rendering in %s', (lang) => {
    it.each(games)('renders every %s preview without a browser', async (game) => {
        for (const name of Object.keys(screens) as Screen[]) {
            const html = render(await preview(lang, game, name, true))
            expect(html).toBeTruthy()
            expect(html).not.toContain('NaN')
        }
    })
    it.each(['names', 'custom'] as const)('explains answer visibility on %s', async (phase) => {
        const view = await preview(lang, 'regali', phase, false)
        const notice =
            lang === 'it'
                ? 'A fine round gli altri vedranno le tue risposte.'
                : 'Others will see your answers after each round.'
        for (const live of [false, true]) {
            const html = render({ ...view, live })
            expect(html).toContain('>' + notice + '</p>')
            expect(html).not.toMatch(/salvar|save them/i)
        }
    })
    it('only shows host controls to the host', async () => {
        for (const host of [false, true])
            expect(render(await preview(lang, 'regali', 'lobby', host)).includes('<nav')).toBe(host)
    })
    it('navigates through every story to the public awards', async () => {
        let v = await preview(lang, 'indizi', 'wrapped', false)
        for (let i = 0; i < storyCount; i++) {
            expect(v.story).toEqual(i)
            expect(render(v)).toContain(i + 1 + ' / ' + storyCount)
            v = reduce(v, { type: 'next' })
        }
        expect(v.phase).toBe('awards')
        expect(reduce(v, { type: 'back' }).story).toBe(storyCount - 1)
    })
})
it('renders a two-player podium and caps the stack in a full room', async () => {
    const v = await preview('it', 'indizi', 'podium', true)
    expect(render({ ...v, players: v.players.slice(0, 2) })).not.toContain('#3')
    const reveal = await preview('it', 'indizi', 'reveal', true)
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

it('renders skipped and empty reveals without crashing or NaN', async () => {
    const base = await preview('it', 'questo_quello', 'reveal', true)
    const empty = render({
        ...base,
        live: true,
        round: { ...base.round, star: '', answers: {}, guesses: {} },
    })
    expect(empty).toContain('Nessuna risposta')
    expect(empty).not.toContain('NaN')

    const skipped = render({
        ...base,
        live: true,
        round: { ...base.round, star: '', guesses: {} },
    })
    expect(skipped).toContain('Round saltato')
    expect(skipped).not.toContain('NaN')
})

it('renders live Wrapped from view.recap without bogus zeroes and uses Close in WebView', async () => {
    const base = await preview('it', 'questo_quello', 'wrapped', true)
    const liveView: GameView = {
        ...base,
        live: true,
        canClose: true,
        history: [],
        story: 1,
        recap: {
            knowsYouBest: { id: 'b', value: 0 },
            youKnowBest: { id: 'c', value: 0 },
            soulmate: { id: 'd', value: 0 },
            contrarian: { id: 'e', value: 0 },
            predictable: { id: 'b', value: 0 },
            mysterious: null,
            fastest: { id: 'c', value: 0 },
            categories: [
                {
                    category: 'Cibo',
                    answers: 5,
                    guesses: 4,
                    matches: 3,
                    close: 0,
                    misses: 1,
                    percent: 75,
                },
            ],
        },
    }
    const storyHtml = render(liveView)
    expect(storyHtml).toContain('Giulia')
    expect(storyHtml).not.toContain('>0<')

    const awardsHtml = render({ ...liveView, phase: 'awards' })
    expect(awardsHtml).toContain('Chiudi')
    expect(awardsHtml).toContain('75%')
    expect(awardsHtml).not.toContain('>0%<')
})

it('renders all live issue variants, notices, and live lobby director rules', async () => {
    const base = await preview('it', 'regali', 'lobby', true)
    const lobbyHtml = render({
        ...base,
        live: true,
        canClose: true,
        joined: ['a', 'b'],
        notice: 'retry',
    })
    expect(lobbyHtml).not.toContain('Termina')
    expect(lobbyHtml).toContain('Avvio non riuscito')

    const takenHtml = render({
        ...(await preview('it', 'regali', 'names', false)),
        live: true,
        notice: 'taken',
    })
    expect(takenHtml).toContain('appena stato preso')

    const failedChoiceHtml = render({
        ...(await preview('it', 'regali', 'answer', false)),
        live: true,
        notice: 'failed',
    })
    expect(failedChoiceHtml).toContain('Invio non riuscito')

    const guestWaiting = render({
        ...(await preview('it', 'regali', 'waiting', false)),
        live: true,
    })
    expect(guestWaiting).toContain('In attesa del gruppo')
    expect(guestWaiting).not.toContain('/ 5 risposte')

    for (const issue of ['offline', 'expired', 'started', 'session', 'update', 'error'] as const) {
        const html = render({
            ...(await preview('en', 'regali', issue === 'offline' ? 'offline' : 'expired', false)),
            live: true,
            canClose: true,
            issue,
        })
        expect(html).toContain('Close')
    }
})

it('renders Più/Meno with the neutral card text and scale question in both languages', async () => {
    const itHtml = render(await preview('it', 'piu_meno', 'answer', false))
    expect(itHtml).toContain('Ne vorresti di più o di meno?')
    expect(itHtml).toContain('Risate fino alle lacrime per battute pessime')
    expect(itHtml).not.toContain('Una persona ')
    expect(itHtml).toContain('Meno')
    expect(itHtml).toContain('Indifferente')
    expect(itHtml).toContain('Più')

    const enHtml = render(await preview('en', 'piu_meno', 'answer', false))
    expect(enHtml).toContain('Would you like more or less?')
    expect(enHtml).toContain('Laughing until we cry at terrible jokes')
    expect(enHtml).not.toContain('Someone ')
    expect(enHtml).toContain('Less')
    expect(enHtml).toContain('Indifferent')
    expect(enHtml).toContain('More')
})
