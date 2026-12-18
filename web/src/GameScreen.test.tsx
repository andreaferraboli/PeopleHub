import { renderToStaticMarkup } from 'react-dom/server'
import { describe, expect, it } from 'vitest'
import { GameScreen } from './GameScreen'
import { ConfirmNext } from './components/Turn'
import { missingNames } from './components/turn-state'
import { games, type Card } from './game/decks'
import type { Score } from './game/rules'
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
it('renders a two-player podium and a reveal row for every guest in a full room', async () => {
    const v = await preview('it', 'indizi', 'podium', true)
    expect(render({ ...v, players: v.players.slice(0, 2) })).not.toContain('#3')
    const reveal = await preview('it', 'indizi', 'reveal', true)
    const guests = Array.from({ length: 15 }, (_, i) => ({ id: 'p' + i, name: 'Guest ' + i }))
    const scores = Object.fromEntries(
        guests.map(({ id }) => [id, { points: 100, delta: 100, streak: 1, outcome: 'match' as const }]),
    )
    const html = render({
        ...reveal,
        players: [...reveal.players, ...guests],
        joined: [...reveal.joined, ...guests.map((g) => g.id)],
        scores: { ...reveal.scores, ...scores },
    })
    expect(html).toContain('Guest 14')
    expect(html).not.toContain('NaN')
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
    expect(guestWaiting).toContain('Hanno votato')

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

// Hand-built views: independent of the demo simulation in game/memory.
const roster = [
    { id: 'a', name: 'Andrea' },
    { id: 'b', name: 'Giulia' },
    { id: 'c', name: 'Lollo' },
    { id: 'd', name: 'Sofia' },
]
const either: Card = {
    id: 'qq1',
    game: 'questo_quello',
    category: 'Viaggi',
    spicy: false,
    prompt: 'Mare o montagna?',
    options: [
        { code: 'a', label: 'Mare', emoji: '🏖️' },
        { code: 'b', label: 'Montagna', emoji: '⛰️' },
    ],
}
const priority: Card = {
    id: 'pr1',
    game: 'priorita',
    category: 'Coppia · Cura',
    spicy: false,
    prompt: 'Cosa conta di più?',
    options: ['Tempo', 'Regali', 'Parole', 'Gesti', 'Aiuto'].map((label, i) => ({
        code: String(i),
        label,
    })),
}
const score = (delta: number, outcome: Score['outcome']): Score => ({
    points: delta,
    streak: 0,
    delta,
    outcome,
})
function build(over: Partial<GameView> = {}, card: Card = either): GameView {
    return {
        lang: 'it',
        code: 'ABCDEF',
        phase: 'answer',
        freeEntry: false,
        players: roster,
        joined: roster.map((p) => p.id),
        me: 'b',
        host: 'a',
        cards: [card],
        index: 0,
        elapsed: 0,
        voted: [],
        round: { game: card.game, category: card.category, star: '', answers: {}, guesses: {} },
        history: [],
        scores: {},
        previous: {},
        story: 0,
        live: true,
        ...over,
    }
}
const revealView = (over: Partial<GameView> = {}, card: Card = either) =>
    build(
        {
            phase: 'reveal',
            round: {
                game: card.game,
                category: card.category,
                star: 'a',
                answers: {
                    a: { answer: 'a', ms: 0 },
                    b: { answer: 'b', ms: 0 },
                    c: { answer: 'a', ms: 0 },
                },
                guesses: { b: { answer: 'a', ms: 0 }, c: { answer: 'b', ms: 0 } },
            },
            scores: {
                a: score(500, null),
                b: score(1200, 'match'),
                c: score(0, 'miss'),
                d: score(0, 'miss'),
            },
            ...over,
        },
        card,
    )

describe('group voting without timers', () => {
    it('shows who voted and who is missing, never a timer', () => {
        const html = render(build({ voted: ['a', 'c'] }))
        expect(html).not.toContain('role="timer"')
        expect(html).toContain('Hanno votato 2 su 4')
        expect(html.match(/data-voted="true"/g)).toHaveLength(2)
        expect(html.match(/data-voted="false"/g)).toHaveLength(2)
        expect(html).toContain('in attesa')
        for (const p of roster) expect(html).toContain(p.name)
    })
    it('counts my own pick on the waiting screen and hides the others values', () => {
        const view = build({
            voted: ['a'],
            round: { ...build().round, answers: { b: { answer: 'b', ms: 0 } } },
        })
        const html = render(view)
        expect(html).toContain('Hanno votato 2 su 4')
        expect(html).toContain('Montagna')
        expect(html).not.toContain('Mare')
    })
    it('leaves the star out of the guess roster', () => {
        const view = build({
            phase: 'guess',
            me: 'c',
            voted: ['b'],
            round: { ...build().round, star: 'a', answers: { a: { answer: 'a', ms: 0 } } },
        })
        expect(missingNames(view)).toEqual(['Lollo', 'Sofia'])
        expect(render(view)).toContain('Hanno votato 1 su 3')
    })
    it('asks the host to confirm a forced Next only when someone is missing', () => {
        const host = build({ me: 'a', voted: ['a', 'c'] })
        expect(missingNames(host)).toEqual(['Giulia', 'Sofia'])
        expect(missingNames({ ...host, voted: ['a', 'b', 'c', 'd'] })).toEqual([])
        const sheet = (lang: 'it' | 'en') =>
            renderToStaticMarkup(
                <ConfirmNext
                    lang={lang}
                    names={missingNames(host)}
                    onCancel={() => {}}
                    onConfirm={() => {}}
                />,
            )
        expect(sheet('it')).toContain('role="alertdialog"')
        expect(sheet('it')).toContain('Mancano: Giulia, Sofia. Vai avanti lo stesso?')
        expect(sheet('it')).toContain('Annulla')
        expect(sheet('en')).toContain('Still missing: Giulia, Sofia. Continue anyway?')
        const nav = render(host)
        expect(nav).toContain('Salta')
        expect(nav).toContain('Termina')
        expect(nav).toContain('Avanti')
    })
})

describe('reveal', () => {
    it('shows the star answer, each vote with its outcome and points, and the distribution', () => {
        const html = render(revealView())
        expect(html).toContain('La risposta di')
        expect(html).toContain('🏖️')
        expect(html).toMatch(/id="reveal-truth"[^>]*>Mare</)
        expect(html).toContain('data-verdict="match"')
        expect(html).toContain('data-verdict="miss"')
        expect(html).toContain('data-verdict="none"')
        expect(html).toContain('Giusto')
        expect(html).toContain('Sbagliato')
        expect(html).toContain('Non ha votato')
        expect(html).toContain('+' + (1200).toLocaleString('it') + ' pt')
        expect(html).toContain('Protagonista')
        expect(html).toContain('Andrea, Lollo')
        expect(html).toContain('67%')
        expect(html).not.toContain('NaN')
    })
    it('marks close guesses', () => {
        const html = render(revealView({ scores: { ...revealView().scores, c: score(500, 'close') } }))
        expect(html).toContain('data-verdict="close"')
        expect(html).toContain('Quasi')
    })
    it('shows the Priorità pair as first and second everywhere', () => {
        const pair = (it: string) => ({ answer: it, ms: 0 })
        const round = {
            game: 'priorita' as const,
            category: priority.category,
            star: 'a',
            answers: { a: pair('2,0'), b: pair('2,0'), c: pair('1,3') },
            guesses: { b: pair('2,1'), c: pair('2,0') },
        }
        const html = render(revealView({ round }, priority))
        expect(html).toContain('1° Parole, 2° Tempo')
        expect(html).toContain('1° Parole, 2° Regali')
        expect(html).toContain('1° Regali, 2° Gesti')
        expect(render(revealView({ lang: 'en', round }, priority))).toContain('1st Parole, 2nd Tempo')
    })
    it('gives the big Next to the host only and tells guests who they are waiting for', () => {
        const guest = render(revealView())
        expect(guest).toContain('Aspetta che Andrea vada avanti')
        expect(guest).not.toContain('<nav')
        const host = render(revealView({ me: 'a' }))
        expect(host).toContain('<nav')
        expect(host).toContain('Avanti')
        expect(host).not.toContain('Aspetta che')
        expect(render(revealView({ lang: 'en', phase: 'ranking' }))).toContain(
            'Waiting for Andrea to continue',
        )
    })
    it('shows a clear empty state without a protagonist', () => {
        const html = render(revealView({ round: { ...revealView().round, star: '', guesses: {} } }))
        expect(html).toContain('Round saltato')
        expect(html).not.toContain('data-verdict')
    })
})

describe('end of game', () => {
    it('offers the rematch to the host only when the bridge supports it', () => {
        const podium = build({ phase: 'podium', me: 'a' })
        expect(render({ ...podium, canRematch: true })).toContain('Gioca ancora con questo gruppo')
        expect(render(podium)).not.toContain('Gioca ancora con questo gruppo')
        const awards = render({ ...podium, phase: 'awards', canRematch: true, lang: 'en' })
        expect(awards).toContain('Play again with this group')
    })
    it('tells live guests they will join automatically', () => {
        const html = render(build({ phase: 'podium', canRematch: true }))
        expect(html).toContain('Se Andrea avvia un’altra partita entri in automatico')
        expect(html).not.toContain('Gioca ancora con questo gruppo')
        expect(html).not.toContain('Nuova partita pronta')
    })
    it('shows the join banner over the stories when the rematch is ready', () => {
        const wrapped = build({ phase: 'wrapped', next: 'VEL8TX' })
        expect(render(wrapped)).toContain('Nuova partita pronta · Entra')
        expect(render({ ...wrapped, phase: 'awards', lang: 'en' })).toContain('New game ready · Join')
        expect(render({ ...wrapped, me: 'a' })).not.toContain('Nuova partita pronta')
        expect(render({ ...wrapped, next: undefined })).not.toContain('Nuova partita pronta')
    })
})

it('marks a test session with a Test pill and bot seats with a bot tag', async () => {
    const lobby = await preview('it', 'regali', 'lobby', true)
    const everyone = { ...lobby, joined: lobby.players.map((p) => p.id) }
    const bot = everyone.joined.find((id) => id !== lobby.host)!
    expect(render(everyone)).not.toContain('partita di prova')
    expect(render(everyone)).not.toContain('>bot</span>')
    const html = render({ ...everyone, test: true, bots: [bot] })
    expect(html).toContain('Test')
    expect(html).toContain('partita di prova, non viene salvata')
    expect(html).toContain('>bot</span>')
    const reveal = await preview('en', 'indizi', 'reveal', true)
    const botIds = reveal.joined.filter((id) => id !== reveal.host)
    const revealHtml = render({ ...reveal, test: true, bots: botIds })
    expect(revealHtml).toContain('test game, nothing is saved')
    expect(revealHtml).toContain('>bot</span>')
})
