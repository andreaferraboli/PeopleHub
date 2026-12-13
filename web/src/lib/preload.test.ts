import { readFile } from 'node:fs/promises'
import { RuntimeLoader } from '@rive-app/canvas-lite'
import { afterEach, assert, expect, it, vi } from 'vitest'
import { cachedPlayer, loadPlayer, preloadGameAssets } from './preload'

afterEach(() => {
    vi.unstubAllGlobals()
    vi.doUnmock('@/animation/config')
    vi.resetModules()
    RuntimeLoader.setWasmBinary(null)
})

it('does not request animation assets even with full motion when disabled', () => {
    const fetch = vi.fn()
    vi.stubGlobal('fetch', fetch)
    vi.stubGlobal('window', { matchMedia: () => ({ matches: false }) })
    vi.stubGlobal('document', { fonts: [] })
    expect(preloadGameAssets()).toBeNull()
    expect(loadPlayer()).toBeNull()
    expect(cachedPlayer()).toBeNull()
    expect(fetch).not.toHaveBeenCalled()
})

it('loads fonts but leaves enabled Rive idle with reduced motion', async () => {
    vi.doMock('@/animation/config', () => ({ RIVE_ENABLED: true }))
    const { preloadGameAssets } = await import('./preload')
    const load = vi.fn().mockResolvedValue(undefined)
    vi.stubGlobal('window', { matchMedia: () => ({ matches: true }) })
    vi.stubGlobal('document', { fonts: [{ load }, { load }] })
    expect(preloadGameAssets()).toBeNull()
    expect(load).toHaveBeenCalledTimes(2)
})

it('imports the local Rive file once and keeps it alive between Wrapped cards', async () => {
    vi.doMock('@/animation/config', () => ({ RIVE_ENABLED: true }))
    const { cachedPlayer, loadPlayer, preloadGameAssets } = await import('./preload')
    const binary = await readFile('node_modules/@rive-app/canvas-lite/rive.wasm')
    RuntimeLoader.setWasmBinary(Uint8Array.from(binary).buffer)
    const bytes = await readFile('../feature/games/src/main/res/raw/peoplehub_group.riv')
    const fetch = vi.fn<(request: Request) => Promise<Response>>(async () => new Response(bytes))
    vi.stubGlobal('fetch', fetch)
    vi.stubGlobal(
        'Request',
        class extends Request {
            constructor(src: string) {
                super(new URL(src, 'https://example.test'))
            }
        },
    )
    vi.stubGlobal('window', { matchMedia: () => ({ matches: false }) })
    vi.stubGlobal('document', { fonts: [], createElement: () => ({ getContext: () => null }) })

    const pending = preloadGameAssets()
    expect(loadPlayer()).toBe(pending)
    const player = await pending
    assert.isNotNull(player)
    expect(cachedPlayer()).toBe(player)
    expect(fetch).toHaveBeenCalledTimes(1)
    expect(fetch.mock.calls[0][0].url).toMatch(/peoplehub_group\.riv$/)
    for (let i = 0; i < 8; i++) {
        const { file } = player
        const badge = file.getInstance().artboardByName('Badge')
        expect(badge.stateMachineByName('Main').name).toBe('Main')
        badge.delete()
        file.cleanup()
        expect(await loadPlayer()).toBe(player)
    }
    player.file.cleanup()
})
