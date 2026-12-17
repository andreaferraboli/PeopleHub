import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'
import { rememberSeat, takeSeat } from './seat'

describe('rematch seat memory', () => {
    beforeEach(() => {
        const data = new Map<string, string>()
        vi.stubGlobal('localStorage', {
            getItem: (k: string) => data.get(k) ?? null,
            setItem: (k: string, v: string) => void data.set(k, v),
            removeItem: (k: string) => void data.delete(k),
        })
    })
    afterEach(() => vi.unstubAllGlobals())

    it('hands back the old slot once, only for the announced code', () => {
        rememberSeat('CD34ZW', 'p03', 1000)
        expect(takeSeat('AB23XY', 2000)).toBeUndefined()
        expect(takeSeat('CD34ZW', 2000)).toBe('p03')
        expect(takeSeat('CD34ZW', 2000)).toBeUndefined()
    })

    it('accepts only p01..p19, valid codes and fresh entries', () => {
        for (const bad of ['host', 'p00', 'p20', 'p1', 'P01', '', 'p01 ']) {
            rememberSeat('CD34ZW', bad, 1000)
            expect(takeSeat('CD34ZW', 1000)).toBeUndefined()
        }
        rememberSeat('cd34zw', 'p01', 1000)
        expect(takeSeat('cd34zw', 1000)).toBeUndefined()
        rememberSeat('CD34ZW', 'p19', 0)
        expect(takeSeat('CD34ZW', 24 * 60 * 60 * 1000 + 1)).toBeUndefined()
        localStorage.setItem('peoplehub.rematchSeat.CD34ZW', '{"seat":"p20","at":0}')
        expect(takeSeat('CD34ZW', 1)).toBeUndefined()
        localStorage.setItem('peoplehub.rematchSeat.CD34ZW', 'not json')
        expect(takeSeat('CD34ZW', 1)).toBeUndefined()
    })

    it('never throws when storage is missing or blocked', () => {
        vi.stubGlobal('localStorage', {
            getItem: () => {
                throw new Error('blocked')
            },
            setItem: () => {
                throw new Error('blocked')
            },
            removeItem: () => undefined,
        })
        expect(() => rememberSeat('CD34ZW', 'p01')).not.toThrow()
        expect(takeSeat('CD34ZW')).toBeUndefined()
    })
})
