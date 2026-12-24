import { afterEach, expect, it, vi } from 'vitest'
import { currentStyle, illustration, parseStyle, selectStyle, styles } from './illustrations'

afterEach(() => vi.unstubAllGlobals())

it('keeps stable style ids and rejects unknown values', () => {
    expect(Object.keys(styles)).toEqual([
        'original', 'anime', 'legno-dipinto', 'cinema-3d', 'ukiyo-e', 'giardino-zen', 'infrarosso',
    ])
    expect(parseStyle('__proto__')).toBe('original')
    expect(parseStyle(null)).toBe('original')
    expect(illustration('original', 'games_gift')).toBeUndefined()
    expect(illustration('anime', 'nonexistent')).toBeUndefined()
    const urls = Object.keys(styles).slice(1).map(s => illustration(parseStyle(s), 'games_gift'))
    expect(urls.every(Boolean)).toBe(true)
    expect(new Set(urls).size).toBe(6)
    const layers = ['web_badge', 'web_crown', 'web_podium', 'web_flame', 'web_fan_side', 'web_fan_center']
    const variants = layers.flatMap(id =>
        Object.keys(styles).slice(1).map(style => illustration(parseStyle(style), id)),
    )
    expect(variants.every(Boolean)).toBe(true)
    expect(new Set(variants).size).toBe(36)
})

it('persists and publishes changes without restarting, deferring to a native host', async () => {
    const prefs = new Map<string, string>([['language', 'it']])
    const dispatchEvent = vi.fn()
    const host = { dispatchEvent, localStorage: { getItem: prefs.get.bind(prefs), setItem: prefs.set.bind(prefs) } }
    vi.stubGlobal('window', host)
    selectStyle('anime')
    expect(dispatchEvent).toHaveBeenCalledOnce()
    expect(currentStyle()).toBe('anime')
    vi.resetModules()
    expect((await import('./illustrations')).currentStyle()).toBe('anime')
    selectStyle('original')
    expect(currentStyle()).toBe('original')
    expect(prefs.get('language')).toBe('it')
    vi.stubGlobal('window', { ...host, PeopleHubGroup: { getIllustrationStyle: () => 'cinema-3d' } })
    expect(currentStyle()).toBe('cinema-3d')
})
