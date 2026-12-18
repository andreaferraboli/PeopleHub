import { beforeEach, describe, expect, it, vi } from 'vitest'

const claim = vi.hoisted(() => vi.fn())
vi.mock('./lobby', () => ({ claim }))
vi.mock('firebase/firestore', () => ({
    doc: vi.fn((parent: unknown, ...path: string[]) => ({ parent, path, id: path.at(-1) })),
    getDocFromServer: vi.fn(),
    serverTimestamp: vi.fn(),
    setDoc: vi.fn(),
}))

import type { DocumentReference, Firestore } from 'firebase/firestore'
import { firestoreBots } from './bot-driver'

describe('firestoreBots.join', () => {
    const root = { id: 'game-1' } as DocumentReference
    const driver = firestoreBots(root, async (pid) => ({ db: {} as Firestore, uid: 'bot-' + pid }))
    beforeEach(() => claim.mockReset())

    it('succeeds only when the claim returns the bot seat itself', async () => {
        claim.mockResolvedValue('p01')
        await expect(driver.join('p01')).resolves.toBeUndefined()
        expect(claim).toHaveBeenCalledWith(expect.anything(), 'bot-p01', { id: 'p01' })
    })

    it('fails when another uid holds the seat, so the crew retries and logs', async () => {
        claim.mockResolvedValue(null)
        await expect(driver.join('p01')).rejects.toThrow('seat taken')
        claim.mockResolvedValue('p02')
        await expect(driver.join('p01')).rejects.toThrow('seat taken')
    })
})
