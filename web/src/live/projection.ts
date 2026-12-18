import { deck, type Card, type Language } from '@/game/decks'
import type { GameView, Issue, Player } from '@/game/view'
import { botSeats, testBotsOf } from './bots'
import { displayNames, Unavailable } from './errors'
import type { Final, GameDoc } from './types'

export function shellView(
    lang: Language,
    phase: 'home' | 'expired' | 'offline',
    opts: { code?: string; issue?: Issue; canClose?: boolean } = {},
): GameView {
    return {
        lang,
        live: true,
        canClose: opts.canClose,
        issue: opts.issue,
        code: opts.code ?? '',
        me: '',
        host: 'host',
        players: [],
        joined: [],
        freeEntry: false,
        phase,
        cards: [],
        index: 0,
        elapsed: 0,
        voted: [],
        story: 0,
        round: {
            star: '',
            game: 'questo_quello',
            category: '',
            answers: {},
            guesses: {},
        },
        scores: {},
        previous: {},
        history: [],
    }
}

export async function cardsFor(game: GameDoc, lang: Language) {
    const cards = await deck(game.game, lang, game.spicy, game.spicyOnly ?? false)
    if (cards.length < game.roundCount) throw new Unavailable('update')
    if (game.phase === 'lobby') return cards.slice(0, game.roundCount)
    const byId = new Map(cards.map((c) => [c.id, c]))
    const hand = game.itemIds.map((id) => {
        const card = byId.get(id)
        if (!card) throw new Unavailable('update')
        return card
    })
    if (hand.length !== game.roundCount || hand[game.round - 1]?.options.length !== game.optionCount)
        throw new Unavailable('update')
    return hand
}

export function project(
    g: GameDoc,
    lang: Language,
    cards: Card[],
    roster: Player[],
    me: string,
): GameView {
    const index = Math.max(0, g.round - 1)
    const bots = testBotsOf(g)
    return {
        ...(bots ? { test: true, bots: botSeats(bots) } : {}),
        lang,
        live: true,
        code: g.code,
        me,
        host: 'host',
        players: displayNames(roster),
        joined: roster.map((p) => p.id),
        freeEntry: g.openJoin && roster.length < 20,
        phase: g.phase === 'leaderboard' ? 'ranking' : g.phase === 'ended' ? 'podium' : g.phase,
        cards,
        index,
        elapsed: 0,
        voted: [],
        story: 0,
        round: {
            star: g.protagonistId ?? '',
            game: g.game,
            category: cards[index].category,
            answers: {},
            guesses: {},
        },
        scores: {},
        previous: {},
        history: [],
    }
}

// The final document contains winners but no individual award metrics.
// Keep only the presentation data, even if the app subsequently deletes the room.
export function finish(view: GameView, final: Final): GameView {
    const personal = final.players[view.me]
    const winner = (id: string | null) => (id ? { id, value: 0 } : null)
    return {
        ...view,
        phase: 'podium',
        scores: Object.fromEntries(
            Object.entries(final.players).map(([id, p]) => [
                id,
                { points: p.points, delta: 0, streak: 0, outcome: null },
            ]),
        ),
        recap: {
            knowsYouBest: winner(personal.knownBy),
            youKnowBest: winner(personal.knows),
            soulmate: winner(personal.twin),
            predictable: winner(final.awards.predictable),
            mysterious: winner(final.awards.mysterious),
            fastest: winner(final.awards.fastest),
            contrarian: winner(final.awards.contrarian),
            categories: final.categories.map((c) => ({
                ...c,
                percent: c.guesses ? Math.round((100 * c.matches) / c.guesses) : 0,
            })),
        },
    }
}
