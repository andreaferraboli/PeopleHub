import wasm from '@rive-app/canvas-lite/rive.wasm?url'

// The Android export is optional. Vite gives it the same hashed /assets/ URL as the fonts.
const [groupRive] = Object.values(
    import.meta.glob<string>('../../../feature/games/src/main/res/raw/peoplehub_group.riv', {
        eager: true,
        query: '?url',
        import: 'default',
    }),
)

// RiveFile.init fetches the .riv and initializes the local WASM in parallel.
async function preparePlayer(src: string) {
    const [{ default: Player }, { RuntimeLoader, RiveFile }] = await Promise.all([
        import('@/animation/RivePlayer'),
        import('@rive-app/canvas-lite'),
    ])
    RuntimeLoader.setWasmUrl(wasm)
    RuntimeLoader.setWasmFallbackUrl(null)
    const file = new RiveFile({ src, enableRiveAssetCDN: false })
    await file.init()
    // Hold one reference for the page. Unmounting the last canvas releases its own reference.
    file.getInstance()
    return { Player, file }
}

type PlayerAssets = Awaited<ReturnType<typeof preparePlayer>>
let ready: PlayerAssets | null = null
let loading: Promise<PlayerAssets | null> | undefined

export function cachedPlayer() {
    return ready
}

export function loadPlayer() {
    if (!groupRive) return null
    loading ??= preparePlayer(groupRive).then(
        (assets) => {
            ready = assets
            return assets
        },
        () => {
            // Keep MotionScene on screen. A later scene can retry after a network failure.
            loading = undefined
            return null
        },
    )
    return loading
}

// CardFan, MotionScene and icons are inline SVG. Keep any standalone illustrations decoded too.
const images = import.meta.glob<string>('../assets/**/*.{webp,png,jpg,jpeg,avif,svg}', {
    eager: true,
    query: '?url',
    import: 'default',
})
const decoded = new Map<string, HTMLImageElement>()

export function preloadGameAssets() {
    for (const url of Object.values(images)) {
        if (decoded.has(url)) continue
        const image = new Image()
        decoded.set(url, image)
        image.src = url
        void image.decode().catch(() => decoded.delete(url))
    }
    document.fonts.forEach((font) => void font.load().catch(() => {}))
    return window.matchMedia('(prefers-reduced-motion: reduce)').matches ? null : loadPlayer()
}
