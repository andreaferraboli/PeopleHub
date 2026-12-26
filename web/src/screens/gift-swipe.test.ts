import { expect, it } from 'vitest'
import { giftSwipe } from './gift-swipe'

it.each([
    [66, 0, 'yes'],
    [-66, 20, 'no'],
    [0, -66, 'maybe'],
    [-90, -100, 'maybe'],
    [100, -90, 'yes'],
    [65, 0, undefined],
    [0, -65, undefined],
    [75, -75, undefined],
    [-67, 87, undefined],
    [0, 0, undefined],
] as const)('previews the gift vote for offset %d, %d', (x, y, vote) => {
    expect(giftSwipe({ x, y })).toBe(vote)
})
