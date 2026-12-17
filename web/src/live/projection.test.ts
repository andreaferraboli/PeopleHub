import { Timestamp } from 'firebase/firestore'
import { beforeEach, describe, expect, it, vi } from 'vitest'
import type { Card } from '@/game/decks'

const deckMock = vi.hoisted(() => vi.fn())
vi.mock('@/game/decks', () => ({ deck: deckMock }))

import { Unavailable } from './errors'
import { cardsFor, project, shellView } from './projection'
import type { GameDoc } from './types'

const card = (id: string, spicy: boolean): Card => ({
    id,
    game: 'questo_quello',
    category: 'Cibo',
    spicy,
    title: id,
    options: [
        { code: 'a', label: 'A' },
        { code: 'b', label: 'B' },
    ],
}) as unknown as Card

function game(overrides: Partial<GameDoc> = {}): GameDoc {
    const now = Timestamp.now()
    return {
        ownerUid: 'andrea',
        controllerUid: 'ctrl',
        code: 'AB23XY',
        game: 'questo_quello',
        roundCount: 2,
        spicy: true,
        openJoin: true,
        createdAt: now,
        expireAt: now,
        phase: 'lobby',
        phaseStartedAt: now,
        round: 0,
        itemIds: [],
        optionCount: 0,
        protagonistId: null,
        guessStartedAt: null,
        endRequested: false,
        ...overrides,
    }
}

describe('cardsFor', () => {
    beforeEach(() => deckMock.mockReset())

    it('passes spicyOnly through, absent meaning false', async () => {
        deckMock.mockResolvedValue([card('x', true), card('y', true)])
        await cardsFor(game({ spicyOnly: true }), 'it')
        expect(deckMock).toHaveBeenLastCalledWith('questo_quello', 'it', true, true)
        await cardsFor(game(), 'en')
        expect(deckMock).toHaveBeenLastCalledWith('questo_quello', 'en', true, false)
    })

    it('blocks the game when spicyOnly leaves too few cards, even zero', async () => {
        deckMock.mockResolvedValue([])
        await expect(cardsFor(game({ spicyOnly: true }), 'it')).rejects.toBeInstanceOf(Unavailable)
        deckMock.mockResolvedValue([card('x', true)])
        await expect(cardsFor(game({ spicyOnly: true }), 'it')).rejects.toBeInstanceOf(Unavailable)
    })
})

it('projects no timer and an empty voted list', () => {
    const view = project(
        game({ phase: 'answer', round: 1, itemIds: ['x', 'y'], optionCount: 2, voted: ['p01'] }),
        'it',
        [card('x', true), card('y', true)],
        [
            { id: 'host', name: 'Andrea' },
            { id: 'p01', name: 'Ali' },
        ],
        'host',
    )
    expect(view.voted).toEqual([])
    expect(view.round).not.toHaveProperty('limitMs')
    expect(shellView('it', 'home').voted).toEqual([])
})
